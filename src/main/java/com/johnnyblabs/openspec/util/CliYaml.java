package com.johnnyblabs.openspec.util;

import org.jetbrains.annotations.Nullable;
import org.snakeyaml.engine.v2.api.ConstructNode;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.composer.Composer;
import org.snakeyaml.engine.v2.constructor.StandardConstructor;
import org.snakeyaml.engine.v2.events.AliasEvent;
import org.snakeyaml.engine.v2.events.CollectionEndEvent;
import org.snakeyaml.engine.v2.events.CollectionStartEvent;
import org.snakeyaml.engine.v2.events.Event;
import org.snakeyaml.engine.v2.events.NodeEvent;
import org.snakeyaml.engine.v2.events.ScalarEvent;
import org.snakeyaml.engine.v2.exceptions.Mark;
import org.snakeyaml.engine.v2.exceptions.MarkedYamlEngineException;
import org.snakeyaml.engine.v2.exceptions.YamlEngineException;
import org.snakeyaml.engine.v2.nodes.MappingNode;
import org.snakeyaml.engine.v2.nodes.Node;
import org.snakeyaml.engine.v2.nodes.ScalarNode;
import org.snakeyaml.engine.v2.nodes.SequenceNode;
import org.snakeyaml.engine.v2.parser.Parser;
import org.snakeyaml.engine.v2.parser.ParserImpl;
import org.snakeyaml.engine.v2.scanner.StreamReader;
import org.snakeyaml.engine.v2.schema.CoreSchema;

import java.io.Reader;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Reads YAML as OpenSpec's CLI does. Every release (1.3.0 to 2.3.0) parses its YAML files with the npm {@code yaml}
 * package's defaults ({@code yaml/dist/doc/Document.js}): YAML 1.2's core schema, so {@code on}/{@code yes}/{@code off}
 * are strings; {@code uniqueKeys}, so a repeated key is an error; no merge keys, so {@code <<} is an ordinary key;
 * {@code maxAliasCount} 100 ({@code nodes/Alias.js}); and a tag it can't resolve keeps the value's string. This uses
 * snakeyaml-engine, the YAML 1.2 parser the IntelliJ Platform bundles (2.7 on 2024.2), through its 2.7 API only.
 * Values come back as plain Java: maps, lists, strings, numbers, booleans and {@code null}. Pure: no disk, no platform.
 */
public final class CliYaml {

    /** npm {@code yaml}'s default {@code maxAliasCount}. */
    static final int MAX_ALIAS_COUNT = 100;

    /** The CLI parser's message for too many aliases ({@code nodes/Alias.js}). */
    static final String EXCESSIVE_ALIASES = "Excessive alias count indicates a resource exhaustion attack";

    private CliYaml() {
    }

    /** A file the CLI's parser refuses: its problem, and where, when the parser says. */
    public static final class ParseError extends RuntimeException {
        private final int line;
        private final int column;
        private final int index;

        ParseError(String problem, int line, int column, int index, @Nullable Throwable cause) {
            super(problem, cause);
            this.line = line;
            this.column = column;
            this.index = index;
        }

        /** The 0-based line of the problem, or -1 when the parser gives none. */
        public int line() {
            return line;
        }

        public int column() {
            return column;
        }

        /** The 0-based offset of the problem in code points, or -1. */
        public int index() {
            return index;
        }

        /** The problem without its location. */
        public String problem() {
            return getMessage();
        }
    }

    private static LoadSettings settings() {
        // The engine's own alias limit counts differently from npm yaml's; the plugin's count below decides.
        return LoadSettings.builder().setSchema(new CoreSchema()).setAllowDuplicateKeys(false)
                .setMaxAliasesForCollections(Integer.MAX_VALUE).setUseMarks(true).build();
    }

    public static @Nullable Object load(String text) {
        return load(new StringReader(text));
    }

    public static @Nullable Object load(Reader reader) {
        return load(events(reader));
    }

