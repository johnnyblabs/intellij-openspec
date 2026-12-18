package com.johnnyblabs.openspec.toolwindow;

import com.intellij.openapi.util.Disposer;
import com.intellij.testFramework.PlatformTestUtil;
import com.johnnyblabs.openspec.integration.OpenSpecIntegrationTestBase;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;

import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Disposing the tool-window panel must stop the workflow panel's artifact watcher, even when the panel was never shown.
 * The watcher's Swing timers used to stop only in {@code removeNotify}, which a headless panel never gets, so a test that
 * delivered a generation left them running and a later test failed the platform's "Not disposed javax.swing.Timer" check.
 */
public class WorkflowPanelDisposalTest extends OpenSpecIntegrationTestBase {

    public void testDisposingToolWindowPanelStopsTheArtifactWatcher() throws Exception {
        CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        Path changeDir = Files.createTempDirectory("watcher-disposal");
        DefaultTreeModel model = new DefaultTreeModel(new DefaultMutableTreeNode("OpenSpec"));
        OpenSpecToolWindowPanel panel = new OpenSpecToolWindowPanel(getProject(), () -> model);
        Disposer.register(getTestRootDisposable(), panel);
        // Let the panel's first async load finish, as the other panel tests do: disposing mid-load trips its Alarm.
        long end = System.currentTimeMillis() + 10_000;
        while (panel.treeModelForTest() != model && System.currentTimeMillis() < end) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(20);
        }
        assertSame("precondition: the panel loaded its tree", model, panel.treeModelForTest());
        WorkflowActionPanel workflowPanel = panel.workflowPanelForTest();
        try {
            workflowPanel.startFileWatcherForTest(changeDir.toString(), "proposal.md");
            assertTrue("precondition: generating starts the watcher", workflowPanel.hasRunningWatcherForTest());

            Disposer.dispose(panel);

            assertFalse("disposing the tool-window panel must stop the watcher's timers",
                    workflowPanel.hasRunningWatcherForTest());
        } finally {
            // Never leak the timers into the next test, even when the assertion above fails.
            workflowPanel.disposeForTest();
        }
    }

    /**
     * Apply's task watcher finds its tracked file off the EDT and starts afterwards. If another watcher starts meanwhile
     * (a generation, or a switch to another change), the late one must not replace it; uncontested, it starts.
     */
    public void testALateTaskWatcherDoesntReplaceANewerOne() throws Exception {
        CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        Path first = Files.createTempDirectory("task-watcher-first");
        Path second = Files.createTempDirectory("task-watcher-second");
        WorkflowActionPanel workflowPanel = new WorkflowActionPanel(getProject());
        try {
            workflowPanel.startTaskWatcherForTest("first", first.toString());
            workflowPanel.startFileWatcherForTest(second.toString(), "proposal.md");   // before the first's callback runs
            settle(workflowPanel);
            assertEquals(second + "|proposal.md", workflowPanel.runningWatcherForTest());

            workflowPanel.startTaskWatcherForTest("first", first.toString());
            settle(workflowPanel);
            assertEquals("uncontested, the task watcher starts on the tracked file",
                    first + "|tasks.md", workflowPanel.runningWatcherForTest());
        } finally {
            workflowPanel.disposeForTest();
        }
    }

    private static void settle(WorkflowActionPanel panel) throws InterruptedException {
        long end = System.currentTimeMillis() + 10_000;
        do {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(20);
        } while (!panel.idleForTest() && System.currentTimeMillis() < end);
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
    }
}
