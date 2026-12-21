package com.johnnyblabs.openspec.util;

import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A root's linked presets as CLI 2.4 gets them ready before every command that reads the root's changes, for use with
 * no CLI. Ports {@code readPresetLinks} and {@code parsePresetLinks} ({@code core/presets/links.js}),
 * {@code repoUrlProblem} ({@code git.js}), {@code prepareLinkedPresets} and {@code findPresetCollection}
 * ({@code project.js}), and {@code readPreset}'s schema lookup ({@code preset.js}).
 *
 * <p>Not ported (recorded in {@code docs/cli-parity.md}): what a preset sets ({@code parsePresetSettings}), whether a
 * collection's {@code schema.yaml} is a valid schema, the check that a schema folder doesn't lead outside its collection,
 * and a store's pointing repo linking presets of its own.
 */
public final class LinkedPresets {

    private LinkedPresets() {
    }

    /** How the root's links read. */
    public enum Kind {
        /** The root links no presets. */
        NONE,
        /** Every link's collection and every linked preset loads. */
        LOADS,
        /** The CLI stops every command that reads the root's changes. */
        STOPS,
        /** The CLI would download a git collection first, so the plugin can't tell what it would find. */
        UNKNOWN
    }

    /**
     * A linked preset's schema: {@code dir} is its folder in the preset's collection, or null for the built-in schema
     * of that name.
     */
    public record Schema(String name, @Nullable Path dir) {
    }

    /** The root's links: {@code schemas} names each linked preset's schema when {@code kind} is {@link Kind#LOADS}. */
    public record Links(Kind kind, Map<String, Schema> schemas) {
        static final Links NONE = new Links(Kind.NONE, Map.of());
        static final Links STOPS = new Links(Kind.STOPS, Map.of());
        static final Links UNKNOWN = new Links(Kind.UNKNOWN, Map.of());
    }

    /** The schemas built into 2.4.0 and 2.4.1 ({@code schemas/} in the package). */
    static final Set<String> BUILT_IN_SCHEMAS = Set.of("spec-driven");
    /** {@code preset.js} {@code PRESET_FIELDS}. */
    static final Set<String> PRESET_FIELDS = Set.of("schema", "context", "rules", "operations", "lifecycle");
    private static final Set<String> LINK_KEYS = Set.of("repo", "sha", "path", "use");
    /** {@code id.js} {@code KEBAB_ID_REGEX}. */
    private static final Pattern KEBAB = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");
    /** {@code links.js} {@code FULL_SHA}. */
    private static final Pattern FULL_SHA = Pattern.compile("(?:[0-9a-f]{40}|[0-9a-f]{64})", Pattern.CASE_INSENSITIVE);
    /** {@code links.js} {@code PRESETS_KEY}: a top-level {@code presets} key in text that isn't valid YAML. */
    private static final Pattern PRESETS_KEY = Pattern.compile("^(['\"]?)presets\\1\\s*:", Pattern.MULTILINE);
    /** {@code ~} needs a shell, and {@code C:x} is relative to the current folder on that drive. */
    private static final Pattern UNUSABLE_PATH = Pattern.compile("^~|^[A-Za-z]:(?![\\\\/])");
    private static final Pattern URL_REFUSED = Pattern.compile("[\\s\\\\\\x00-\\x1f\\x7f]");
    private static final Pattern WITH_SCHEME = Pattern.compile("^([a-z]+)://([^/?#]*)", Pattern.CASE_INSENSITIVE);
    private static final Pattern SHORT_SSH = Pattern.compile("^(?:([\\w.-]+)@)?([\\w.-]{2,}):(?!:|//)(.+)$");
    private static final Pattern WIN_ABSOLUTE = Pattern.compile("^(?:[A-Za-z]:[\\\\/]|[\\\\/])");