    /**
     * The values of {@code events} (a whole stream, as {@link #events} reads it, perhaps with some pairs left out):
     * composed, alias-counted as the CLI counts, and constructed. Throws {@link ParseError}.
     */
    public static @Nullable Object load(List<Event> events) {
        LoadSettings settings = settings();
        try {
            checkAliases(events);
            Optional<Node> node = new Composer(settings, new ListParser(events)).getSingleNode();
            return new Constructor(settings).constructSingleDocument(node);
        } catch (ParseError e) {
            throw e;
        } catch (YamlEngineException e) {
            throw error(e);
        } catch (RuntimeException | StackOverflowError e) {
            // Anything else the engine throws (a node too deeply nested, a construction it can't finish): a file
            // the plugin can't read, reported as unparseable rather than escaping a reader.
            String message = e instanceof StackOverflowError ? "the document is nested too deeply" : firstLine(e.getMessage());
            throw new ParseError(message, -1, -1, -1, e);
        }
    }

    /** Every event of the stream in {@code reader}, through its end; throws {@link ParseError} on a syntax error. */
    public static List<Event> events(Reader reader) {
        List<Event> events = new ArrayList<>();
        try {
            Parser parser = new ParserImpl(settings(), new StreamReader(settings(), reader));
            while (parser.hasNext()) {
                Event event = parser.next();
                events.add(event);
                if (event.getEventId() == Event.ID.StreamEnd) break;
            }
        } catch (YamlEngineException e) {
            throw error(e);
        }
        return events;
    }

    private static ParseError error(YamlEngineException e) {
        if (e instanceof MarkedYamlEngineException marked) {
            Optional<Mark> mark = marked.getProblemMark();
            String problem = marked.getProblem() != null && !marked.getProblem().isBlank() ? marked.getProblem()
                    : firstLine(e.getMessage());
            return new ParseError(problem, mark.map(Mark::getLine).orElse(-1), mark.map(Mark::getColumn).orElse(-1),
                    mark.map(Mark::getIndex).orElse(-1), e);
        }
        return new ParseError(firstLine(e.getMessage()), -1, -1, -1, e);
    }

    private static String firstLine(@Nullable String message) {
        return message == null ? "invalid YAML" : message.strip().lines().findFirst().orElse("invalid YAML");
    }

    // --- The alias limit, as npm yaml counts it (nodes/Alias.js, nodes/toJS.js) ---

    /** A node of the document as the events give it: an alias, a scalar, or a collection of child nodes. */
    private record Tree(@Nullable String anchor, @Nullable String alias, @Nullable List<Tree> children) {
    }

    /** An anchored node's use: how many times it was reached (1, then +1 per alias) and its alias weight. */
    private static final class Use {
        int count = 1;
        int aliasCount;
    }

    /**
     * Fails when the document expands aliases past {@link #MAX_ALIAS_COUNT} as npm {@code yaml} counts them: each alias
     * adds one use to its anchored node, whose weight is the largest weight among its nodes (a scalar weighs 1, a
     * nested alias the uses times the weight of its own anchor), and the uses times the weight must stay within the
     * limit. Nodes are visited in document order, keys before values, as {@code toJS} does.
     */
    static void checkAliases(List<Event> events) {
        int[] at = {0};
        while (at[0] < events.size() && !(events.get(at[0]) instanceof NodeEvent)) at[0]++;
        if (at[0] >= events.size()) return;
        Tree root = tree(events, at);
        visit(root, new HashMap<>(), new IdentityHashMap<>(), new IdentityHashMap<>());
    }

    private static Tree tree(List<Event> events, int[] at) {
        Event event = events.get(at[0]++);
        if (event instanceof AliasEvent alias) return new Tree(null, alias.getAlias().getValue(), null);
        String anchor = event instanceof NodeEvent node ? node.getAnchor().map(a -> a.getValue()).orElse(null) : null;
        if (!(event instanceof CollectionStartEvent)) return new Tree(anchor, null, null);
        List<Tree> children = new ArrayList<>();
        while (at[0] < events.size() && !(events.get(at[0]) instanceof CollectionEndEvent)) children.add(tree(events, at));
        at[0]++;
        return new Tree(anchor, null, children);
    }

