package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.CliFixtureSuite;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Contract test: the bulk-archive workflow's archive-target lines, captured from each release
 * ({@code fixtures/cli/bulk-archive-template/<version>/}, by {@code scripts/capture-bulk-archive-template.py}), against
 * {@link ArchiveRules}: the early block for an existing or shared target starts in 1.13.1, and its wording. Also the
 * selection and order rules Bulk Archive follows ({@code order.txt}): one change is enough, and conflicting changes are
 * applied oldest first, dated by creation. A template that changes either rule fails here.
 */
@CliFixtureSuite
class BulkArchiveTemplateContractTest {

    private static final Path ROOT = Path.of("src/test/resources/fixtures/cli/bulk-archive-template");
    static final List<String> RELEASES = FixtureVersions.versionsUnder(ROOT, "",
            List.of("1.3.0", "1.7.0", "1.8.0", "1.13.0", "1.13.1", "1.13.2", "2.2.0", "2.3.0", "2.4.0", "2.4.1"));
    private static final String SHARED_TARGET = "another selected change resolves to the same target name";

    private static String lines(String release) throws IOException {
        return Files.readString(ROOT.resolve(release).resolve("collision.txt"));
    }

    @Test
    void holdsExactlyTheBoundaryReleases() throws IOException {
        Set<String> present = new TreeSet<>();
        try (Stream<Path> dirs = Files.list(ROOT)) {
            dirs.filter(Files::isDirectory).map(p -> p.getFileName().toString()).forEach(present::add);
        }
        assertEquals(new TreeSet<>(RELEASES), present, "a missing release would turn \"absent\" into a pass");
        for (String release : RELEASES) {
            assertEquals(release, Files.readString(ROOT.resolve(release).resolve("version.txt")).strip(), release);
        }
    }

    @Test
    void theEarlyBlockForASharedTargetStartsWhereTheRulesSay() throws IOException {
        for (String release : RELEASES) {
            assertEquals(ArchiveRules.of(release).blocksSharedTarget(), lines(release).contains(SHARED_TARGET), release);
        }
    }

    @Test
    void theWorkflowsWordingIsTheRulesWording() throws IOException {
        for (String release : RELEASES) {
            assertTrue(lines(release).contains("`" + ArchiveRules.WORKFLOW_EXISTS + "`")
                    || lines(release).contains(": " + ArchiveRules.WORKFLOW_EXISTS), release);
        }
        assertTrue(lines("1.13.1").contains("mark every such change `Blocked` with `" + ArchiveRules.WORKFLOW_EXISTS + "`"));
    }

    @Test
    void theDatedNameRuleStartsWhereTheRulesSay() throws IOException {
        // 1.7.0 keeps a name that already starts with a date; 1.3.0's template dates every name.
        java.time.LocalDate day = java.time.LocalDate.of(2026, 1, 2);
        for (String release : RELEASES) {
            boolean keepsDatedName = ArchiveRules.of(release).targetName("2026-01-01-x", day).equals("2026-01-01-x");
            assertEquals(keepsDatedName, lines(release).contains("already starts with a `YYYY-MM-DD-` prefix"), release);
        }
        assertTrue(lines("1.3.0").contains("Archive directory target uses current date: YYYY-MM-DD-<name>"));
    }

    private static String order(String release) throws IOException {
        return Files.readString(ROOT.resolve(release).resolve("order.txt"));
    }

    @Test
    void everyCapturedReleaseAcceptsOneChange() throws IOException {
        for (String release : RELEASES) {
            assertTrue(order(release).contains("Allow any number of selections (1+ works, 2+ is the typical use case)"),
                    release);
        }
    }

    @Test
    void everyCapturedReleaseAppliesConflictsOldestFirst() throws IOException {
        for (String release : RELEASES) {
            assertTrue(order(release).contains("apply in chronological order (older first, newer overwrites)"), release);
        }
    }

    @Test
    void everyCapturedReleaseDatesChangesByCreation() throws IOException {
        for (String release : RELEASES) {
            assertTrue(order(release).contains("Checking add-rest-api (created 2026-01-10)"), release);
            assertTrue(order(release).contains("Will apply add-rest-api specs first"), release);
        }
    }

    private static String selection(String release) throws IOException {
        return Files.readString(ROOT.resolve(release).resolve("selection.txt"));
    }

    @Test
    void everyCapturedReleaseSaysNotToAutoSelectAndOffersAllChanges() throws IOException {
        for (String release : RELEASES) {
            assertTrue(selection(release).contains("Do NOT auto-select. Always let the user choose."), release);
            assertTrue(selection(release).contains("Include an option for \"All changes\""), release);
        }
    }

    @Test
    void everyCapturedReleaseAsksBeforeArchivingIncompleteChanges() throws IOException {
        for (String release : RELEASES) {
            String lines = selection(release);
            assertTrue(lines.contains("\"Archive all N changes\""), release);
            assertTrue(lines.contains("\"Archive only N ready changes (skip incomplete)\""), release);
            assertTrue(lines.contains("make clear they'll be archived with warnings"), release);
            assertTrue(lines.contains("add-verify-skill: 1 incomplete artifact, 3 incomplete tasks"), release);
            assertTrue(lines.contains("note as \"No tasks\""), release);
        }
    }

    private static boolean from(String release, String boundary) {
        return com.johnnyblabs.openspec.util.CliVersion.atLeast(release, boundary);
    }

    @Test
    void theQuestionsRoutingStartsIn170AndBlockedStaysFailedFrom1131() throws IOException {
        for (String release : RELEASES) {
            String lines = selection(release);
            assertTrue(lines.contains("- \"Cancel\""), release);
            assertEquals(from(release, "1.7.0"), lines.contains("\"Cancel\" — stop, do not archive"), release);
            assertEquals(from(release, "1.7.0"), lines.contains("record the rest as Skipped"), release);
            assertEquals(from(release, "1.13.1"), lines.contains("except `Blocked` changes, which stay Failed"), release);
        }
    }

    @Test
    void taskStatusIsShownInTheSelectionFrom1132() throws IOException {
        for (String release : RELEASES) {
            assertEquals(from(release, "1.13.2"),
                    selection(release).contains("Show each change name and task status from the list output"), release);
        }
    }
}
