package com.johnnyblabs.openspec.actions;

import com.intellij.notification.Notification;
import com.intellij.notification.Notifications;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.fileEditor.ex.FileEditorManagerEx;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.openapi.progress.EmptyProgressIndicator;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.testFramework.LightVirtualFile;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.johnnyblabs.openspec.services.ExplorePromptService;
import com.johnnyblabs.openspec.settings.OpenSpecSettings;
import com.johnnyblabs.openspec.toolwindow.ExplorePanel;
import org.jetbrains.annotations.NotNull;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Explore delivered to an agent, by clipboard or editor tab, through {@link ExploreContextAction#runExplore}: the agent
 * prompt (no Direct API preamble), a balloon that names the instructions' source, and no file written to disk.
 */
public class ExploreAgentDeliveryTest extends BasePlatformTestCase {

    private static final String TOPIC = "why caching";
    private static final Path OLD_TEMP_FILE = Path.of(System.getProperty("java.io.tmpdir"), "openspec-explore-prompt.md");

    /** The built-in-default note with no CLI: Update OpenSpec… can't generate the instructions then. */
    private static final String NO_CLI_DEFAULT_NOTE = "No generated explore instructions were found, so the plugin's "
            + "built-in default was used. Generating them needs the OpenSpec CLI.";

    private final List<Notification> raised = new ArrayList<>();
    private String savedDelivery;
    private String savedPreferredTool;
    private String savedProvider;
    private Path emptyHome;

    /** Starts Explore's tasks off the modal progress loop; see {@link ExploreTaskRunnerTestSupport}. */
    private ExploreTaskRunnerTestSupport tasks;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        // The tool list is read by the detected CLI's release; pin "no CLI" so another test's detection doesn't leak in.
        getProject().getService(com.johnnyblabs.openspec.services.AiToolDetectionService.class).setCliVersionForTest(() -> null);
        // No CLI either, whatever this machine has, so the default note's cause doesn't depend on the machine.
        com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeUnavailable(
                getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class));
        raised.clear();
        getProject().getMessageBus().connect(getTestRootDisposable())
                .subscribe(Notifications.TOPIC, new Notifications() {
                    @Override
                    public void notify(@NotNull Notification notification) {
                        raised.add(notification);
                    }
                });
        OpenSpecSettings settings = OpenSpecSettings.getInstance(getProject());
        savedDelivery = settings.getPreferredDeliveryMethod();
        savedPreferredTool = settings.getPreferredTool();
        savedProvider = settings.getAiProvider();
        // Machine-wide skills come from an empty home, never this machine's (a global router would change the verdict).
        emptyHome = Files.createTempDirectory("explore-delivery-home");
        com.johnnyblabs.openspec.services.GlobalSkillsCacheTestSupport.setHome(
                com.johnnyblabs.openspec.services.GlobalSkillsCache.getInstance(getProject()), () -> emptyHome);
        CopyPasteManager.getInstance().setContents(new StringSelection("clipboard-sentinel"));
        // The previous implementation left this behind; a stale copy must not make the no-write check pass or fail.
        Files.deleteIfExists(OLD_TEMP_FILE);
        tasks = ExploreTaskRunnerTestSupport.install();
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            // A test that failed before awaitAll() must not leave its task to finish in the next test.
            if (tasks != null) {
                try {
                    tasks.awaitAll();
                } catch (Throwable e) {
                    addSuppressedException(e);
                }
            }
            getProject().getService(com.johnnyblabs.openspec.services.AiToolDetectionService.class).setCliVersionForTest(null);
            ExploreContextAction.setTaskRunnerForTest(null);
            FileEditorManagerEx.getInstanceEx(getProject()).closeAllFiles();
            OpenSpecSettings settings = OpenSpecSettings.getInstance(getProject());
            settings.setPreferredDeliveryMethod(savedDelivery);
            settings.setPreferredTool(savedPreferredTool);
            settings.setAiProvider(savedProvider);
            com.johnnyblabs.openspec.services.GlobalSkillsCacheTestSupport.setHome(
                    com.johnnyblabs.openspec.services.GlobalSkillsCache.getInstance(getProject()), null);
            com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeUnavailable(
                    getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class));
            deleteUnderBase(".cursor");
            deleteUnderBase(".claude");
            deleteUnderBase(".agents");
            com.intellij.openapi.util.io.FileUtil.delete(emptyHome.toFile());
        } catch (Throwable e) {
            addSuppressedException(e);
        } finally {
            super.tearDown();
        }
    }

    public void testExploreTopicFillsTheDialogAndDeliversTheEditedTopic() throws Exception {
        OpenSpecSettings.getInstance(getProject()).setPreferredDeliveryMethod("CLIPBOARD");
        List<String> prefilled = new ArrayList<>();
        ExploreContextAction.setTopicDialogFactoryForTest((project, topic) ->
                new com.johnnyblabs.openspec.dialogs.ExploreTopicDialog(project, topic) {
                    @Override
                    public boolean showAndGet() {
                        prefilled.add(getTopic());
                        setTopicForTest(getTopic() + " and its rollout"); // the user edits it before OK
                        return true;
                    }
                });
        List<Task.Backgroundable> started = new ArrayList<>();
        ExploreContextAction.setTaskRunnerForTest(started::add);
        try {
            ExploreContextAction.exploreTopic(getProject(), "add-auth");

            assertEquals("the dialog opens with the change's name", List.of("add-auth"), prefilled);
            assertEquals(1, started.size());
            started.get(0).run(new EmptyProgressIndicator());
            started.get(0).onSuccess();
            assertTrue("the edited topic is delivered", clipboard().contains("add-auth and its rollout"));
        } finally {
            ExploreContextAction.setTopicDialogFactoryForTest(null);
        }
    }

    public void testClipboardBuildsThePromptInABackgroundTaskAndCopiesOnlyOnSuccess() throws Exception {
        OpenSpecSettings.getInstance(getProject()).setPreferredDeliveryMethod("CLIPBOARD");
        List<Task.Backgroundable> started = new ArrayList<>();
        ExploreContextAction.setTaskRunnerForTest(started::add);

        ExploreContextAction.runExplore(getProject(), TOPIC);

        assertEquals("the prompt is built in a background task, not on the EDT", 1, started.size());
        assertEquals("nothing is copied before the task runs", "clipboard-sentinel", clipboard());
        started.get(0).run(new EmptyProgressIndicator());
        assertEquals("nothing is copied from the background thread", "clipboard-sentinel", clipboard());
        started.get(0).onSuccess();
        assertEquals(agentPrompt(), clipboard());
    }

    public void testEditorTabBuildsThePromptInABackgroundTaskAndOpensOnlyOnSuccess() {
        OpenSpecSettings.getInstance(getProject()).setPreferredDeliveryMethod("EDITOR_TAB");
        List<Task.Backgroundable> started = new ArrayList<>();
        ExploreContextAction.setTaskRunnerForTest(started::add);

        ExploreContextAction.runExplore(getProject(), TOPIC);
        started.get(0).run(new EmptyProgressIndicator());
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();

        assertEquals(1, started.size());
        assertEquals("no tab before the task succeeds", 0, FileEditorManager.getInstance(getProject()).getOpenFiles().length);
        started.get(0).onSuccess();
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
        assertEquals(1, FileEditorManager.getInstance(getProject()).getOpenFiles().length);
    }

    public void testClipboardCopiesTheAgentPromptAndSaysTheDefaultWasUsed() throws Exception {
        OpenSpecSettings.getInstance(getProject()).setPreferredDeliveryMethod("CLIPBOARD");

        ExploreContextAction.runExplore(getProject(), TOPIC);
        tasks.awaitAll();

        assertEquals(agentPrompt(), clipboard());
        assertFalse(clipboard().contains(ExplorePromptService.DIRECT_API_PREAMBLE));
        assertEquals(contents().toString(), 1, raised.size());
        assertTrue(raised.get(0).getContent(), raised.get(0).getContent().contains(NO_CLI_DEFAULT_NOTE));
    }

    public void testClipboardCopiesThePreferredToolsShortHandoff() throws Exception {
        OpenSpecSettings.getInstance(getProject()).setPreferredDeliveryMethod("CLIPBOARD");
        OpenSpecSettings.getInstance(getProject()).setPreferredTool("Cursor");
        Path target = Path.of(getProject().getBasePath(), ".cursor/commands/opsx-explore.md");
        Files.createDirectories(target.getParent());
        Files.copy(Path.of("src/test/resources/fixtures/cli/1.15.0/explore/cursor-command.md"), target);
        // Claude comes before Cursor in the registry and is detected, so only the Settings preference picks Cursor.
        Path claude = Path.of(getProject().getBasePath(), ".claude/skills/openspec-explore/SKILL.md");
        Files.createDirectories(claude.getParent());
        Files.copy(Path.of("src/test/resources/fixtures/cli/1.15.0/explore/claude-skill-both.md"), claude);

        ExploreContextAction.runExplore(getProject(), TOPIC);
        tasks.awaitAll();

        assertEquals("what the user types in Cursor, not the expanded prompt", "/opsx-explore " + TOPIC, clipboard());
        String balloon = raised.get(0).getContent();
        assertTrue(balloon, balloon.contains("/opsx-explore " + TOPIC));
        assertTrue(balloon, balloon.contains("for Cursor"));
        assertFalse(balloon, balloon.contains("built-in default"));
    }

    public void testTheEditorTabShowsTheShortHandoffWhenTheToolHasExplore() throws Exception {
        OpenSpecSettings.getInstance(getProject()).setPreferredDeliveryMethod("EDITOR_TAB");
        OpenSpecSettings.getInstance(getProject()).setPreferredTool("Claude Code");
        Path command = Path.of(getProject().getBasePath(), ".claude/commands/opsx/explore.md");
        Files.createDirectories(command.getParent());
        Files.copy(Path.of("src/test/resources/fixtures/cli/1.15.0/explore/claude-command.md"), command);

        ExploreContextAction.runExplore(getProject(), TOPIC);
        tasks.awaitAll();

        VirtualFile[] open = FileEditorManager.getInstance(getProject()).getOpenFiles();
        assertEquals(1, open.length);
        assertEquals("/opsx:explore " + TOPIC, ((LightVirtualFile) open[0]).getContent().toString());
    }

    public void testEditorTabOpensAnInMemoryFileWithTheAgentPrompt() throws Exception {
        OpenSpecSettings.getInstance(getProject()).setPreferredDeliveryMethod("EDITOR_TAB");

        ExploreContextAction.runExplore(getProject(), TOPIC);
        tasks.awaitAll();
        PlatformTestUtil.waitWithEventsDispatching("the prompt was not opened",
                () -> FileEditorManager.getInstance(getProject()).getOpenFiles().length > 0, 10);

        VirtualFile[] open = FileEditorManager.getInstance(getProject()).getOpenFiles();
        assertEquals(1, open.length);
        assertInstanceOf(open[0], LightVirtualFile.class);
        assertEquals(ExploreContextAction.EDITOR_TAB_FILE_NAME, open[0].getName());
        assertFalse(open[0].isInLocalFileSystem());
        assertEquals(agentPrompt(), ((LightVirtualFile) open[0]).getContent().toString());
        assertFalse("nothing is written to the temp directory", Files.exists(OLD_TEMP_FILE));
        assertTrue(contents().toString(), contents().stream().anyMatch(c -> c.contains(NO_CLI_DEFAULT_NOTE)));
    }

    // --- No explore workflow under 2.3's router: nothing is delivered ---

    /** The project as 2.3.0's init left it for Claude Code, without the explore skill, and no CLI. */
    private void initWithoutExploreOn2_3() throws Exception {
        Path base = Path.of(getProject().getBasePath());
        // 2.3.0 here is a sample release: the test needs only a Claude Code layout without an explore skill, which every 2.x capture has.
        com.johnnyblabs.openspec.util.FixtureLayout.materialize(com.google.gson.JsonParser.parseString(Files.readString(
                        com.johnnyblabs.openspec.util.FixtureVersions.CLI.resolve("2.3.0/detect/claude/layout.json")))
                        .getAsJsonObject(), base, emptyHome.resolve("unused"),
                com.johnnyblabs.openspec.util.FixtureLayout.LinkMode.SYMLINK_OR_COPY);
        deleteUnderBase(".agents/skills/openspec-explore");
        assertTrue("capture precondition: 2.3's router", Files.isRegularFile(base.resolve(".agents/skills/openspec/SKILL.md")));
        getProject().getService(com.johnnyblabs.openspec.services.AiToolDetectionService.class).setCliVersionForTest(() -> "2.3.0");
        com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeUnavailable(
                getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class));
    }

    private void runStopped(Runnable start) {
        List<Task.Backgroundable> started = new ArrayList<>();
        ExploreContextAction.setTaskRunnerForTest(started::add);
        start.run();
        assertEquals(1, started.size());
        started.get(0).run(new EmptyProgressIndicator());
        started.get(0).onSuccess();
        started.get(0).onFinished();
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
    }

    private void assertStoppedWithTheNotice() throws Exception {
        assertEquals("nothing was copied", "clipboard-sentinel", clipboard());
        assertEquals("no tab was opened", 0, FileEditorManager.getInstance(getProject()).getOpenFiles().length);
        assertEquals(List.of("Explore needs your AI tool's explore workflow, which this project doesn't have. Adding it "
                + "needs the OpenSpec CLI."), contents());
    }

    public void testClipboardCopiesNothingUnderA2_3RouterWithoutExplore() throws Exception {
        initWithoutExploreOn2_3();
        OpenSpecSettings.getInstance(getProject()).setPreferredDeliveryMethod("CLIPBOARD");
        runStopped(() -> ExploreContextAction.runExplore(getProject(), TOPIC));
        assertStoppedWithTheNotice();
    }

    public void testEditorTabOpensNothingUnderA2_3RouterWithoutExplore() throws Exception {
        initWithoutExploreOn2_3();
        OpenSpecSettings.getInstance(getProject()).setPreferredDeliveryMethod("EDITOR_TAB");
        runStopped(() -> ExploreContextAction.runExplore(getProject(), TOPIC));
        assertStoppedWithTheNotice();
    }

    public void testWithACliTheStopNamesTheRemedyForTheCause() throws Exception {
        initWithoutExploreOn2_3();
        com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeAvailable(
                getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class), "2.3.0");
        com.johnnyblabs.openspec.services.WorkflowProfileService profile =
                org.mockito.Mockito.mock(com.johnnyblabs.openspec.services.WorkflowProfileService.class);
        org.mockito.Mockito.when(profile.isWorkflowEnabled("explore")).thenReturn(true);
        com.intellij.testFramework.ServiceContainerUtil.replaceService(getProject(),
                com.johnnyblabs.openspec.services.WorkflowProfileService.class, profile, getTestRootDisposable());
        com.johnnyblabs.openspec.services.MissingWorkflow.setProfileSavedForTest(() -> true);
        try {
            OpenSpecSettings.getInstance(getProject()).setPreferredDeliveryMethod("CLIPBOARD");
            runStopped(() -> ExploreContextAction.runExplore(getProject(), TOPIC));

            assertEquals("nothing was copied", "clipboard-sentinel", clipboard());
            // Explore looks in every tool, so the cause is never "another tool has it".
            assertEquals(List.of("Explore needs your AI tool's explore workflow, which this project doesn't have yet. "
                    + "Update OpenSpec… adds it; then retry."), contents());
        } finally {
            com.johnnyblabs.openspec.services.MissingWorkflow.setProfileSavedForTest(null);
        }
    }

    public void testDirectApiWithNoProviderCopiesNothingUnderA2_3RouterWithoutExplore() throws Exception {
        // With no provider set, Direct API copies an agent prompt: an agent handoff like the clipboard's.
        initWithoutExploreOn2_3();
        OpenSpecSettings.getInstance(getProject()).setAiProvider("none");
        runStopped(() -> ExploreContextAction.runExploreDirect(getProject(), TOPIC));
        assertStoppedWithTheNotice();
    }

    public void testTheBuiltInDefaultNoteNamesTheRemedyForTheCause() {
        String used = "No generated explore instructions were found, so the plugin's built-in default was used. ";
        java.util.function.Function<com.johnnyblabs.openspec.services.MissingWorkflow.Cause, String> note = cause ->
                ExplorePanel.builtInDefaultNote(new ExplorePromptService.Instructions("x", null, null, false, false, cause));
        String settings = "Settings \u2192 Tools \u2192 OpenSpec \u2192 Config Profile";
        assertEquals(NO_CLI_DEFAULT_NOTE, note.apply(com.johnnyblabs.openspec.services.MissingWorkflow.Cause.NO_CLI));
        assertEquals(used + "No OpenSpec profile is saved, so choose your workflows first in " + settings + ", then update.",
                note.apply(com.johnnyblabs.openspec.services.MissingWorkflow.Cause.NO_PROFILE));
        assertEquals(used + "To generate them, add explore in " + settings + ", then update.",
                note.apply(com.johnnyblabs.openspec.services.MissingWorkflow.Cause.PROFILE_LACKS));
        assertEquals(used + "Update OpenSpec\u2026 generates them for your AI tool.",
                note.apply(com.johnnyblabs.openspec.services.MissingWorkflow.Cause.NOT_GENERATED));
        assertEquals(ExplorePanel.BUILT_IN_DEFAULT_NOTE, note.apply(null));
    }

    private String agentPrompt() {
        return getProject().getService(ExplorePromptService.class).buildPrompt(TOPIC);
    }

    private static String clipboard() throws Exception {
        return (String) CopyPasteManager.getInstance().getContents(DataFlavor.stringFlavor);
    }

    private List<String> contents() {
        List<String> out = new ArrayList<>();
        for (Notification n : raised) out.add(n.getContent());
        return out;
    }

    private void deleteUnderBase(String relative) throws Exception {
        Path root = Path.of(getProject().getBasePath(), relative);
        if (!Files.exists(root)) return;
        try (var paths = Files.walk(root)) {
            for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
        }
    }
}
