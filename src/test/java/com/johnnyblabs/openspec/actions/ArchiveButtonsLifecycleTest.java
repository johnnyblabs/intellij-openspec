package com.johnnyblabs.openspec.actions;

import com.johnnyblabs.openspec.ai.DeliveryMode;
import com.johnnyblabs.openspec.integration.OpenSpecIntegrationTestBase;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.services.AiToolRegistry;
import com.johnnyblabs.openspec.services.ArchiveDispatch;
import com.johnnyblabs.openspec.services.ChangeService;
import com.johnnyblabs.openspec.services.LifecycleGate;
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
                new OpenSpecArchiveAction().archiveChange(getProject(), changes, target, false, List.of(), lifecycle));
    }

    public void testVerifysArchive() {
        ChangeService changes = getProject().getService(ChangeService.class);
        eachAnswer((target, lifecycle) ->
                new OpenSpecVerifyAction().archiveChange(getProject(), changes, target, false, List.of(), lifecycle));
    }
}
