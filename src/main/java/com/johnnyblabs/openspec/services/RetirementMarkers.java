package com.johnnyblabs.openspec.services;

import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A change's {@code retire_capabilities} marker, read as upstream's {@code readBooleanMarker} reads it
 * ({@code dist/utils/change-metadata.js}, the same from 1.8.0 through 2.2): a marker counts only when it is {@code true}
 * in metadata that passes {@code ChangeMetadataSchema} and names a schema the CLI loads. A marker present but not
 * honorable counts as not declared, with the CLI's reason where captured runs pin that reason's wording; for any other
 * failure the reason is left out, never guessed.
 */
public final class RetirementMarkers {

    static final String KEY = "retire_capabilities";
    /** The other boolean marker upstream's {@code readBooleanMarker} reads, from 1.7.0. */
    public static final String SKIP_SPECS = "skip_specs";
    private static final Pattern DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    /** Whether {@code created} has the {@code YYYY-MM-DD} format upstream's change-metadata schema requires. */
    public static boolean isCreatedDate(@Nullable String created) {
        return created != null && DATE.matcher(created).find();
    }

    private static final Pattern KEBAB = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");
    /** The (expected, received) pairs whose zod wording a captured run pins. */
    private static final Set<String> CAPTURED_TYPE_MESSAGES =
            Set.of("string/undefined", "boolean/string", "boolean/number", "boolean/null");

    /** What the CLI makes of the schema a marker's metadata names. */
    public enum SchemaVerdict { LOADS, UNKNOWN, CANNOT_LOAD }

    /** What the CLI makes of a linked preset a change names (2.4.0+, {@code loadLinkedPreset}). */
    public enum PresetKind { LOADS, NOT_LINKED, CANNOT_LOAD }

    /** A preset's verdict, with the names the config links, for the "isn't linked" message. */
    public record PresetVerdict(PresetKind kind, List<String> linked) {
        public PresetVerdict {
            linked = List.copyOf(linked);
        }

        public static final PresetVerdict UNCHECKED = new PresetVerdict(PresetKind.CANNOT_LOAD, List.of());
    }

    /** Resolves a schema name as the CLI does: project, then user, then built-in; the first copy found decides. */
    @FunctionalInterface
    public interface SchemaCheck {
        SchemaVerdict check(String name);

        /** Whether the change's preset {@code name} loads, as {@code loadLinkedPreset} reaches it; unchecked by default. */
        default PresetVerdict preset(String name) {
            return PresetVerdict.UNCHECKED;
        }
    }

    private RetirementMarkers() {
    }

    /** Reads {@code <changeDir>/.openspec.yaml}. */
    public static SpecMerge.RetirementMarker read(Path changeDir, SchemaCheck schemas) {
        return read(changeDir, schemas, KEY);
    }

    /** Reads marker {@code key} ({@link #KEY} or {@link #SKIP_SPECS}) from {@code <changeDir>/.openspec.yaml}. */
    public static SpecMerge.RetirementMarker read(Path changeDir, SchemaCheck schemas, String key) {
        return read(changeDir, schemas, key, null);
    }

    /** {@link #read(Path, SchemaCheck, String)} following {@code release} ({@code null}: the newest). */
    public static SpecMerge.RetirementMarker read(Path changeDir, SchemaCheck schemas, String key, @Nullable String release) {
        String raw;
        try {
            raw = Files.readString(changeDir.resolve(".openspec.yaml"), StandardCharsets.UTF_8);
        } catch (NoSuchFileException e) {
            return SpecMerge.RetirementMarker.NONE;
        } catch (IOException e) {
            return unhonorable("the metadata file cannot be read (" + e.getMessage() + ")");
        }
        return parse(raw, schemas, key, release);
    }

    static SpecMerge.RetirementMarker parse(String raw, SchemaCheck schemas) {
        return parse(raw, schemas, KEY);
    }

    /**
     * Whether {@code raw} sets marker {@code key} to anything but {@code false}: upstream then reports the marker as
     * not honored when it can't be ({@code invalidReason}), so a caller can say so even where no reason is captured.
     */
    public static boolean isSet(String raw, String key) {
        try {
            return com.johnnyblabs.openspec.util.CliYaml.load(raw) instanceof Map<?, ?> map && map.containsKey(key) && !Boolean.FALSE.equals(map.get(key));
        } catch (RuntimeException e) {
            return mentioned(key).matcher(raw).find();
        }
    }

    private static Pattern mentioned(String key) {
        return Pattern.compile("^\\s*(['\"]?)" + Pattern.quote(key) + "\\1\\s*:", Pattern.MULTILINE);
    }

    public static SpecMerge.RetirementMarker parse(String raw, SchemaCheck schemas, String key) {
        return parse(raw, schemas, key, null);
    }

