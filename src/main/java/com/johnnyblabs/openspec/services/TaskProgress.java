package com.johnnyblabs.openspec.services;

import com.intellij.openapi.project.Project;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.util.ApplyState;
import com.johnnyblabs.openspec.util.ChangeListCounts;
import com.johnnyblabs.openspec.util.CliArgs;
import com.johnnyblabs.openspec.util.CliCommands;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;
import com.johnnyblabs.openspec.util.TaskFiles;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.TestOnly;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A change's task counts, as the CLI shows them for the same view. With a CLI detected: the change node and Bulk
 * Archive read {@code list --json} ({@link ChangeListCounts}), and the workflow panel, Apply and Verify read
 * {@code instructions apply --json}'s {@code progress} ({@link ApplyState}). When a detected CLI's answer can't be read,
 * there is no count: the plugin's own rules may not be that release's. With no CLI, the counts follow the plugin's
 * target release ({@link TaskFiles}). Reads the disk and may run the CLI: off the EDT.
 */
public final class TaskProgress {

    private TaskProgress() {
    }

    /** Runs a CLI command; tests replace it. */
    @FunctionalInterface
    public interface Cli {
        CliRunner.CliResult run(Project project, CliArgs args) throws CliRunner.CliException;
    }

    private static final Cli REAL = CliRunner::run;
    private static volatile Cli cli = REAL;
    private static volatile @Nullable Boolean cliAvailableForTest;

    /** Replaces the CLI run and whether a CLI counts as detected; {@code null}s restore both. */
    @TestOnly
    public static void setForTest(@Nullable Cli testCli, @Nullable Boolean available) {
        cli = testCli == null ? REAL : testCli;
        cliAvailableForTest = available;
    }

    /** Whether a CLI counts as detected, as {@link #applyCounts} decides it. */
    public static boolean cliDetected(Project project) {
        return cliAvailable(project);
    }

    private static boolean cliAvailable(Project project) {
        if (cliAvailableForTest != null) return cliAvailableForTest;
        CliDetectionService detection = project.getService(CliDetectionService.class);
        return detection != null && detection.isAvailable();
    }

    /**
     * Each change's {@code [completed, total]} as {@code list} counts them, for the change node and Bulk Archive. With
     * a CLI one {@code list --json} run answers for every change; a change it doesn't list, or an answer that can't be
     * read, has no entry.
     */
    public static Map<String, int[]> listCounts(Project project, List<Change> changes) {
        Map<String, int[]> counts = new HashMap<>();
        if (cliAvailable(project)) {
            try {
                Map<String, int[]> listed = ChangeListCounts.read(cli.run(project, CliCommands.listChanges()));
                if (listed != null) counts.putAll(listed);
            } catch (CliRunner.CliException e) {
                // no counts: the CLI's answer can't be read
            }
            return counts;
        }
        Path openspec = openspecDir(project);
        return openspec == null ? counts : diskListCounts(openspec, changes, targetIn(project));
    }

    /** With no CLI, each change's list counts as {@code reading} reads them; none when the CLI would stop. */
    static Map<String, int[]> diskListCounts(Path openspec, List<Change> changes, TaskFiles.Reading reading) {
        Map<String, int[]> counts = new HashMap<>();
        for (Change change : changes) {
            int[] c = TaskFiles.count(TaskFiles.listSide(Path.of(change.getPath()), openspec, reading));
            if (c != null) counts.put(change.getName(), c);
        }
        return counts;
    }

    /**
     * What {@code instructions apply} counts for a change, and the prompt inputs of the same answer: null with no CLI,
     * as the plugin's own reading gives none.
     */
    public record ApplyCounts(int complete, int total, boolean trackingConfigured, List<String> unreadable,
                              @Nullable String instruction, com.johnnyblabs.openspec.util.@Nullable ApplyInputs inputs,
                              com.johnnyblabs.openspec.util.@Nullable ApplyContext context) {
        public ApplyCounts(int complete, int total, boolean trackingConfigured, List<String> unreadable) {
            this(complete, total, trackingConfigured, unreadable, null, null, null);
        }
    }

    /**
     * The change's tasks as {@code instructions apply} counts them, for the workflow panel, Apply and Verify;
     * {@code null} when a detected CLI's answer can't be read.
     */
    public static @Nullable ApplyCounts applyCounts(Project project, String changeName, String changeDir) {
        return applyAnswer(project, changeName, changeDir).counts();
    }

    /**
     * One apply read: the counts, or why there are none.
     * @param refusal      the detected CLI's own refusal of the change ({@link com.johnnyblabs.openspec.util.CliRefusal})
     * @param error        with no readable answer and no refusal, the CLI's error line, or why its run failed
     * @param cliDetected  whether the answer, or its absence, is the CLI's rather than the plugin's own reading
     * @param stateMissing whether there is no apply state at all, as Apply reads it: a detected CLI gave none it could
     *                     read, or with no CLI the target release would give none. Not with no {@code openspec/} folder,
     *                     nor with an answer whose files can't be counted: Apply has a state then.
     */
    public record ApplyAnswer(@Nullable ApplyCounts counts, @Nullable String refusal, @Nullable String error,
                              boolean cliDetected, boolean stateMissing) {}

