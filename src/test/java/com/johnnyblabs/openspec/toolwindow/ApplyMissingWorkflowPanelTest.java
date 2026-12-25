package com.johnnyblabs.openspec.toolwindow;

import com.google.gson.JsonParser;
import com.intellij.notification.Notification;
import com.intellij.notification.Notifications;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.ServiceContainerUtil;
import com.johnnyblabs.openspec.ai.DeliveryMode;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import com.johnnyblabs.openspec.services.GlobalSkillsCache;
import com.johnnyblabs.openspec.services.GlobalSkillsCacheTestSupport;
import com.johnnyblabs.openspec.services.MissingWorkflow;
import com.johnnyblabs.openspec.services.WorkflowProfileService;
import com.johnnyblabs.openspec.util.FixtureLayout;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Apply from the workflow panel when the selected tool has no apply workflow. The project is recreated from what the
 * CLI's {@code init} left ({@code detect/claude}): under 2.3's router Apply copies and opens nothing and the notice
 * names the remedy for the cause; under 2.2's router the plugin's full prompt is kept.
 */
public class ApplyMissingWorkflowPanelTest extends ContinueIconButtonTestBase {

    private final List<Notification> raised = new ArrayList<>();
    private Path home;
    private Path base;
    private boolean profileSaved = true;
    private boolean profileHasApply = true;

    private static final String READY_ANSWER = "2.4.1/apply-inputs/context-and-guidance/instructions-apply";

