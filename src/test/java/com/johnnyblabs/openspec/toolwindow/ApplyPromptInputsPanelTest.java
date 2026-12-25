package com.johnnyblabs.openspec.toolwindow;

import com.intellij.openapi.util.io.FileUtil;
import com.intellij.testFramework.PlatformTestUtil;
import com.johnnyblabs.openspec.ai.DeliveryMode;
import com.johnnyblabs.openspec.services.GlobalSkillsCache;
import com.johnnyblabs.openspec.services.GlobalSkillsCacheTestSupport;
import com.johnnyblabs.openspec.services.TaskProgress;
import com.johnnyblabs.openspec.util.CliCommands;
import com.johnnyblabs.openspec.util.CliFixtures;
import com.johnnyblabs.openspec.util.CliRunner;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The workflow panel's full Apply prompt (no apply workflow, no router) carries the CLI's apply inputs from the answer
 * the panel reads: the captured 2.4.1 answer for a preset change, the preset's context and guidance merged first. With
 * no CLI, or an answer it can't read, the prompt says they aren't included and reads nothing from config.yaml.
 */
public class ApplyPromptInputsPanelTest extends ContinueIconButtonTestBase {

    private static final String PRESET_ANSWER = "2.4.1/apply-inputs/preset-and-project/instructions-apply-preset";
    private Path home;
    private Path base;
    private final List<List<String>> runs = new ArrayList<>();

    @Override
    String statusFixture() {
        return "1.7.0/status-with-context.json";
    }

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        base = Path.of(getProject().getBasePath());
        clearToolFolders();
        home = Files.createTempDirectory("apply-inputs-home");
        GlobalSkillsCacheTestSupport.setHome(GlobalSkillsCache.getInstance(getProject()), () -> home);
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            TaskProgress.setForTest(null, null);
            GlobalSkillsCacheTestSupport.setHome(GlobalSkillsCache.getInstance(getProject()), null);
            clearToolFolders();
            com.johnnyblabs.openspec.LightProjectDisk.delete(getProject(), "openspec");
            FileUtil.delete(home.toFile());
        } finally {
            super.tearDown();
        }
    }

    private void clearToolFolders() {
        for (String folder : new String[] {".agents", ".claude", ".cursor"}) FileUtil.delete(base.resolve(folder).toFile());
    }

    /** The CLI's answer for every run, recording what was run. */
    private void cli(String capture) {
        TaskProgress.setForTest((project, args) -> {
            runs.add(args.requested());
            return new CliRunner.CliResult(Integer.parseInt(CliFixtures.text(capture + ".exit").strip()),
                    CliFixtures.text(capture + ".json"), "");
        }, true);
    }

    private String apply(DeliveryMode mode) throws Exception {
        workflowPanel.setDeliveryModeForTest(mode);
        workflowPanel.setToolNameForTest("Claude Code");
        workflowPanel.applyForTest();
        long end = System.currentTimeMillis() + 10_000;
        do {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(20);
        } while (!workflowPanel.idleForTest() && System.currentTimeMillis() < end);
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
        if (mode == DeliveryMode.EDITOR_TAB) {
            assertNotNull("a tab opened", workflowPanel.lastEditorTabPromptForTest());
            return workflowPanel.lastEditorTabPromptForTest().getContent().toString();
        }
        assertNotNull("a prompt was copied", workflowPanel.lastPromptForTest());
        return workflowPanel.lastPromptForTest();
    }

    public void testTheFullPromptCarriesTheClisMergedInputs() throws Exception {
        cli(PRESET_ANSWER);
        for (DeliveryMode mode : List.of(DeliveryMode.CLIPBOARD, DeliveryMode.EDITOR_TAB)) {
            String prompt = apply(mode);
            int team = prompt.indexOf("Team context.\n\nProject context.");
            assertTrue(mode + ": the CLI's merged context, the preset's first:\n" + prompt, team > 0);
            assertTrue(prompt, prompt.indexOf("## Project Context (required prompt-level input)") < team);
            assertTrue(prompt, prompt.contains("## Operation Guidance (optional additive advice)\n\n"));
            assertTrue("every entry, as given, duplicates and the blank one kept:\n" + prompt, prompt.contains(
                    "- Follow the team style guide.\n- Keep commits small.\n- Run the linter before each commit.\n"
                            + "-   \n- Keep commits small.\n"));
            assertTrue(prompt, prompt.indexOf("## Operation Guidance") < prompt.indexOf("---\n\nWork through"));
            assertFalse(prompt, prompt.contains("This prompt leaves out"));
        }
        assertTrue("the apply instructions for the change: " + runs,
                runs.stream().allMatch(r -> r.equals(CliCommands.instructions("apply", CHANGE).requested())));
    }

    public void testWithNoCliThePromptSaysTheInputsArentIncluded() throws Exception {
        TaskProgress.setForTest((project, args) -> {
            throw new AssertionError("no CLI is run: " + args.requested());
        }, false);
        Files.createDirectories(base.resolve("openspec"));
        Files.writeString(base.resolve("openspec/config.yaml"), CliFixtures.text(
                "2.4.1/apply-inputs/context-and-guidance/config.yaml"));
        String prompt = apply(DeliveryMode.CLIPBOARD);
        assertTrue(prompt, prompt.contains("\n\nThis prompt leaves out the project's context and apply guidance from "
                + "OpenSpec: OpenSpec isn't installed to give them. Install OpenSpec to include them."));
        assertFalse("nothing rebuilt from config.yaml:\n" + prompt, prompt.contains("Demo project context."));
        assertFalse(prompt, prompt.contains("Run the linter"));
    }

    /**
     * A refusal (2.3.0 refuses a change without a schema) stops with the CLI's message and copies nothing. An answer
     * that can't be read, with tasks.md, still goes without inputs: {@code ApplyNoAnswerPanelTest}, on disk.
     */
    public void testARefusalCopiesNoPrompt() throws Exception {
        cli("2.3.0/apply-inputs/preset-and-project/instructions-apply-preset");
        List<String> notices = new java.util.concurrent.CopyOnWriteArrayList<>();
        getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(com.intellij.notification.Notifications.TOPIC,
                new com.intellij.notification.Notifications() {
                    @Override
                    public void notify(@org.jetbrains.annotations.NotNull com.intellij.notification.Notification n) {
                        notices.add(n.getContent());
                    }
                });
        workflowPanel.setDeliveryModeForTest(DeliveryMode.CLIPBOARD);
        workflowPanel.setToolNameForTest("Claude Code");
        workflowPanel.applyForTest();
        long end = System.currentTimeMillis() + 10_000;
        do {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(20);
        } while (!workflowPanel.idleForTest() && System.currentTimeMillis() < end);
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
        assertNull("no prompt was copied", workflowPanel.lastPromptForTest());
        assertEquals(1, notices.size());
        assertTrue(notices.get(0), notices.get(0).startsWith("OpenSpec stopped on \"" + CHANGE + "\": "));
        assertEquals("one apply read", 1, runs.size());
    }

    public void testEachApplyReadsTheInputsAnew() throws Exception {
        cli("2.4.1/apply-inputs/context-and-guidance/instructions-apply");
        String before = apply(DeliveryMode.CLIPBOARD);
        assertTrue(before, before.contains("Demo project context."));
        // The config changes after that read (here: the CLI's answer does); the next Apply carries the new inputs.
        cli(PRESET_ANSWER);
        String after = apply(DeliveryMode.CLIPBOARD);
        assertTrue(after, after.contains("Team context.\n\nProject context."));
        assertFalse("nothing kept from the earlier answer:\n" + after, after.contains("Demo project context."));
    }
}
