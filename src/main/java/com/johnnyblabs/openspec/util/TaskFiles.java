package com.johnnyblabs.openspec.util;

import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Which files the plugin's target release (2.3.0) counts a change's tasks in, for use with no CLI. Upstream counts in
 * two ways, and they differ:
 * <ul>
 *   <li>{@link #listSide}: {@code dist/utils/task-progress.js} ({@code list}, {@code view}, archive's warning). The
 *       tracked artifact is the one whose {@code generates} equals the schema's {@code apply.tracks}, or with no
 *       {@code apply.tracks} the artifact {@code tasks} ({@code findTrackedTasksArtifact}); every file its
 *       {@code generates} matches is counted, else the top-level {@code tasks.md} (an unresolvable schema, no such
 *       artifact, or a glob matching nothing).</li>
 *   <li>{@link #applySide}: {@code commands/workflow/instructions.js} ({@code instructions apply}): every file
 *       {@code apply.tracks} itself matches, with no fallback; no {@code apply.tracks} means no task tracking.</li>
 * </ul>
 * The schema is the change's ({@code .openspec.yaml}), else the project's ({@code config.yaml}), else
 * {@code spec-driven}; it is read from {@code openspec/schemas/<name>/schema.yaml}, else the built-in
 * {@code spec-driven} (which tracks {@code tasks.md}). A user-global schema isn't read: with a CLI, the CLI resolves it.
 */
public final class TaskFiles {

    private TaskFiles() {
    }

    /** The built-in schema's tracking, as {@code schemas/spec-driven/schema.yaml} declares it. */
    private static final String BUILT_IN = "spec-driven";
    private static final String TASKS_MD = "tasks.md";

    /** The files {@code list} counts for the change. */
    public static List<Path> listSide(Path changeDir, Path openspecDir) {
        Map<?, ?> schema = schema(changeDir, openspecDir);
        String generates = schema == null ? null : trackedGenerates(schema);
        List<Path> files = generates == null ? List.of() : outputs(changeDir, generates);
        return files.isEmpty() ? List.of(changeDir.resolve(TASKS_MD)) : files;
    }

    /** The files {@code instructions apply} counts, or {@code null} when the schema configures no task tracking. */
    public static @Nullable List<Path> applySide(Path changeDir, Path openspecDir) {
        Map<?, ?> schema = schema(changeDir, openspecDir);
        String tracks = schema == null ? TASKS_MD : tracks(schema);
        return tracks == null ? null : outputs(changeDir, tracks);
    }

    /**
     * {@code [completed, total]} over {@code files}. A missing or unreadable file counts nothing, as upstream's
     * {@code countTaskFile} does; {@code null} only when {@code files} is {@code null}.
     */
    public static int @Nullable [] count(@Nullable List<Path> files) {
        if (files == null) return null;
        int done = 0;
        int total = 0;
        for (Path file : files) {
            if (!Files.isRegularFile(file)) continue;
            try {
                int[] c = TaskLines.count(Files.readString(file, StandardCharsets.UTF_8));
                done += c[0];
                total += c[1];
            } catch (IOException | RuntimeException e) {
                // counts nothing, as upstream records it and reads on
            }
        }
        return new int[]{done, total};
    }

    private static @Nullable String tracks(Map<?, ?> schema) {
        return schema.get("apply") instanceof Map<?, ?> apply && apply.get("tracks") instanceof String t ? t : null;
    }

    /** {@code findTrackedTasksArtifact}: by {@code apply.tracks} when set, else the artifact {@code tasks}. */
    private static @Nullable String trackedGenerates(Map<?, ?> schema) {
        String tracks = tracks(schema);
        if (!(schema.get("artifacts") instanceof List<?> artifacts)) return null;
        for (Object o : artifacts) {
            if (!(o instanceof Map<?, ?> artifact) || !(artifact.get("generates") instanceof String generates)) continue;
            if (tracks != null ? tracks.equals(generates) : "tasks".equals(artifact.get("id"))) return generates;
        }
        return null;
    }

    /** {@code resolveArtifactOutputs}: an existing file, or every file the glob matches under the change. */
    private static List<Path> outputs(Path changeDir, String generates) {
        if (!isGlob(generates)) {
            Path file = changeDir.resolve(generates).normalize();
            return Files.isRegularFile(file) && file.startsWith(changeDir.normalize()) ? List.of(file) : List.of();
        }
        java.util.regex.Pattern pattern = globPattern(generates.replace('\\', '/'));
        List<Path> files = new ArrayList<>();
        try (java.util.stream.Stream<Path> walk = Files.walk(changeDir)) {
            walk.filter(Files::isRegularFile).sorted().forEach(p -> {
                if (pattern.matcher(changeDir.relativize(p).toString().replace('\\', '/')).matches()) files.add(p);
            });
        } catch (IOException | RuntimeException e) {
            return List.of();
        }
        return files;
    }

    /**
     * A glob as upstream's glob library reads it for an artifact's outputs: {@code **}{@code /} is zero or more folders
     * (so {@code **}{@code /tasks.md} matches a top-level {@code tasks.md}), {@code *} and {@code ?} stay within one.
     */
    /** Wildcards the port matches; braces, brackets and extglobs are read as text (a recorded difference). */
    static boolean isGlob(String path) {
        return path.indexOf('*') >= 0 || path.indexOf('?') >= 0;
    }

    static java.util.regex.Pattern globPattern(String glob) {
        StringBuilder regex = new StringBuilder();
        for (int i = 0; i < glob.length(); i++) {
            char c = glob.charAt(i);
            if (c == '*' && i + 1 < glob.length() && glob.charAt(i + 1) == '*') {
                if (i + 2 < glob.length() && glob.charAt(i + 2) == '/') {
                    regex.append("(?:(?!\\.)[^/]*/)*"); // zero or more folders, none starting with a dot
                    i += 2;
                } else {
                    regex.append(".*");
                    i++;
                }
            } else if (c == '*') {
                // tinyglobby's default: a wildcard doesn't match a name that starts with a dot.
                regex.append(i == 0 || glob.charAt(i - 1) == '/' ? "(?!\\.)[^/]*" : "[^/]*");
            } else if (c == '?') {
                regex.append("[^/]");
            } else {
                regex.append(java.util.regex.Pattern.quote(String.valueOf(c)));
            }
        }
        return java.util.regex.Pattern.compile(regex.toString());
    }

    /** The change's schema, read from the project or built in; {@code null} when it can't be resolved. */
    static @Nullable Map<?, ?> schema(Path changeDir, Path openspecDir) {
        String name = schemaName(changeDir.resolve(".openspec.yaml"));
        if (name == null) name = schemaName(openspecDir.resolve("config.yaml"));
        if (name == null) name = BUILT_IN;
        // resolveSchema: a trailing .yaml/.yml is dropped, and a name that leaves schemas/ is no schema.
        name = name.replaceFirst("\\.ya?ml$", "");
        if (name.contains("/") || name.contains("\\") || name.contains("..") || Path.of(name).isAbsolute()) return null;
        Path file = openspecDir.resolve("schemas").resolve(name).resolve("schema.yaml");
        if (Files.isRegularFile(file)) {
            try {
                return CliYaml.load(Files.readString(file, StandardCharsets.UTF_8)) instanceof Map<?, ?> m ? m : null;
            } catch (IOException | RuntimeException e) {
                return null;
            }
        }
        return BUILT_IN.equals(name) ? Map.of("artifacts", List.of(Map.of("id", "tasks", "generates", TASKS_MD)),
                "apply", Map.of("tracks", TASKS_MD)) : null;
    }

    private static @Nullable String schemaName(Path yaml) {
        if (!Files.isRegularFile(yaml)) return null;
        try {
            return CliYaml.load(Files.readString(yaml, StandardCharsets.UTF_8)) instanceof Map<?, ?> m
                    && m.get("schema") instanceof String s && !s.isBlank() ? s : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
