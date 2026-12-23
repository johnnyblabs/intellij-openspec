package com.johnnyblabs.openspec.toolwindow;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.testFramework.PlatformTestUtil;
import com.johnnyblabs.openspec.ai.DeliveryMode;
import com.johnnyblabs.openspec.services.GlobalSkillsCache;
import com.johnnyblabs.openspec.services.GlobalSkillsCacheTestSupport;
import com.johnnyblabs.openspec.services.TaskProgress;
import com.johnnyblabs.openspec.util.CliFixtures;
import com.johnnyblabs.openspec.util.CliRunner;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * The workflow panel's full Apply prompt for a custom schema that tracks {@code todo.md} beside a stray
 * {@code tasks.md}, from the captured 2.4.1 answer. The case's project is rebuilt in the test project, with the change
 * renamed to the panel's.
 */
public class ApplyPromptContextFilesPanelTest extends ContinueIconButtonTestBase {

    private static final String FIXTURE_ROOT = "/fixture/demo-project";
    private Path base;
    private Path home;

    @Override
    String statusFixture() {
        return "1.7.0/status-with-context.json";
    }

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        base = Path.of(getProject().getBasePath());
        clearToolFolders();
        home = Files.createTempDirectory("apply-context-home");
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

    private String mapped(String text) {
        String root = base.toString().replace('\\', '/');
        return text.replace(FIXTURE_ROOT + "/openspec/changes/demo", root + "/openspec/changes/" + CHANGE)
                .replace(FIXTURE_ROOT, root);
    }

    /** Rebuilds the case's project here and answers every run with its captured answer, mapped onto it. */
    private void replay(String release, String name) throws Exception {
        String dir = release + "/lifecycle-apply/" + name + "/";
        JsonObject files = JsonParser.parseString(CliFixtures.text(dir + "layout.json")).getAsJsonObject().getAsJsonObject("files");
        for (Map.Entry<String, JsonElement> f : files.entrySet()) {
            Path target = Path.of(mapped(f.getKey()));
            Files.createDirectories(target.getParent());
            Files.writeString(target, f.getValue().getAsString());
        }
        String answer = mapped(CliFixtures.text(dir + "instructions-apply.json"));
        TaskProgress.setForTest((project, args) -> new CliRunner.CliResult(0, answer, ""), true);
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

    public void testACustomSchemasPromptHoldsItsFilesAndNamesItsTrackedFile() throws Exception {
        // The panel names the change folder as the project's OpenSpec folder gives it.
        String changeDir = com.johnnyblabs.openspec.util.OpenSpecFileUtil.openspecPath(getProject()) + "/changes/" + CHANGE;
        // 2.4.1 names todo.md by the tasks' sourcePath. A release without it (1.8.0) reads the schema's apply.tracks from
        // disk, which this light project's in-memory OpenSpec folder can't give: ApplyPromptContextFilesContractTest
        // replays those on a real tree.
        for (String release : List.of("2.4.1")) {
            replay(release, "custom-tracks-decoy-tasks");
            for (DeliveryMode mode : List.of(DeliveryMode.CLIPBOARD, DeliveryMode.EDITOR_TAB)) {
                String prompt = apply(mode);
                String at = release + " " + mode + "\n" + prompt;
                assertTrue(at, prompt.contains("## proposal\n\n### proposal.md\n\n## Why\n"));
                assertTrue(at, prompt.contains("## Tasks\n\n### todo.md\n\n- [x] a\n- [ ] b\n"));
                assertFalse("the stray tasks.md isn't sent: " + at, prompt.contains("decoy"));
                assertTrue(at, prompt.contains("Work through todo.md."));
                assertTrue(at, prompt.contains("Mark each task complete (`- [x]`) in todo.md as you finish it."));
                if (mode == DeliveryMode.CLIPBOARD) {
                    assertTrue(at, prompt.endsWith("Save task progress to: " + changeDir + "/todo.md"));
                }
            }
        }
    }

    public void testTheMessageNamesTheTrackedFileAndNothingWhenNothingIsTracked() throws Exception {
        replay("2.4.1", "custom-tracks-decoy-tasks");
        apply(DeliveryMode.CLIPBOARD);
        String copied = detailOnceShown(d -> !d.isEmpty());
        assertTrue(copied, copied.contains("todo.md"));
        assertFalse(copied, copied.contains("tasks.md"));
        apply(DeliveryMode.EDITOR_TAB);
        String opened = detailOnceShown(d -> d.startsWith("Copy the prompt"));
        assertTrue(opened, opened.contains("then save todo.md when done"));

        replay("2.4.1", "no-tracks");
        String prompt = apply(DeliveryMode.CLIPBOARD);
        assertTrue(prompt, prompt.contains("This change tracks no tasks"));
        assertFalse("no save-path hint when nothing is tracked:\n" + prompt, prompt.contains("Save task progress to"));
        String none = detailOnceShown(d -> !d.startsWith("Copy the prompt")); // the editor tab's popover came before
        assertFalse(none, none.contains("tasks.md") || none.contains("watching"));
    }

    /** The popover's text: the prompt is delivered off the EDT and the popover follows in a later EDT event. */
    private String detailOnceShown(java.util.function.Predicate<String> shown) throws InterruptedException {
        long end = System.currentTimeMillis() + 10_000;
        String detail = workflowPanel.lastGuidanceDetailForTest();
        while ((detail == null || !shown.test(detail)) && System.currentTimeMillis() < end) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(20);
            detail = workflowPanel.lastGuidanceDetailForTest();
        }
        assertNotNull("a popover was shown", detail);
        return detail;
    }
}
