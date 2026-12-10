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
        for (Change change : changes) {
            Path dir = Path.of(change.getPath());
            int[] c = openspec == null ? null : TaskFiles.count(TaskFiles.listSide(dir, openspec));
            if (c != null) counts.put(change.getName(), c);
        }
        return counts;
    }

    /** What {@code instructions apply} counts for a change. */
    public record ApplyCounts(int complete, int total, boolean trackingConfigured, List<String> unreadable,
                              @Nullable String instruction) {
        public ApplyCounts(int complete, int total, boolean trackingConfigured, List<String> unreadable) {
            this(complete, total, trackingConfigured, unreadable, null);
        }
    }

    /**
     * The change's tasks as {@code instructions apply} counts them, for the workflow panel, Apply and Verify;
     * {@code null} when a detected CLI's answer can't be read.
     */
    public static @Nullable ApplyCounts applyCounts(Project project, String changeName, String changeDir) {
        if (cliAvailable(project)) {
            try {
                ApplyState state = ApplyState.read(cli.run(project, CliCommands.instructions("apply", changeName)));
                if (state == null) return null;
                return new ApplyCounts(state.complete(), state.total(), !Boolean.FALSE.equals(state.taskTrackingConfigured()),
                        state.unavailableTrackingFiles(), state.instruction());
            } catch (CliRunner.CliException e) {
                return null;
            }
        }
        Path openspec = openspecDir(project);
        if (openspec == null) return null;
        List<Path> files = TaskFiles.applySide(Path.of(changeDir), openspec);
        if (files == null) return new ApplyCounts(0, 0, false, List.of());
        int[] c = TaskFiles.count(files);
        return c == null ? null : new ApplyCounts(c[0], c[1], true, List.of());
    }

    private static @Nullable Path openspecDir(Project project) {
        String path = OpenSpecFileUtil.openspecPath(project);
        return path == null ? null : Path.of(path);
    }
}
