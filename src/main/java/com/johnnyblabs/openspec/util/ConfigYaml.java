package com.johnnyblabs.openspec.util;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.composer.Composer;
import org.yaml.snakeyaml.constructor.Constructor;
import org.yaml.snakeyaml.events.AliasEvent;
import org.yaml.snakeyaml.events.CollectionEndEvent;
import org.yaml.snakeyaml.events.CollectionStartEvent;
import org.yaml.snakeyaml.events.Event;
import org.yaml.snakeyaml.events.MappingStartEvent;
import org.yaml.snakeyaml.events.ScalarEvent;
import org.yaml.snakeyaml.parser.Parser;
import org.yaml.snakeyaml.parser.ParserImpl;
import org.yaml.snakeyaml.reader.StreamReader;
import org.yaml.snakeyaml.resolver.Resolver;

import java.io.Reader;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads {@code openspec/config.yaml} as the CLI does, with the loader {@code new Yaml().load} uses.
 *
 * <p>From 2.3.0 upstream parses the file without its {@code lifecycle:} block ({@code dist/core/project-config.js}
 * {@code parseConfigYaml}): it parses the document (any syntax error throws), removes the root mapping's pairs whose
 * key is the scalar {@code lifecycle}, and only then turns the rest into values. Aliases resolve in that last step,
 * so an alias inside a removed pair never resolves, and an alias left outside that points into one fails. This does
 * the same with SnakeYAML: it reads every event (scanner and parser errors throw here), drops the root mapping's
 * {@code lifecycle} key and its whole value, and composes the rest, where an alias whose anchor was dropped fails.
 * The lifecycle block has a strict reader of its own upstream; the plugin doesn't read it.
 */
public final class ConfigYaml {

    /** The root mapping key 2.3.0 leaves out of the config parse. */
    static final String LIFECYCLE = "lifecycle";

    private ConfigYaml() {
    }

    public static Object load(String text, boolean withoutLifecycle) {
        return load(new StringReader(text), withoutLifecycle);
    }

    /**
     * The YAML in {@code reader} as values, exactly as {@code new Yaml().load(reader)} reads it, except that with
     * {@code withoutLifecycle} the root mapping's {@code lifecycle} pairs are left out before aliases resolve. Throws
     * SnakeYAML's exceptions, as {@code Yaml.load} does.
     */
    public static Object load(Reader reader, boolean withoutLifecycle) {
        LoaderOptions options = new LoaderOptions();
        List<Event> events = new ArrayList<>();
        Parser parser = new ParserImpl(new StreamReader(reader), options);
        while (parser.peekEvent() != null) {
            Event event = parser.getEvent();
            events.add(event);
            if (event.is(Event.ID.StreamEnd)) break;
        }
        List<Event> kept = withoutLifecycle ? withoutLifecycle(events) : events;
        Constructor constructor = new Constructor(options);
        constructor.setComposer(new Composer(new ListParser(kept), new Resolver(), options));
        return constructor.getSingleData(Object.class);
    }

    /**
     * {@code events} without the root mapping's {@code lifecycle} pairs. Inside a root mapping, nodes alternate key and
     * value; a scalar or alias is one node, and so is a whole collection, so a collection key doesn't shift the count.
     */
    static List<Event> withoutLifecycle(List<Event> events) {
        List<Event> kept = new ArrayList<>(events.size());
        int depth = 0;
        boolean rootIsMapping = false;
        int rootNodes = 0;
        for (int i = 0; i < events.size(); i++) {
            Event event = events.get(i);
            if (depth == 1 && rootIsMapping && rootNodes % 2 == 0 && event instanceof ScalarEvent scalar
                    && LIFECYCLE.equals(scalar.getValue())) {
                i = endOfNode(events, i + 1);
                rootNodes += 2;
                continue;
            }
            kept.add(event);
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
        return kept;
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

    /** A {@link Parser} over events already read. */
    private static final class ListParser implements Parser {
        private final List<Event> events;
        private int next;

        ListParser(List<Event> events) {
            this.events = events;
        }

        @Override
        public boolean checkEvent(Event.ID choice) {
            Event event = peekEvent();
            return event != null && event.is(choice);
        }

        @Override
        public Event peekEvent() {
            return next < events.size() ? events.get(next) : null;
        }

        @Override
        public Event getEvent() {
            return next < events.size() ? events.get(next++) : null;
        }
    }
}
