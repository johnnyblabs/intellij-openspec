package com.johnnyblabs.openspec.util;

import com.johnnyblabs.openspec.CliFixtureSuite;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link CliYaml} against what OpenSpec's CLI did with the same text. The alias and tag verdicts come from the
 * captures ({@code fixtures/cli/<v>/config-yaml/}): a config the CLI refuses prints "could not parse" (or, before 2.3,
 * "Failed to parse") on every captured release.
 */
@CliFixtureSuite
class CliYamlTest {

    /** The newest release that captured config-yaml/: a re-capture of a newer release moves the replay to it. */
    private static final String NEWEST = com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("config-yaml", java.util.List.of("2.3.0", "2.4.0", "2.4.1")).getLast();

    private static final Path CAPTURES = FixtureVersions.CLI.resolve(NEWEST + "/config-yaml");

    private static String config(String name) throws IOException {
        return Files.readString(CAPTURES.resolve(name).resolve("config.yaml"));
    }

    private static boolean cliRefused(String name) throws IOException {
        Path err = CAPTURES.resolve(name).resolve("instructions-proposal.stderr");
        return Files.exists(err) && Files.readString(err).contains("could not parse");
    }

    @Test
    void theAliasLimitIsTheClis() throws IOException {
        for (String name : List.of("alias-flat-99", "alias-flat-100", "alias-flat-101", "alias-two-anchors-99-each",
                "alias-collection-60", "alias-nested-8", "alias-nested-9", "alias-bomb")) {
            boolean refused;
            try {
                CliYaml.load(config(name));
                refused = false;
            } catch (CliYaml.ParseError e) {
                assertEquals(CliYaml.EXCESSIVE_ALIASES, e.problem(), name);
                refused = true;
            }
            assertEquals(cliRefused(name), refused, name + ": refused as the CLI refused it");
        }
        assertTrue(cliRefused("alias-flat-100") && !cliRefused("alias-flat-99"), "capture precondition: the edge");
    }

    /**
     * A nested alias weighs the anchor it resolved to where it stands, even after the name is defined again: npm yaml
     * refuses this (checked with its parser; not captured), counting {@code *x} in {@code y} as the 10-item {@code x}.
     */
    @Test
    void aNestedAliasWeighsTheAnchorItResolvedTo() {
        String text = "a: &x [" + "1, ".repeat(9) + "1]\nb: &y [*x, *x, *x, *x]\nc: &x 1\ne: *x\nd: [" + "*y, ".repeat(19) + "*y]\n";
        CliYaml.ParseError e = assertThrows(CliYaml.ParseError.class, () -> CliYaml.load(text));
        assertEquals(CliYaml.EXCESSIVE_ALIASES, e.problem());
    }

    /**
     * An anchor's alias weight is fixed at its first alias, as npm yaml computes it once ({@code nodes/Alias.js},
     * {@code aliasCount === 0}): uses of a nested anchor after that don't raise it. Here {@code b} weighs 2 at its
     * first use; 60 more uses of {@code a} later would make it 62 if recomputed, refusing the file.
     */
    @Test
    void anAnchorsWeightIsFixedAtItsFirstAlias() {
        String text = "a: &a x\nb: &b [*a]\nc: [*b, " + "*a, ".repeat(60) + "*b]\n";
        assertDoesNotThrow(() -> CliYaml.load(text));
    }

    @Test
    void booleanWordsAreStrings() {
        assertEquals(Map.of("a", "on", "b", "yes", "c", "off", "d", "no", "e", true), CliYaml.load("a: on\nb: yes\nc: off\nd: no\ne: true\n"));
    }

    @Test
    void aDuplicateKeyIsRefused() {
        assertThrows(CliYaml.ParseError.class, () -> CliYaml.load("a: 1\na: 2\n"));
        assertThrows(CliYaml.ParseError.class, () -> CliYaml.load("x:\n  a: 1\n  a: 2\n"));
        assertThrows(CliYaml.ParseError.class, () -> CliYaml.load("{a: 1, a: 2}\n"));
    }

    @Test
    void aMergeKeyIsAnOrdinaryKey() {
        Object loaded = CliYaml.load("d: &d {p: 1}\nr:\n  <<: *d\n");
        assertEquals(Map.of("<<", Map.of("p", 1)), ((Map<?, ?>) loaded).get("r"));
    }

    @Test
    void aTagThatCantBuildTheValueKeepsItsString() {
        assertEquals(Map.of("a", "bar", "b", "abc", "c", 5), CliYaml.load("a: !foo bar\nb: !!int abc\nc: !!int 5\n"));
        assertEquals(Map.of("a", Map.of("b", 1)), CliYaml.load("a: !foo {b: 1}\n"));
    }

    @Test
    void aTaggedCollectionKeepsItsShape() {
        assertEquals(Map.of("a", List.of("x")), CliYaml.load("a: !foo [x]\n"));
        assertEquals(Map.of("a", Map.of("b", 1)), CliYaml.load("a: !!str {b: 1}\n"));
        assertEquals(Map.of("a", List.of(1)), CliYaml.load("a: !!int [1]\n"));
        assertEquals(Map.of("a", Map.of("b", 1)), CliYaml.load("a: !!seq {b: 1}\n"));
        assertEquals(Map.of("a", "maybe", "b", "x"), CliYaml.load("a: !!bool maybe\nb: !!null x\n"));
        Map<String, Object> nulls = new java.util.HashMap<>();
        nulls.put("a", null);
        assertEquals(nulls, CliYaml.load("a: !!null ~\n"));
    }

    @Test
    void aDocumentNestedTooDeeplyIsAParseErrorNotACrash() {
        String deep = "a: " + "[".repeat(20_000) + "]".repeat(20_000) + "\n";
        CliYaml.ParseError e = assertThrows(CliYaml.ParseError.class, () -> CliYaml.load(deep));
        assertEquals(-1, e.line());
    }

    /** The core schema as the engine implements it; npm yaml reads these the same way (not captured: a library rule). */
    @Test
    void coreSchemaScalars() {
        Map<?, ?> m = (Map<?, ?>) CliYaml.load("a: ~\nb: null\nc: 0o17\nd: 017\ne: .inf\nf: 1:30\ng: 2026-10-17\n");
        assertNull(m.get("a"));
        assertNull(m.get("b"));
        assertEquals(15, m.get("c"));
        assertEquals(17, m.get("d"));
        assertEquals(Double.POSITIVE_INFINITY, m.get("e"));
        assertEquals("1:30", m.get("f"));
        assertEquals("2026-10-17", m.get("g"), "no timestamps in the core schema");
    }

    @Test
    void aSyntaxErrorHasItsPosition() {
        CliYaml.ParseError e = assertThrows(CliYaml.ParseError.class, () -> CliYaml.load("a: 1\na: 2\n"));
        assertEquals(1, e.line(), "the repeated key's line");
        assertEquals(0, e.column());
    }
}
