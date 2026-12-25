package com.johnnyblabs.openspec.toolwindow;

import com.google.gson.JsonParser;
import com.intellij.notification.Notification;
import com.intellij.notification.Notifications;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.testFramework.HeavyPlatformTestCase;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.ServiceContainerUtil;
import com.johnnyblabs.openspec.ai.DeliveryMode;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.services.ChangeService;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import com.johnnyblabs.openspec.services.GlobalSkillsCache;
import com.johnnyblabs.openspec.services.GlobalSkillsCacheTestSupport;
import com.johnnyblabs.openspec.services.TaskProgress;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.FixtureLayout;
import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.util.TaskProgressCaptures;
import org.jetbrains.annotations.NotNull;

import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The workflow panel's Apply, on disk, stops where the Apply action stops for want of an apply answer: the captured
 * {@code tracks-paths} project, its {@code p-tracks-outside} change (an {@code apply.tracks} outside the change, the
 * file there, tasks.md in the change), with the CLI's answer from the captures or none.
 */
public class ApplyNoAnswerPanelTest extends HeavyPlatformTestCase {

    private static final String CHANGE = "p-tracks-outside";
    private static final String SENTINEL = "clipboard before Apply";
    private Path base;
    private Path home;
    private WorkflowActionPanel workflowPanel;
    private final List<String> notices = new CopyOnWriteArrayList<>();
    private final List<List<String>> runs = new CopyOnWriteArrayList<>();

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        base = Path.of(getProject().getBasePath());
        Path from = TaskProgressCaptures.dir("2.4.1", TaskProgressCaptures.PATHS).resolve("openspec");
        try (Stream<Path> files = Files.walk(from)) {
            for (Path p : files.toList()) {
                Path target = base.resolve("openspec").resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(target);
                else Files.copy(p, target);
            }
        }
        assertTrue("capture precondition: tasks.md in the change", Files.isRegularFile(changeDir().resolve("tasks.md")));
        home = Files.createTempDirectory("apply-no-answer-home");
        GlobalSkillsCacheTestSupport.setHome(GlobalSkillsCache.getInstance(getProject()), () -> home);
        VfsUtil.markDirtyAndRefresh(false, true, true, LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base));
        CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        ChangeService changes = mock(ChangeService.class);
        when(changes.getActiveChanges()).thenReturn(List.of(new Change(CHANGE, changeDir().toString())));
        ServiceContainerUtil.replaceService(getProject(), ChangeService.class, changes, getTestRootDisposable());
        PanelStatusTestSupport.feedCapturedStatus(getProject(), CHANGE, getTestRootDisposable(),
                "1.7.0/status-with-context.json", artifactId -> null);
        DefaultTreeModel model = new DefaultTreeModel(new DefaultMutableTreeNode("OpenSpec"));
        OpenSpecToolWindowPanel panel = new OpenSpecToolWindowPanel(getProject(), () -> model);
        Disposer.register(getTestRootDisposable(), panel);
        long end = System.currentTimeMillis() + 10_000;
        while (panel.treeModelForTest() != model && System.currentTimeMillis() < end) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(20);
        }
        workflowPanel = panel.workflowPanelForTest();
        workflowPanel.setActiveChange(CHANGE);
        getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(Notifications.TOPIC, new Notifications() {
            @Override
            public void notify(@NotNull Notification notification) {
                notices.add(notification.getContent());
            }
        });
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            TaskProgress.setForTest(null, null);
            GlobalSkillsCacheTestSupport.setHome(GlobalSkillsCache.getInstance(getProject()), null);
            FileUtil.delete(home.toFile());
        } finally {
            super.tearDown();
        }
    }

    private Path changeDir() {
        return base.resolve("openspec/changes").resolve(CHANGE);
    }

    /** The CLI's captured 2.4.1 answer for the change (a refusal), counting the runs. */
    private void capturedCli() throws Exception {
        Path apply = TaskProgressCaptures.dir("2.4.1", TaskProgressCaptures.PATHS).resolve("apply");
        int exit = Integer.parseInt(Files.readString(apply.resolve(CHANGE + ".exit")).strip());
        String json = Files.readString(apply.resolve(CHANGE + ".json"));
        TaskProgress.setForTest((p, args) -> {
            runs.add(args.requested());
            return new CliRunner.CliResult(exit, json, "");
        }, true);
    }

    /** A detected CLI whose run fails: no answer to read, no refusal. */
    private void failingCli() {
        TaskProgress.setForTest((p, args) -> {
            runs.add(args.requested());
            throw new CliRunner.CliException("the run failed");
        }, true);
    }

    private void apply(DeliveryMode mode) throws Exception {
        notices.clear();
        runs.clear();
        CopyPasteManager.getInstance().setContents(new StringSelection(SENTINEL));
        workflowPanel.setDeliveryModeForTest(mode);
        workflowPanel.setToolNameForTest("Claude Code");
        workflowPanel.applyForTest();
        long end = System.currentTimeMillis() + 10_000;
        do {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(20);
        } while (!workflowPanel.idleForTest() && System.currentTimeMillis() < end);
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
    }

    private void assertStoppedWith(String what, String notice) throws Exception {
        assertEquals(what + ": one notice " + notices, List.of(notice), notices);
        assertNull(what + ": no prompt", workflowPanel.lastPromptForTest());
        assertNull(what + ": no tab", workflowPanel.lastEditorTabPromptForTest());
        assertEquals(what + ": the clipboard untouched", SENTINEL,
                CopyPasteManager.getInstance().getContents(DataFlavor.stringFlavor));
        assertFalse(what + ": no watcher", workflowPanel.hasRunningWatcherForTest());
    }

    public void testWithNoCliAndARefusedSchemaNothingIsDelivered() throws Exception {
        TaskProgress.setForTest((p, args) -> {
            throw new AssertionError("no CLI is run: " + args.requested());
        }, false);
        for (DeliveryMode mode : List.of(DeliveryMode.CLIPBOARD, DeliveryMode.EDITOR_TAB, DeliveryMode.DIRECT_API)) {
            apply(mode);
            assertStoppedWith(mode.name(), "OpenSpec would give no apply state for \"p-tracks-outside\": it refuses the "
                    + "change file or its schema, or stops on a linked preset. Install OpenSpec to see why.");
        }
    }

    public void testTheClisRefusalIsShownAndNothingIsDelivered() throws Exception {
        capturedCli();
        for (DeliveryMode mode : List.of(DeliveryMode.CLIPBOARD, DeliveryMode.EDITOR_TAB, DeliveryMode.DIRECT_API)) {
            apply(mode);
            assertEquals(mode + ": one apply read", 1, runs.size());
            assertEquals(1, notices.size());
            assertTrue(notices.get(0), notices.get(0).startsWith("OpenSpec stopped on \"p-tracks-outside\": Invalid schema at "));
            assertStoppedWith(mode.name(), notices.get(0));
        }
    }

    /** An answer that can't be read, with tasks.md: the prompt goes, as the action delivers it, and says why it has no inputs. */
    public void testAnUnreadableAnswerWithTasksMdStillDelivers() throws Exception {
        failingCli();
        apply(DeliveryMode.CLIPBOARD);
        assertEquals(List.of(), notices);
        assertEquals("one apply read", 1, runs.size());
        String prompt = workflowPanel.lastPromptForTest();
        assertNotNull("a prompt was copied", prompt);
        assertTrue(prompt, prompt.contains("This prompt leaves out the project's context and apply guidance from OpenSpec: "
                + "its apply instructions for \"" + CHANGE + "\" couldn't be read."));
        assertFalse(prompt, prompt.contains("## Project Context"));
        // The watcher starts after a pooled read of the tracked file, then on the EDT.
        long end = System.currentTimeMillis() + 10_000;
        while (!workflowPanel.hasRunningWatcherForTest() && System.currentTimeMillis() < end) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(20);
        }
        assertTrue("the task file is watched", workflowPanel.hasRunningWatcherForTest());
    }

    /** No CLI and no openspec/ folder: Apply has a state then (no tasks), so the panel goes on as before. */
    public void testWithNoCliAndNoOpenSpecFolderThePromptGoes() throws Exception {
        TaskProgress.setForTest((p, args) -> {
            throw new AssertionError("no CLI is run: " + args.requested());
        }, false);
        FileUtil.delete(base.resolve("openspec").toFile());
        VfsUtil.markDirtyAndRefresh(false, true, true, LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base));
        apply(DeliveryMode.CLIPBOARD);
        assertTrue("no stop: " + notices, notices.stream().noneMatch(n -> n.startsWith("OpenSpec")));
        assertNotNull("a prompt was copied", workflowPanel.lastPromptForTest());
    }

    public void testAnUnreadableAnswerWithoutTasksMdStops() throws Exception {
        Files.delete(changeDir().resolve("tasks.md"));
        failingCli();
        for (DeliveryMode mode : List.of(DeliveryMode.CLIPBOARD, DeliveryMode.EDITOR_TAB)) {
            apply(mode);
            assertEquals(1, notices.size());
            assertTrue(notices.get(0), notices.get(0).startsWith("OpenSpec gave no apply state for \"p-tracks-outside\": the run failed"));
            assertStoppedWith(mode.name(), notices.get(0));
        }
        // Direct API with no workflow: the no-answer notice, before the missing-workflow one.
        apply(DeliveryMode.DIRECT_API);
        assertEquals(1, notices.size());
        assertTrue(notices.get(0), notices.get(0).startsWith("OpenSpec gave no apply state"));
        assertStoppedWith("DIRECT_API", notices.get(0));
    }

    /** Direct API with a workflow found, the answer unreadable and no tasks.md: it hands off, as the action does. */
    public void testDirectApiHandsOffAnUnreadableAnswerToTheWorkflow() throws Exception {
        Files.delete(changeDir().resolve("tasks.md"));
        FixtureLayout.materialize(JsonParser.parseString(Files.readString(FixtureVersions.CLI.resolve("2.3.0")
                .resolve("detect/claude/layout.json"))).getAsJsonObject(), base, home, FixtureLayout.LinkMode.SYMLINK_OR_COPY);
        VfsUtil.markDirtyAndRefresh(false, true, true, LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base));
        failingCli();
        apply(DeliveryMode.DIRECT_API);
        assertTrue("no stop: " + notices, notices.stream().noneMatch(n -> n.startsWith("OpenSpec gave no apply state")));
        assertNotNull("past the stop: the prompt is recorded before the handoff", workflowPanel.lastPromptForTest());
        assertEquals("one apply read", 1, runs.size());
    }

    /** The selected tool's own short handoff reads no answer: no run, no stop. */
    public void testTheShortHandoffReadsNoAnswer() throws Exception {
        FixtureLayout.materialize(JsonParser.parseString(Files.readString(FixtureVersions.CLI.resolve("2.3.0")
                .resolve("detect/claude/layout.json"))).getAsJsonObject(), base, home, FixtureLayout.LinkMode.SYMLINK_OR_COPY);
        VfsUtil.markDirtyAndRefresh(false, true, true, LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base));
        TaskProgress.setForTest((p, args) -> {
            throw new AssertionError("no apply read for the handoff: " + args.requested());
        }, true);
        apply(DeliveryMode.CLIPBOARD);
        assertTrue(workflowPanel.lastPromptForTest(), String.valueOf(workflowPanel.lastPromptForTest()).startsWith("/openspec-apply-change"));
        assertTrue(notices.stream().noneMatch(n -> n.startsWith("OpenSpec")));
    }
}
