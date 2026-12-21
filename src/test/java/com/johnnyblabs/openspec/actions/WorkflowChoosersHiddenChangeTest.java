package com.johnnyblabs.openspec.actions;

import com.intellij.notification.Notification;
import com.intellij.notification.Notifications;
import com.intellij.openapi.actionSystem.ActionManager;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.actionSystem.impl.SimpleDataContext;
import com.intellij.testFramework.TestActionEvent;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.johnnyblabs.openspec.services.ChangeService;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Apply, Continue and Verify, from the OpenSpec menu, don't offer a hidden change ({@code .draft}): OpenSpec's
 * {@code status} and {@code instructions} refuse its name on every release ({@code change-discovery/cases.json},
 * replayed by {@code ChangeDiscoveryContractTest}, which also shows {@code add-visible} accepted). With only a hidden
 * change, or started on one, each says why, and never runs on another change instead.
 */
public class WorkflowChoosersHiddenChangeTest extends BasePlatformTestCase {

    private final List<Notification> raised = new ArrayList<>();

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.addFileToProject("openspec/config.yaml", "schema: spec-driven\n");
        myFixture.addFileToProject("openspec/changes/.draft/proposal.md", "## Why\n\nDraft.\n");
        raised.clear();
        getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(Notifications.TOPIC, new Notifications() {
            @Override
            public void notify(@NotNull Notification notification) {
                raised.add(notification);
            }
        });
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            ChangePicker.setChooserForTest(null);
        } catch (Throwable e) {
            addSuppressedException(e);
        } finally {
            super.tearDown();
        }
    }

    private void perform(String actionId, String launchedFor) {
        AnAction action = ActionManager.getInstance().getAction(actionId);
        SimpleDataContext.Builder data = SimpleDataContext.builder().add(CommonDataKeys.PROJECT, getProject());
        if (launchedFor != null) data.add(OpenSpecDataKeys.CHANGE_NAME, launchedFor);
        action.actionPerformed(TestActionEvent.createTestEvent(action, data.build()));
    }

    private String run(String actionId) {
        perform(actionId, null);
        assertFalse(actionId + " said something", raised.isEmpty());
        return raised.getLast().getContent();
    }

    /** What the action's chooser offers with {@code .draft} beside two visible changes; nothing is chosen. */
    private List<String> offered(String actionId) {
        myFixture.addFileToProject("openspec/changes/add-visible/proposal.md", "## Why\n\nVisible.\n");
        myFixture.addFileToProject("openspec/changes/no-proposal/tasks.md", "- [ ] 1.1 Task\n");
        List<List<String>> asked = new ArrayList<>();
        ChangePicker.setChooserForTest((changes, where, title, onChosen) -> asked.add(changes));
        perform(actionId, null);
        assertEquals(actionId + " asked once", 1, asked.size());
        return asked.getFirst();
    }

    public void testApplyOffersOnlyTheVisibleChanges() {
        assertEquals(List.of("add-visible", "no-proposal"), offered("OpenSpec.Apply"));
    }

    public void testContinueOffersOnlyTheVisibleChanges() {
        assertEquals(List.of("add-visible", "no-proposal"), offered("OpenSpec.Continue"));
    }

    public void testVerifyOffersOnlyTheVisibleChanges() {
        assertEquals(List.of("add-visible", "no-proposal"), offered("OpenSpec.Verify"));
    }

    /** Started on {@code .draft} beside one visible change: the reason, and no fallback to the visible one. */
    private void assertLaunchedHiddenRefused(String actionId, String title) {
        myFixture.addFileToProject("openspec/changes/add-visible/proposal.md", "## Why\n\nVisible.\n");
        List<List<String>> asked = new ArrayList<>();
        ChangePicker.setChooserForTest((changes, where, t, onChosen) -> asked.add(changes));
        perform(actionId, ".draft");
        assertEquals(1, raised.size());
        assertEquals(title, raised.getFirst().getTitle());
        assertEquals(ChangeService.hiddenChangeRefused(".draft"), raised.getFirst().getContent());
        assertTrue("nothing asked", asked.isEmpty());
    }

    public void testApplyStartedOnTheHiddenChangeSaysWhy() {
        assertLaunchedHiddenRefused("OpenSpec.Apply", "Apply");
    }

    public void testContinueStartedOnTheHiddenChangeSaysWhy() {
        assertLaunchedHiddenRefused("OpenSpec.Continue", "Continue");
    }

    public void testVerifyStartedOnTheHiddenChangeSaysWhy() {
        assertLaunchedHiddenRefused("OpenSpec.Verify", "Verify");
    }

    private static String why(String none) {
        return none + " " + ChangeService.hiddenChangeRefused(".draft");
    }

    public void testApplySaysWhyTheHiddenChangeIsntOffered() {
        assertEquals(why("No active changes to apply."), run("OpenSpec.Apply"));
    }

    public void testVerifySaysWhyTheHiddenChangeIsntOffered() {
        assertEquals(why("Create a change first to verify."), run("OpenSpec.Verify"));
    }

    public void testContinueSaysWhyTheHiddenChangeIsntOffered() {
        String hint = OpenSpecContinueAction.noChangeHint(getProject());
        assertEquals(why(hint.endsWith(".") ? hint : hint + "."), run("OpenSpec.Continue"));
    }
}