    @Override
    String statusFixture() {
        return "1.7.0/status-with-context.json";
    }

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        base = Path.of(getProject().getBasePath());
        // The light project's folder is shared by every test class: start from no tool folders, and leave none.
        clearToolFolders();
        home = Files.createTempDirectory("apply-missing-home");
        GlobalSkillsCacheTestSupport.setHome(GlobalSkillsCache.getInstance(getProject()), () -> home);
        MissingWorkflow.setProfileSavedForTest(() -> profileSaved);
        // The CLI's apply answer is a captured, readable one: these tests are about the workflow, not the answer.
        com.johnnyblabs.openspec.services.TaskProgress.setForTest((p, args) -> new com.johnnyblabs.openspec.util.CliRunner.CliResult(
                Integer.parseInt(com.johnnyblabs.openspec.util.CliFixtures.text(READY_ANSWER + ".exit").strip()),
                com.johnnyblabs.openspec.util.CliFixtures.text(READY_ANSWER + ".json"), ""), true);
        WorkflowProfileService profile = mock(WorkflowProfileService.class);
        when(profile.isWorkflowEnabled("apply")).thenAnswer(inv -> profileHasApply);
        ServiceContainerUtil.replaceService(getProject(), WorkflowProfileService.class, profile, getTestRootDisposable());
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
            MissingWorkflow.setProfileSavedForTest(null);
            com.johnnyblabs.openspec.services.TaskProgress.setForTest(null, null);
            GlobalSkillsCacheTestSupport.setHome(GlobalSkillsCache.getInstance(getProject()), null);
            CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
            clearToolFolders();
            FileUtil.delete(home.toFile());
        } finally {
            super.tearDown();
        }
    }

    /** The folders the captured layout writes, and those other tests leave that would give a tool apply. */
    private void clearToolFolders() {
        for (String folder : new String[] {".agents", ".claude", ".cursor"}) FileUtil.delete(base.resolve(folder).toFile());
    }

    /** The project as {@code version}'s init left it for Claude Code, with the CLI at that release. */
    private void project(String version, boolean withApply) throws Exception {
        FixtureLayout.materialize(JsonParser.parseString(Files.readString(FixtureVersions.CLI.resolve(version)
                        .resolve("detect/claude/layout.json"))).getAsJsonObject(),
                base, home, FixtureLayout.LinkMode.SYMLINK_OR_COPY);
        Path apply = base.resolve(".agents/skills/openspec-apply-change");
        assertTrue("capture precondition: init installed apply", Files.isRegularFile(apply.resolve("SKILL.md")));
        if (!withApply) FileUtil.delete(apply.toFile());
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), version);
    }

    private void apply(DeliveryMode mode, String tool) throws Exception {
        workflowPanel.setDeliveryModeForTest(mode);
        workflowPanel.setToolNameForTest(tool);
        workflowPanel.applyForTest();
        long end = System.currentTimeMillis() + 10_000;
        do {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(20);
        } while (!workflowPanel.idleForTest() && System.currentTimeMillis() < end);
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
    }

    private String onlyNotice() {
        assertEquals("one notice: " + raised.stream().map(Notification::getContent).toList(), 1, raised.size());
        return raised.get(0).getContent();
    }

    private void assertNothingDelivered() {
        assertNull("no prompt was copied", workflowPanel.lastPromptForTest());
        assertNull("no tab was opened", workflowPanel.lastEditorTabPromptForTest());
    }

    public void testAToolNeverSetUpWhileAnotherHasApplyIsToldToSetItUp() throws Exception {
        // 2.3.0 here is a sample: the first release whose skills carry the lifecycle checkpoints the panel looks for.
        project("2.3.0", true); // Claude Code has apply; Cursor, selected, was never set up
        apply(DeliveryMode.CLIPBOARD, "Cursor");

        assertNothingDelivered();
        String text = onlyNotice();
        assertTrue(text, text.startsWith("Apply needs the apply workflow, which Cursor isn't set up with."));
        assertEquals(List.of("Manage AI Tools…"), actions());
    }

    public void testNoSavedProfileSaysToChooseTheWorkflowsFirst() throws Exception {
        project("2.3.0", false);
        profileSaved = false;
        apply(DeliveryMode.EDITOR_TAB, "Claude Code");

        assertNothingDelivered();
        String text = onlyNotice();
        assertTrue(text, text.contains("No OpenSpec profile is saved"));
        assertEquals("Settings, not Update: it would save a profile without apply", List.of("Open Settings"), actions());
        // The button is the one that opens the plugin's settings, not an action looked up by id (none is registered).
        assertTrue(raised.get(0).getActions().get(0).getClass().getName(), raised.get(0).getActions().get(0).getClass()
                .getName().startsWith(com.johnnyblabs.openspec.util.OpenSpecNotifier.class.getName()));
    }

    public void testAProfileWithoutApplySaysToAddIt() throws Exception {
        project("2.3.0", false);
        profileHasApply = false;
        apply(DeliveryMode.CLIPBOARD, "Claude Code");

        assertNothingDelivered();
        assertTrue(onlyNotice().contains("your OpenSpec profile leaves out"));
    }

    public void testAProfileWithApplySaysUpdateAddsIt() throws Exception {
        project("2.3.0", false);
        apply(DeliveryMode.CLIPBOARD, "Claude Code");

        assertNothingDelivered();
        assertTrue(onlyNotice().contains("Update OpenSpec… adds it"));
    }

    public void testA2_2RouterKeepsThePluginsPrompt() throws Exception {
        project("2.2.0", false);
        apply(DeliveryMode.EDITOR_TAB, "Claude Code");

        assertNotNull("the full prompt opened in a tab", workflowPanel.lastEditorTabPromptForTest());
        assertTrue(raised.stream().noneMatch(n -> n.getContent().contains("needs your AI tool's apply workflow")));
    }

    public void testDirectApiNamesTheCause() throws Exception {
        project("2.3.0", false);
        profileHasApply = false;
        apply(DeliveryMode.DIRECT_API, "Claude Code");

        String text = onlyNotice();
        assertTrue(text, text.startsWith("Apply needs your AI tool's apply workflow, which your OpenSpec profile leaves out."));
        assertEquals(List.of("Open Settings"), actions());
    }

    public void testWithNoToolPickedTheToolThatHasApplyGetsTheHandoff() throws Exception {
        project("2.3.0", true);
        apply(DeliveryMode.CLIPBOARD, "");

        assertTrue("handed to Claude Code's apply workflow: " + workflowPanel.lastPromptForTest(),
                String.valueOf(workflowPanel.lastPromptForTest()).startsWith("/openspec-apply-change"));
        assertTrue(raised.stream().noneMatch(n -> n.getContent().contains("needs the apply workflow")));
    }

    public void testASelectedToolWithApplyStillGetsTheHandoffUnder2_3() throws Exception {
        project("2.3.0", true);
        apply(DeliveryMode.EDITOR_TAB, "Claude Code");

        assertNotNull(workflowPanel.lastEditorTabPromptForTest());
        assertTrue(workflowPanel.lastPromptForTest(), workflowPanel.lastPromptForTest().startsWith("/openspec-apply-change"));
        assertTrue(raised.stream().noneMatch(n -> n.getContent().contains("workflow, which")));
    }

    public void testDirectApiHandsOffToTheToolThatHasApplyWhateverIsSelected() throws Exception {
        project("2.3.0", true);
        apply(DeliveryMode.DIRECT_API, "Cursor");

        assertTrue("no stop: Direct API takes any tool's workflow",
                raised.stream().noneMatch(n -> n.getContent().contains("workflow, which")));
    }

    private List<String> actions() {
        return raised.get(0).getActions().stream().map(a -> a.getTemplatePresentation().getText()).toList();
    }
}
