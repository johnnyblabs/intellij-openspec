package com.johnnyblabs.openspec.util;

import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.terminal.ui.TerminalWidget;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.plugins.terminal.TerminalToolWindowManager;

public final class OpenSpecTerminalLauncher {

    private static final Logger LOG = Logger.getInstance(OpenSpecTerminalLauncher.class);

    private OpenSpecTerminalLauncher() {
    }

    /**
     * Opens (or focuses) the IntelliJ Terminal tool window in the given project's working
     * directory and runs the supplied command. Returns {@code true} if the command was
     * dispatched to the terminal, {@code false} if the Terminal tool window plugin is
     * unavailable or any other failure prevented the launch — the caller is expected to
     * surface a fallback (e.g. clipboard copy + notification).
     *
     * <p>Wraps {@link Throwable} so callers don't need to know about
     * {@code NoClassDefFoundError} when the terminal plugin is disabled or absent. The plugin declares it as an
     * optional dependency; without that declaration its classes are never visible, and every launch failed.
     *
     * <p>The command is sent through {@link TerminalWidget#sendCommandToExecute}, which queues it until the shell
     * has started. {@code createShellWidget} returns a {@link TerminalWidget} bridge, never a
     * {@code ShellTerminalWidget}, on every supported IDE. Call on the EDT.
     */
    public static boolean launchCommand(@NotNull Project project, @NotNull String command, @NotNull String tabName) {
        try {
            TerminalToolWindowManager manager = TerminalToolWindowManager.getInstance(project);
            if (manager == null) return false;
            String workingDir = project.getBasePath();
            TerminalWidget widget = manager.createShellWidget(workingDir, tabName, true, false);
            if (widget == null) return false;
            widget.sendCommandToExecute(command);
            return true;
        } catch (NoClassDefFoundError e) {
            // The terminal plugin is disabled or not installed: expected, and the caller falls back.
            LOG.info("Terminal plugin unavailable, not launching: " + command, e);
            return false;
        } catch (Throwable t) {
            LOG.warn("Terminal launch failed for command: " + command, t);
            return false;
        }
    }

    /**
     * Hands {@code openspec <cliArgs>} to the project terminal, starting with the CLI the plugin's own runs use (see
     * {@link CliRunner#executableFor}) quoted for the terminal's shell, or copies that line when no terminal can open.
     * Call on the EDT: the shell setting is read on a pooled thread (it may touch the disk), and the terminal opens back
     * on the EDT in the caller's modality. {@code onOpened} runs once the terminal has the line; {@code onCopied}, given
     * the line, replaces the default copied notice; the line is on the clipboard either way.
     */
    public static void handOff(@NotNull Project project, @NotNull String tabName, @NotNull String[] cliArgs,
                               @org.jetbrains.annotations.Nullable Runnable onOpened,
                               java.util.function.@org.jetbrains.annotations.Nullable Consumer<String> onCopied) {
        com.intellij.openapi.application.ModalityState modality = com.intellij.openapi.application.ModalityState.current();
        Runnable work = () -> {
            if (project.isDisposed()) return;
            String line = commandLine(project, cliArgs);
            // A project closed after the shell lookup expires the hop (project.getDisposed() below).
            Runnable open = () -> {
                if (launchOrCopy(project, line, tabName, onCopied)) {
                    if (onOpened != null) onOpened.run();
                }
            };
            if (handOffInlineForTest) open.run();
            else com.intellij.openapi.application.ApplicationManager.getApplication()
                    .invokeLater(open, modality, project.getDisposed());
        };
        if (handOffInlineForTest) work.run();
        else com.intellij.openapi.application.ApplicationManager.getApplication().executeOnPooledThread(work);
    }

    /** The line {@link #handOff} types for {@code cliArgs}. Reads the terminal's shell setting: not on the EDT. */
    static @NotNull String commandLine(@NotNull Project project, @NotNull String... cliArgs) {
        TerminalCommand.Shell shell = TerminalCommand.shellOf(terminalShell(project), project.getBasePath(),
                com.intellij.openapi.util.SystemInfo.isWindows);
        return TerminalCommand.line(CliRunner.executableFor(project), shell, cliArgs);
    }

    /** The terminal's shell command line, or null when the terminal plugin is absent or the setting can't be read. */
    private static @org.jetbrains.annotations.Nullable String terminalShell(@NotNull Project project) {
        String forTest = shellForTest;
        if (forTest != null) return forTest;
        try {
            return org.jetbrains.plugins.terminal.TerminalProjectOptionsProvider.getInstance(project).getShellPath();
        } catch (NoClassDefFoundError e) {
            return null;
        } catch (Throwable t) {
            LOG.info("Could not read the terminal's shell setting", t);
            return null;
        }
    }

    /**
     * Opens the project terminal with {@code command} ready to run, or, when no terminal can open, copies the command and
     * says so ({@code onCopied}, else {@link #fallbackMessage}). Returns whether the terminal opened.
     */
    private static boolean launchOrCopy(@NotNull Project project, @NotNull String command, @NotNull String tabName,
                                        java.util.function.@org.jetbrains.annotations.Nullable Consumer<String> onCopied) {
        java.util.function.BiPredicate<String, String> launch = launchForTest;
        if (launch != null ? launch.test(command, tabName) : launchCommand(project, command, tabName)) return true;
        com.intellij.openapi.ide.CopyPasteManager.getInstance()
                .setContents(new java.awt.datatransfer.StringSelection(command));
        if (onCopied != null) onCopied.accept(command);
        else OpenSpecNotifier.info(project, fallbackMessage(command));
        return false;
    }

    private static volatile boolean handOffInlineForTest;
    private static volatile @org.jetbrains.annotations.Nullable String shellForTest;

    /** Runs {@link #handOff} on the calling thread, start to finish. */
    @org.jetbrains.annotations.TestOnly
    public static void setHandOffInlineForTest(boolean inline) {
        handOffInlineForTest = inline;
    }

    /** Replaces the terminal's shell setting in {@link #handOff}; {@code null} restores it. */
    @org.jetbrains.annotations.TestOnly
    public static void setShellForTest(@org.jetbrains.annotations.Nullable String shellCommand) {
        shellForTest = shellCommand;
    }

    private static volatile java.util.function.@org.jetbrains.annotations.Nullable BiPredicate<String, String> launchForTest;

    /**
     * Replaces the terminal launch in {@link #handOff}: given the line and the tab name, it answers whether the terminal
     * opened. {@code null} restores it.
     */
    @org.jetbrains.annotations.TestOnly
    public static void setLaunchForTest(java.util.function.@org.jetbrains.annotations.Nullable BiPredicate<String, String> launch) {
        launchForTest = launch;
    }

    /**
     * Canonical fallback body paired with a clipboard copy of {@code command} when the
     * terminal tool window isn't available.
     */
    @NotNull
    public static String fallbackMessage(@NotNull String command) {
        return "Command copied to clipboard: " + command
                + ". Open a terminal in your project directory and paste to continue.";
    }
}
