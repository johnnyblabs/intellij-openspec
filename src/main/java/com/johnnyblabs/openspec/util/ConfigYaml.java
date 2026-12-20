package com.johnnyblabs.openspec.util;

import org.snakeyaml.engine.v2.events.AliasEvent;
import org.snakeyaml.engine.v2.events.CollectionEndEvent;
import org.snakeyaml.engine.v2.events.CollectionStartEvent;
import org.snakeyaml.engine.v2.events.Event;
import org.snakeyaml.engine.v2.events.MappingStartEvent;
import org.snakeyaml.engine.v2.events.ScalarEvent;

import java.io.Reader;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads {@code openspec/config.yaml} as the CLI does, with the CLI's YAML rules ({@link CliYaml}).
 *
 * <p>From 2.3.0 upstream parses the file without its {@code lifecycle:} block ({@code dist/core/project-config.js}
 * {@code parseConfigYaml}): it parses the document (any syntax error throws), removes the root mapping's pairs whose
 * key is the scalar {@code lifecycle}, and only then turns the rest into values. Aliases resolve in that last step,
 * so an alias inside a removed pair never resolves, and an alias left outside that points into one fails. This does
 * the same: it reads every event (scanner and parser errors throw here), drops the root mapping's
 * {@code lifecycle} key and its whole value, and composes the rest, where an alias whose anchor was dropped fails.
 * The lifecycle block has a strict reader of its own upstream; the plugin doesn't read it.
 */
public final class ConfigYaml {

    /** The root mapping key 2.3.0 leaves out of the config parse. */
    static final String LIFECYCLE = "lifecycle";
    static final String PRESETS = "presets";
    /** Upstream's test for a top-level {@code presets} key in a file that isn't valid YAML ({@code links.js} {@code PRESETS_KEY}). */
    private static final java.util.regex.Pattern PRESETS_KEY =
            java.util.regex.Pattern.compile("^(['\"]?)presets\\1\\s*:", java.util.regex.Pattern.MULTILINE);

    /** The schema the CLI gives a change when its config names none it can use (the root's {@code defaultSchema}). */
    public static final String DEFAULT_SCHEMA = "spec-driven";

    private ConfigYaml() {
    }

    /**
     * Whether {@code value} is a {@code schema:} value the CLI keeps: a non-empty string, kept as written, with no
     * trimming ({@code project-config.js}: {@code z.string().min(1)}). It warns about any other value and drops it.
     */
    public static boolean usableSchema(@org.jetbrains.annotations.Nullable Object value) {
        return value instanceof String s && !s.isEmpty();
    }

    /**
     * Whether {@code schema: <name>}, written unquoted as {@code new change} writes it, reads back as {@code name}: not
     * blank, no surrounding spaces, and no YAML that reads as another value or type ({@code yes}, {@code ~},
     * {@code a: b}, {@code #x}). A schema folder's name always does.
     */
    public static boolean writableSchema(String name) {
        try {
            return load("schema: " + name + "\n", false) instanceof java.util.Map<?, ?> map && name.equals(map.get("schema"));
        } catch (RuntimeException | StackOverflowError e) {
            return false;
        }
    }

    /**
     * The schema {@code openspec new change} gives a change when no {@code --schema} is passed, from the config's
     * {@code text} on {@code release}: its {@code schema:} when {@link #usableSchema usable}, else {@link
     * #DEFAULT_SCHEMA}, which is also what a config the release can't parse gives (from 2.3.0 the {@code lifecycle:}
     * block is read apart). A name the CLI doesn't know is still returned: the CLI then refuses it.
     */
    public static String newChangeSchema(String text, @org.jetbrains.annotations.Nullable String release) {
        Object root;
        try {
            root = load(text, com.johnnyblabs.openspec.validation.ValidationRelease.readsLifecycleApart(release));
        } catch (RuntimeException | StackOverflowError e) {
            return DEFAULT_SCHEMA;
        }
        return root instanceof java.util.Map<?, ?> map && usableSchema(map.get("schema")) ? (String) map.get("schema")
                : DEFAULT_SCHEMA;
    }