    /**
     * As {@link #parse(String, SchemaCheck, String)}, following {@code release} ({@code null}: the newest): before 1.8.0
     * the metadata schema has no {@code retire_capabilities}, so zod drops it and it can't fail {@code skip_specs}.
     */
    public static SpecMerge.RetirementMarker parse(String raw, SchemaCheck schemas, String key, @Nullable String release) {
        Object parsed;
        try {
            parsed = com.johnnyblabs.openspec.util.CliYaml.load(raw);
        } catch (RuntimeException e) {
            return mentioned(key).matcher(raw).find() ? unhonorable("the file is not valid YAML") : SpecMerge.RetirementMarker.NONE;
        }
        if (!(parsed instanceof Map<?, ?> map) || !map.containsKey(key)) return SpecMerge.RetirementMarker.NONE;
        Object marker = map.get(key);
        if (Boolean.FALSE.equals(marker)) return SpecMerge.RetirementMarker.NONE;
        // The schema's first failing field, in ChangeMetadataSchema's key order, decides; the marker's own value only
        // counts once every other field is valid, exactly as zod's first issue does.
        boolean presets = presetRules(release);
        Failure first = firstFailure(map, key, release == null || com.johnnyblabs.openspec.util.CliVersion.atLeast(release, "1.8.0"),
                presets);
        if (first != null) {
            return first.reason() == null ? new SpecMerge.RetirementMarker(false, null) : unhonorable(first.reason());
        }
        // From 2.4.0 a preset decides in place of the schema beside it, which isn't checked (readBooleanMarker).
        if (presets && map.get("preset") instanceof String preset) {
            PresetVerdict verdict = schemas.preset(preset);
            return switch (verdict.kind()) {
                case LOADS -> new SpecMerge.RetirementMarker(true, null);
                // Not linked: 2.4's commands refuse the whole change before any marker is read (presetRefusal), so no
                // marker reason is ever printed; it's left out, as for a preset the plugin can't check.
                case NOT_LINKED, CANNOT_LOAD -> new SpecMerge.RetirementMarker(false, null);
            };
        }
        if (!(map.get("schema") instanceof String)) return new SpecMerge.RetirementMarker(false, null);
        String schema = (String) map.get("schema");
        return switch (schemas.check(schema)) {
            case LOADS -> new SpecMerge.RetirementMarker(true, null);
            case UNKNOWN -> unhonorable("schema: unknown schema '" + schema + "'");
            // An override the CLI rejects, or one the plugin can't check without a CLI: never honored, reason left out.
            case CANNOT_LOAD -> new SpecMerge.RetirementMarker(false, null);
        };
    }

    /** A failing field and the CLI's reason for it, or {@code null} reason when no capture pins its wording. */
    private record Failure(@Nullable String reason) {
    }

    /**
     * ChangeMetadataSchema, field by field in its declaration order: identical 1.8.0 through 2.3.0, and from 2.4.0 with
     * {@code schema} optional, {@code preset} beside it, and a refinement after every field when neither is set.
     */
    private static @Nullable Failure firstFailure(Map<?, ?> map, String key, boolean knowsRetire, boolean presets) {
        Object schema = map.get("schema");
        if (!presets || map.containsKey("schema")) {
            if (!(schema instanceof String s)) return typeFailure("schema", "string", schema, map.containsKey("schema"));
            if (s.isEmpty()) return new Failure("schema: schema is required"); // captured: validator-rules skip-specs-empty-schema
        }
        if (presets && map.containsKey("preset")) {
            Object preset = map.get("preset");
            if (!(preset instanceof String p)) return typeFailure("preset", "string", preset, true);
            if (p.isEmpty()) return new Failure("preset: preset must not be empty");
        }
        if (map.containsKey("created")) {
            Object created = map.get("created");
            if (!(created instanceof String c)) return typeFailure("created", "string", created, true);
            if (!isCreatedDate(c)) return new Failure("created: created must be YYYY-MM-DD format");
        }
        if (map.containsKey("goal")) {
            if (!(map.get("goal") instanceof String g) || g.isEmpty()) return new Failure(null);
        }
        if (map.containsKey("affected_areas")) {
            if (!(map.get("affected_areas") instanceof List<?> areas)) return new Failure(null);
            for (Object a : areas) if (!(a instanceof String as) || as.isEmpty()) return new Failure(null);
        }
        if (map.containsKey("initiative")) {
            if (!(map.get("initiative") instanceof Map<?, ?> init) || !Set.of("store", "id").containsAll(init.keySet())
                    || !(init.get("store") instanceof String st) || !KEBAB.matcher(st).find()
                    || !(init.get("id") instanceof String id) || !KEBAB.matcher(id).find()) {
                return new Failure(null);
            }
        }
        if (map.containsKey(SKIP_SPECS) && !(map.get(SKIP_SPECS) instanceof Boolean)) {
            return SKIP_SPECS.equals(key) ? typeFailure(SKIP_SPECS, "boolean", map.get(SKIP_SPECS), true) : new Failure(null);
        }
        if ((knowsRetire || KEY.equals(key)) && map.containsKey(KEY) && !(map.get(KEY) instanceof Boolean)) {
            return typeFailure(KEY, "boolean", map.get(KEY), true);
        }
        // captured: retire/marker-true-no-schema (2.4.x), after a field's own issue (marker-true-no-schema-bad-created)
        if (presets && !map.containsKey("schema") && !map.containsKey("preset")) {
            return new Failure("schema: schema or preset is required");
        }
        return null;
    }

