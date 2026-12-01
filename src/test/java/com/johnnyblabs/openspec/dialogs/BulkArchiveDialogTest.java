package com.johnnyblabs.openspec.dialogs;

import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.model.ChangeMetadata;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Row defaults and the conflict warning's text. The archive loop, status load, blocking gate and order are tested against the real code in
 * {@code BulkArchiveDialogModalityTest} (and conflict detection in {@code SpecSyncServiceTest.DetectConflicts}); the
 * earlier tests here only re-implemented that logic on local maps and lists, so they were removed.
 */
class BulkArchiveDialogTest {

    @Test
    void changeRow_startsUnselected() {
        // The bulk-archive workflow: "Do NOT auto-select. Always let the user choose."
        Change change = new Change("test-change", "/tmp/test");
        BulkArchiveDialog.ChangeRow row = new BulkArchiveDialog.ChangeRow(change);

        assertFalse(row.selected);
        assertFalse(row.loaded);
        assertFalse(row.hasConflict);
        assertEquals("", row.archiveStatus);
    }

    private static Change created(String name, String date) {
        Change change = new Change(name, "/tmp/" + name);
        ChangeMetadata metadata = new ChangeMetadata();
        metadata.setCreated(date);
        change.setMetadata(metadata);
        return change;
    }

    @Test
    void conflictText_namesTheOlderChangeFirstWhenTheListHasTheNewerFirst() {
        List<Change> listed = List.of(created("add-graphql", "2026-02-01"), created("add-rest-api", "2026-01-10"));

        assertEquals("<html>Conflicts: api (add-graphql, add-rest-api)"
                        + "<br>Will apply add-rest-api, then add-graphql (oldest first).</html>",
                BulkArchiveDialog.conflictText(Map.of("api", List.of("add-graphql", "add-rest-api")), listed));
    }

    @Test
    void conflictText_separatesCapabilitiesAndNamesEachConflictingChangeOnce() {
        Map<String, List<String>> conflicts = new LinkedHashMap<>();
        conflicts.put("api", List.of("c", "a"));
        conflicts.put("auth", List.of("c", "b"));
        List<Change> listed = List.of(created("c", "2026-03-01"), created("b", "2026-02-01"),
                created("a", "2026-01-01"), created("unrelated", "2025-12-01"));

        assertEquals("<html>Conflicts: api (c, a); auth (c, b)"
                        + "<br>Will apply a, then b, then c (oldest first).</html>",
                BulkArchiveDialog.conflictText(conflicts, listed));
    }

    @Test
    void conflictText_escapesNamesForTheHtmlLabel() {
        List<Change> listed = List.of(created("a&b", "2026-01-01"), created("c<d", "2026-02-01"));

        assertEquals("<html>Conflicts: x&lt;y (a&amp;b, c&lt;d)<br>Will apply a&amp;b, then c&lt;d (oldest first).</html>",
                BulkArchiveDialog.conflictText(Map.of("x<y", List.of("a&b", "c<d")), listed));
    }
}
