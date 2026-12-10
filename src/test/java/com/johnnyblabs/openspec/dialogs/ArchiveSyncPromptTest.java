package com.johnnyblabs.openspec.dialogs;

import com.johnnyblabs.openspec.services.SyncAssessment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The archive sync question, shared by the workflow panel, the Archive menu and Verify. It follows the change's sync
 * state as the archive workflow does (2.3.0 {@code archive-change.js}, step 4), and each button maps to what the
 * archive does.
 */
class ArchiveSyncPromptTest {

    private static final SyncAssessment NEEDS = SyncAssessment.NONE;
    private static final SyncAssessment SYNCED = new SyncAssessment(SyncAssessment.State.ALREADY_SYNCED, List.of(), List.of());

    private static SyncAssessment blocked(int n) {
        List<SyncAssessment.Blocked> caps = new ArrayList<>();
        for (int i = 1; i <= n; i++) caps.add(new SyncAssessment.Blocked("cap" + i, "only ADDED requirements can create a new main spec"));
        return new SyncAssessment(SyncAssessment.State.BLOCKED, caps, List.of());
    }

    @AfterEach
    void restore() {
        ArchiveSyncPrompt.setAskerForTest(null);
    }

    private static List<Object> ask(SyncAssessment state, int choice, List<ArchiveSyncPromptTestSupport.Asked> asked) {
        ArchiveSyncPromptTestSupport.answer(asked, a -> choice);
        return java.util.Arrays.asList(ArchiveSyncPrompt.choose(null, "alpha", true, state));
    }

    @Test
    void aChangeThatNeedsSyncingIsAskedWhetherToSync() {
        List<ArchiveSyncPromptTestSupport.Asked> asked = new ArrayList<>();
        assertEquals(Boolean.TRUE, ask(NEEDS, 0, asked).getFirst());
        assertEquals(Boolean.FALSE, ask(NEEDS, 1, asked).getFirst());
        assertNull(ask(NEEDS, 2, asked).getFirst());
        assertNull(ask(NEEDS, -1, asked).getFirst(), "closing archives nothing");
        ArchiveSyncPromptTestSupport.Asked q = asked.getFirst();
        assertEquals("Archive With Delta Specs", q.title());
        assertEquals(List.of("Sync and Archive", "Archive Without Syncing", "Cancel"), q.buttons());
        assertEquals(0, q.defaultButton());
        assertEquals(ArchiveSyncPrompt.message("alpha"), q.message());
    }

    @Test
    void theNeedsSyncMessageSaysWhatEachChoiceDoesAndNoLongerGuessesTheState() {
        String message = ArchiveSyncPrompt.message("alpha");
        assertTrue(message.startsWith("\"alpha\" has delta specs that a sync would apply to the main specs.\n\n"), message);
        assertTrue(message.contains("Sync and Archive merges them into the main specs"), message);
        assertTrue(message.contains("Archive Without Syncing archives the change and leaves the main specs as they are"),
                message);
        assertFalse(message.contains("already merged"), "the plugin knows the state now: " + message);
    }

    @Test
    void aBlockedChangeOffersOnlyArchivingWithoutSyncing() {
        List<ArchiveSyncPromptTestSupport.Asked> asked = new ArrayList<>();
        assertEquals(Boolean.FALSE, ask(blocked(1), 0, asked).getFirst());
        assertNull(ask(blocked(1), 1, asked).getFirst());
        assertNull(ask(blocked(1), -1, asked).getFirst());
        ArchiveSyncPromptTestSupport.Asked q = asked.getFirst();
        assertEquals("Sync Blocked", q.title());
        assertEquals(List.of("Archive Without Syncing", "Cancel"), q.buttons());
        assertEquals(1, q.defaultButton(), "Cancel is the default: the only way on leaves the specs unmerged");
        for (int i = -1; i <= 2; i++) {
            assertNotEquals(Boolean.TRUE, ArchiveSyncPrompt.question("alpha", blocked(1)).answer(i), "no way to sync");
        }
        assertTrue(q.message().startsWith("Can't sync \"alpha\" into the main specs:\n\n• cap1: only ADDED "
                + "requirements can create a new main spec"), q.message());
        assertTrue(q.message().endsWith("To sync, fix the delta specs, then archive again."), q.message());
    }

    @Test
    void manyBlockedCapabilitiesAreCappedSoTheButtonsStayOnScreen() {
        String message = ArchiveSyncPrompt.blockedMessage("alpha", blocked(7).blocked());
        assertTrue(message.contains("• cap5:") && !message.contains("cap6"), message);
        assertTrue(message.contains("\nand 2 more\n"), message);
        assertFalse(ArchiveSyncPrompt.blockedMessage("alpha", blocked(5).blocked()).contains("more"));
    }

    @Test
    void anAlreadySyncedChangeOffersArchiveNowOrSyncAnyway() {
        List<ArchiveSyncPromptTestSupport.Asked> asked = new ArrayList<>();
        assertEquals(Boolean.FALSE, ask(SYNCED, 0, asked).getFirst(), "Archive Now archives without syncing");
        assertEquals(Boolean.TRUE, ask(SYNCED, 1, asked).getFirst(), "Sync Anyway syncs");
        assertNull(ask(SYNCED, 2, asked).getFirst());
        assertNull(ask(SYNCED, -1, asked).getFirst());
        ArchiveSyncPromptTestSupport.Asked q = asked.getFirst();
        assertEquals("Specs Already Synced", q.title());
        assertEquals(List.of("Archive Now", "Sync Anyway", "Cancel"), q.buttons());
        assertEquals(0, q.defaultButton());
        assertTrue(q.message().contains("a sync would change no main spec: there is nothing to apply"), q.message());
        assertTrue(q.message().contains("Archive Now archives the change without syncing, with the same result."));
    }

    @Test
    void aSyncOpenSpecWouldRefuseSaysWhyAndKeepsTheAlreadyMergedHint() {
        SyncAssessment refused = new SyncAssessment(SyncAssessment.State.NEEDS_SYNC, List.of(), List.of(),
                List.of("demo ADDED failed for header \"### Requirement: New\" - already exists"));
        ArchiveSyncPrompt.Question q = ArchiveSyncPrompt.question("alpha", refused);
        assertEquals(List.of("Sync and Archive", "Archive Without Syncing", "Cancel"), q.buttons());
        assertTrue(q.message().startsWith("\"alpha\" has delta specs, but OpenSpec would refuse to sync them as they "
                + "stand:\n\ndemo ADDED failed"), q.message());
        assertTrue(q.message().contains("Choose it if you have already merged these deltas"), q.message());
        assertFalse(q.message().contains("that a sync would apply"), q.message());
    }

    @Test
    void aChangeWithoutDeltaSpecsIsArchivedWithoutAsking() {
        ArchiveSyncPromptTestSupport.answer(null, a -> {
            throw new AssertionError("no question");
        });
        assertEquals(Boolean.TRUE, ArchiveSyncPrompt.choose(null, "alpha", false));
        assertEquals(Boolean.TRUE, ArchiveSyncPrompt.choose(null, "alpha", false, blocked(1)));
    }

    @Test
    void retiringSpecsAreNamedWhenTheChangeNeedsSyncing() {
        SyncAssessment retiring = new SyncAssessment(SyncAssessment.State.NEEDS_SYNC, List.of(), List.of("foo"));
        assertTrue(ArchiveSyncPrompt.question("alpha", retiring).message().contains("also deletes spec file(s): specs/foo/spec.md"));
    }
}
