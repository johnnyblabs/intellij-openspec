package com.johnnyblabs.openspec.util;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Whether {@code openspec new change} marks a new change {@code skip_specs: true}: from 1.10.0 {@code createChange}
 * ({@code dist/utils/change-utils.js}) resolves the change's schema and writes the marker when no artifact generates
 * specs ({@code isSpecsArtifactPath}, {@code dist/core/artifact-graph/outputs.js}). Pure: the caller reads the files.
 */
public final class SchemaSpecsArtifact {

    /** What one schema location holds for a name: null when it has no {@code schema.yaml}, else the file's text. */
    @FunctionalInterface
    public interface Location {
        /** @return null when there's no {@code <name>/schema.yaml}; a {@link Found} whose text is null when it can't be read */
        @Nullable Found read(String name);
    }

    /** A {@code schema.yaml} that exists; {@code text} is null when it can't be read. */
    public record Found(@Nullable String text) {
    }

    private static final Pattern DRIVE = Pattern.compile("^[A-Za-z]:");

    private SchemaSpecsArtifact() {
    }

    /**
     * Whether a change on schema {@code name} gets {@code skip_specs: true}. The name is looked up as written
     * ({@code validateSchemaName} refuses a {@code .yaml} suffix), in the project's schemas, then the user's
     * ({@code getSchemaDir}); the first location with a {@code schema.yaml} decides, readable or not. The built-in
     * schemas never do: from 1.10.0 every release ships only {@code spec-driven}, which has specs. A name the CLI
     * refuses, or a schema whose artifacts or {@code generates} paths it refuses, gets no marker.
     */
    public static boolean skipsSpecs(String name, Location project, Location user) {
        if (!lookupName(name)) return false;
        for (Location location : List.of(project, user)) {
            Found found = location.read(name);
            if (found != null) return found.text() != null && skipsSpecs(found.text());
        }
        return false;
    }

    /**
     * Whether a schema's text names no specs artifact. Only for a schema whose {@code artifacts} is a non-empty list of
     * entries that each have a {@code generates} path {@code relativePathSchema} accepts: upstream refuses any other,
     * and writes nothing. The rest of upstream's schema checks (names, ids, templates, {@code requires}) aren't made.
     */
    static boolean skipsSpecs(String schemaText) {
        Object raw;
        try {
            raw = CliYaml.load(schemaText);
        } catch (RuntimeException | StackOverflowError e) {
            return false;
        }
        if (!(raw instanceof Map<?, ?> schema) || !(schema.get("artifacts") instanceof List<?> artifacts)
                || artifacts.isEmpty()) {
            return false;
        }
        boolean specs = false;
        for (Object artifact : artifacts) {
            if (!(artifact instanceof Map<?, ?> a) || !(a.get("generates") instanceof String generates)
                    || !relativeInside(generates)) {
                return false;
            }
            specs |= isSpecsPath(generates);
        }
        return !specs;
    }

    /**
     * {@code relativePathSchema} (1.8.0 {@code dist/core/artifact-graph/types.js:3-34}, unchanged since): non-empty, not
     * absolute on either platform or with a drive, no {@code ..} segment, no NUL.
     */
    static boolean relativeInside(String generates) {
        if (generates.isEmpty() || generates.startsWith("/") || generates.startsWith("\\")
                || DRIVE.matcher(generates).find() || generates.indexOf('\0') >= 0) {
            return false;
        }
        for (String segment : generates.split("[\\\\/]+")) {
            if (segment.equals("..")) return false;
        }
        return true;
    }

    /** {@code isSpecsArtifactPath}: the path with {@code \} made {@code /}, normalized, starts with {@code specs/}. */
    static boolean isSpecsPath(String generates) {
        return posixNormalize(generates.replace('\\', '/')).startsWith("specs/");
    }

    /** Node's {@code path.posix.normalize}: drops empty and {@code .} segments, folds {@code ..}, keeps a trailing slash. */
    static String posixNormalize(String path) {
        if (path.isEmpty()) return ".";
        boolean absolute = path.startsWith("/");
        boolean trailing = path.endsWith("/");
        Deque<String> parts = new ArrayDeque<>();
        for (String segment : path.split("/")) {
            if (segment.isEmpty() || segment.equals(".")) continue;
            if (segment.equals("..")) {
                if (!parts.isEmpty() && !parts.peekLast().equals("..")) {
                    parts.removeLast();
                } else if (!absolute) {
                    parts.addLast("..");
                }
                continue;
            }
            parts.addLast(segment);
        }
        String joined = String.join("/", parts);
        if (joined.isEmpty()) {
            if (absolute) return "/";
            return trailing ? "./" : ".";
        }
        if (trailing) joined += "/";
        return absolute ? "/" + joined : joined;
    }

    /** {@code getSchemaDir}'s check: a name that isn't a single folder name is no schema. */
    private static boolean lookupName(String name) {
        return !name.isEmpty() && !name.equals(".") && !name.equals("..") && name.indexOf('/') < 0
                && name.indexOf('\\') < 0 && !DRIVE.matcher(name).find();
    }
}