    /**
     * The links of the root at {@code openspecDir}, read from its {@code config.yaml}, else {@code config.yml}.
     *
     * @param dataDir the CLI's global data directory, where it keeps downloaded git collections
     */
    public static Links read(Path openspecDir, Path dataDir) {
        Path config = openspecDir.resolve("config.yaml");
        if (!Files.isRegularFile(config)) config = openspecDir.resolve("config.yml");
        if (!Files.isRegularFile(config)) return Links.NONE;
        String text;
        try {
            text = Files.readString(config, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            return Links.NONE; // readProjectConfig warns about a file it can't read; readPresetLinks links nothing
        }
        return read(text, configDir(openspecDir), dataDir);
    }

    /**
     * The folder the CLI resolves a relative preset link from: the root it finds is canonical (the search starts at
     * the real working directory, {@code planning-home.js}, and the root is {@code realpathSync}ed), and the config is
     * {@code openspec/} under it, that folder itself not resolved ({@code resolveConfigFilePath}). So for a project
     * opened through a symbolic link, a {@code ..} link climbs from the real project, not from the path as opened.
     */
    public static Path configDir(Path openspecDir) {
        Path project = openspecDir.toAbsolutePath().getParent();
        if (project == null) return openspecDir.toAbsolutePath();
        try {
            return project.toRealPath().resolve(openspecDir.getFileName().toString());
        } catch (IOException | SecurityException e) {
            return openspecDir.toAbsolutePath().normalize();
        }
    }

    /** {@link #read(Path, Path)} from the config's text; {@code configDir} is the folder a relative path resolves from. */
    static Links read(String text, Path configDir, Path dataDir) {
        Object root;
        try {
            root = ConfigYaml.load(text, true);
        } catch (RuntimeException | StackOverflowError e) {
            return PRESETS_KEY.matcher(text).find() ? Links.STOPS : Links.NONE;
        }
        if (!(root instanceof Map<?, ?> map)) return Links.NONE;
        Object raw = map.get("presets");
        if (raw == null) return Links.NONE;
        List<Link> links = parseAll(raw);
        if (links == null) return Links.STOPS;
        if (links.isEmpty()) return Links.NONE;
        // prepareLinkedPresets: in order, each link's collection is found (a git one downloaded first), then each of
        // its presets read. The first failure stops the command.
        Map<String, Schema> schemas = new LinkedHashMap<>();
        for (Link link : links) {
            Path collection;
            if (link.repo != null) {
                collection = PresetDownloads.collectionDir(dataDir, link.repo, link.sha);
                if (!Files.isDirectory(collection)) return Links.UNKNOWN;
            } else {
                collection = folder(configDir, link.path);
                if (collection == null || !Files.isDirectory(collection)) return Links.STOPS;
            }
            for (String name : link.use) {
                Schema schema = presetSchema(collection, name);
                if (schema == null) return Links.STOPS;
                schemas.put(name, schema);
            }
        }
        return new Links(Kind.LOADS, Map.copyOf(schemas));
    }

    private record Link(@Nullable String repo, @Nullable String sha, @Nullable String path, List<String> use) {
    }

    /**
     * {@code parsePresetLinks}: every link of the {@code presets} value, checked, with names unique across links, before
     * any is used; null when the CLI refuses the list.
     */
    private static @Nullable List<Link> parseAll(Object raw) {
        if (!(raw instanceof List<?> entries)) return null;
        List<Link> links = new ArrayList<>();
        Set<String> names = new java.util.HashSet<>();
        for (Object entry : entries) {
            Link link = parse(entry);
            if (link == null) return null;
            for (String name : link.use) {
                if (!names.add(name)) return null; // preset_name_conflict
            }
            links.add(link);
        }
        return links;
    }

    /**
     * Config text whose relative {@code path:} links name the folders they name from {@code configDir}, for a copy of
     * the config that the CLI reads from another folder. Each such value becomes the absolute folder
     * {@code resolveFolder} gives, as a double-quoted YAML string; every other byte stays as it is. The text is
     * returned as it is when the CLI would refuse the link list before resolving a folder (it can't be read, a link is
     * malformed, two links share a name), so its verdict and message don't change. Absolute paths, either platform's,
     * stay as written. An
     * anchored value keeps its anchor, so a link that names it by alias gets the same folder.
     *
     * @param configDir the folder the CLI reads the config from: the root's real path, then {@code openspec}
     */
    public static String withAbsoluteLinkPaths(String text, Path configDir) {
        List<org.snakeyaml.engine.v2.events.ScalarEvent> scalars;
        try {
            if (!(ConfigYaml.load(text, true) instanceof Map<?, ?> map) || !map.containsKey("presets")) return text;
            List<Link> links = parseAll(map.get("presets"));
            if (links == null || links.isEmpty()) return text;
            scalars = ConfigYaml.presetPathScalars(text);
        } catch (RuntimeException | StackOverflowError e) {
            return text;
        }
        StringBuilder out = new StringBuilder(text);
        for (int i = scalars.size() - 1; i >= 0; i--) {
            var scalar = scalars.get(i);
            if (scalar.getStartMark().isEmpty() || scalar.getEndMark().isEmpty()) continue;
            String value = scalar.getValue();
            if (WIN_ABSOLUTE.matcher(value).find() || value.startsWith("/")) continue;
            Path folder = folder(configDir, value);
            if (folder == null) continue;
            int from = charIndex(text, scalar.getStartMark().get().getIndex());
            int to = charIndex(text, scalar.getEndMark().get().getIndex());
            String old = text.substring(from, to);
            // A block scalar's span takes its closing line break: keep the break, so the next key stays on its line.
            int kept = old.length();
            while (kept > 0 && (old.charAt(kept - 1) == '\n' || old.charAt(kept - 1) == '\r'
                    || old.charAt(kept - 1) == ' ' || old.charAt(kept - 1) == '\t')) kept--;
            String tail = old.substring(kept);
            int lineBreak = tail.replace('\r', '\n').indexOf('\n');
            String anchor = scalar.getAnchor().map(a -> "&" + a + " ").orElse("");
            out.replace(from, to, anchor + doubleQuoted(folder.toString()) + (lineBreak < 0 ? "" : tail.substring(lineBreak)));
        }
        return out.toString();
    }

    /** The char index of the parser's {@code index}, which counts code points (a byte-order mark among them). */
    private static int charIndex(String text, int index) {
        return text.offsetByCodePoints(0, index);
    }

    /** {@code value} as a YAML double-quoted string. */
    static String doubleQuoted(String value) {
        StringBuilder b = new StringBuilder("\"");
        value.codePoints().forEach(c -> {
            switch (c) {
                case '\\' -> b.append("\\\\");
                case '"' -> b.append("\\\"");
                default -> {
                    if (c < 0x20 || c == 0x7f || c == 0x85 || c == 0x2028 || c == 0x2029 || c == 0xFEFF) {
                        b.append(String.format("\\u%04X", c));
                    } else {
                        b.appendCodePoint(c);
                    }
                }
            }
        });
        return b.append('"').toString();
    }

    /** {@code parsePresetLink}: the link, or null when the CLI refuses it ({@code preset_link_invalid}). */
    private static @Nullable Link parse(Object entry) {
        if (!(entry instanceof Map<?, ?> map)) return null;
        // `!== undefined`: a key with an empty value is there.
        boolean hasRepo = map.containsKey("repo");
        boolean hasPath = map.containsKey("path");
        if (hasRepo && hasPath) return null;
        for (Object key : map.keySet()) {
            if (!LINK_KEYS.contains(String.valueOf(key))) return null;
        }
        if (hasRepo) {
            if (!(map.get("repo") instanceof String repo) || jsTrim(repo).isEmpty()) return null;
            String trimmed = jsTrim(repo);
            if (!repoUrlAllowed(trimmed)) return null;
            if (!(map.get("sha") instanceof String sha) || !FULL_SHA.matcher(sha).matches()) return null;
            List<String> use = use(map.get("use"));
            return use == null ? null : new Link(trimmed, sha.toLowerCase(java.util.Locale.ROOT), null, use);
        }
        if (hasPath) {
            if (!(map.get("path") instanceof String path) || jsTrim(path).isEmpty()) return null;
            if (map.containsKey("sha")) return null;
            if (UNUSABLE_PATH.matcher(path).find()) return null;
            List<String> use = use(map.get("use"));
            return use == null ? null : new Link(null, null, path, use);
        }
        return null;
    }

    /** {@code parseUse}: a non-empty list of kebab-case names, each once. */
    private static @Nullable List<String> use(Object raw) {
        if (!(raw instanceof List<?> list) || list.isEmpty()) return null;
        List<String> names = new ArrayList<>();
        for (Object n : list) {
            if (!(n instanceof String s) || !KEBAB.matcher(s).matches() || names.contains(s)) return null;
            names.add(s);
        }
        return names;
    }

    /** {@code repoUrlProblem} found nothing: an HTTPS or SSH URL with no credentials, or SSH's short form. */
    static boolean repoUrlAllowed(String url) {
        if (url.startsWith("-") || URL_REFUSED.matcher(url).find()) return false;
        Matcher withScheme = WITH_SCHEME.matcher(url);
        if (withScheme.find()) {
            String scheme = withScheme.group(1);
            String authority = withScheme.group(2);
            int at = authority.lastIndexOf('@');
            String user = at == -1 ? null : authority.substring(0, at);
            String host = authority.substring(at + 1);
            if (scheme.equalsIgnoreCase("https")) return user == null && scheme.equals("https") && isHost(host);
            if (scheme.equalsIgnoreCase("ssh")) {
                return !(user != null && user.contains(":")) && scheme.equals("ssh") && isHost(host)
                        && !(user != null && user.startsWith("-"));
            }
            return false;
        }
        Matcher shortForm = SHORT_SSH.matcher(url);
        if (!shortForm.matches()) return false;
        if (shortForm.group(3).matches("(?s)^[^/]*@.*")) return false;
        return isHost(shortForm.group(2));
    }

    private static boolean isHost(String host) {
        return !host.isEmpty() && !host.startsWith("-");
    }

    /**
     * {@code resolveFolder}: a relative path from config.yaml's folder, with backslashes read as slashes. An absolute
     * path stays as written, the other platform's too, so a teammate's Windows path reads as missing elsewhere.
     */
    private static @Nullable Path folder(Path configDir, String path) {
        try {
            if (WIN_ABSOLUTE.matcher(path).find() && !Path.of(path).isAbsolute()) return null;
            Path given = Path.of(path);
            return given.isAbsolute() ? given : configDir.resolve(path.replace('\\', '/')).normalize();
        } catch (InvalidPathException e) {
            return null;
        }
    }

    /**
     * {@code readPreset}'s schema: the file is listed under that exact name, parses to a mapping of fields a preset can
     * set with a non-blank {@code schema}, and that schema is a name (not a path) the collection has with a
     * {@code schema.yaml} (exact case), else a built-in one. Null when the CLI refuses the preset.
     */
    static @Nullable Schema presetSchema(Path collection, String name) {
        Path presets = collection.resolve("presets");
        if (!listed(presets, name + ".yaml")) return null;
        Object raw;
        try {
            raw = ConfigYaml.load(Files.readString(presets.resolve(name + ".yaml"), StandardCharsets.UTF_8), true);
        } catch (IOException | RuntimeException | StackOverflowError e) {
            return null;
        }
        if (!(raw instanceof Map<?, ?> fields)) return null;
        for (Object key : fields.keySet()) {
            if (!PRESET_FIELDS.contains(String.valueOf(key))) return null;
        }
        if (!(fields.get("schema") instanceof String schema) || jsTrim(schema).isEmpty()) return null;
        if (schema.equals(".") || schema.equals("..") || schema.matches("(?s).*[\\\\/:].*")) return null;
        Path schemas = collection.resolve("schemas");
        if (listed(schemas, schema) && Files.exists(schemas.resolve(schema).resolve("schema.yaml"))) {
            return new Schema(schema, schemas.resolve(schema));
        }
        return BUILT_IN_SCHEMAS.contains(schema) ? new Schema(schema, null) : null;
    }

    /** {@code listNames(dir).includes(name)}: listed under exactly that name, whatever the file system's case rules. */
    private static boolean listed(Path dir, String name) {
        try (var entries = Files.list(dir)) {
            return entries.anyMatch(p -> p.getFileName().toString().equals(name));
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static String jsTrim(String s) {
        return com.johnnyblabs.openspec.services.SkillToolList.jsTrim(s);
    }
}
