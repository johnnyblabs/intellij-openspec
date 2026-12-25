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
 *       {@code apply.tracks} itself matches, with no fallback; no {@code apply.tracks} means no task tracking. Before
 *       1.13.2 the value is one path, a glob included ({@link #GLOB_TRACKS_FLOOR}).</li>
 * </ul>
 * The schema is the change's ({@code .openspec.yaml}), else the project's ({@code config.yaml}), else
 * {@code spec-driven}; it is read from {@code openspec/schemas/<name>/schema.yaml}, else the built-in
 * {@code spec-driven} (which tracks {@code tasks.md}). A user-global schema isn't read: with a CLI, the CLI resolves it.
 * From 1.4.0 a change file the CLI can't read is refused; before it, the config's schema is used instead. From 2.4.0 a change's preset decides its schema first ({@code chooseSchema}), as {@link LinkedPresets} reads the
 * root's links; links the CLI would stop on give no answer for any change. A change file the CLI can't read, or a
 * preset it can't resolve, counts {@code tasks.md} on the list side and has no apply count.
 */
public final class TaskFiles {

    private TaskFiles() {
    }

    /** The built-in schema's tracking, as {@code schemas/spec-driven/schema.yaml} declares it. */
    private static final String BUILT_IN = "spec-driven";
    private static final String TASKS_MD = "tasks.md";

    /**
     * The release whose rules the plugin reads a change by, and the CLI's global data directory, where a git preset
     * collection is downloaded. The release decides only whether a change's preset counts (from 2.4.0); the rest is the
     * target release's reading. {@code versionUnknown}: a CLI is detected but its version can't be read, so
     * {@code release} is the target release, and a rule that would make the plugin stricter than the CLI it runs (the
     * 1.8.0 path rule) is left off.
     */
    public record Reading(String release, Path dataDir, boolean versionUnknown) {
        /** {@code release} read by its rules, its version known. */
        public Reading(String release, Path dataDir) {
            this(release, dataDir, false);
        }

        /** The plugin's target release, with the data directory this machine gives the CLI. */
        public static Reading target() {
            return at(null);
        }

        /**
         * The detected CLI's release when one is available, else the target release. A detected CLI whose version
         * is missing or isn't a version is read by the target release, marked {@link #versionUnknown}.
         */
        public static Reading detected(@Nullable com.johnnyblabs.openspec.services.CliDetectionService detection) {
            return detected(detection, null);
        }

        /** {@link #detected(com.johnnyblabs.openspec.services.CliDetectionService)} for a CLI run in {@code cwd}. */
        public static Reading detected(@Nullable com.johnnyblabs.openspec.services.CliDetectionService detection,
                                       @Nullable Path cwd) {
            if (detection == null || !detection.isAvailable()) return at(null, cwd);
            String version = detection.getDetectedVersion();
            // Detection keeps --version's output even when it isn't a version; a version starts with a digit.
            boolean known = version != null && !version.isEmpty() && Character.isDigit(version.charAt(0));
            Reading reading = at(known ? version : null, cwd);
            return known ? reading : new Reading(reading.release(), reading.dataDir(), true);
        }

        /** {@code release}, or the target release when it's unknown (no CLI detected). */
        public static Reading at(@Nullable String release) {
            return at(release, null);
        }

        /**
         * {@link #at(String)} for a CLI run in {@code cwd} (the project), where a relative data dir resolves; with no
         * project, the IDE's folder.
         */
        public static Reading at(@Nullable String release, @Nullable Path cwd) {
            return new Reading(release != null ? release : PluginVersions.targetCliVersion(),
                    com.johnnyblabs.openspec.coordination.CoordinationPaths.resolve(cwd).globalDataDir());
        }

        boolean presets() {
            return CliVersion.atLeast(release, OperationLifecycle.PRESET_FLOOR);
        }

        /** From 1.4.0 a change file the CLI can't read is refused; before it, the config's schema counts. */
        boolean readsMetadata() {
            return CliVersion.atLeast(release, METADATA_FLOOR);
        }

        /** From 1.13.2 apply reads every file {@code apply.tracks} matches; before it, the value is one path. */
        boolean globTracks() {
            return CliVersion.atLeast(release, GLOB_TRACKS_FLOOR);
        }

        /**
         * From 1.8.0 a schema's path fields must be relative paths inside their folder ({@code relativePathSchema});
         * before it, a value is joined to the change as {@code path.join} joins it.
         */
        boolean pathRule() {
            return !versionUnknown && CliVersion.atLeast(release, PATH_RULE_FLOOR);
        }
    }

    /**
     * What {@code instructions apply} would count: {@code answered} false when it would give no count (the CLI stops,
     * or refuses the change); else {@code files}, null when the schema configures no task tracking.
     */
    public record ApplySide(boolean answered, @Nullable List<Path> files) {
        public static final ApplySide NO_ANSWER = new ApplySide(false, null);
    }

    /** {@link #listSide(Path, Path, Reading)} at the target release. */
    public static @Nullable List<Path> listSide(Path changeDir, Path openspecDir) {
        return listSide(changeDir, openspecDir, Reading.target());
    }

    /** The files {@code list} counts for the change; null when it gives no count (the CLI stops). */
    public static @Nullable List<Path> listSide(Path changeDir, Path openspecDir, Reading reading) {
        Resolution r = resolve(changeDir, openspecDir, reading);
        if (!r.answered) return null;
        String generates = r.schema == null ? null : trackedGenerates(r.schema);
        List<Path> files = generates == null ? List.of() : outputs(changeDir, generates, reading);
        return files.isEmpty() ? List.of(changeDir.resolve(TASKS_MD)) : files;
    }

    /** {@link #applySide(Path, Path, Reading)} at the target release. */
    public static ApplySide applySide(Path changeDir, Path openspecDir) {
        return applySide(changeDir, openspecDir, Reading.target());
    }

    /** The files {@code instructions apply} counts. */
    public static ApplySide applySide(Path changeDir, Path openspecDir, Reading reading) {
        Resolution r = resolve(changeDir, openspecDir, reading);
        if (!r.answered || r.refused) return ApplySide.NO_ANSWER;
        String tracks = r.schema == null ? TASKS_MD : tracks(r.schema);
        // Before 1.8.0 an empty value is no tracking ({@code if (tracksFile)}); from it the schema check refuses it.
        if (tracks == null || tracks.isEmpty()) return new ApplySide(true, null);
        if (reading.globTracks()) return new ApplySide(true, outputs(changeDir, tracks, reading));
        // Before 1.13.2 the value is one path, read with readFile: a folder there fails the run (EISDIR).
        Path file = joined(changeDir, tracks, reading);
        if (file != null && Files.isDirectory(file)) return ApplySide.NO_ANSWER;
        return new ApplySide(true, literal(changeDir, tracks, reading));
    }

    /**
     * How the CLI resolves a change's schema. {@code answered} false: the CLI stops every command that reads the root's
     * changes. {@code refused}: it can't read the change (its {@code .openspec.yaml}, or its preset), so {@code list}
     * counts {@code tasks.md} and {@code apply} refuses it. {@code schema}: null when it can't be found, which counts
     * {@code tasks.md} on both sides.
     */
    private record Resolution(boolean answered, boolean refused, @Nullable Map<?, ?> schema) {
        static final Resolution STOPS = new Resolution(false, false, null);
        static final Resolution REFUSED = new Resolution(true, true, null);
    }

    private static Resolution resolve(Path changeDir, Path openspecDir, Reading reading) {
        LinkedPresets.Links links = null;
        if (reading.presets()) {
            links = LinkedPresets.read(openspecDir, reading.dataDir());
            if (links.kind() == LinkedPresets.Kind.STOPS || links.kind() == LinkedPresets.Kind.UNKNOWN) {
                return Resolution.STOPS;
            }
        }
        Path metaFile = changeDir.resolve(".openspec.yaml");
        if (Files.isRegularFile(metaFile)) {
            Map<?, ?> meta = metadata(metaFile, reading.presets());
            if (reading.readsMetadata()) {
                if (meta == null) return Resolution.REFUSED;
                if (reading.presets() && meta.containsKey("preset")) {
                    LinkedPresets.Schema preset = links.schemas().get((String) meta.get("preset"));
                    return preset == null ? Resolution.REFUSED : new Resolution(true, false, presetSchema(preset));
                }
                if (!(meta.get("schema") instanceof String own)) return Resolution.REFUSED; // neither schema nor preset
                // The change's own name is used as written: a .yaml suffix isn't dropped (no such schema is listed).
                // A name no schema has is refused; one only the user's global schemas have counts tasks.md, as
                // those aren't read here.
                Map<?, ?> schema = schemaNamed(own, openspecDir, false);
                if (schema == null && !userSchema(own, reading.dataDir())) return Resolution.REFUSED;
                return checked(schema, reading);
            }
            // Before 1.4.0 a change file that can't be read, or names no schema there is, falls back to the config's.
            if (meta != null && meta.get("schema") instanceof String own) {
                Map<?, ?> schema = schemaNamed(own, openspecDir, false);
                if (schema != null) return checked(schema, reading);
            }
        }
        String name = schemaName(openspecDir.resolve("config.yaml"));
        return checked(schemaNamed(name != null ? name : BUILT_IN, openspecDir, true), reading);
    }

    /**
     * A project schema as the release loads it: from 1.8.0 one whose {@code apply.tracks}, or an artifact's
     * {@code generates} or {@code template}, isn't a relative path inside its folder fails to load, so {@code list}
     * counts {@code tasks.md} and {@code apply} gives no answer, as for a change file it can't read. Only the path rule
     * is checked; a field that isn't text isn't. A linked preset's schema isn't checked here: the CLI stops the whole
     * root on one that doesn't load, a recorded gap ({@link LinkedPresets}).
     */
    private static Resolution checked(@Nullable Map<?, ?> schema, Reading reading) {
        return schema != null && reading.pathRule() && !pathsInside(schema)
                ? Resolution.REFUSED : new Resolution(true, false, schema);
    }

    private static boolean pathsInside(Map<?, ?> schema) {
        if (schema.get("apply") instanceof Map<?, ?> apply && apply.get("tracks") instanceof String t
                && !SchemaSpecsArtifact.relativeInside(t)) {
            return false;
        }
        if (!(schema.get("artifacts") instanceof List<?> artifacts)) return true;
        for (Object o : artifacts) {
            if (!(o instanceof Map<?, ?> artifact)) continue;
            for (String field : List.of("generates", "template")) {
                if (artifact.get(field) instanceof String value && !SchemaSpecsArtifact.relativeInside(value)) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * A change's {@code .openspec.yaml} as {@code readChangeMetadata} accepts it, or null when it throws: YAML that
     * doesn't parse to a mapping, a {@code schema} (or, from 2.4.0, {@code preset}) that isn't non-empty text, or a
     * {@code created} that isn't {@code YYYY-MM-DD}. An unknown schema name isn't checked here.
     */
    private static @Nullable Map<?, ?> metadata(Path file, boolean presets) {
        Object raw;
        try {
            raw = CliYaml.load(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException | StackOverflowError e) {
            return null;
        }
        if (!(raw instanceof Map<?, ?> meta)) return null;
        if (meta.containsKey("schema") && !nonEmptyText(meta.get("schema"))) return null;
        if (presets && meta.containsKey("preset") && !nonEmptyText(meta.get("preset"))) return null;
        if (meta.containsKey("created") && !(meta.get("created") instanceof String c && CREATED.matcher(c).matches())) {
            return null;
        }
        return meta;
    }

    /** The release from which a change file the CLI can't read is refused, not passed over for the config's schema. */
    static final String METADATA_FLOOR = "1.4.0";

    /**
     * The release from which {@code instructions apply} reads every file {@code apply.tracks} matches (1.13.2
     * {@code instructions.js:404}, {@code resolveArtifactOutputs}); before it, the value is joined to the change as one
     * path and tracked if that file exists (1.13.1 {@code :401-402}), so a glob there tracks nothing.
     */
    static final String GLOB_TRACKS_FLOOR = "1.13.2";

    /**
     * The release from which a schema's {@code generates}, {@code template} and {@code apply.tracks} must be relative
     * paths inside their folder ({@code relativePathSchema}, 1.8.0 {@code core/artifact-graph/types.js:3-34}); a schema
     * that breaks it doesn't load.
     */
    static final String PATH_RULE_FLOOR = "1.8.0";

    private static final java.util.regex.Pattern CREATED = java.util.regex.Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    private static boolean nonEmptyText(@Nullable Object value) {
        return value instanceof String s && !s.isEmpty();
    }

    /** A linked preset's schema: its collection's {@code schema.yaml}, or the built-in schema of that name. */
    private static @Nullable Map<?, ?> presetSchema(LinkedPresets.Schema preset) {
        return preset.dir() == null ? builtIn(preset.name()) : load(preset.dir().resolve("schema.yaml"));
    }

    /**
     * The first file {@code instructions apply} tracks for the change, relative to it with forward slashes, else
     * {@code tasks.md}: the file the workflow panel links to.
     */
    public static String trackedTaskFile(Path changeDir, Path openspecDir, Reading reading) {
        try {
            List<Path> files = applySide(changeDir, openspecDir, reading).files();
            return files == null || files.isEmpty() ? TASKS_MD
                    : changeDir.relativize(files.getFirst()).toString().replace('\\', '/');
        } catch (RuntimeException e) {
            return TASKS_MD;
        }
    }

    /**
     * The files {@code instructions apply} tracks for the change that exist, relative to it with forward slashes: what
     * the panel names when an agent's own apply workflow runs. None when nothing is tracked, or no tracked file exists
     * (the CLI then reports the change blocked); {@code tasks.md} when the schema can't be read here.
     */
    public static List<String> trackedTaskFiles(Path changeDir, Path openspecDir, Reading reading) {
        try {
            List<Path> files = applySide(changeDir, openspecDir, reading).files();
            return files == null ? List.of()
                    : files.stream().map(f -> changeDir.relativize(f).toString().replace('\\', '/')).toList();
        } catch (RuntimeException e) {
            return List.of(TASKS_MD);
        }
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

    /**
     * The files a schema's {@code generates} names under {@code changeDir}, as {@link #applySide} reads them: an
     * existing file, or every file a glob matches ({@code **}{@code /} is zero or more folders), sorted.
     */
    public static List<Path> matching(Path changeDir, String generates) {
        return outputs(changeDir, generates, Reading.target());
    }

    /** {@code resolveArtifactOutputs}: an existing file, or every file the glob matches under the change. */
    private static List<Path> outputs(Path changeDir, String generates, Reading reading) {
        if (!isGlob(generates)) return literal(changeDir, generates, reading);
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
     * {@code path} joined to the change as one path, wildcards and all: that file when it exists, else none. A folder
     * there is no file. A name this system can't hold ({@code *} on Windows, a NUL) is read as no file, as
     * {@code existsSync} reports it.
     */
    private static List<Path> literal(Path changeDir, String path, Reading reading) {
        Path file = joined(changeDir, path, reading);
        return file != null && Files.isRegularFile(file) ? List.of(file) : List.of();
    }

    /**
     * {@code path} joined to the change as the release joins it, or null when it names no path here. From 1.8.0 the
     * schema check has refused a value that leaves the change, so one that still does (through {@code ..} after
     * normalizing) is none. Before 1.8.0 it is Node's {@code path.join}: leading {@code /} are dropped, and on Windows
     * leading {@code \} too, so {@code /todo.md} names {@code todo.md} in the change; a {@code ..} may leave it. A
     * value still absolute after that (a drive letter on Windows, where Node makes an invalid path) is none. Symbolic
     * links aren't followed for the check (a recorded gap: from 1.8.0 the CLI refuses one that leaves the change).
     */
    static @Nullable Path joined(Path changeDir, String path, Reading reading) {
        String value = path;
        if (!reading.pathRule()) {
            int i = 0;
            while (i < value.length() && (value.charAt(i) == '/'
                    || (value.charAt(i) == '\\' && java.io.File.separatorChar == '\\'))) {
                i++;
            }
            value = value.substring(i);
        }
        Path file;
        try {
            Path relative = changeDir.getFileSystem().getPath(value);
            if (relative.isAbsolute() || relative.getRoot() != null) return null;
            file = changeDir.resolve(relative).normalize();
        } catch (java.nio.file.InvalidPathException e) {
            return null;
        }
        return !reading.pathRule() || file.startsWith(changeDir.normalize()) ? file : null;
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

    /** The change's schema at the target release, read from the project or built in; null when it can't be resolved. */
    static @Nullable Map<?, ?> schema(Path changeDir, Path openspecDir) {
        return resolve(changeDir, openspecDir, Reading.target()).schema();
    }

    /**
     * Schema {@code name}, read from {@code openspec/schemas/<name>/schema.yaml}, else built in; null otherwise. A
     * config's name loses a trailing {@code .yaml}/{@code .yml} ({@code resolveSchema}); a change's is used as written.
     */
    private static @Nullable Map<?, ?> schemaNamed(String name, Path openspecDir, boolean fromConfig) {
        // A name that leaves schemas/ is no schema.
        if (fromConfig) name = name.replaceFirst("\\.ya?ml$", "");
        if (name.contains("/") || name.contains("\\") || name.contains("..") || Path.of(name).isAbsolute()) return null;
        Path file = openspecDir.resolve("schemas").resolve(name).resolve("schema.yaml");
        return Files.isRegularFile(file) ? load(file) : builtIn(name);
    }

    /** Whether the user's global schemas ({@code <data>/schemas/<name>/schema.yaml}) have one named {@code name}. */
    private static boolean userSchema(String name, Path dataDir) {
        if (name.contains("/") || name.contains("\\") || name.contains("..")) return false;
        try {
            return Files.isRegularFile(dataDir.resolve("schemas").resolve(name).resolve("schema.yaml"));
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static @Nullable Map<?, ?> load(Path file) {
        try {
            return CliYaml.load(Files.readString(file, StandardCharsets.UTF_8)) instanceof Map<?, ?> m ? m : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static @Nullable Map<?, ?> builtIn(String name) {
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
