package com.johnnyblabs.openspec.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The {@code fixtures/cli/<v>/task-progress/} captures ({@code scripts/capture-task-progress.py}): which releases and
 * projects there are, and which the no-CLI port can't replay, shared by the tests that replay them so their lists
 * can't drift. {@code TaskProgressContractTest.everyReleaseCapturedEveryProject} pins the project set per release.
 */
public final class TaskProgressCaptures {

    public static final List<String> RELEASES = FixtureVersions.versionsWith("task-progress", List.of("1.3.0", "1.4.0", "1.5.0", "1.6.0",
            "1.7.0", "1.8.0", "1.13.0", "1.13.1", "1.13.2", "1.14.0", "2.3.0", "2.4.0", "2.4.1"));
    public static final Set<String> PROJECTS = Set.of("grammar", "markers", "edges", "tracks");
    /**
     * A schema's path fields per release, captured on every release: refused from 1.8.0, joined as {@code path.join}
     * before it, and a folder at the tracked path.
     */
    public static final String PATHS = "tracks-paths";
    /**
     * Its leading backslash is a name of its own on POSIX, where it was captured, and a separator on Windows: replayed
     * only off Windows before 1.8.0.
     */
    public static final String BACKSLASH = "p-tracks-backslash";
    /** Change files with no usable {@code schema:}, captured on every release. */
    public static final String NO_SCHEMA = "no-schema";
    /** The releases the preset projects ran on: one before presets, and those with them. */
    public static final List<String> PRESET_RELEASES = FixtureVersions.versionsWith("task-progress/presets",
            List.of("2.3.0", "2.4.0", "2.4.1"));
    public static final Set<String> PRESET_PROJECTS = Set.of("presets", "preset-repo", "preset-no-templates",
            "preset-schema-folder-only", "preset-not-linked", "preset-unreadable", "preset-config-unparseable-no-key",
            "preset-project-only-schema", "preset-no-file", "preset-missing-collection", "preset-repo-missing",
            "preset-schema-case", "preset-schema-path", "preset-symlinked-project", "preset-bad-repo-link", "preset-bad-repo-url",
            "preset-bad-preset-yaml", "preset-presets-not-list", "preset-path-with-sha", "preset-tilde-path",
            "preset-config-unparseable", "preset-bad-settings", "preset-bad-schema", "preset-config-yml",
            "preset-name-conflict", "preset-empty-list", "preset-repo-and-path", "preset-unknown-link-key",
            "preset-empty-use", "preset-non-kebab-use", "preset-duplicate-use", "preset-unknown-field",
            "preset-backslash-path", "preset-root-backslash-path", "preset-url-credentials", "preset-url-upper-scheme",
            "preset-url-space", "preset-url-ssh-password", "preset-url-file", "preset-url-ssh", "preset-url-short-ssh",
            "preset-url-no-suffix");
    /**
     * Where 2.4 stops on what a preset or its schema sets, which the port doesn't check (recorded in
     * {@code docs/cli-parity.md}): the port still counts there.
     */
    public static final Set<String> NOT_PORTED = Set.of("preset-bad-settings", "preset-bad-schema");
    /**
     * Its link climbs out of the project and needs the symbolic link the CLI ran from, which a copy can't rebuild:
     * {@code TaskProgressPresetTest} replays it through one.
     */
    public static final String SYMLINKED = "preset-symlinked-project";

    private TaskProgressCaptures() {
    }

    /** A project's captured folder on release {@code v}. */
    public static Path dir(String v, String project) {
        return FixtureVersions.CLI.resolve(v).resolve("task-progress").resolve(project);
    }

    /** The changes {@code instructions apply} was captured for, from the {@code apply/<change>.json} names. */
    public static List<String> applyChanges(String v, String project) throws IOException {
        try (Stream<Path> files = Files.list(dir(v, project).resolve("apply"))) {
            return files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".json"))
                    .map(n -> n.substring(0, n.length() - 5)).sorted().toList();
        }
    }

    /** {@code from} copied to {@code to}, folders and files. */
    public static Path copyTree(Path from, Path to) throws IOException {
        try (Stream<Path> files = Files.walk(from)) {
            for (Path p : files.toList()) {
                Path target = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(target);
                else Files.copy(p, target);
            }
        }
        return to;
    }
}
