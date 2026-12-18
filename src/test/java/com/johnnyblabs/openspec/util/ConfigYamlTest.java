package com.johnnyblabs.openspec.util;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The shapes of {@link ConfigYaml}'s removal that the captured cases don't pin on their own: the release verdicts for
 * every captured config are replayed by {@code LifecycleBlockConfigParseContractTest}.
 */
class ConfigYamlTest {

    private static Object without(String text) {
        return ConfigYaml.load(text, true);
    }

    /** A top-level key's start, plain or quoted; a key is matched as written, never as a pattern. */
    @Test
    void keyOffsetFindsTheTopLevelKeyAsWritten() {
        assertEquals(11, ConfigYaml.keyOffset("context: x\nstore: demo\n", "store"));
        assertEquals(11, ConfigYaml.keyOffset("context: x\n\"store\": 42\n", "store"));
        assertEquals(0, ConfigYaml.keyOffset("context:\n  store: x\n", "store"), "indented isn't top level");
        assertEquals(7, ConfigYaml.keyOffset("aXb: 1\na.b: 2\n", "a.b"), "a dot in the key is a dot");
    }

    @Test
    void withoutRemovalItReadsAsTheCliReaderDoes() {
        for (String text : List.of("schema: s\nlifecycle:\n  actions: {}\n", "- a\n- b\n", "", "# only a comment\n",
                "a: &x 1\nb: *x\n", "{a: 1, lifecycle: 2}\n")) {
            assertEquals(CliYaml.load(text), ConfigYaml.load(text, false), text);
        }
        assertThrows(CliYaml.ParseError.class, () -> ConfigYaml.load("lifecycle: *nope\n", false));
    }

    @Test
    void theRootPairsAreLeftOutWhateverTheirValue() {
        assertEquals(Map.of("schema", "s"), without("schema: s\nlifecycle: *nope\n"));
        assertEquals(Map.of("schema", "s"), without("lifecycle: *nope\nschema: s\n"));
        assertEquals(Map.of("schema", "s"), without("lifecycle:\n  a: [*nope, {b: *nope}]\nschema: s\n"));
        assertEquals(Map.of("schema", "s"), without("lifecycle:\nschema: s\n"));
        assertEquals(Map.of("schema", "s"), without("lifecycle: {}\nlifecycle: *nope\nschema: s\n"));
        assertEquals(Map.of("schema", "s"), without("{lifecycle: [*nope], schema: s}\n"));
    }

    @Test
    void onlyAScalarKeyInAKeyPositionMatches() {
        assertEquals(Map.of("notes", "lifecycle", "schema", "s"),
                without("notes: lifecycle\nschema: s\nlifecycle: *nope\n"), "a value named lifecycle stays");
        assertEquals(Map.of("rules", Map.of("lifecycle", 1)), without("rules:\n  lifecycle: 1\n"), "a nested key stays");
        assertThrows(CliYaml.ParseError.class, () -> without("rules:\n  lifecycle: *nope\n"));
        assertThrows(CliYaml.ParseError.class, () -> without("? {lifecycle: *nope}\n: 1\nschema: s\n"),
                "a lifecycle key inside a mapping used as a root key is nested too");
        assertEquals(List.of("lifecycle"), without("- lifecycle\n"), "a sequence root has no keys");
    }

    @Test
    void aCollectionKeyCountsAsOneNode() {
        Object read = without("? [a, b]\n: {c: 1}\nlifecycle: *nope\nschema: s\n");
        assertTrue(read instanceof Map<?, ?> m && m.size() == 2 && "s".equals(m.get("schema")), String.valueOf(read));
        read = without("? {k: v}\n: lifecycle\nlifecycle: *nope\n");
        assertTrue(read instanceof Map<?, ?> m && m.size() == 1 && m.containsValue("lifecycle"), String.valueOf(read));
    }

    @Test
    void anAnchorInsideTheBlockIsGoneForTheRestOfTheFile() {
        assertThrows(CliYaml.ParseError.class, () -> without("lifecycle: &a {x: 1}\ncontext: *a\n"));
        assertThrows(CliYaml.ParseError.class, () -> without("lifecycle: &a {x: 1}\nrules:\n  <<: *a\n"));
        assertEquals(Map.of("context", "hi"), without("context: &c hi\nlifecycle:\n  x: *c\n"));
    }

    @Test
    void whatTheParserRefusesIsStillRefused() {
        assertThrows(CliYaml.ParseError.class, () -> without("schema: s\nlifecycle:\n  actions: [unclosed\n"));
        assertThrows(CliYaml.ParseError.class, () -> without("schema: s\nlifecycle:\n\tactions: {}\n"));
        assertThrows(CliYaml.ParseError.class, () -> without("schema: s\n---\nschema: t\n"));
    }

    @Test
    void emptyAndCommentOnlyFilesReadAsNothing() {
        assertNull(without(""));
        assertNull(without("# nothing\n"));
        assertEquals(Map.of(), without("{}\n"));
    }

    @Test
    void theLifecycleKeyLineIsZeroWhenThereIsNoRootKeyOrNoEvents() {
        assertEquals(2, ConfigYaml.lifecycleKeyLine("schema: s\nlifecycle:\n  actions: *nope\n"));
        assertEquals(1, ConfigYaml.lifecycleKeyLine("lifecycle: !!int abc\n"), "a value that can't be composed");
        assertEquals(0, ConfigYaml.lifecycleKeyLine("rules:\n  lifecycle: 1\n"), "nested");
        assertEquals(0, ConfigYaml.lifecycleKeyLine("- lifecycle\n"), "a sequence root");
        assertEquals(0, ConfigYaml.lifecycleKeyLine(""), "empty");
        assertEquals(0, ConfigYaml.lifecycleKeyLine("lifecycle: [unclosed\n"), "a syntax error: no events");
        assertEquals(0, ConfigYaml.lifecycleKeyLine("lifecycle:\n\tactions: {}\n"), "a tab the scanner refuses");
    }
}
