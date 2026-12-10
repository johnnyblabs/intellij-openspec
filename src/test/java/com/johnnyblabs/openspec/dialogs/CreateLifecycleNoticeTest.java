package com.johnnyblabs.openspec.dialogs;

import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.util.Disposer;
import com.johnnyblabs.openspec.integration.OpenSpecIntegrationTestBase;
import com.johnnyblabs.openspec.services.AiToolRegistry;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import com.johnnyblabs.openspec.services.LifecycleGate;
import com.johnnyblabs.openspec.services.WorkflowInvocation;
import com.johnnyblabs.openspec.util.CliFixtures;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.LifecycleActions;

import java.util.ArrayList;
import java.util.List;

/**
 * New Change and Propose (Direct API) create the change themselves, which runs OpenSpec directly and so no lifecycle
 * actions: with create actions configured, their OK asks first, over the still-open dialog. The reads come from the
 * 2.3.0 captures.
 */
public class CreateLifecycleNoticeTest extends OpenSpecIntegrationTestBase {

    private final List<String> events = new ArrayList<>();

    @Override
    protected void tearDown() throws Exception {
        try {
            LifecycleGate.setReaderForTest(null);
            LifecycleGate.setChooserForTest(null);
            LifecycleGate.setHandoffForTest(null);
            LifecycleGate.setFinderForTest(null);
        } finally {
            super.tearDown();
        }
    }

    private void configured(String capture, LifecycleGate.Choice choice) {
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), "2.3.0");
        String base = "2.3.0/lifecycle/" + capture + "/lifecycle-actions";
        LifecycleGate.setReaderForTest(p -> {
            events.add("read");
            return LifecycleActions.read(new CliRunner.CliResult(Integer.parseInt(CliFixtures.text(base + ".exit").strip()),
                    CliFixtures.text(base + ".json"), ""));
        });
        LifecycleGate.setFinderForTest((p, flow) ->
                new WorkflowInvocation.Found(AiToolRegistry.byName("Claude Code"), "/" + flow.skill()));
        LifecycleGate.setChooserForTest((p, parent, prepared) -> {
            events.add("notice " + prepared.flow());
            return choice;
        });
        LifecycleGate.setHandoffForTest((p, prepared, args) -> events.add("handoff " + prepared.flow().skill() + " " + args));
    }

    private NewChangeDialog newChange() {
        NewChangeDialog dialog = new NewChangeDialog(getProject());
        Disposer.register(getTestRootDisposable(), dialog.getDisposable());
        dialog.fillForTest("add-export");
        return dialog;
    }

    private ProposeChangeDialog propose(boolean directApi) {
        ProposeChangeDialog dialog = new ProposeChangeDialog(getProject(), directApi, "Propose", "mode");
        Disposer.register(getTestRootDisposable(), dialog.getDisposable());
        dialog.fillForTest("Add CSV export.", "add-export");
        return dialog;
    }

    public void testNewChangeContinueCreatesAsBefore() {
        configured("create-only", LifecycleGate.Choice.CONTINUE);
        NewChangeDialog dialog = newChange();
        dialog.clickOkForTest();
        assertEquals(List.of("read", "notice NEW_CHANGE"), events);
        assertEquals(DialogWrapper.OK_EXIT_CODE, dialog.getExitCode());
    }

    public void testNewChangeCancelKeepsTheDialogOpenWithWhatWasTyped() {
        configured("create-only", LifecycleGate.Choice.CANCEL);
        NewChangeDialog dialog = newChange();
        dialog.clickOkForTest();
        assertFalse(dialog.isDisposed());
        assertFalse(dialog.isOK());
        assertEquals("add-export", dialog.getChangeName());
    }

    public void testNewChangeHandoffClosesWithoutCreating() {
        configured("create-only", LifecycleGate.Choice.HANDOFF);
        NewChangeDialog dialog = newChange();
        dialog.clickOkForTest();
        assertEquals(List.of("read", "notice NEW_CHANGE", "handoff openspec-new-change add-export"), events);
        assertEquals("the action creates only on OK", DialogWrapper.CANCEL_EXIT_CODE, dialog.getExitCode());
        assertTrue(dialog.isDisposed());
    }

    public void testNoCreateActionsMeansNoNotice() {
        configured("archive-only", LifecycleGate.Choice.CANCEL);
        NewChangeDialog dialog = newChange();
        dialog.clickOkForTest();
        assertEquals(List.of("read"), events);
        assertEquals(DialogWrapper.OK_EXIT_CODE, dialog.getExitCode());
    }

    public void testProposeWithDirectApiHandsOffToTheProposeWorkflowWithTheDescription() {
        configured("create-only", LifecycleGate.Choice.HANDOFF);
        ProposeChangeDialog dialog = propose(true);
        dialog.clickOkForTest();
        assertEquals(List.of("read", "notice PROPOSE", "handoff openspec-propose Add CSV export. (change name: add-export)"),
                events);
        assertTrue("the dialog closes", dialog.isDisposed());
        assertFalse(dialog.isOK());
    }

    public void testProposeWithDirectApiContinueAndCancel() {
        configured("create-only", LifecycleGate.Choice.CONTINUE);
        ProposeChangeDialog ok = propose(true);
        ok.clickOkForTest();
        assertEquals(DialogWrapper.OK_EXIT_CODE, ok.getExitCode());

        configured("create-only", LifecycleGate.Choice.CANCEL);
        ProposeChangeDialog cancelled = propose(true);
        cancelled.clickOkForTest();
        assertFalse(cancelled.isDisposed());
        assertEquals("Add CSV export.", cancelled.getDescription());
    }

    public void testAProposeHandoffDialogNeverAsks() {
        configured("create-only", LifecycleGate.Choice.CANCEL);
        ProposeChangeDialog dialog = propose(false);
        dialog.clickOkForTest();
        assertEquals("the agent's propose workflow creates the change and handles the actions", List.of(), events);
        assertEquals(DialogWrapper.OK_EXIT_CODE, dialog.getExitCode());
    }
}
