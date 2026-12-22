package com.johnnyblabs.openspec.actions;

import com.intellij.notification.Notification;
import com.intellij.notification.NotificationType;
import com.intellij.notification.Notifications;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.fileEditor.ex.FileEditorManagerEx;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.testFramework.LightVirtualFile;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.johnnyblabs.openspec.ai.DeliveryMode;
import com.johnnyblabs.openspec.services.WorkflowInvocation;
import com.johnnyblabs.openspec.settings.OpenSpecSettings;
import org.jetbrains.annotations.NotNull;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Ask the Agent hands the request, as typed and unquoted, to the router skill spelled for the user's tool, in each
 * delivery mode; with no router installed it says how to get one; and it is offered only from CLI 2.2.0.
 */
public class OpenSpecAskAgentActionTest extends BasePlatformTestCase {

    private static final String REQUEST = "verify add-auth, then archive it";

    private final List<Notification> raised = new ArrayList<>();
    private String savedDelivery;
    private String savedPreferredTool;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        raised.clear();
        getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(Notifications.TOPIC, new Notifications() {
            @Override
            public void notify(@NotNull Notification notification) {
                raised.add(notification);
            }
        });
        OpenSpecSettings settings = OpenSpecSettings.getInstance(getProject());
        savedDelivery = settings.getPreferredDeliveryMethod();
        savedPreferredTool = settings.getPreferredTool();
        CopyPasteManager.getInstance().setContents(new StringSelection("clipboard-sentinel"));
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            OpenSpecAskAgentAction.setRequestForTest(null);
            FileEditorManagerEx.getInstanceEx(getProject()).closeAllFiles();
            OpenSpecSettings settings = OpenSpecSettings.getInstance(getProject());
            settings.setPreferredDeliveryMethod(savedDelivery);
            settings.setPreferredTool(savedPreferredTool);
            deleteUnderBase(".claude");
            deleteUnderBase(".agents");
        } catch (Throwable e) {
            addSuppressedException(e);
        } finally {
            super.tearDown();
        }
    }

    private void installRouter(String skillsDir) throws Exception {
        Path skill = Path.of(getProject().getBasePath(), skillsDir, "skills", "openspec", "SKILL.md");
        Files.createDirectories(skill.getParent());
        Files.writeString(skill, "Run /openspec.\n");
        LocalFileSystem.getInstance().refreshAndFindFileByNioFile(skill);
    }

    public void testTheRequestGoesToTheRouterUnquotedOnTheClipboard() throws Exception {
        installRouter(".claude");
        OpenSpecSettings.getInstance(getProject()).setPreferredDeliveryMethod("CLIPBOARD");
        OpenSpecSettings.getInstance(getProject()).setPreferredTool("Claude Code");

        OpenSpecAskAgentAction.ask(getProject(), REQUEST);
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();

        assertEquals("/openspec " + REQUEST, clipboard());
        assertTrue(contents().toString(), contents().stream().anyMatch(c -> c.contains("Paste it into Claude Code")));
    }

    public void testCodexGetsItsOwnSpelling() throws Exception {
        installRouter(".agents");
        // A 2.2 project's list: the shared router counts for a listed tool only (getToolSkillStatus, 1.17.0 and 2.2.0).
        Files.writeString(Path.of(getProject().getBasePath(), ".agents/skills/.openspec-target"), "codex\nagents\n");
        Files.createDirectories(Path.of(getProject().getBasePath(), ".codex"));
        OpenSpecSettings.getInstance(getProject()).setPreferredDeliveryMethod("CLIPBOARD");
        OpenSpecSettings.getInstance(getProject()).setPreferredTool("Codex");

        OpenSpecAskAgentAction.ask(getProject(), REQUEST);
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();

        assertEquals("$openspec " + REQUEST, clipboard());
        deleteUnderBase(".codex");
    }

    public void testTheEditorTabHoldsTheHandoff() throws Exception {
        installRouter(".claude");
        OpenSpecSettings.getInstance(getProject()).setPreferredDeliveryMethod("EDITOR_TAB");
        OpenSpecSettings.getInstance(getProject()).setPreferredTool("Claude Code");

        OpenSpecAskAgentAction.ask(getProject(), REQUEST);
        PlatformTestUtil.waitWithEventsDispatching("the handoff was not opened",
                () -> FileEditorManager.getInstance(getProject()).getOpenFiles().length > 0, 10);

        VirtualFile[] open = FileEditorManager.getInstance(getProject()).getOpenFiles();
        assertEquals(OpenSpecAskAgentAction.EDITOR_TAB_FILE_NAME, open[0].getName());
        assertEquals("/openspec " + REQUEST, ((LightVirtualFile) open[0]).getContent().toString());
        assertEquals("nothing copied", "clipboard-sentinel", clipboard());
    }

    /** Direct API can't run a skill: the handoff is copied, with the note saying why; no model is called. */
    public void testDirectApiCopiesWithTheNote() throws Exception {
        installRouter(".claude");
        OpenSpecSettings.getInstance(getProject()).setPreferredTool("Claude Code");
        WorkflowInvocation.Found found = WorkflowInvocation.find(getProject(), WorkflowInvocation.ROUTER,
                WorkflowInvocation.ROUTER_SKILL);
        assertNotNull(found);

        WorkflowHandoffDelivery.deliver(getProject(), OpenSpecAskAgentAction.TITLE, OpenSpecAskAgentAction.EDITOR_TAB_FILE_NAME,
                OpenSpecAskAgentAction.DIRECT_API_NOTE, found, OpenSpecAskAgentAction.handoff(found, REQUEST),
                DeliveryMode.DIRECT_API);

        assertEquals("/openspec " + REQUEST, clipboard());
        assertTrue(contents().stream().anyMatch(c -> c.endsWith(OpenSpecAskAgentAction.DIRECT_API_NOTE)));
    }

    public void testNoRouterSaysHowToGetOne() throws Exception {
        OpenSpecAskAgentAction.ask(getProject(), REQUEST);

        assertEquals("clipboard-sentinel", clipboard());
        assertTrue(raised.stream().anyMatch(n -> n.getType() == NotificationType.WARNING
                && n.getContent().equals(OpenSpecAskAgentAction.NOT_INSTALLED_NOTICE)));
        assertTrue(OpenSpecAskAgentAction.NOT_INSTALLED_NOTICE.contains("openspec update"));
    }

    /**
     * The dialog's config line follows the detected CLI, or the router the project has installed: a 2.4.1 router
     * (with its project-config reference) on a 2.4.0 CLI still saves a rule without asking again.
     */
    public void testTheConfigLineFollowsTheCliOrTheInstalledRouter() throws Exception {
        com.johnnyblabs.openspec.services.CliDetectionService cli =
                getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class);
        try {
            com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeAvailable(cli, "2.4.0");
            installRouter(".claude");
            assertFalse("a 2.4.0 router on 2.4.0", OpenSpecAskAgentAction.savesRulesUnasked(getProject()));

            Path reference = Path.of(getProject().getBasePath(), ".claude", "skills", "openspec", "references",
                    "project-config.md");
            Files.createDirectories(reference.getParent());
            Files.writeString(reference, "Save guidance only when the user explicitly asks for a lasting project rule.\n");
            LocalFileSystem.getInstance().refreshAndFindFileByNioFile(reference);
            assertTrue("a 2.4.1 router on 2.4.0", OpenSpecAskAgentAction.savesRulesUnasked(getProject()));

            com.intellij.openapi.util.io.FileUtil.delete(reference.toFile());
            com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeAvailable(cli, "2.4.1");
            assertFalse("a 2.4.0 router asks first, even on a 2.4.1 CLI", OpenSpecAskAgentAction.savesRulesUnasked(getProject()));

            deleteUnderBase(".claude");
            assertTrue("no router found, a 2.4.1 CLI", OpenSpecAskAgentAction.savesRulesUnasked(getProject()));
            com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeUnavailable(cli);
            assertTrue("no router found, no CLI", OpenSpecAskAgentAction.savesRulesUnasked(getProject()));
        } finally {
            com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeUnavailable(cli);
        }
    }

    /** The dialog the action shows carries the verdict: none for a 2.4.0 router, the line for a 2.4.1 one. */
    public void testTheActionsDialogShowsTheLineItsRouterEarns() throws Exception {
        com.johnnyblabs.openspec.services.CliDetectionService cli =
                getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class);
        try {
            installRouter(".claude");
            com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeAvailable(cli, "2.4.0");
            assertFalse(shownBy(OpenSpecAskAgentAction.dialog(getProject())).contains("openspec/config.yaml"));
            Path reference = Path.of(getProject().getBasePath(), ".claude", "skills", "openspec", "references",
                    "project-config.md");
            Files.createDirectories(reference.getParent());
            Files.writeString(reference, "Save guidance only when the user explicitly asks for a lasting project rule.\n");
            LocalFileSystem.getInstance().refreshAndFindFileByNioFile(reference);
            assertTrue(shownBy(OpenSpecAskAgentAction.dialog(getProject())).contains(
                    "it saves it as project guidance in openspec/config.yaml without asking again"));
        } finally {
            com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeUnavailable(cli);
        }
    }

    private String shownBy(com.johnnyblabs.openspec.dialogs.AskAgentDialog dialog) {
        try {
            return dialog.shownTextForTest();
        } finally {
            com.intellij.openapi.util.Disposer.dispose(dialog.getDisposable());
        }
    }

    /** A 2.4.1 router installed for the whole machine, none in the project, on a 2.4.0 CLI: it still saves unasked. */
    public void testAMachineWideRouterCounts() throws Exception {
        com.johnnyblabs.openspec.services.CliDetectionService cli =
                getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class);
        com.johnnyblabs.openspec.services.GlobalSkillsCache cache =
                com.johnnyblabs.openspec.services.GlobalSkillsCache.getInstance(getProject());
        Path home = Files.createTempDirectory("router-home");
        try {
            Path skill = home.resolve(".agents/skills/openspec/SKILL.md");
            Files.createDirectories(skill.getParent().resolve("references"));
            Files.writeString(skill, "Run /openspec.\n");
            com.johnnyblabs.openspec.services.GlobalSkillsCacheTestSupport.setHome(cache, () -> home);
            com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeAvailable(cli, "2.4.0");
            OpenSpecSettings.getInstance(getProject()).setPreferredTool("Claude Code");
            assertFalse("a 2.4.0 machine router", com.johnnyblabs.openspec.services.GlobalSkillsCacheTestSupport.offEdt(
                    () -> OpenSpecAskAgentAction.savesRulesUnasked(getProject())));

            Files.writeString(skill.getParent().resolve("references/project-config.md"), "Save guidance only when asked.\n");
            cache.invalidate();
            assertTrue("a 2.4.1 machine router", com.johnnyblabs.openspec.services.GlobalSkillsCacheTestSupport.offEdt(
                    () -> OpenSpecAskAgentAction.savesRulesUnasked(getProject())));
        } finally {
            com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeUnavailable(cli);
            com.johnnyblabs.openspec.services.GlobalSkillsCacheTestSupport.setHome(cache, null);
            com.intellij.openapi.util.io.FileUtil.delete(home.toFile());
        }
    }

    public void testOfferedFromCli22OrWithNoCli() {
        assertFalse(OpenSpecAskAgentAction.shown("2.1.1"));
        assertFalse(OpenSpecAskAgentAction.shown("1.17.0"));
        assertTrue(OpenSpecAskAgentAction.shown("2.2.0"));
        assertTrue("a version, not text: 2.10 is after 2.2", OpenSpecAskAgentAction.shown("2.10.0"));
        assertTrue("no CLI detected: the lookup on click decides", OpenSpecAskAgentAction.shown(null));
    }

    public void testACancelledOrBlankRequestDoesNothing() throws Exception {
        installRouter(".claude");
        OpenSpecAskAgentAction.setRequestForTest(p -> "   ");
        com.intellij.openapi.actionSystem.AnActionEvent event = com.intellij.testFramework.TestActionEvent.createTestEvent(
                com.intellij.openapi.actionSystem.impl.SimpleDataContext.getProjectContext(getProject()));
        new OpenSpecAskAgentAction().actionPerformed(event);
        assertEquals("clipboard-sentinel", clipboard());
        assertTrue(raised.isEmpty());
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
