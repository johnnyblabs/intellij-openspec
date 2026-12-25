package com.johnnyblabs.openspec.util;

import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.openapi.application.Application;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.project.Project;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.settings.OpenSpecSettings;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public final class CliRunner {

    private static final int DEFAULT_TIMEOUT_MS = 30_000;

    private CliRunner() {
    }

    /** Runs {@code args} against the installed CLI, with the project's timeout. */
    public static CliResult run(Project project, CliArgs args) throws CliException {
        int timeoutMs = OpenSpecSettings.getInstance(project).getCliTimeoutSeconds() * 1000;
        return run(project, timeoutMs, args);
    }

    /**
     * Runs {@code args} against the installed CLI. The invocation is first fitted to the detected release
     * ({@link CliArgs#resolve}); one that release can't run is refused with {@link UnsupportedCliArgumentException}
     * before any process starts.
     */
    public static CliResult run(Project project, int timeoutMs, CliArgs args) throws CliException {
        CliDetectionService detection = project.getService(CliDetectionService.class);
        GeneralCommandLine cmd = prepare(detection, project.getBasePath(), args);

        try {
            try {
                return runProcess(cmd, timeoutMs, pendingDownloads(detection, args, cmd, project.getBasePath()),
                        project::isDisposed);
            } finally {
                afterFinishedRun(project, args);
            }
        } catch (CliException | com.intellij.openapi.progress.ProcessCanceledException e) {
            throw e;
        } catch (Exception e) {
            throw new CliException("Failed to run OpenSpec CLI: " + e.getMessage(), e);
        }
    }

    /**
     * {@link #run(Project, int, CliArgs)} in {@code workDir} instead of the project: for a run on a copy (the plugin's
     * own preview of an archive). Nothing after the run touches the project.
     */
    public static CliResult run(Project project, int timeoutMs, java.nio.file.Path workDir, CliArgs args)
            throws CliException {
        CliDetectionService detection = project.getService(CliDetectionService.class);
        GeneralCommandLine cmd = prepare(detection, workDir.toString(), args);
        try {
            return runProcess(cmd, timeoutMs, pendingDownloads(detection, args, cmd, workDir.toString()),
                    project::isDisposed);
        } catch (CliException | com.intellij.openapi.progress.ProcessCanceledException e) {
            throw e;
        } catch (Exception e) {
            throw new CliException("Failed to run OpenSpec CLI: " + e.getMessage(), e);
        }
    }

    /**
     * Starts {@code cmd}, closes its standard input at once (so a prompt reads end-of-input instead of waiting), drains
     * both output streams and waits up to {@code timeoutMs}, checking for cancellation every 100 ms: a cancelled task
     * stops the process and gets its {@code ProcessCanceledException}. Package-private for tests.
     */
    static CliResult runProcess(GeneralCommandLine cmd, int timeoutMs) throws Exception {
        return runProcess(cmd, timeoutMs, List.of(), () -> false);
    }

    /**
     * {@link #runProcess(GeneralCommandLine, int)} for a run that first downloads {@code downloads}, the linked git
     * presets whose commit isn't on the machine yet ({@link PresetDownloads}). While any commit folder is missing, the
     * timeout doesn't run: the wait ends when every folder exists, the process exits, or the CLI's own Git limits
     * (each download's {@link PresetDownloads.Pending#limitMs}, plus {@code timeoutMs} as a margin for the CLI's own
     * start and finish) are spent. The timeout then counts from the moment the last folder appeared. The progress
     * indicator's detail line shows the CLI's download line meanwhile, and gets its earlier text back afterwards.
     * Since a run without a progress indicator can't be cancelled, the wait also ends, and the process is stopped,
     * once {@code abandoned} says the run's project is gone.
     */
    static CliResult runProcess(GeneralCommandLine cmd, int timeoutMs, List<PresetDownloads.Pending> downloads,
                                java.util.function.BooleanSupplier abandoned) throws Exception {
        Process process = cmd.createProcess();
        try {
            process.getOutputStream().close();
        } catch (java.io.IOException ignored) {
            // The process may already have exited; nothing waits on its input then.
        }

        // Drain both streams concurrently to avoid deadlock on full buffers
        CompletableFuture<String> stdoutFuture = drainStreamAsync(process.getInputStream());
        CompletableFuture<String> stderrFuture = drainStreamAsync(process.getErrorStream());

        long start = System.nanoTime();
        long timeout = TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        List<PresetDownloads.Pending> waiting = new ArrayList<>(downloads);
        long waitLimit = TimeUnit.MILLISECONDS.toNanos(timeoutMs
                + waiting.stream().mapToLong(PresetDownloads.Pending::limitMs).sum());
        long clockStart = start;
        DownloadProgress progress = waiting.isEmpty() ? null : DownloadProgress.current();
        try {
            while (!process.waitFor(100, TimeUnit.MILLISECONDS)) {
                try {
                    com.intellij.openapi.progress.ProgressManager.checkCanceled();
                } catch (com.intellij.openapi.progress.ProcessCanceledException e) {
                    destroyTree(process);
                    throw e;
                }
                long now = System.nanoTime();
                if (!waiting.isEmpty()) {
                    if (abandoned.getAsBoolean()) {
                        destroyTree(process);
                        throw new com.intellij.openapi.progress.ProcessCanceledException();
                    }
                    waiting.removeIf(d -> java.nio.file.Files.exists(d.folder()));
                    if (waiting.isEmpty()) {
                        clockStart = now;
                        if (progress != null) progress.restore();
                    } else if (now - start > waitLimit) {
                        destroyTree(process);
                        throw CliException.timeout(downloadTimeoutMessage(waiting.get(0).repo(),
                                TimeUnit.NANOSECONDS.toSeconds(waitLimit)));
                    } else {
                        if (progress != null) progress.show(PresetDownloads.downloadLine(waiting.get(0).repo()));
                        continue;
                    }
                }
                if (now - clockStart > timeout) {
                    destroyTree(process);
                    throw CliException.timeout("OpenSpec CLI command timed out after " + (timeoutMs / 1000) + "s");
                }
            }
        } finally {
            if (progress != null) progress.restore();
        }
        return capturedResult(process.exitValue(), stdoutFuture.join(), stderrFuture.join());
    }

    /**
     * The message for a run stopped while a preset download was still going: what happened, what the stop leaves, and
     * the CLI's own fix for a download that fails ({@code dist/core/presets/download.js} {@code toPresetError}).
     */
    static String downloadTimeoutMessage(String repo, long seconds) {
        return "OpenSpec CLI command timed out after " + seconds + "s while downloading the preset collection " + repo
                + ". The next run starts the download again, and this one may have left a partial download in"
                + " OpenSpec's data folder. Run openspec list somewhere with internet access, such as your own"
                + " terminal. Or clone the repo yourself, and in openspec/config.yaml replace repo and sha with path.";
    }

    /**
     * The downloads a run of {@code args} makes first: none on the UI thread, none without a detected CLI, and none
     * unless the detected release gets presets ready for that command ({@link CliFlags#preparesPresets}); otherwise the pending git links of the root {@code root} gives for
     * that release, under
     * the CLI's data folder as the run's own environment places it.
     */
    static List<PresetDownloads.Pending> pendingDownloads(@Nullable CliDetectionService detection, CliArgs args,
                                                          GeneralCommandLine cmd,
                                                          @Nullable String workDir) {
        try {
            // Never a long wait on the UI thread, and only for a CLI detection has found: an unknown release is
            // assumed to be the target one for arguments, but isn't enough to hold a run open for minutes.
            Application app = ApplicationManager.getApplication();
            if (app != null && app.isDispatchThread()) return List.of();
            if (detection == null || !detection.isAvailable()) return List.of();
            String version = detection.getDetectedVersion();
            if (version == null || !CliFlags.preparesPresets(args.command(), version)) return List.of();
            if (workDir == null) return List.of();
            java.nio.file.Path dir = java.nio.file.Path.of(workDir);
            // The data dir the run's own environment gives the CLI, by the CLI's rule (its home folder included).
            Map<String, String> env = cmd.getEffectiveEnvironment();
            boolean windows = com.intellij.openapi.util.SystemInfo.isWindows;
            com.johnnyblabs.openspec.coordination.CoordinationPaths paths = com.johnnyblabs.openspec.coordination
                    .CoordinationPaths.of(new com.johnnyblabs.openspec.services.CliMachineEnvironment(env, windows,
                            com.johnnyblabs.openspec.services.CliMachineEnvironment.homedir(env, windows,
                                    System.getProperty("user.home")), dir));
            // The store registry and the downloads both under the data folder the run's environment gives the CLI.
            var host = com.johnnyblabs.openspec.root.RootResolver.Inputs.host(version, dir);
            java.nio.file.Path root = com.johnnyblabs.openspec.root.RootResolver.resolve(dir,
                    new com.johnnyblabs.openspec.root.RootResolver.Inputs(host.globalConfigFile(), paths, version)).root();
            return PresetDownloads.pending(root, paths.globalDataDir());
        } catch (com.intellij.openapi.progress.ProcessCanceledException e) {
            throw e;
        } catch (Exception e) {
            // Finding the downloads is best effort: without it, the run has the plain timeout, as before 2.4.
            com.intellij.openapi.diagnostic.Logger.getInstance(CliRunner.class)
                    .warn("Couldn't read the linked presets for " + args.command(), e);
            return List.of();
        }
    }

    /** The running task's detail line while it waits for a download, and the text it held before. */
    private static final class DownloadProgress {
        private final com.intellij.openapi.progress.ProgressIndicator indicator;
        private final @Nullable String before;
        private boolean shown;

        private DownloadProgress(com.intellij.openapi.progress.ProgressIndicator indicator) {
            this.indicator = indicator;
            this.before = indicator.getText2();
        }

        static @Nullable DownloadProgress current() {
            if (ApplicationManager.getApplication() == null) return null;
            com.intellij.openapi.progress.ProgressIndicator indicator =
                    com.intellij.openapi.progress.ProgressManager.getInstance().getProgressIndicator();
            return indicator == null ? null : new DownloadProgress(indicator);
        }

        void show(String line) {
            if (!line.equals(indicator.getText2())) indicator.setText2(line);
            shown = true;
        }

        void restore() {
            if (shown) indicator.setText2(before);
            shown = false;
        }
    }

    /**
     * What follows a finished run that may have written skills: the machine-wide skills cache is cleared and the
     * skills folders refreshed ({@code SkillsWritten}). A failure here never turns a finished run into a failed one.
     */
    private static void afterFinishedRun(Project project, CliArgs args) {
        try {
            com.johnnyblabs.openspec.services.SkillsWritten.afterRun(project, args);
        } catch (com.intellij.openapi.progress.ProcessCanceledException e) {
            throw e;
        } catch (RuntimeException e) {
            com.intellij.openapi.diagnostic.Logger.getInstance(CliRunner.class)
                    .warn("Refreshing skills after " + args.command() + " failed", e);
        }
    }

    /**
     * The command line for {@code args} on the installed CLI: fitted to its release, with the extra environment from
     * {@code args} on top of the plain-output one, and the login-shell PATH so a node-based CLI finds its interpreter.
     * A refused invocation throws here, so no process is ever started for it.
     */
    static GeneralCommandLine prepare(@Nullable CliDetectionService detection, @Nullable String workDir, CliArgs args)
            throws UnsupportedCliArgumentException {
        CliArgs.Resolved resolved = resolveFor(detection, args);
        GeneralCommandLine cmd = buildCommandLine(resolveCliPath(detection), workDir,
                resolved.argv().toArray(String[]::new));
        cmd.getEnvironment().putAll(args.env());
        if (detection != null) {
            detection.applyLoginShellPath(cmd);
        }
        return cmd;
    }

    /**
     * {@code args} fitted to the installed release. Until the first detection has finished the version is unknown,
     * and an early run (a tool-window refresh at startup) would be fitted to the target release instead of, say, an
     * installed 1.4; so a first run off the EDT joins the project's first detection. On the EDT it never waits, since
     * detection can take seconds; it resolves as the target release, as before detection existed.
     */
    static CliArgs.Resolved resolveFor(@Nullable CliDetectionService detection, CliArgs args)
            throws UnsupportedCliArgumentException {
        Application app = ApplicationManager.getApplication();
        return resolveFor(detection, args, app != null && app.isDispatchThread());
    }

    static CliArgs.Resolved resolveFor(@Nullable CliDetectionService detection, CliArgs args, boolean onEdt)
            throws UnsupportedCliArgumentException {
        if (detection != null && !onEdt) {
            detection.ensureDetected();
        }
        String version = detection != null && detection.isAvailable() ? detection.getDetectedVersion() : null;
        return args.resolve(version);
    }

    /**
     * The result of a finished run. Colour codes are removed here once, for every caller: the run asks for none, but
     * a wrapper can force them, and a raw escape byte never belongs to JSON (which encodes it as {@code \u001b}).
     */
    static CliResult capturedResult(int exitCode, String stdout, String stderr) {
        return new CliResult(exitCode, CliText.stripAnsi(stdout), CliText.stripAnsi(stderr));
    }

    /** The command line for one CLI run: the executable, its arguments, the plain-output environment and the project dir. */
    static GeneralCommandLine buildCommandLine(String exePath, @Nullable String workDir, String... args) {
        GeneralCommandLine cmd = new GeneralCommandLine();
        cmd.setExePath(exePath);
        cmd.addParameters(args);
        cmd.setCharset(StandardCharsets.UTF_8);
        applyPlainOutputEnvironment(cmd);
        if (workDir != null) {
            cmd.setWorkDirectory(workDir);
        }
        return cmd;
    }

    /**
     * Asks the CLI for output the plugin can read and show: no telemetry notice (CLI 1.3–1.9 printed it on stdout,
     * before the JSON), no update notice (`update` prints it on stdout), and no colour codes in text output. It also
     * turns prompts off ({@code OPEN_SPEC_INTERACTIVE=0}): no background run can wait for an answer, whatever its stdin.
     */
    public static void applyPlainOutputEnvironment(GeneralCommandLine cmd) {
        Map<String, String> env = cmd.getEnvironment();
        env.put(CliCommands.NON_INTERACTIVE, "0");
        env.put("OPENSPEC_TELEMETRY", "0");
        env.put("OPENSPEC_NO_UPDATE_CHECK", "1");
        env.put("NO_COLOR", "1");
        env.put("FORCE_COLOR", "0");
    }

    private static CompletableFuture<String> drainStreamAsync(InputStream stream) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            } catch (Exception e) {
                return "";
            }
        });
    }

    /**
     * The executable the plugin's runs use for {@code project}: the detected CLI (a working Settings path first), else
     * the bare {@code openspec}. Terminal hand-offs start with it too, so the terminal runs the same release.
     */
    public static String executableFor(Project project) {
        return resolveCliPath(project.getService(CliDetectionService.class));
    }

    static String resolveCliPath(@Nullable CliDetectionService detection) {
        if (detection != null && detection.isAvailable() && detection.getDetectedPath() != null) {
            return detection.getDetectedPath();
        }
        return "openspec";
    }

    public record CliResult(int exitCode, String stdout, String stderr) {
        public boolean isSuccess() {
            return exitCode == 0;
        }
    }

    public static class CliException extends Exception {
        private final boolean timedOut;

        public CliException(String message) {
            this(message, null, false);
        }

        public CliException(String message, Throwable cause) {
            this(message, cause, false);
        }

        private CliException(String message, Throwable cause, boolean timedOut) {
            super(message, cause);
            this.timedOut = timedOut;
        }

        /** The CLI started but didn't finish within the timeout, as opposed to not running at all. */
        public static CliException timeout(String message) {
            return new CliException(message, null, true);
        }

        /** Whether the CLI started but was stopped for taking too long. */
        public boolean timedOut() {
            return timedOut;
        }
    }

    /** Kills {@code process} and what it started: a shim's {@code node} child must not outlive a cancel. */
    private static void destroyTree(Process process) {
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
    }
}
