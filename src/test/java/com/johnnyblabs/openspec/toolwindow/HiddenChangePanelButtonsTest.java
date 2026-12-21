package com.johnnyblabs.openspec.toolwindow;

import com.intellij.notification.Notification;
import com.intellij.notification.Notifications;
import com.intellij.openapi.util.Disposer;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.ServiceContainerUtil;
import com.johnnyblabs.openspec.integration.OpenSpecIntegrationTestBase;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.services.ChangeService;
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
        end = System.currentTimeMillis() + 10_000;
        do {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(20);
        } while (!workflowPanel.idleForTest() && System.currentTimeMillis() < end);
        assertTrue("sanity: the panel settled", workflowPanel.idleForTest());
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