    private static void visit(Tree node, Map<String, Tree> defined, Map<Tree, Use> uses, Map<Tree, Tree> resolved) {
        if (node.alias() != null) {
            // An alias resolves to the anchor defined last before it, even if the name is defined again later.
            Tree source = defined.get(node.alias());
            if (source != null) resolved.put(node, source);
            Use use = source == null ? null : uses.get(source);
            if (use == null) return; // an unresolved alias: composing reports it
            use.count++;
            if (use.aliasCount == 0) use.aliasCount = weight(source, uses, resolved);
            if ((long) use.count * use.aliasCount > MAX_ALIAS_COUNT) {
                throw new ParseError(EXCESSIVE_ALIASES, -1, -1, -1, null);
            }
            return;
        }
        if (node.anchor() != null) {
            defined.put(node.anchor(), node);
            uses.put(node, new Use());
        }
        if (node.children() != null) for (Tree child : node.children()) visit(child, defined, uses, resolved);
    }

    /** A node's alias weight; a nested alias counts its own anchor, the one it resolved to where it stands. */
    private static int weight(Tree node, Map<Tree, Use> uses, Map<Tree, Tree> resolved) {
        if (node.alias() != null) {
            Tree source = resolved.get(node);
            Use use = source == null ? null : uses.get(source);
            return use == null ? 0 : use.count * use.aliasCount;
        }
        if (node.children() == null) return 1;
        int max = 0;
        for (Tree child : node.children()) max = Math.max(max, weight(child, uses, resolved));
        return max;
    }

    // --- Construction: the core schema, keeping a value's string where a tag can't build it ---

    /** The core schema's null forms: anything else tagged {@code !!null} keeps its string, as the CLI's parser does. */
    private static final java.util.regex.Pattern NULL_VALUE = java.util.regex.Pattern.compile("^(?:~|null|Null|NULL|)$");

    private static final class Constructor extends StandardConstructor {
        Constructor(LoadSettings settings) {
            super(settings);
        }

        @Override
        protected Optional<ConstructNode> findConstructorFor(Node node) {
            Optional<ConstructNode> found = super.findConstructorFor(node);
            if (node instanceof ScalarNode) {
                // A tag the schema doesn't know (`!foo`), or one that can't build this value (`!!int abc`,
                // `!!bool maybe`): the CLI's parser warns and keeps the string.
                return Optional.of(n -> {
                    if (found.isPresent()) {
                        try {
                            Object value = found.get().construct(n);
                            if (value != null || NULL_VALUE.matcher(((ScalarNode) n).getValue()).matches()) return value;
                        } catch (RuntimeException e) {
                            // fall through to the string
                        }
                    }
                    return constructScalar((ScalarNode) n);
                });
            }
            if (!(node instanceof MappingNode) && !(node instanceof SequenceNode)) return found;
            // A collection with a tag the schema doesn't know (`!foo {a: 1}`), or a scalar tag on a collection
            // (`!!str {a: 1}`): the CLI's parser warns and keeps the collection.
            return Optional.of(n -> {
                if (found.isPresent()) {
                    try {
                        return found.get().construct(n);
                    } catch (RuntimeException e) {
                        // fall through to the collection
                    }
                }
                return n instanceof MappingNode mapping ? constructMapping(mapping) : constructSequence((SequenceNode) n);
            });
        }
    }

    /** A {@link Parser} over events already read. */
    private static final class ListParser implements Parser {
        private final List<Event> events;
        private int next;

        ListParser(List<Event> events) {
            this.events = events;
        }

        @Override
        public boolean checkEvent(Event.ID choice) {
            return hasNext() && events.get(next).getEventId() == choice;
        }

        @Override
        public Event peekEvent() {
            return hasNext() ? events.get(next) : null;
        }

        @Override
        public boolean hasNext() {
            return next < events.size();
        }

        @Override
        public Event next() {
            if (!hasNext()) throw new java.util.NoSuchElementException();
            return events.get(next++);
        }
    }

    /** The values of a scalar event, for readers that inspect events (`ConfigYaml`'s lifecycle key). */
    static @Nullable String scalar(Event event) {
        return event instanceof ScalarEvent s ? s.getValue() : null;
    }
}
