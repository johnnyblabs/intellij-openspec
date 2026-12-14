package com.johnnyblabs.openspec.util;

import com.johnnyblabs.openspec.CliFixtureSuite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The release lookups every capture-replaying test loops over: a wrong bound or a lenient required check would let a
 * test run fewer releases than are captured, and still pass.
 */
@CliFixtureSuite
class FixtureVersionsTest {

    private static final List<String> VERSIONS = List.of("1.9.0", "2.0.0", "2.3.0", "2.9.0", "2.10.0");

    @Test
    void comparisonIsNumericNotLexical() {
        assertTrue(FixtureVersions.compare("2.10.0", "2.9.0") > 0);
        assertTrue(FixtureVersions.compare("1.9.0", "1.13.2") < 0);
        assertEquals(0, FixtureVersions.compare("2.3.0", "2.3.0"));
    }

    @Test
    void atLeastKeepsTheFloorAndAbove() {
        assertEquals(List.of("2.3.0", "2.9.0", "2.10.0"), FixtureVersions.atLeast(VERSIONS, "2.3.0"));
        assertEquals(List.of("2.10.0"), FixtureVersions.atLeast(VERSIONS, "2.9.1"));
    }

    @Test
    void belowKeepsOnlyWhatIsUnderTheCeiling() {
        assertEquals(List.of("1.9.0", "2.0.0"), FixtureVersions.below(VERSIONS, "2.3.0"));
        assertEquals(List.of("1.9.0", "2.0.0", "2.3.0", "2.9.0"), FixtureVersions.below(VERSIONS, "2.10.0"));
        assertEquals(List.of(), FixtureVersions.below(VERSIONS, "1.9.0"));
    }

    @Test
    void theBandsSplitTheReleasesWithoutGapOrOverlap() {
        for (String edge : List.of("1.9.0", "2.3.0", "2.10.0", "3.0.0")) {
            List<String> joined = new java.util.ArrayList<>(FixtureVersions.below(VERSIONS, edge));
            joined.addAll(FixtureVersions.atLeast(VERSIONS, edge));
            assertEquals(VERSIONS, joined, edge);
        }
    }

    @Test
    void versionsUnderFindsOnlyVersionNamedFoldersOldestFirst(@TempDir Path root) throws IOException {
        for (String d : List.of("archive-2.10.0", "archive-2.9.0", "archive-1.3.0", "archive-latest", "other-2.0.0")) {
            Files.createDirectories(root.resolve(d));
        }
        Files.writeString(root.resolve("archive-3.0.0"), "a file, not a capture");
        assertEquals(List.of("1.3.0", "2.9.0", "2.10.0"), FixtureVersions.versionsUnder(root, "archive-", List.of()));
    }

    @Test
    void aMissingRequiredReleaseFails(@TempDir Path root) throws IOException {
        Files.createDirectories(root.resolve("archive-2.3.0"));
        AssertionError e = assertThrows(AssertionError.class,
                () -> FixtureVersions.versionsUnder(root, "archive-", List.of("2.2.0", "2.3.0")));
        assertTrue(e.getMessage().contains("[2.2.0]"), e.getMessage());
        assertThrows(AssertionError.class, () -> FixtureVersions.versionsWith("no-such-family", List.of("2.3.0")));
    }

    @Test
    void theRealCapturesAreFound() {
        List<String> all = FixtureVersions.versionsWith("", List.of("1.3.0", "2.3.0"));
        assertEquals(all.stream().sorted(FixtureVersions::compare).toList(), all, "oldest first");
        assertTrue(FixtureVersions.versionsUnder(FixtureVersions.CLI, "archive-", List.of("2.3.0")).contains("1.3.0"));
    }
}