    public static Object load(String text, boolean withoutLifecycle) {
        return load(new StringReader(text), withoutLifecycle);
    }

    /**
     * The YAML in {@code reader} as values, as the CLI's parser reads it ({@link CliYaml}), except that with
     * {@code withoutLifecycle} the root mapping's {@code lifecycle} pairs are left out before aliases resolve, are
     * counted and duplicate keys are checked, as 2.3.0's {@code parseConfigYaml} does. Throws {@link CliYaml.ParseError}.
     */
    public static Object load(Reader reader, boolean withoutLifecycle) {
        List<Event> events = events(reader);
        return CliYaml.load(withoutLifecycle ? withoutLifecycle(events) : events);
    }

    /**
     * Where a top-level {@code key:} starts, plain or quoted, or 0 when it can't be found at the start of a line (an
     * indented or flow root mapping).
     */
    public static int keyOffset(String text, String key) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?m)^([\"']?)" + java.util.regex.Pattern.quote(key)
                + "\\1\\s*:").matcher(text);
        return m.find() ? m.start() : 0;
    }

    /**
     * The 1-based line of the first root-mapping key that {@link #withoutLifecycle} leaves out, or 0 when the root
     * mapping has none or the text's events can't be read. Reads events only, so a value that can't be composed (an
     * unresolved alias, an unknown tag) doesn't hide the key. Upstream reports no line for the {@code lifecycle} config
     * item; this is where the plugin points the user. Reads the text, not a file: callers do their own I/O.
     */
    public static int lifecycleKeyLine(String text) {
        List<Event> events;
        try {
            events = events(new StringReader(text));
        } catch (RuntimeException | StackOverflowError e) { // the parser's errors, or nesting too deep: no line
            return 0;
        }
        List<int[]> pairs = lifecyclePairs(events);
        return pairs.isEmpty() ? 0 : events.get(pairs.get(0)[0]).getStartMark().map(m -> m.getLine() + 1).orElse(0);
    }

    /**
     * Whether the root mapping has a {@code lifecycle} key: {@code TRUE} or {@code FALSE}, or {@code null} when the
     * text's events can't be read (the CLI may still read it, so a caller can't conclude there is no block).
     */
    public static Boolean hasLifecycleKey(String text) {
        try {
            return !lifecyclePairs(events(new StringReader(text))).isEmpty();
        } catch (RuntimeException | StackOverflowError e) {
            return null;
        }
    }

    /**
     * Whether the root mapping has a {@code presets} key (the linked presets, CLI 2.4.0+), as {@link #hasLifecycleKey}:
     * {@code null} when the text's events can't be read.
     */
    public static Boolean hasPresetsKey(String text) {
        try {
            return !rootPairs(events(new StringReader(text)), PRESETS).isEmpty();
        } catch (RuntimeException | StackOverflowError e) {
            return null;
        }
    }

    /**
     * The names of the presets {@code text} links (CLI 2.4.0+), in the order upstream's {@code linkedPresetNames}
     * gives them ({@code dist/core/presets/project.js}): each entry of the root {@code presets} list, in order, then
     * the names in its {@code use} list. The first is the default for a new change. Lenient, unlike upstream's strict
     * reader ({@code links.js}): text it can't read, or a value of an unexpected shape, gives no names (or skips that
     * entry or name), and the CLI reports its own error when it runs.
     */
    public static List<String> linkedPresetNames(String text) {
        Object root;
        try {
            root = load(text, true);
        } catch (RuntimeException | StackOverflowError e) {
            return List.of();
        }
        if (!(root instanceof java.util.Map<?, ?> map) || !(map.get(PRESETS) instanceof List<?> links)) return List.of();
        List<String> names = new ArrayList<>();
        for (Object link : links) {
            if (!(link instanceof java.util.Map<?, ?> entry) || !(entry.get("use") instanceof List<?> use)) continue;
            for (Object name : use) {
                if (name instanceof String s && !s.isBlank()) names.add(s.strip());
            }
        }
        return names;
    }

    /**
     * Whether {@code text} links presets as upstream reads it ({@code links.js} {@code parsePresetLinks}): a root
     * {@code presets} key whose value is neither null nor an empty list. An empty or bare {@code presets:} links none,
     * and {@code new change} then uses the project's schema. Text whose values can't be read counts as linking when it
     * has the key at all, by upstream's own pattern ({@code PRESETS_KEY}), as the CLI then stops on it rather than
     * ignoring it.
     */
    public static boolean linksPresets(String text) {
        Object root;
        try {
            root = load(text, true);
        } catch (RuntimeException | StackOverflowError e) {
            return PRESETS_KEY.matcher(text).find();
        }
        if (!(root instanceof java.util.Map<?, ?> map) || !map.containsKey(PRESETS)) return false;
        Object value = map.get(PRESETS);
        return value != null && !(value instanceof List<?> list && list.isEmpty());
    }

    /**
     * The value of each {@code path} key in the root {@code presets} list's mappings, as the scalar event that spells
     * it (its marks are where it is in {@code text}), in the order they appear, each once. A value given by alias is the
     * anchored scalar it names, wherever that is; a value that isn't a scalar is left out. Throws {@link CliYaml.ParseError} for text whose events can't be read.
     */
    static List<ScalarEvent> presetPathScalars(String text) {
        List<Event> events = events(new StringReader(text));
        List<int[]> pairs = rootPairs(events, PRESETS);
        List<ScalarEvent> out = new ArrayList<>();
        if (pairs.size() != 1) return out;
        int start = pairs.get(0)[0] + 1;
        int end = pairs.get(0)[1];
        if (!(events.get(start) instanceof org.snakeyaml.engine.v2.events.SequenceStartEvent)) return out;
        int i = start + 1;
        while (i < end) {
            if (events.get(i) instanceof MappingStartEvent) {
                int mappingEnd = endOfNode(events, i);
                int key = i + 1;
                while (key < mappingEnd) {
                    int value = endOfNode(events, key) + 1;
                    if (value >= mappingEnd) break;
                    if (events.get(key) instanceof ScalarEvent k && "path".equals(k.getValue())) {
                        ScalarEvent v = events.get(value) instanceof AliasEvent alias ? anchored(events, value, alias)
                                : events.get(value) instanceof ScalarEvent scalar ? scalar : null;
                        if (v != null && !out.contains(v)) out.add(v);
                    }
                    key = endOfNode(events, value) + 1;
                }
                i = mappingEnd + 1;
            } else {
                i = endOfNode(events, i) + 1;
            }
        }
        out.sort(java.util.Comparator.comparingInt(e -> e.getStartMark().map(m -> m.getIndex()).orElse(-1)));
        return out;
    }

    /** What CLI 2.4.1's {@code rememberProjectSkills} does to a config's {@code skillsScope}. */
    public enum SkillsScopeEdit {
        /** It sets {@code skillsScope: project} and rewrites the file. */
        SAVES,
        /** The value already reads {@code project}, through an alias too: nothing to write, nothing printed. */
        ALREADY_PROJECT,
        /** It refuses: the file isn't a YAML mapping, or the value is anchored or an alias and isn't {@code project}. */
        REFUSED
    }

    /**
     * {@link SkillsScopeEdit} for {@code text}, as {@code project-skills-scope.js} decides it: a document that doesn't
     * parse, or whose root is neither empty nor a mapping, is refused; a value that reads {@code project} (an alias
     * resolved) is already saved; any other value with an anchor, or given by alias, is refused; else it saves.
     */
    public static SkillsScopeEdit skillsScopeEdit(String text) {
        Object root;
        List<Event> events;
        try {
            root = load(text, false);
            events = events(new StringReader(text));
        } catch (RuntimeException e) {
            return SkillsScopeEdit.REFUSED;
        }
        if (root != null && !(root instanceof java.util.Map)) return SkillsScopeEdit.REFUSED;
        List<int[]> pairs = rootPairs(events, SKILLS_SCOPE);
        if (pairs.isEmpty()) return SkillsScopeEdit.SAVES;
        int at = pairs.get(pairs.size() - 1)[0] + 1;
        Event value = events.get(at);
        if (value instanceof AliasEvent alias) {
            ScalarEvent named = anchored(events, at, alias);
            return named != null && PROJECT.equals(named.getValue()) ? SkillsScopeEdit.ALREADY_PROJECT
                    : SkillsScopeEdit.REFUSED;
        }
        if (value instanceof ScalarEvent scalar && PROJECT.equals(scalar.getValue())) return SkillsScopeEdit.ALREADY_PROJECT;
        boolean anchored = value instanceof org.snakeyaml.engine.v2.events.NodeEvent node && node.getAnchor().isPresent();
        return anchored ? SkillsScopeEdit.REFUSED : SkillsScopeEdit.SAVES;
    }

    static final String SKILLS_SCOPE = "skillsScope";
    private static final String PROJECT = "project";

    /** The scalar an alias at {@code at} names: the nearest earlier node with that anchor, or null when it isn't one. */
    private static ScalarEvent anchored(List<Event> events, int at, AliasEvent alias) {
        for (int i = at - 1; i >= 0; i--) {
            if (events.get(i) instanceof org.snakeyaml.engine.v2.events.NodeEvent node && !(node instanceof AliasEvent)
                    && node.getAnchor().isPresent() && node.getAnchor().equals(alias.getAnchor())) {
                return node instanceof ScalarEvent scalar ? scalar : null;
            }
        }
        return null;
    }

    /** {@code events} without the root mapping's {@code lifecycle} pairs ({@link #lifecyclePairs}). */
    static List<Event> withoutLifecycle(List<Event> events) {
        List<Event> kept = new ArrayList<>(events.size());
        int next = 0;
        for (int[] pair : lifecyclePairs(events)) {
            kept.addAll(events.subList(next, pair[0]));
            next = pair[1] + 1;
        }
        kept.addAll(events.subList(next, events.size()));
        return kept;
    }

    /**
     * The root mapping's {@code lifecycle} pairs, each as the index of its key's event and of its value's last event.
     * Inside a root mapping, nodes alternate key and value; a scalar or alias is one node, and so is a whole
     * collection, so a collection key doesn't shift the count. An alias key isn't the scalar {@code lifecycle}.
     */
    private static List<int[]> lifecyclePairs(List<Event> events) {
        return rootPairs(events, LIFECYCLE);
    }

    /** The root mapping's pairs whose key is the scalar {@code key}, as {@link #lifecyclePairs} finds them. */
    private static List<int[]> rootPairs(List<Event> events, String key) {
        List<int[]> pairs = new ArrayList<>();
        int depth = 0;
        boolean rootIsMapping = false;
        int rootNodes = 0;
        for (int i = 0; i < events.size(); i++) {
            Event event = events.get(i);
            if (depth == 1 && rootIsMapping && rootNodes % 2 == 0 && event instanceof ScalarEvent scalar
                    && key.equals(scalar.getValue())) {
                int end = endOfNode(events, i + 1);
                pairs.add(new int[]{i, end});
                i = end;
                rootNodes += 2;
                continue;
            }
            if (event instanceof CollectionStartEvent) {
                if (depth == 0) rootIsMapping = event instanceof MappingStartEvent;
                depth++;
            } else if (event instanceof CollectionEndEvent) {
                depth--;
                if (depth == 1) rootNodes++;
                if (depth == 0) rootNodes = 0; // defensive: a second document is refused when composing
            } else if (depth == 1 && (event instanceof ScalarEvent || event instanceof AliasEvent)) {
                rootNodes++;
            }
        }
        return pairs;
    }

    /** Every event of the stream in {@code reader}, through its end; throws {@link CliYaml.ParseError}. */
    private static List<Event> events(Reader reader) {
        return CliYaml.events(reader);
    }

    /** The index of the last event of the node that starts at {@code start}. */
    private static int endOfNode(List<Event> events, int start) {
        if (!(events.get(start) instanceof CollectionStartEvent)) return start;
        int depth = 0;
        for (int i = start; i < events.size(); i++) {
            Event event = events.get(i);
            if (event instanceof CollectionStartEvent) depth++;
            else if (event instanceof CollectionEndEvent && --depth == 0) return i;
        }
        return events.size() - 1;
    }
}
