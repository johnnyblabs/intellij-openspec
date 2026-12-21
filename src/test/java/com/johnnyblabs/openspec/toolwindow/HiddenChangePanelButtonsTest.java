package com.johnnyblabs.openspec.toolwindow;

import com.intellij.notification.Notification;
import com.intellij.notification.Notifications;
import com.intellij.openapi.util.Disposer;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.ServiceContainerUtil;
import com.johnnyblabs.openspec.integration.OpenSpecIntegrationTestBase;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.services.ArtifactOrchestrationService;
import com.johnnyblabs.openspec.services.ChangeService;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import org.jetbrains.annotations.NotNull;

import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import java.util.ArrayList;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * With the hidden {@code .draft} selected, the workflow panel's Apply and Verify buttons say why and run nothing:
 * OpenSpec's {@code status} and {@code instructions} refuse its name on every release ({@code change-discovery}
 * captures). Its Continue and Revise buttons go through the actions, which refuse it the same way.
 */
public class HiddenChangePanelButtonsTest extends OpenSpecIntegrationTestBase {

    private static final String HIDDEN = ".draft";
    private final List<Notification> raised = new ArrayList<>();
    private WorkflowActionPanel workflowPanel;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        ChangeService changes = mock(ChangeService.class);
        when(changes.getActiveChanges()).thenReturn(List.of(new Change(HIDDEN, "/tmp/" + HIDDEN),
                new Change("add-visible", "/tmp/add-visible")));
        ServiceContainerUtil.replaceService(getProject(), ChangeService.class, changes, getTestRootDisposable());
        // The panel asks status about .draft and gets the CLI's captured refusal, as a real project would.
        com.google.gson.JsonObject refusal = com.google.gson.JsonParser.parseString(
                PanelStatusTestSupport.fixture("2.4.1/change-discovery/cases.json")).getAsJsonObject()
                .getAsJsonObject("cases").getAsJsonObject("mixed").getAsJsonObject("runs").getAsJsonObject("statusDraft");
        ArtifactOrchestrationService orchestration = getProject().getService(ArtifactOrchestrationService.class);
        orchestration.setStatusCliForTest((p, cliArgs) -> new CliRunner.CliResult(refusal.get("exit").getAsInt(),
                refusal.get("stdout").getAsString(), refusal.get("stderr").getAsString()));
        Disposer.register(getTestRootDisposable(), () -> {
            orchestration.setStatusCliForTest(null);
            orchestration.invalidateAllCaches();
        });
        DefaultTreeModel model = new DefaultTreeModel(new DefaultMutableTreeNode("OpenSpec"));
        OpenSpecToolWindowPanel panel = new OpenSpecToolWindowPanel(getProject(), () -> model);
        Disposer.register(getTestRootDisposable(), panel);
        long end = System.currentTimeMillis() + 10_000;
        while (panel.treeModelForTest() != model && System.currentTimeMillis() < end) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(20);
        }
        workflowPanel = panel.workflowPanelForTest();
        workflowPanel.setActiveChange(HIDDEN);
        PanelStatusTestSupport.awaitIdle(workflowPanel);
        assertTrue("sanity: the panel settled", workflowPanel.idleForTest());
        assertEquals("sanity: the CLI's refusal keeps .draft selected", HIDDEN, workflowPanel.activeChangeForTest());
        assertNotNull(orchestration.statusError(HIDDEN));
        raised.clear();
        getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(Notifications.TOPIC, new Notifications() {
            @Override
            public void notify(@NotNull Notification notification) {
                raised.add(notification);
            }
        });
    }

    private void assertRefused(String title) {
        assertEquals(HIDDEN, workflowPanel.activeChangeForTest());
        assertEquals(1, raised.size());
        assertEquals(title, raised.getFirst().getTitle());
        assertEquals(ChangeService.hiddenChangeRefused(HIDDEN), raised.getFirst().getContent());
        assertTrue("nothing started in the background", workflowPanel.idleForTest());
        assertNull("no prompt handed off", workflowPanel.lastPromptForTest());
    }

    public void testApplyRefusesTheHiddenChange() {
        workflowPanel.applyForTest();
        assertRefused("Apply");
    }

    public void testVerifyRefusesTheHiddenChange() {
        workflowPanel.verifyForTest();
        assertRefused("Verify");
        assertFalse("Verify didn't start", workflowPanel.verifyStatusTextForTest().startsWith("Verifying"));
    }
}
