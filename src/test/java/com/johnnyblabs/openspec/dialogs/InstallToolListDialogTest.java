package com.johnnyblabs.openspec.dialogs;

import com.johnnyblabs.openspec.util.FixtureVersions;
import com.intellij.openapi.util.Disposer;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.johnnyblabs.openspec.services.AiToolRegistry;
import com.johnnyblabs.openspec.services.AiToolRegistry.AiTool;
import com.johnnyblabs.openspec.services.InstallToolTicks;

import javax.swing.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** The install list: Install needs a tick, its command names the ticked tools into the project, Cancel runs nothing. */
public class InstallToolListDialogTest extends BasePlatformTestCase {

    private InstallToolListDialog open(List<InstallToolTicks.Row> rows) {
        InstallToolListDialog dialog = new InstallToolListDialog(new JPanel(), rows);
        Disposer.register(getTestRootDisposable(), dialog.getDisposable());
        return dialog;
    }

    public void testInstallNeedsATickAndNamesTheTickedToolsIntoTheProject() throws Exception {
        AiTool claude = AiToolRegistry.byId("claude");
        AiTool cursor = AiToolRegistry.byId("cursor");
        AiTool codex = AiToolRegistry.byId("codex");
        InstallToolListDialog dialog = open(List.of(new InstallToolTicks.Row(cursor, true, true),
                new InstallToolTicks.Row(claude, true, false), new InstallToolTicks.Row(codex, false, false)));

        assertTrue(dialog.okEnabledForTest());
        assertEquals(List.of(cursor, claude), dialog.ticked());
        List<String> argv = ManageAiToolsDialog.installArgs(dialog.ticked()).resolve("2.1.1").argv();
        assertEquals(List.of("init", "--tools", InstallToolTicks.toolsArg(List.of(claude, cursor)), "--scope", "project"), argv);

        dialog.setTickedForTest(cursor, false);
        dialog.setTickedForTest(claude, false);
        assertFalse("at least one tool, as upstream's picker requires", dialog.okEnabledForTest());
        dialog.setTickedForTest(codex, true);
        assertTrue(dialog.okEnabledForTest());
    }

    /** The install always names its tools: without --tools, a non-interactive 2.1 init can't choose (captured). */
    public void testTheInstallAlwaysPassesToolsBecauseTheCliCantChooseWithoutThem() throws Exception {
        for (String v : com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("errors/init-scope-project-no-tools.exit",
                java.util.List.of("2.1.0", "2.1.1", "2.2.0"))) {
            Path errors = com.johnnyblabs.openspec.util.FixtureVersions.CLI.resolve(v).resolve("errors");
            assertEquals(v, "1", Files.readString(errors.resolve("init-scope-project-no-tools.exit")).strip());
            assertTrue(v, Files.readString(errors.resolve("init-scope-project-no-tools.stderr"))
                    .contains("No tools detected and no --tools flag provided"));
        }
        List<String> argv = ManageAiToolsDialog.installArgs(List.of(AiToolRegistry.byId("claude"))).requested();
        assertEquals("--tools", argv.get(1));
        assertEquals("claude", argv.get(2));
    }

    public void testNothingTickedOpensWithInstallDisabled() {
        assertFalse(open(List.of(new InstallToolTicks.Row(AiToolRegistry.byId("claude"), false, true))).okEnabledForTest());
    }

    /** An unticked detected row says so, as the CLI's picker marks it; a ticked one doesn't. */
    public void testADetectedRowIsMarkedUntilTicked() {
        AiTool claude = AiToolRegistry.byId("claude");
        AiTool cursor = AiToolRegistry.byId("cursor");
        AiTool codex = AiToolRegistry.byId("codex");
        InstallToolListDialog dialog = open(List.of(new InstallToolTicks.Row(claude, false, true),
                new InstallToolTicks.Row(cursor, true, true), new InstallToolTicks.Row(codex, false, false)));
        assertEquals(claude.name() + InstallToolListDialog.DETECTED, dialog.labelForTest(claude));
        assertEquals(cursor.name(), dialog.labelForTest(cursor));
        assertEquals(codex.name(), dialog.labelForTest(codex));
        assertTrue("the explanation says how detected tools are shown", InstallToolListDialog.EXPLANATION.contains("detected"));
    }