    /** The change's apply read: the detected CLI's {@code instructions apply}, or with no CLI the target release's. Off the EDT. */
    public static ApplyAnswer applyAnswer(Project project, String changeName, String changeDir) {
        if (cliAvailable(project)) {
            try {
                return answerFrom(cli.run(project, CliCommands.instructions("apply", changeName)));
            } catch (CliRunner.CliException e) {
                String message = e.getMessage() == null ? null : e.getMessage().lines()
                        .map(String::strip).filter(l -> !l.isEmpty()).findFirst().orElse(null);
                return new ApplyAnswer(null, null, message, true, true);
            }
        }
        Path openspec = openspecDir(project);
        return openspec == null ? new ApplyAnswer(null, null, null, false, false)
                : diskApplyAnswer(Path.of(changeDir), openspec, targetIn(project));
    }

    /** A detected CLI's {@code instructions apply} run as an apply read. */
    static ApplyAnswer answerFrom(CliRunner.CliResult run) {
        ApplyState state = ApplyState.read(run);
        if (state == null) {
            String refusal = com.johnnyblabs.openspec.util.CliRefusal.of(run);
            return new ApplyAnswer(null, refusal,
                    refusal != null ? null : com.johnnyblabs.openspec.util.CliRefusal.errorLine(run.stderr()), true, true);
        }
        return new ApplyAnswer(new ApplyCounts(state.complete(), state.total(),
                !Boolean.FALSE.equals(state.taskTrackingConfigured()), state.unavailableTrackingFiles(), state.instruction(),
                com.johnnyblabs.openspec.util.ApplyInputs.read(run), com.johnnyblabs.openspec.util.ApplyContext.read(run)),
                null, null, true, false);
    }

    /**
     * With no CLI, the change's apply counts as {@code reading} reads its files: null when the CLI would give no count
     * (it stops on the root's preset links, or refuses the change), no tracking when the schema configures none.
     */
    static @Nullable ApplyCounts diskApplyCounts(Path changeDir, Path openspec, TaskFiles.Reading reading) {
        return diskApplyAnswer(changeDir, openspec, reading).counts();
    }

    /** {@link #diskApplyCounts} as an apply read: no state where the target release gives no answer. */
    static ApplyAnswer diskApplyAnswer(Path changeDir, Path openspec, TaskFiles.Reading reading) {
        TaskFiles.ApplySide side = TaskFiles.applySide(changeDir, openspec, reading);
        if (!side.answered()) return new ApplyAnswer(null, null, null, false, true);
        List<Path> files = side.files();
        if (files == null) return new ApplyAnswer(new ApplyCounts(0, 0, false, List.of()), null, null, false, false);
        int[] c = TaskFiles.count(files);
        return new ApplyAnswer(c == null ? null : new ApplyCounts(c[0], c[1], true, List.of()), null, null, false, false);
    }

    /**
     * The answer's context with the files its tasks are marked in: the tasks' {@code sourcePath} (1.14.0+); before
     * that, the files the schema's {@code apply.tracks} names, read at the detected release, which the workflow calls
     * "the tasks file". None when the CLI reports no tracking, or the schema configures none. Only Apply's prompt
     * needs them, so only it resolves them (reading the schema from disk, off the EDT).
     */
    public static com.johnnyblabs.openspec.util.@Nullable ApplyContext withTrackedFiles(
            Project project, String changeDir, com.johnnyblabs.openspec.util.@Nullable ApplyContext context) {
        if (context == null || !context.taskSources().isEmpty() || Boolean.FALSE.equals(context.trackingConfigured())) {
            return context;
        }
        return withTrackedFiles(context, Path.of(changeDir), openspecDir(project), reading(project));
    }

    /** The target release's reading for a CLI run in the project, where a relative data dir resolves. */
    public static TaskFiles.Reading targetIn(Project project) {
        return TaskFiles.Reading.at(null, com.johnnyblabs.openspec.coordination.CoordinationPaths.projectDir(project));
    }

    /**
     * The release the plugin reads a change's tracked files by when a CLI answers for it: the detected CLI's, else the
     * target's. Apply's prompt and the panel's watched file both use it, so they name what that CLI reads.
     */
    public static TaskFiles.Reading reading(Project project) {
        return TaskFiles.Reading.detected(project.getService(CliDetectionService.class),
                com.johnnyblabs.openspec.coordination.CoordinationPaths.projectDir(project));
    }

    /** {@link #withTrackedFiles(Project, String, com.johnnyblabs.openspec.util.ApplyContext)} at {@code reading}. */
    public static com.johnnyblabs.openspec.util.ApplyContext withTrackedFiles(
            com.johnnyblabs.openspec.util.ApplyContext context, Path changeDir, @Nullable Path openspec,
            TaskFiles.Reading reading) {
        if (!context.taskSources().isEmpty() || Boolean.FALSE.equals(context.trackingConfigured()) || openspec == null) {
            return context;
        }
        try {
            // The answer's own change folder, so the files take the path form its context files have.
            Path dir = context.changeDir() != null ? Path.of(context.changeDir()) : changeDir;
            TaskFiles.ApplySide side = TaskFiles.applySide(dir, openspec, reading);
            if (!side.answered()) return context;
            return side.files() == null ? context.withNoTracking()
                    : context.withTrackedFiles(side.files().stream().map(Path::toString).toList());
        } catch (RuntimeException e) {
            return context;
        }
    }

    private static @Nullable Path openspecDir(Project project) {
        String path = OpenSpecFileUtil.openspecPath(project);
        return path == null ? null : Path.of(path);
    }
}
