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
import com.johnnyblabs.openspec.services.MissingWorkflow;
import com.johnnyblabs.openspec.services.WorkflowInvocation;
import com.johnnyblabs.openspec.util.CliFixtures;
import com.johnnyblabs.openspec.util.CliRunner;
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
        MissingWorkflow.setProfileSavedForTest(() -> profileSaved); // never the machine's real config
    }

    private boolean profileSaved = true;

    @Override
    protected void tearDown() throws Exception {
        try {
            OpenSpecApplyAction.setForTest(null, null, null);
            OpenSpecApplyAction.setHandoffForTest(null);
            MissingWorkflow.setProfileSavedForTest(null);
        } finally {
            super.tearDown();
        }
    }

    private void tasksMd(String text) throws Exception {
        Files.writeString(changeDir.resolve("tasks.md"), text);
    }

    private void apply(String capture, boolean workflowThere) throws Exception {
        replay("2.3.0/lifecycle-apply/" + capture + "/instructions-apply", workflowThere);
    }

    /**
     * The apply answer of a {@code 2.3.0/lifecycle/} case: its change's tasks are all done, and the answer carries
     * that case's apply actions, which the all-done check reads from the same answer.
     */
    private void applyWithLifecycle(String capture, boolean workflowThere) throws Exception {
        replay("2.3.0/lifecycle/" + capture + "/instructions-apply", workflowThere);
    }

    private void replay(String base, boolean workflowThere) throws Exception {
        apply(() -> new CliRunner.CliResult(Integer.parseInt(CliFixtures.text(base + ".exit").strip()),
                CliFixtures.text(base + ".json"), ""), workflowThere);
    }

    private void apply(java.util.function.Supplier<CliRunner.CliResult> cli, boolean workflowThere) throws Exception {
        apply(cli, workflowThere, null);
    }

    /** As {@link #apply(java.util.function.Supplier, boolean)}; {@code thrown}, when given, is the run's failure. */
    private void apply(java.util.function.Supplier<CliRunner.CliResult> cli, boolean workflowThere,
                       CliRunner.CliException thrown) throws Exception {
        OpenSpecApplyAction.setForTest((p, args) -> {
                    runs.add(args.requested());
                    if (thrown != null) throw thrown;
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
        tasksMd("- [x] 1.1 Do it\n");
        applyWithLifecycle("apply-completed-only", true);
        assertEquals(List.of("demo /openspec-apply-change"), handedOff);
        assertEquals("one read: no lifecycle actions run", 1, runs.size());
        assertTrue("not through the panel, whose tool may differ", delivered.isEmpty());
        assertTrue(runs.getFirst().containsAll(List.of("instructions", "apply", "--change", "demo", "--json")));
    }

    public void testAllDoneWithoutCompletionActionsSaysItCanBeArchived() throws Exception {
        tasksMd("- [x] 1.1 Do it\n");
        applyWithLifecycle("markup-instructions", true); // apply.before only: nothing runs at all-done
        assertTrue(handedOff.isEmpty() && delivered.isEmpty());
        assertEquals(List.of("\"demo\": All tracked tasks are complete. Review or verify the change as appropriate before archiving."), notices);
        assertEquals(List.of(com.intellij.notification.NotificationType.INFORMATION), types);
    }

    public void testAllDoneWithoutTheWorkflowSaysItCanBeArchived() throws Exception {
        applyWithLifecycle("apply-completed-only", false);
        assertEquals(List.of("\"demo\": All tracked tasks are complete. Review or verify the change as appropriate before archiving."), notices);
        assertEquals(List.of(com.intellij.notification.NotificationType.INFORMATION), types);
    }

    /** An answer with completed actions and a lifecycle error never hands off: the agent would report the error and stop. */
    public void testAnErrorBesideCompletedActionsNeverHandsOff() throws Exception {
        com.google.gson.JsonObject answer = com.google.gson.JsonParser.parseString(
                CliFixtures.text("2.3.0/lifecycle/apply-completed-only/instructions-apply.json")).getAsJsonObject();
        answer.add("lifecycleError", com.google.gson.JsonParser.parseString(
                CliFixtures.text("2.3.0/lifecycle/bad-mode/instructions-apply.json")).getAsJsonObject().get("lifecycleError"));
        tasksMd("- [x] 1.1 Do it\n");
        apply(() -> new CliRunner.CliResult(0, answer.toString(), ""), true);
        assertTrue("the agent would only report it and stop", handedOff.isEmpty() && delivered.isEmpty());
    }

    /** From 2.4.0 the answer carries the change's preset's actions too: a preset change with an apply.completed one. */
    public void testAPresetsCompletedActionHandsOffOnlyTheChangeThatUsesIt() throws Exception {
        List<String> releases = com.johnnyblabs.openspec.util.FixtureVersions.atLeast(
                com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("lifecycle-presets",
                        List.of("2.4.0", "2.4.1")), com.johnnyblabs.openspec.util.OperationLifecycle.PRESET_FLOOR);
        for (String version : releases) {
            String folder = version + "/lifecycle-presets/preset-apply-completed/";
            handedOff.clear();
            notices.clear();
            replay(folder + "instructions-apply-preset", true);
            assertEquals(version, List.of("demo /openspec-apply-change"), handedOff);
            handedOff.clear();
            notices.clear();
            replay(folder + "instructions-apply", true);
            assertTrue(version + ": the schema change has no completed action", handedOff.isEmpty());
        }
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
        tasksMd("- [x] 1.1 Do it\n");
        applyWithRefusedConfig("2.3.0", true);
        assertRefusedConfigWarning();
    }

    public void testAllDoneWithARefusedConfigWarnsWithoutTheWorkflow() throws Exception {
        tasksMd("- [x] 1.1 Do it\n");
        applyWithRefusedConfig("2.3.0", false);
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

    /**
     * The detected CLI's answer can't be read: no count, as the workflow panel and Verify have none, and no all-done
     * notice from the plugin's own reading of tasks.md (all done here). The agent's apply workflow asks the CLI itself,
     * so it goes first; without one, tasks.md goes on to the workflow panel's Apply.
     */
    public void testAnUnreadableAnswerHasNoCount() throws Exception {
        tasksMd("- [x] 1.1 Done\n");
        apply(() -> new CliRunner.CliResult(1, "", "boom"), true);
        assertEquals(List.of("demo /openspec-apply-change"), handedOff);
        assertTrue("no notice from the plugin's own count: " + notices, notices.isEmpty() && delivered.isEmpty());
        handedOff.clear();
        apply(() -> new CliRunner.CliResult(1, "", "boom"), false);
        assertEquals(List.of("demo"), delivered);
        assertTrue(notices.toString(), notices.isEmpty() && handedOff.isEmpty());
    }

    /** A run that fails gives no count either; without tasks.md or a workflow, Apply says OpenSpec gave no state. */
    public void testAFailedRunSaysOpenSpecGaveNoState() throws Exception {
        apply(() -> null, false, new CliRunner.CliException("openspec timed out\nmore"));
        assertTrue(delivered.isEmpty() && handedOff.isEmpty());
        // Not "No tasks found", and not the disk's reading ("Finish tasks for ... first.").
        assertEquals(List.of("OpenSpec gave no apply state for \"demo\": openspec timed out"
                + " Run openspec instructions apply --change demo --json to see why."), notices);
        assertEquals(List.of(com.intellij.notification.NotificationType.WARNING), types);
        notices.clear();
        types.clear();
        apply(() -> new CliRunner.CliResult(1, "", "\n  Error: preset not found\n"), false);
        assertEquals(List.of("OpenSpec gave no apply state for \"demo\": Error: preset not found"
                + " Run openspec instructions apply --change demo --json to see why."), notices);
        notices.clear();
        apply(() -> null, true, new CliRunner.CliException("the run failed"));
        assertEquals("a workflow asks the CLI itself", List.of("demo /openspec-apply-change"), handedOff);
        assertTrue(notices.toString(), notices.isEmpty());
    }

    /**
     * With no CLI, a change file OpenSpec refuses (a {@code created} that isn't a date) gives no state: no task count,
     * no handoff to a workflow that would need the CLI, no delivery despite tasks.md, and a notice that doesn't send
     * the user to a CLI they don't have.
     */
    public void testWithNoCliARefusedChangeSaysOpenSpecWouldGiveNoState() throws Exception {
        CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        Files.writeString(changeDir.resolve(".openspec.yaml"), "schema: spec-driven\ncreated: yesterday\n");
        tasksMd("- [ ] 1.1 Open\n");
        apply(() -> {
            throw new AssertionError("no CLI is run");
        }, true);
        assertEquals(List.of(NO_CLI_NO_ANSWER), notices);
        assertTrue(delivered.isEmpty() && handedOff.isEmpty());
    }

    /** The no-CLI no-answer notice, as the user reads it: the causes it names include the schema. */
    private static final String NO_CLI_NO_ANSWER = "OpenSpec would give no apply state for \"demo\": it refuses the "
            + "change file or its schema, or stops on a linked preset. Install OpenSpec to see why.";

    /**
     * The CLI refuses the change in its JSON (captured: a {@code created} that isn't a date, on every release that
     * answers {@code --json} errors in JSON): its own message, and nothing goes on, even with a workflow and tasks.md.
     */
    public void testACliRefusalIsShownInItsWordsAndStops() throws Exception {
        tasksMd("- [ ] 1.1 Open\n");
        for (String version : com.johnnyblabs.openspec.util.FixtureVersions.versionsWith(
                "task-progress/no-schema/apply", List.of("1.8.0", "1.14.0", "2.3.0", "2.4.1"))) {
            // Before 1.5.0 a --json failure is text on stderr, not JSON (see the 1.3.0 test below).
            if (!com.johnnyblabs.openspec.util.CliVersion.atLeast(version, "1.5.0")) continue;
            notices.clear();
            replay(version + "/task-progress/no-schema/apply/n-bad-created", true);
            assertEquals(version, 1, notices.size());
            assertTrue(version + ": " + notices, notices.getFirst().startsWith("OpenSpec stopped on \"demo\": Invalid metadata:"));
            assertTrue(version + ": " + notices, notices.getFirst().endsWith(
                    " Run openspec instructions apply --change demo --json to see the rest."));
            assertTrue(version, delivered.isEmpty() && handedOff.isEmpty());
        }
    }

    /**
     * Before 1.5.0 the CLI's own error is text on stderr, after its spinner line: "✖ Error: <message>" with a non-zero
     * exit. Apply stops on it in its words, as on a JSON error (captured 1.3.0 unreadable tracked file, 1.4.0 invalid
     * metadata), even with a workflow and tasks.md.
     */
    public void testABefore1_5ErrorStopsInItsWords() throws Exception {
        tasksMd("- [ ] 1.1 Open\n");
        stderrReplay("1.3.0/task-progress/tracks/apply/t-unreadable", true);
        assertEquals(List.of("OpenSpec stopped on \"demo\": EACCES: permission denied, open "
                + "&#39;/fixture/demo-project/openspec/changes/t-unreadable/todo.md&#39;"), notices);
        notices.clear();
        stderrReplay("1.4.0/task-progress/no-schema/apply/n-bad-created", true);
        assertEquals(List.of("OpenSpec stopped on \"demo\": Invalid metadata: ["
                + " Run openspec instructions apply --change demo --json to see the rest."), notices);
        assertTrue(delivered.isEmpty() && handedOff.isEmpty());
    }

    /** A "✖ Error:" line with exit 0 isn't the CLI stopping: no answer, so the workflow takes the change. */
    public void testAnErrorLineWithExitZeroDoesNotStop() throws Exception {
        apply(() -> new CliRunner.CliResult(0, "", "✖ Error: a warning it printed\n"), true);
        assertEquals(List.of("demo /openspec-apply-change"), handedOff);
        assertTrue(notices.toString(), notices.isEmpty());
    }

    /** Where the terminal has no Unicode (Windows), the CLI's symbol is {@code ×}: the same stop. */
    public void testABefore1_5ErrorWithTheAsciiSymbolStopsToo() throws Exception {
        tasksMd("- [ ] 1.1 Open\n");
        apply(() -> new CliRunner.CliResult(1, "", "- Generating apply instructions...\r\n\u001b[31m×\u001b[39m Error: "
                + "Change 'demo' not found\r\n"), true);
        assertEquals(List.of("OpenSpec stopped on \"demo\": Change &#39;demo&#39; not found"), notices);
        assertTrue(delivered.isEmpty() && handedOff.isEmpty());
    }

    /** A crash (no "✖ Error:" line) gives no answer: the error line it printed is the no-state notice's detail. */
    public void testACrashNamesItsErrorLine() throws Exception {
        apply(() -> new CliRunner.CliResult(1, "", "\u001b[33mA new version of OpenSpec is available\u001b[0m\n"
                + "\u001b[31mTypeError: Cannot read properties of undefined\u001b[0m\n    at x (y.js:1)\n"), false);
        assertEquals(List.of("OpenSpec gave no apply state for \"demo\": TypeError: Cannot read properties of undefined"
                + " Run openspec instructions apply --change demo --json to see why."), notices);
    }

    private void stderrReplay(String base, boolean workflowThere) throws Exception {
        apply(() -> new CliRunner.CliResult(Integer.parseInt(CliFixtures.text(base + ".exit").strip()),
                CliFixtures.text(base + ".json"), CliFixtures.text(base + ".stderr")), workflowThere);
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