    /**
     * When the install records the team's choice (CLI 2.4.1, InitRecordsContractTest), the list says so and names the
     * file the CLI edits; when it records nothing, it says nothing.
     */
    public void testTheListSaysWhenTheInstallRecordsTheChoice() {
        List<InstallToolTicks.Row> rows = List.of(new InstallToolTicks.Row(AiToolRegistry.byId("claude"), true, true));
        InstallToolListDialog saving = new InstallToolListDialog(new JPanel(), rows, "openspec/config.yml");
        Disposer.register(getTestRootDisposable(), saving.getDisposable());
        List<String> notices = recordsNotices(saving);
        assertEquals(List.of(InstallToolListDialog.records("openspec/config.yml")), notices);
        assertTrue(notices.get(0).contains("<code>skillsScope: project</code>"));
        assertTrue(notices.get(0).contains("<code>openspec/config.yml</code>"));
        assertTrue(notices.get(0).contains("Commit that file"));
        assertTrue(notices.get(0).contains("reformat"));

        assertEquals(List.of(), recordsNotices(open(rows)));
        assertTrue(InstallToolListDialog.records("a<b>").contains("a&lt;b&gt;"));
    }

    private static List<String> recordsNotices(InstallToolListDialog dialog) {
        return com.intellij.util.ui.UIUtil.findComponentsOfType(dialog.createCenterPanel(),
                        com.intellij.ui.components.JBLabel.class).stream()
                .filter(l -> InstallToolListDialog.RECORDS_NAME.equals(l.getAccessibleContext().getAccessibleName()))
                .map(com.intellij.ui.components.JBLabel::getText).toList();
    }

    /** The install's list follows the CLI's picker, which has no preferred tool: Settings' choice isn't read. */
    public void testTheListDoesNotReadThePreferredTool() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/johnnyblabs/openspec/dialogs/ManageAiToolsDialog.java"));
        int start = source.indexOf("private void installIntoProject()");
        String body = source.substring(start, source.indexOf("static com.johnnyblabs.openspec.util.CliArgs installArgs(", start));
        assertFalse(body.contains("getPreferredTool"));
        assertTrue("ticked by the detected CLI's release", body.contains("String version = detectedVersion(project);")
                && body.contains("installEnvironment(basePath), version)"));
    }

    /** The version the list is ticked by is the detected CLI's, and none without one. */
    public void testTheListIsTickedByTheDetectedCliVersion() {
        com.johnnyblabs.openspec.services.CliDetectionService cli =
                org.mockito.Mockito.mock(com.johnnyblabs.openspec.services.CliDetectionService.class);
        org.mockito.Mockito.when(cli.isAvailable()).thenReturn(true);
        org.mockito.Mockito.when(cli.getDetectedVersion()).thenReturn("2.1.1");
        com.intellij.testFramework.ServiceContainerUtil.replaceService(getProject(),
                com.johnnyblabs.openspec.services.CliDetectionService.class, cli, getTestRootDisposable());
        assertEquals("2.1.1", ManageAiToolsDialog.detectedVersion(getProject()));
        org.mockito.Mockito.when(cli.isAvailable()).thenReturn(false);
        assertNull(ManageAiToolsDialog.detectedVersion(getProject()));
    }

    /** Cancel returns before the command is built; the install runs only after the list is confirmed. */
    public void testCancelRunsNothing() throws Exception {
        // A Windows checkout has CRLF line ends; the expected text below spans lines with \n.
        String source = Files.readString(Path.of("src/main/java/com/johnnyblabs/openspec/dialogs/ManageAiToolsDialog.java"))
                .replace("\r\n", "\n");
        int start = source.indexOf("private void installIntoProject()");
        String body = source.substring(start, source.indexOf("static com.johnnyblabs.openspec.util.CliArgs installArgs(", start));
        int cancel = body.indexOf("if (!list.showAndGet()) return;");
        assertTrue(cancel > 0);
        assertTrue(body.indexOf("runCliAction(installArgs(list.ticked())") > cancel);
        assertEquals("one run, after confirming", 1, body.split("runCliAction\\(", -1).length - 1);
        assertTrue("the list opens over Manage AI Tools", body.contains("new InstallToolListDialog(parent, rows, savesTo)"));
        assertTrue("it says what the detected CLI will record, read off the UI thread",
                body.contains("String savesTo = com.johnnyblabs.openspec.services.RecordedSkillsScope.installSaves(\n"
                        + "                    java.nio.file.Path.of(basePath), version);"));
        assertTrue(body.indexOf("String savesTo") < body.indexOf("invokeLater"));
    }
}
