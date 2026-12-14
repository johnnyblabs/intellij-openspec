package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.util.FixtureVersions;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Contract test: {@link ArchiveRules} against real {@code openspec archive} runs into an existing archive folder, captured
 * on each side of every boundary ({@code fixtures/cli/archive-<version>/existing-target-*} and {@code already-dated-name},
 * by {@code scripts/capture-archive-fixtures.py} under a time zone whose date differs from UTC). For each release the
 * capture shows which date names the folder (the pre-created folder it refused), whether a dated name keeps its date,
 * and whether the main specs were written before the refusal.
 */
@CliFixtureSuite
class ArchiveRulesContractTest {

    private static final Path CLI = Path.of("src/test/resources/fixtures/cli");

    /** Each side of 1.7 (naming) and 1.8 (order), the 1.5 --json floor, and the releases the merge test replays. */
    static final List<String> RELEASES = java.util.stream.Stream.concat(
            // 1.x: one release on each side of each archive-rule change (1.5, 1.7, 1.8), not every capture.
            Stream.of("1.3.1", "1.4.1", "1.5.0", "1.6.0", "1.7.0", "1.8.0", "1.14.3"),
            FixtureVersions.atLeast(FixtureVersions.versionsUnder(FixtureVersions.CLI, "archive-",
                    List.of("2.1.0", "2.1.1", "2.2.0", "2.3.0")), "2.1.0").stream()).toList();

    static final Set<String> TARGET_CASES = Set.of("existing-target-utc", "existing-target-local",
            "existing-target-skip-specs", "existing-target-no-delta", "existing-target-already-applied", "already-dated-name");

    /** A moment whose UTC date (2026-10-17) and local date in the capture's zone (2026-10-18) differ. */
    private static final Clock KIRITIMATI = Clock.fixed(Instant.parse("2026-10-17T12:00:00Z"), ZoneId.of("Pacific/Kiritimati"));

    static Stream<String> releases() {
        return RELEASES.stream();
    }

    private static Path dir(String release, String name) {
        return CLI.resolve("archive-" + release).resolve(name);
    }

    @Test
    void everyReleaseHoldsEveryTargetCaseAndItsDates() throws IOException {
        for (String release : RELEASES) {
            Path root = CLI.resolve("archive-" + release);
            assertEquals(release, Files.readString(root.resolve("version.txt")).strip(), root.toString());
            assertTrue(Files.readString(root.resolve("dates.txt")).contains("local is one day after utc"), release);
            Set<String> present = new TreeSet<>();
            try (Stream<Path> dirs = Files.list(root)) {
                dirs.filter(Files::isDirectory).map(p -> p.getFileName().toString()).filter(TARGET_CASES::contains).forEach(present::add);
            }
            assertEquals(new TreeSet<>(TARGET_CASES), present, release + ": a partial capture would quietly skip a rule");
        }
    }

    /** The placeholder the capture used for the date {@code rules} names the folder with, for a name it prefixes. */
    private static String datePlaceholder(ArchiveRules rules) {
        String named = rules.targetName("c1", KIRITIMATI);
        if (named.startsWith("2026-10-17-")) return "<UTC_DATE>";
        if (named.startsWith("2026-10-18-")) return "<LOCAL_DATE>";
        throw new AssertionError("unexpected date in " + named);
    }

    /** What the capture's refused run said: OpenSpec's message from --json, or the human error line below 1.5. */
    private static String refusal(String release, String name) throws IOException {
        Path json = dir(release, name).resolve("archive.json");
        if (Files.exists(json)) {
            JsonObject o = JsonParser.parseString(Files.readString(json)).getAsJsonObject();
            return o.getAsJsonArray("status").get(0).getAsJsonObject().get("message").getAsString();
        }
        return Files.readAllLines(dir(release, name).resolve("archive-human.txt")).stream()
                .filter(l -> l.startsWith("✖ Error: ")).map(l -> l.substring("✖ Error: ".length())).findFirst()
                .orElseThrow(() -> new AssertionError(release + "/" + name + ": no refusal line"));
    }

    private static boolean refused(String release, String name) throws IOException {
        return "1".equals(Files.readString(dir(release, name).resolve("exit.txt")).strip());
    }

    /** Whether the refused run left the main spec changed (the release wrote it before refusing). */
    private static boolean wroteBeforeRefusing(String release, String name) throws IOException {
        Path cap = dir(release, name).resolve("demo");
        Path after = cap.resolve("main-after-refusal.md");
        assertTrue(Files.exists(after), release + "/" + name + ": no spec state recorded after the refusal");
        return !Files.readString(after).equals(Files.readString(cap.resolve("main-before.md")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("releases")
    void theFolderIsDatedAsTheReleaseDatesIt(String release) throws IOException {
        String placeholder = datePlaceholder(ArchiveRules.of(release));
        String refusedCase = placeholder.equals("<UTC_DATE>") ? "existing-target-utc" : "existing-target-local";
        String archivedCase = placeholder.equals("<UTC_DATE>") ? "existing-target-local" : "existing-target-utc";
        assertTrue(refused(release, refusedCase), release + ": the folder dated " + placeholder + " was not refused");
        assertFalse(refused(release, archivedCase), release + ": the other date's folder should not have blocked it");
        assertEquals(ChangeService.archiveExistsMessage(placeholder + "-c1"), refusal(release, refusedCase), release);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("releases")
    void aDatedNameIsKeptOrPrefixedAsTheReleaseDoes(String release) throws IOException {
        ArchiveRules rules = ArchiveRules.of(release);
        String expected = rules.targetName("2026-01-02-c1", KIRITIMATI)
                .replace("2026-10-17", "<UTC_DATE>").replace("2026-10-18", "<LOCAL_DATE>");
        List<String> layout = Files.readAllLines(dir(release, "already-dated-name").resolve("layout.txt"));
        assertEquals("changes/archive: " + expected, layout.get(0), release);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("releases")
    void theSpecsAreWrittenBeforeTheRefusalOnlyWhereTheReleaseDoesIt(String release) throws IOException {
        ArchiveRules rules = ArchiveRules.of(release);
        String refusedCase = datePlaceholder(rules).equals("<UTC_DATE>") ? "existing-target-utc" : "existing-target-local";
        assertEquals(!rules.checksTargetFirst(), wroteBeforeRefusing(release, refusedCase),
                release + ": checksTargetFirst=" + rules.checksTargetFirst());
        // Nothing to write, or not asked to write: unchanged on every release.
        for (String quiet : List.of("existing-target-skip-specs", "existing-target-no-delta", "existing-target-already-applied")) {
            if (!refused(release, quiet)) continue;
            assertFalse(wroteBeforeRefusing(release, quiet), release + "/" + quiet);
        }
        assertTrue(refused(release, "existing-target-skip-specs"), release + ": both folders exist, so it must refuse");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("releases")
    void aSecondSyncOfAppliedDeltasIsRefusedOnlyWhereTheRulesSay(String release) throws IOException {
        // existing-target-already-applied: its delta is already in the main spec, as after a refusal that wrote it.
        String human = Files.readString(dir(release, "existing-target-already-applied").resolve("archive-human.txt"));
        boolean mergeRefused = human.contains("Aborted. No files were changed.");
        assertEquals(ArchiveRules.of(release).reappliesWrittenDeltas(), mergeRefused, release + ":\n" + human);
    }
}
