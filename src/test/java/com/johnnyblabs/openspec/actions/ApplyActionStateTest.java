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
import com.johnnyblabs.openspec.services.LifecycleGate;
import com.johnnyblabs.openspec.services.MissingWorkflow;
import com.johnnyblabs.openspec.services.WorkflowInvocation;
import com.johnnyblabs.openspec.util.CliFixtures;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.LifecycleActions;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

/**
 * The Apply action follows the apply state the CLI reports (captured in {@code 2.3.0/lifecycle-apply/}), and with no
 * CLI, or an answer it can't read, the change's {@code tasks.md}.
 */
public class ApplyActionStateTest extends OpenSpecIntegrationTestBase {

    private final List<String> delivered = new CopyOnWriteArrayList<>();
    private final List<String> handedOff = new CopyOnWriteArrayList<>();
    private final List<String> notices = new CopyOnWriteArrayList<>();
    private final List<com.intellij.notification.NotificationType> types = new CopyOnWriteArrayList<>();
    private final List<List<String>> buttons = new CopyOnWriteArrayList<>();
    private final List<List<String>> runs = new CopyOnWriteArrayList<>();
    private Path changeDir;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        changeDir = Files.createTempDirectory("apply-state").resolve("demo");
        Files.createDirectories(changeDir);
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
                types.add(n.getType());
                buttons.add(n.getActions().stream().map(a -> a.getTemplatePresentation().getText()).toList());
            }
        });
        lifecycle("unconfigured");
        MissingWorkflow.setProfileSavedForTest(() -> profileSaved); // never the machine's real config
    }

    private boolean profileSaved = true;

    @Override
    protected void tearDown() throws Exception {
        try {
            OpenSpecApplyAction.setForTest(null, null, null);
            OpenSpecApplyAction.setHandoffForTest(null);
            LifecycleGate.setReaderForTest(null);
            MissingWorkflow.setProfileSavedForTest(null);
        } finally {
            super.tearDown();
        }
    }

    private static void lifecycle(String capture) {
        String base = "2.3.0/lifecycle/" + capture + "/lifecycle-actions";
        LifecycleGate.setReaderForTest(p -> LifecycleActions.read(new CliRunner.CliResult(
                Integer.parseInt(CliFixtures.text(base + ".exit").strip()), CliFixtures.text(base + ".json"), "")));
    }

    private void tasksMd(String text) throws Exception {
        Files.writeString(changeDir.resolve("tasks.md"), text);
    }

    private void apply(String capture, boolean workflowThere) throws Exception {
        String base = "2.3.0/lifecycle-apply/" + capture + "/instructions-apply";
        apply(() -> new CliRunner.CliResult(Integer.parseInt(CliFixtures.text(base + ".exit").strip()),
                CliFixtures.text(base + ".json"), ""), workflowThere);
    }

    private void apply(java.util.function.Supplier<CliRunner.CliResult> cli, boolean workflowThere) throws Exception {
        OpenSpecApplyAction.setForTest((p, args) -> {
                    runs.add(args.requested());
                    return cli.get();
                },
                p -> workflowThere ? new WorkflowInvocation.Found(AiToolRegistry.byName("Claude Code"),
                        "/openspec-apply-change") : null,
                (p, name) -> delivered.add(name));
        OpenSpecApplyAction.setHandoffForTest((p, name, found) -> handedOff.add(name + " " + found.invocation()));
        new OpenSpecApplyAction().applyForTest(getProject(), new Change("demo", changeDir.toString()));
        waitFor(() -> !delivered.isEmpty() || !notices.isEmpty() || !handedOff.isEmpty());
    }

    private static void waitFor(BooleanSupplier done) throws InterruptedException {
        long end = System.currentTimeMillis() + 10_000;
        while (!done.getAsBoolean() && System.currentTimeMillis() < end) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(20);
        }
    }

    public void testAllDoneWithCompletionActionsHandsOffToTheToolWithTheWorkflow() throws Exception {
        lifecycle("apply-completed-only");
        tasksMd("- [x] 1.1 Do it\n");
        apply("all-done", true);
        assertEquals(List.of("demo /openspec-apply-change"), handedOff);
        assertTrue("not through the panel, whose tool may differ", delivered.isEmpty());
        assertTrue(runs.getFirst().containsAll(List.of("instructions", "apply", "--change", "demo", "--json")));
    }

    public void testAllDoneWithoutCompletionActionsSaysItCanBeArchived() throws Exception {
        lifecycle("markup-instructions"); // apply.before only: nothing runs at all-done
        tasksMd("- [x] 1.1 Do it\n");
        apply("all-done", true);
        assertTrue(handedOff.isEmpty() && delivered.isEmpty());
        assertEquals(List.of("\"demo\": All tracked tasks are complete. Review or verify the change as appropriate before archiving."), notices);
        assertEquals(List.of(com.intellij.notification.NotificationType.INFORMATION), types);
    }

    public void testAllDoneWithoutTheWorkflowSaysItCanBeArchived() throws Exception {
        lifecycle("apply-completed-only");
        apply("all-done", false);
        assertEquals(List.of("\"demo\": All tracked tasks are complete. Review or verify the change as appropriate before archiving."), notices);
        assertEquals(List.of(com.intellij.notification.NotificationType.INFORMATION), types);
    }

    /** OpenSpec 2.3.0's own answer for a change whose tasks are done in a project whose lifecycle config it refuses. */
    private void applyWithRefusedConfig(String version, boolean workflowThere) throws Exception {
        String base = version + "/lifecycle/bad-mode/instructions-apply";
        apply(() -> new CliRunner.CliResult(Integer.parseInt(CliFixtures.text(base + ".exit").strip()),
                CliFixtures.text(base + ".json"), ""), workflowThere);
    }

    private void assertRefusedConfigWarning() {
        assertTrue("the agent would only report it and stop", handedOff.isEmpty() && delivered.isEmpty());
        assertEquals(notices.toString(), 1, notices.size());
        assertEquals(List.of(com.intellij.notification.NotificationType.WARNING), types);
        String notice = notices.getFirst();
        assertTrue(notice, notice.startsWith("\"demo\": All tracked tasks are complete."));
        assertTrue(notice, notice.contains("Lifecycle actions were not loaded. Your agent's OpenSpec 2.3 create, apply "
                + "and archive workflows stop until it's fixed."));
        assertTrue(notice, notice.contains("<br>\u2022 lifecycle.triggers[0].mode &#39;always&#39; is not supported")
                || notice.contains("<br>\u2022 lifecycle.triggers[0].mode 'always' is not supported"));
        assertTrue(notice, notice.contains("<br>Fix: Fix lifecycle: in /fixture/demo-project/openspec/config.yaml"));
    }

    public void testAllDoneWithARefusedConfigWarnsWithTheWorkflow() throws Exception {
        lifecycle("bad-mode");
        tasksMd("- [x] 1.1 Do it\n");
        applyWithRefusedConfig("2.3.0", true);
        assertRefusedConfigWarning();
    }

    public void testAllDoneWithARefusedConfigWarnsWithoutTheWorkflow() throws Exception {
        lifecycle("bad-mode");
        tasksMd("- [x] 1.1 Do it\n");
        applyWithRefusedConfig("2.3.0", false);
        assertRefusedConfigWarning();
    }

    /** The apply state's error decides, even if the lifecycle reader lists completion actions: the agent would stop. */
    public void testAnErrorInTheApplyStateNeverHandsOff() throws Exception {
        lifecycle("apply-completed-only");
        tasksMd("- [x] 1.1 Do it\n");
        applyWithRefusedConfig("2.3.0", true);
        assertRefusedConfigWarning();
    }

    public void testAllDoneOn2_2WithTheSameConfigKeepsThePlainNotice() throws Exception {
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), "2.2.0");
        tasksMd("- [x] 1.1 Do it\n");
        applyWithRefusedConfig("2.2.0", false);
        assertEquals(List.of("\"demo\": All tracked tasks are complete. Review or verify the change as appropriate before archiving."), notices);
        assertEquals(List.of(com.intellij.notification.NotificationType.INFORMATION), types);
    }

    public void testAReadySpecDrivenChangeGoesThroughThePanel() throws Exception {
        tasksMd("- [x] 1.1 One\n- [ ] 1.2 Two\n");
        apply("ready", true);
        assertEquals(List.of("demo"), delivered);
    }

    public void testATrackedFileOtherThanTasksMdHandsOffOrSaysItNeedsTheWorkflow() throws Exception {
        apply("custom-tracks-file", true);
        assertEquals(List.of("demo /openspec-apply-change"), handedOff);
    }

    public void testWithoutTasksMdOrAWorkflowItSaysTheWorkflowIsNeeded() throws Exception {
        apply("no-tracks", false);
        assertTrue(delivered.isEmpty());
        assertTrue(notices.toString(), notices.getFirst().contains("keeps its tasks outside tasks.md"));
        // The remedy for the cause follows: with the core profile saved, Update OpenSpec… adds apply.
        assertTrue(notices.toString(), notices.getFirst().endsWith("which this project doesn't have yet. "
                + "Update OpenSpec\u2026 adds it; then retry."));
        assertEquals("the remedy's button", List.of(List.of("Update OpenSpec…")), buttons);
    }

    public void testWithNoProfileSavedButNoSkillsInTheProjectUpdateStillAddsIt() throws Exception {
        // update's migration scans the project's own skills; with none, the default profile is generated.
        profileSaved = false;
        apply("no-tracks", false);
        assertTrue(delivered.isEmpty());
        assertFalse(notices.toString(), notices.getFirst().contains("No OpenSpec profile is saved"));
        assertTrue(notices.toString(), notices.getFirst().contains("Update OpenSpec… adds it"));
    }

    public void testBlockedStatesUseTheClisTerms() throws Exception {
        apply("requires-missing", true);
        assertEquals(List.of("Finish tasks for \"demo\" first."), notices);
        notices.clear();
        apply("tracks-missing", true);
        assertTrue(notices.toString(), notices.getFirst().contains("todo.md file is missing"));
        assertTrue(delivered.isEmpty() && handedOff.isEmpty());
    }

    public void testAnUnreadableAnswerFallsBackToTasksMd() throws Exception {
        tasksMd("- [x] 1.1 Done\n");
        apply(() -> new CliRunner.CliResult(1, "", "boom"), true);
        assertEquals(List.of("\"demo\": All tasks complete. Review or verify it before archiving."), notices);
        assertEquals(List.of(com.intellij.notification.NotificationType.INFORMATION), types);
    }

    public void testWithNoCliTasksMdDecides() throws Exception {
        CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        apply(() -> {
            throw new AssertionError("no CLI is run");
        }, true);
        assertEquals("no tasks.md", List.of("Finish tasks for \"demo\" first."), notices);
        notices.clear();
        tasksMd("- [ ] 1.1 Open\n");
        apply(() -> {
            throw new AssertionError("no CLI is run");
        }, false);
        assertEquals(List.of("demo"), delivered);
        assertTrue(runs.isEmpty());
    }
}
