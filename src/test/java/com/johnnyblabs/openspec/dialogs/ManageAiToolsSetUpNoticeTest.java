package com.johnnyblabs.openspec.dialogs;

import com.intellij.notification.Notification;
import com.intellij.notification.Notifications;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.johnnyblabs.openspec.ModalityCallScanner;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Setting up a tool in Manage AI Tools says what it did: OpenSpec wrote the agent's commands and prompts are copied for
 * it. Without Direct API it also points to generating inside the IDE, with a "Set up Direct API…" action.
 */
public class ManageAiToolsSetUpNoticeTest extends BasePlatformTestCase {

    private final List<Notification> raised = new ArrayList<>();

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
    }

    private Notification last() {
        assertFalse("a notification was raised", raised.isEmpty());
        return raised.get(raised.size() - 1);
    }

    private static List<String> actionTexts(Notification n) {
        return n.getActions().stream().map(a -> a.getTemplatePresentation().getText()).toList();
    }

    public void testTheNoticeSaysWhatSettingUpTheAgentDid() {
        String notice = ManageAiToolsDialog.toolSetUpNotice("Claude Code", true, false, null);

        assertTrue(notice, notice.startsWith("Claude Code is set up: OpenSpec wrote its /opsx commands to this project."));
        assertTrue(ManageAiToolsDialog.toolSetUpNotice("Claude Code", true, true, null)
                .startsWith("Claude Code is set up: OpenSpec wrote its skills to this project."));
        assertTrue(notice, notice.contains("\"Copy for Claude Code\""));
        assertFalse("with Direct API configured, no need to point at it", notice.contains("Direct API"));
    }

    public void testWithoutDirectApiItPointsToGeneratingInTheIde() {
        ManageAiToolsDialog.notifySucceeded(getProject(), "Adding Claude Code", "Claude Code", false, true, null);

        assertTrue(last().getContent(), last().getContent().endsWith("To generate inside the IDE instead, set up Direct API."));
        assertEquals(List.of(ManageAiToolsDialog.SET_UP_DIRECT_API), actionTexts(last()));
    }

    public void testWithDirectApiThereIsNoSetUpAction() {
        ManageAiToolsDialog.notifySucceeded(getProject(), "Configuring Cursor", "Cursor", true, true, null);

        assertEquals(ManageAiToolsDialog.toolSetUpNotice("Cursor", true, true, null), last().getContent());
        assertTrue(actionTexts(last()).isEmpty());
    }

    public void testUpdateStillJustSaysDone() {
        ManageAiToolsDialog.notifySucceeded(getProject(), "Updating Claude Code", null, false, true, null);

        assertEquals("Updating Claude Code — done", last().getContent());
        assertTrue(actionTexts(last()).isEmpty());
    }

    /**
     * Install shows the line CLI 2.4.1 printed about the team's choice (init-records on 2.4.1): a save, with an action
     * that opens the file it named; a refusal or a store skip as a warning with no action.
     */
    public void testInstallShowsTheCliLineAboutTheChoice() throws Exception {
        java.nio.file.Path cases = com.johnnyblabs.openspec.util.FixtureVersions.CLI.resolve("2.4.1/init-records");
        String title = "Installing skills into this project";
        var saved = com.johnnyblabs.openspec.services.InitScopeReport.from(
                java.nio.file.Files.readString(cases.resolve("config-yml/init.stdout")));
        ManageAiToolsDialog.notifySucceeded(getProject(), title, null, false, true, null, saved);
        assertEquals(title + " \u2014 done. " + saved.text(), last().getContent());
        assertEquals(com.intellij.notification.NotificationType.INFORMATION, last().getType());
        assertEquals("the action names the file the CLI edited", List.of("Open config.yml"), actionTexts(last()));

        for (String refused : List.of("read-only", "anchor-global", "store-pointer")) {
            var report = com.johnnyblabs.openspec.services.InitScopeReport.from(
                    java.nio.file.Files.readString(cases.resolve(refused + "/init.stdout")));
            ManageAiToolsDialog.notifySucceeded(getProject(), title, null, false, true, null, report);
            assertEquals(refused, title + " \u2014 done. " + report.text(), last().getContent());
            assertEquals(refused, com.intellij.notification.NotificationType.WARNING, last().getType());
            assertTrue(refused, actionTexts(last()).isEmpty());
        }

        ManageAiToolsDialog.notifySucceeded(getProject(), title, null, false, true, null, null);
        assertEquals("nothing printed, nothing added", title + " \u2014 done", last().getContent());
    }

    /** Only the install reads the report: a tool's set-up notice keeps its own wording. */
    public void testTheRunReadsTheReportForTheInstallOnly() throws Exception {
        // A Windows checkout has CRLF line ends; the expected text below spans lines with \n.
        String source = java.nio.file.Files.readString(ModalityCallScanner.mainSource("dialogs/ManageAiToolsDialog.java"))
                .replace("\r\n", "\n");
        assertTrue(source.contains("report = setUpTool == null\n                                ? com.johnnyblabs.openspec.services.InitScopeReport.from(result.stdout()) : null;"));
        assertTrue(source.contains("notifySucceeded(project, title, setUpTool, directApiConfigured(), twoX, note, report);"));
    }

    /** Add and Configure set a tool up, so they pass its name; Update covers every tool, so it doesn't. */
    public void testAddAndConfigurePassTheToolSoTheyGetTheSetUpNotice() throws Exception {
        String source = java.nio.file.Files.readString(ModalityCallScanner.mainSource("dialogs/ManageAiToolsDialog.java"));

        assertEquals("Adding sets up the tool", 1, count(source, "runCliAction(() -> addArgs(project, tool.cliId()),"));
        assertEquals("Configuring sets up the tool", 1, count(source, "runCliAction(() -> configureArgs(project, tool),"));
        assertEquals(2, count(source, " + tool.name(), tool.name(), btn));"));
        assertTrue(source.contains("runCliAction(com.johnnyblabs.openspec.util.CliCommands.update(), \"Updating \" + tool.name(), null, sourceButton);"));
    }

    private static int count(String text, String needle) {
        int n = 0;
        for (int i = text.indexOf(needle); i >= 0; i = text.indexOf(needle, i + 1)) n++;
        return n;
    }

    public void testTheSubtitleSaysTheseAreAgentsNotInIdeGeneration() {
        String v1 = ManageAiToolsDialog.subtitle(false);
        String v2 = ManageAiToolsDialog.subtitle(true);
        assertTrue(v1, v1.startsWith("AI coding agents that run OpenSpec's /opsx commands."));
        assertTrue(v2, v2.startsWith("AI coding agents that run OpenSpec's skills."));
        assertTrue(v2, v2.contains("set up Direct API in Settings"));
    }

    /** The CLI line: the detected version, or with none, the project's layout (2.x when it has a multi-tool list). */
    public void testTheLineComesFromTheCliOrTheLayout() throws Exception {
        assertFalse(ManageAiToolsDialog.cli2x("1.17.0", null));
        assertTrue(ManageAiToolsDialog.cli2x("2.0.0", null));
        assertTrue(ManageAiToolsDialog.cli2x("2.1.1", null));
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("line");
        try {
            assertFalse("an empty project reads as 1.x", ManageAiToolsDialog.cli2x(null, dir));
            java.nio.file.Files.createDirectories(dir.resolve(".agents/skills"));
            java.nio.file.Files.writeString(dir.resolve(".agents/skills/.openspec-target"), "claude\ncodex\n");
            assertTrue("a multi-tool list reads as 2.x", ManageAiToolsDialog.cli2x(null, dir));
        } finally {
            com.intellij.openapi.util.io.FileUtil.delete(dir.toFile());
        }
    }

    /** The CLI's setup note is passed on as it prints it: Hermes on 1.x and 2.x, GSD on 2.1, none after a machine add. */
    public void testTheCliSetupNoteIsPassedOn() throws Exception {
        var hermes = com.johnnyblabs.openspec.services.AiToolRegistry.byId("hermes");
        // The note is the one the CLI printed (a captured 2.1.1 run, project already set up, plain init).
        String on211 = com.johnnyblabs.openspec.services.AiToolRegistry.setupLineFrom(java.nio.file.Files.readString(
                java.nio.file.Path.of("src/test/resources/fixtures/cli/2.1.1/setup-notes/hermes-default-keep-existing.out")));
        assertNotNull(on211);
        assertTrue(on211, on211.contains("hermes skills trust"));
        assertNull("no note printed, none passed on", com.johnnyblabs.openspec.services.AiToolRegistry.setupLineFrom(
                java.nio.file.Files.readString(java.nio.file.Path.of("src/test/resources/fixtures/cli/2.1.1/setup-notes/hermes-default.out"))));

        String notice = ManageAiToolsDialog.toolSetUpNotice("Hermes Agent", true, true, on211);
        assertTrue(notice, notice.endsWith(" " + on211));
        assertTrue(on211, on211.startsWith("Setup required for Hermes Agent: "));
        // The CLI's name for the tool is kept, even where the plugin's would differ.
        String asPrinted = "Setup required for Hermes (CLI name): run hermes skills trust.";
        assertTrue(ManageAiToolsDialog.toolSetUpNotice("Hermes Agent", true, true, asPrinted).endsWith(" " + asPrinted));
    }

    public void testASetupThatStopsAtTheGlobalSkillGuardOffersInitInTheTerminal() {
        String stderr = com.johnnyblabs.openspec.util.UpdateGuardCases.run("2.4.1", "init-machine").stderr();
        ManageAiToolsDialog.warnFailed(getProject(), "Adding Claude Code", stderr);

        Notification n = last();
        assertEquals(com.intellij.notification.NotificationType.WARNING, n.getType());
        assertTrue(n.getContent(), n.getContent().startsWith("Adding Claude Code failed: "));
        assertTrue("the CLI's message is kept", n.getContent().contains("Global skills were left unchanged."));
        assertEquals(List.of(ManageAiToolsDialog.INIT_IN_TERMINAL), actionTexts(n));
        assertTrue(n.getContent().endsWith(" " + ManageAiToolsDialog.GUARD_RETRY));

        // The action opens the terminal with the plugin's CLI and `init --scope global`, the failed run's scope: never
        // --force, never --tools (update-guard/init-terminal-global*).
        List<String> launched = com.johnnyblabs.openspec.util.TerminalHandOffTestSupport.handOffs(getProject(),
                getTestRootDisposable(), com.johnnyblabs.openspec.util.TerminalHandOffTestSupport.CONFIGURED, true);
        Notification.fire(n, n.getActions().get(0), null);
        assertEquals(List.of("'/opt/openspec 2.4/bin/openspec' init --scope global"), launched);
        assertEquals(List.of(ManageAiToolsDialog.INIT_TAB), com.johnnyblabs.openspec.util.TerminalHandOffTestSupport.tabs());
        assertTrue("the notice expires once used", n.isExpired());
    }

    public void testAnyOtherFailureIsAPlainWarning() {
        ManageAiToolsDialog.warnFailed(getProject(), "Adding Claude Code", "Error: something else\n");

        Notification n = last();
        assertEquals("Adding Claude Code failed: Error: something else", n.getContent());
        assertTrue(n.getActions().isEmpty());
    }
}
