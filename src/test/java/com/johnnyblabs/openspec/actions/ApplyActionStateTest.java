package com.johnnyblabs.openspec.actions;

import com.intellij.notification.Notification;
import com.intellij.notification.Notifications;
import com.intellij.openapi.util.Disposer;
import com.intellij.testFramework.PlatformTestUtil;
import com.johnnyblabs.openspec.integration.OpenSpecIntegrationTestBase;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.services.AiToolRegistry;
import com.johnnyblabs.openspec.services.ArtifactOrchestrationService;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import com.johnnyblabs.openspec.services.WorkflowInvocation;
import com.johnnyblabs.openspec.util.CliFixtures;
import com.johnnyblabs.openspec.util.CliRunner;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

/**
 * The Apply action follows the apply state the CLI reports (captured in {@code 2.3.0/lifecycle-apply/}): it hands off
 * at all-done when the apply workflow is there, so the agent handles {@code change.apply.completed}; says the change
 * can be archived when it isn't; stops on a blocked change; and delivers a schema without task tracking.
 */
public class ApplyActionStateTest extends OpenSpecIntegrationTestBase {

    private final List<String> delivered = new CopyOnWriteArrayList<>();
    private final List<String> notices = new CopyOnWriteArrayList<>();
    private final List<List<String>> runs = new CopyOnWriteArrayList<>();

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), "2.3.0");
        ArtifactOrchestrationService orchestration = getProject().getService(ArtifactOrchestrationService.class);
        orchestration.setStatusCliForTest((p, args) -> new CliRunner.CliResult(1, "", "no status in this test"));
        Disposer.register(getTestRootDisposable(), () -> {
            orchestration.setStatusCliForTest(null);
            orchestration.invalidateAllCaches();
        });
        getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(Notifications.TOPIC, new Notifications() {
            @Override
            public void notify(@NotNull Notification n) {
                notices.add(n.getContent());
            }
        });
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            OpenSpecApplyAction.setForTest(null, null, null);
        } finally {
            super.tearDown();
        }
    }

    private void apply(String capture, boolean workflowThere) throws Exception {
        String base = "2.3.0/lifecycle-apply/" + capture + "/instructions-apply";
        OpenSpecApplyAction.setForTest((p, args) -> {
                    runs.add(args.requested());
                    return new CliRunner.CliResult(0, CliFixtures.text(base + ".json"), "");
                },
                p -> workflowThere ? new WorkflowInvocation.Found(AiToolRegistry.byName("Claude Code"),
                        "/openspec-apply-change") : null,
                (p, name) -> delivered.add(name));
        new OpenSpecApplyAction().applyForTest(getProject(), new Change("demo", "/nowhere/openspec/changes/demo"));
        waitFor(() -> !delivered.isEmpty() || !notices.isEmpty());
    }

    private static void waitFor(BooleanSupplier done) throws InterruptedException {
        long end = System.currentTimeMillis() + 10_000;
        while (!done.getAsBoolean() && System.currentTimeMillis() < end) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(20);
        }
    }

    public void testAllDoneWithTheWorkflowHandsOff() throws Exception {
        apply("all-done", true);
        assertEquals(List.of("demo"), delivered);
        assertTrue(notices.isEmpty());
        assertTrue(runs.get(0).containsAll(List.of("instructions", "apply", "--change", "demo", "--json")));
    }

    public void testAllDoneWithoutTheWorkflowSaysItCanBeArchived() throws Exception {
        apply("all-done", false);
        assertTrue(delivered.isEmpty());
        assertEquals(List.of("All tasks complete for \"demo\". Consider archiving."), notices);
    }

    public void testATrackedFileOtherThanTasksMdIsTheClisCall() throws Exception {
        apply("custom-tracks-all-done", true);
        assertEquals(List.of("demo"), delivered);
    }

    public void testASpecDrivenChangeWithoutTasksIsBlocked() throws Exception {
        apply("requires-missing", true);
        assertTrue(delivered.isEmpty());
        assertEquals(List.of("Finish tasks for \"demo\" first."), notices);
    }

    public void testATrackedFileWithNoTaskIsBlocked() throws Exception {
        apply("tasks-no-checkbox", true);
        assertTrue(delivered.isEmpty());
        assertTrue(notices.toString(), notices.getFirst().startsWith("No tasks found for \"demo\""));
    }

    public void testASchemaWithoutTaskTrackingIsDelivered() throws Exception {
        apply("no-tracks", false);
        assertEquals(List.of("demo"), delivered);
    }

    public void testAReadyChangeIsDelivered() throws Exception {
        apply("ready", false);
        assertEquals(List.of("demo"), delivered);
    }
}