    /** Whether {@code release} ({@code null}: the newest) reads a change's {@code preset}, from 2.4.0. */
    public static boolean presetRules(@Nullable String release) {
        return release == null || com.johnnyblabs.openspec.util.CliVersion.atLeast(release,
                com.johnnyblabs.openspec.util.OperationLifecycle.PRESET_FLOOR);
    }

    private static final Pattern PRESET_MENTIONED = Pattern.compile("^\\s*(['\"]?)preset\\1\\s*:", Pattern.MULTILINE);

    /**
     * The refusal 2.4's {@code archive} and {@code validate} give a change whose preset can't be used, before anything
     * else ({@code loadChangePreset}), as its message then its fix; {@code null} when the change names no preset, the
     * preset loads, or the plugin can't tell. Before 2.4.0, {@code null}.
     *
     * @param metadataPath the change's {@code .openspec.yaml}, as the unreadable fix names it
     */
    public static @Nullable String presetRefusal(String raw, SchemaCheck schemas, String changeName, String metadataPath,
                                                 @Nullable String release) {
        if (!presetRules(release)) return null;
        Object parsed;
        try {
            parsed = com.johnnyblabs.openspec.util.CliYaml.load(raw);
        } catch (RuntimeException e) {
            return PRESET_MENTIONED.matcher(raw).find() ? unreadable(changeName, metadataPath) : null;
        }
        if (!(parsed instanceof Map<?, ?> map) || !map.containsKey("preset")) return null;
        if (!(map.get("preset") instanceof String preset) || preset.isEmpty()) return unreadable(changeName, metadataPath);
        PresetVerdict verdict = schemas.preset(preset);
        if (verdict.kind() != PresetKind.NOT_LINKED) return null;
        return notLinked(changeName, preset, verdict.linked()) + " Link it again with: openspec preset add "
                + (KEBAB.matcher(preset).matches() ? preset : "<preset>") + " <repo-or-path>";
    }

    /** Captured: change-metadata/m-empty, retire/marker-preset-empty. */
    private static String unreadable(String changeName, String metadataPath) {
        return "Can't tell which preset the change '" + inline(changeName) + "' uses. Fix preset in " + metadataPath + ".";
    }

    /** {@code loadLinkedPreset}'s message (captured: change-metadata/m-unlinked, retire/marker-preset-no-links). */
    static String notLinked(String changeName, String preset, List<String> linked) {
        String head = "Change '" + inline(changeName) + "' uses the preset '" + inline(preset) + "', which isn't linked. ";
        return head + (linked.isEmpty() ? "This project doesn't link any presets." : "Linked presets: " + String.join(", ", linked) + ".");
    }

    /** Upstream's {@code sanitizeInline(text, 100)}: control and bidi runs become a space, trimmed, cut at 100 with "…". */
    static String inline(String text) {
        String flat = jsTrim(text.replaceAll("[\\u0000-\\u001f\\u007f-\\u009f\\u061c\\u200e\\u200f\\u2028-\\u202e\\u2066-\\u206f]+", " "));
        return flat.length() > 100 ? flat.substring(0, 100) + "…" : flat;
    }

    /** JavaScript's {@code trim()}: its whitespace includes U+00A0 and U+FEFF, which Java's {@code strip()} keeps. */
    static String jsTrim(String text) {
        int start = 0, end = text.length();
        while (start < end && jsSpace(text.charAt(start))) start++;
        while (end > start && jsSpace(text.charAt(end - 1))) end--;
        return text.substring(start, end);
    }

    private static boolean jsSpace(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c) || c == '\uFEFF';
    }

    private static Failure typeFailure(String field, String expected, @Nullable Object value, boolean present) {
        String received = !present ? "undefined" : received(value);
        if (received == null || !CAPTURED_TYPE_MESSAGES.contains(expected + "/" + received)) return new Failure(null);
        return new Failure(field + ": Invalid input: expected " + expected + ", received " + received);
    }

    /** zod's received-type word for the values YAML 1.2's core schema yields; {@code null} for any other. */
    private static @Nullable String received(@Nullable Object value) {
        if (value == null) return "null";
        if (value instanceof String) return "string";
        if (value instanceof Boolean) return "boolean";
        if (value instanceof Double d) return d.isNaN() || d.isInfinite() ? null : "number";
        if (value instanceof Number) return "number";
        return null;
    }

    /** Upstream's {@code unhonorable}: not declared, with the reason's control characters made safe to print. */
    private static SpecMerge.RetirementMarker unhonorable(String reason) {
        return new SpecMerge.RetirementMarker(false, reason.replaceAll("[\\u0000-\\u001f\\u007f]", "?"));
    }
}
