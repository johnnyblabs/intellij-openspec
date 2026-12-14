package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The plugin's merge writes an existing spec back with the line endings each release's archive keeps: LF before
 * 1.13.2, the spec's own from 1.13.2 (upstream's {@code matchLineEnding}). Against the {@code main-crlf} capture's
 * bytes, a CRLF main spec, on both sides of 1.13.2.
 */
@CliFixtureSuite
class LineEndingsContractTest {

    /** Every release whose archive capture holds the CRLF case. */
    static java.util.List<String> releases() {
        return FixtureVersions.versionsUnder(FixtureVersions.CLI, "archive-", "main-crlf",
                java.util.List.of("1.13.1", "1.13.2", "2.1.1", "2.2.0"));
    }

    static String bytes(String v, String file) throws Exception {
        return new String(Files.readAllBytes(FixtureVersions.CLI.resolve("archive-" + v + "/main-crlf/demo/" + file)),
                StandardCharsets.UTF_8);
    }

    @ParameterizedTest
    @MethodSource("releases")
    void aCrlfSpecIsWrittenWithTheLineEndingsTheReleaseKeeps(String v) throws Exception {
        String main = bytes(v, "main-before.md");
        assertTrue(main.contains("\r\n"), "the case's main spec is CRLF");
        String expected = bytes(v, "main-after.md");
        SpecMerge.Result r = SpecMerge.merge("demo", "c1", bytes(v, "delta.md"), main, "openspec/specs/demo/spec.md", v);
        assertFalse(r.refused(), String.valueOf(r.refusal()));
        assertEquals(expected.contains("\r\n"), r.projected().contains("\r\n"), v + ": CRLF kept");
        if (FixtureVersions.compare(v, "2.1.1") >= 0) assertEquals(expected, r.projected(), v + ": the capture's bytes");
    }

    @Test
    void theDominantEndingWinsAndCrlfWinsATie() {
        assertEquals("a\r\nb\r\n", SpecMerge.matchLineEnding("a\nb\n", "x\r\ny\r\nz\n"));
        assertEquals("a\nb\n", SpecMerge.matchLineEnding("a\nb\n", "x\r\ny\nz\n"));
        assertEquals("a\r\nb\r\n", SpecMerge.matchLineEnding("a\nb\n", "x\r\ny\n"), "a tie is CRLF");
        assertEquals("a\nb\n", SpecMerge.matchLineEnding("a\nb\n", "no break"), "no break: left LF");
        assertEquals("a\r\nb", SpecMerge.matchLineEnding("a\r\nb", "x\r\n"), "never doubled");
    }

}
