package com.johnnyblabs.openspec.actions;

import com.johnnyblabs.openspec.ai.DeliveryMode;
import com.johnnyblabs.openspec.integration.OpenSpecIntegrationTestBase;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.services.AiToolRegistry;
import com.johnnyblabs.openspec.services.ArchiveDispatch;
import com.johnnyblabs.openspec.services.ChangeService;
import com.johnnyblabs.openspec.services.LifecycleGate;
import com.johnnyblabs.openspec.services.SyncAssessment;
import com.johnnyblabs.openspec.dialogs.ArchiveSyncPromptTestSupport;
import com.johnnyblabs.openspec.services.WorkflowInvocation;
import com.johnnyblabs.openspec.util.LifecycleActions;
import com.johnnyblabs.openspec.util.LifecycleBypass;

import java.util.ArrayList;
import java.util.List;

/**
 * The Archive action's and Verify's Archive run the lifecycle gate before archiving: Cancel and a handoff archive
 * nothing, and going ahead archives exactly as before. (The panel's Archive is in {@code ProposeRunPanelTest}.)
 */
public class ArchiveButtonsLifecycleTest extends OpenSpecIntegrationTestBase {

    private final List<String> started = new ArrayList<>();
    private final List<String> handedOff = new ArrayList<>();

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        ArchiveDispatch.setStarterForTest((p, change, sync, done, error) -> started.add(change.getName() + " sync=" + sync));
        LifecycleGate.setHandoffForTest((p, prepared, args) -> handedOff.add(prepared.flow().skill() + " " + args));
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            ArchiveDispatch.setStarterForTest(null);
            LifecycleGate.setChooserForTest(null);
            LifecycleGate.setHandoffForTest(null);
            ArchiveSyncPromptTestSupport.answer(null, null);
        } finally {
            super.tearDown();
        }
    }

    private static LifecycleGate.Prepared configured() {
        LifecycleBypass.Skipped skipped = new LifecycleBypass.Skipped(List.of(new LifecycleBypass.Entry(
                "change.archive.before", new LifecycleActions.Action("v", "auto", "Validate strictly", null, "Do it."))));
        return new LifecycleGate.Prepared(LifecycleGate.Flow.ARCHIVE, skipped,
                new WorkflowInvocation.Found(AiToolRegistry.byName("Claude Code"), "/openspec-archive-change"),
                DeliveryMode.CLIPBOARD);
    }

    private static void answers(LifecycleGate.Choice choice) {
        LifecycleGate.setChooserForTest((p, parent, prepared) -> choice);
    }

    private interface Button {
        void archive(Change target, LifecycleGate.Prepared lifecycle);
    }

    private void eachAnswer(Button button) {
        Change target = new Change("demo", "/nowhere/openspec/changes/demo");
        answers(LifecycleGate.Choice.CANCEL);
        button.archive(target, configured());
        assertEquals("Cancel archives nothing", List.of(), started);

        answers(LifecycleGate.Choice.HANDOFF);
        button.archive(target, configured());
        assertEquals("a handoff archives nothing", List.of(), started);
        assertEquals(List.of("openspec-archive-change demo"), handedOff);

        answers(LifecycleGate.Choice.CONTINUE);
        button.archive(target, configured());
        assertEquals("Archive Here archives as before", List.of("demo sync=true"), started);

        started.clear();
        answers(LifecycleGate.Choice.CANCEL);
        button.archive(target, new LifecycleGate.Prepared(LifecycleGate.Flow.ARCHIVE, new LifecycleBypass.None(), null,
                DeliveryMode.CLIPBOARD));
        assertEquals("nothing configured: no question, archived", List.of("demo sync=true"), started);
    }

    public void testTheArchiveAction() {
        ChangeService changes = getProject().getService(ChangeService.class);
        eachAnswer((target, lifecycle) ->
                new OpenSpecArchiveAction().archiveChange(getProject(), changes, target, false, SyncAssessment.NONE, lifecycle));
    }

    public void testVerifysArchive() {
        ChangeService changes = getProject().getService(ChangeService.class);
        eachAnswer((target, lifecycle) ->
                new OpenSpecVerifyAction().archiveChange(getProject(), changes, target, false, SyncAssessment.NONE, lifecycle));
    }

    private interface SyncedButton {
        void archive(Change target, SyncAssessment state);
    }

    /**
     * Each button asks the question its sync state calls for and archives as the chosen button says: a blocked change
     * offers no sync, and an already-synced change's Archive Now archives without one.
     */
    private void eachSyncState(SyncedButton button) {
        Change target = new Change("demo", "/nowhere/openspec/changes/demo");
        List<ArchiveSyncPromptTestSupport.Asked> asked = new ArrayList<>();
        SyncAssessment blocked = new SyncAssessment(SyncAssessment.State.BLOCKED,
                List.of(new SyncAssessment.Blocked("newcap", "only ADDED requirements can create a new main spec")), List.of());
        ArchiveSyncPromptTestSupport.answer(asked, a -> a.buttons().indexOf("Archive Without Syncing"));
        button.archive(target, blocked);
        assertEquals(List.of("Archive Without Syncing", "Cancel"), asked.getFirst().buttons());
        assertEquals("demo sync=false", started.getLast());

        asked.clear();
        started.clear();
        ArchiveSyncPromptTestSupport.answer(asked, a -> a.buttons().indexOf("Archive Now"));
        button.archive(target, new SyncAssessment(SyncAssessment.State.ALREADY_SYNCED, List.of(), List.of()));
        assertEquals(List.of("Archive Now", "Sync Anyway", "Cancel"), asked.getFirst().buttons());
        assertEquals(List.of("demo sync=false"), started);

        started.clear();
        ArchiveSyncPromptTestSupport.answer(asked, a -> a.buttons().indexOf("Sync Anyway"));
        button.archive(target, new SyncAssessment(SyncAssessment.State.ALREADY_SYNCED, List.of(), List.of()));
        assertEquals(List.of("demo sync=true"), started);
    }

    public void testTheArchiveActionFollowsTheSyncState() {
        answers(LifecycleGate.Choice.CONTINUE);
        ChangeService changes = getProject().getService(ChangeService.class);
        eachSyncState((target, state) -> new OpenSpecArchiveAction().archiveChange(getProject(), changes, target, true,
                state, configured()));
    }

    public void testVerifysArchiveFollowsTheSyncState() {
        answers(LifecycleGate.Choice.CONTINUE);
        ChangeService changes = getProject().getService(ChangeService.class);
        eachSyncState((target, state) -> new OpenSpecVerifyAction().archiveChange(getProject(), changes, target, true,
                state, configured()));
    }

    /**
     * Archive's registered description says syncing is optional. Its opening is the CLI's own (`archive --help` of
     * 2.3.0, captured), up to where the command promises the spec update the action leaves to the sync prompt.
     */
    public void testArchiveDescriptionSaysSyncingIsOptional() throws Exception {
        String help = java.nio.file.Files.readString(com.johnnyblabs.openspec.util.FixtureVersions.CLI
                .resolve("2.3.0/help/archive.txt"));
        String summary = help.lines().filter(l -> l.startsWith("Archive ")).findFirst().orElseThrow();
        int promise = summary.indexOf(" and update main specs");
        assertTrue("capture precondition: the command promises the spec update: " + summary, promise > 0);
        String commandOpening = summary.substring(0, promise);
        assertTrue("capture precondition: 2.3 notes the merge's maintenance mode", help.contains("maintenance mode"));

        String description = com.intellij.openapi.actionSystem.ActionManager.getInstance().getAction("OpenSpec.Archive")
                .getTemplatePresentation().getDescription();
        assertTrue(description, description.startsWith(commandOpening + ","));
        assertTrue(description, description.contains("optionally syncing"));
        assertFalse(description, description.contains("update main specs"));
    }
}
