package com.johnnyblabs.openspec.util;

import com.intellij.notification.Notification;
import com.intellij.notification.Notifications;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import org.jetbrains.annotations.NotNull;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.util.ArrayList;
import java.util.List;

import static com.johnnyblabs.openspec.util.TerminalHandOffTestSupport.CONFIGURED;
import static com.johnnyblabs.openspec.util.TerminalHandOffTestSupport.CONFIGURED_UPDATE;

/**
 * Terminal hand-offs run the CLI the plugin runs: a CLI path set in Settings that the shell's PATH doesn't find
 * reaches the terminal, and the clipboard when no terminal opens. The update preview, the global-skill guard and
 * Customize workflows and the legacy cleanup are checked in their own tests.
 */
public class TerminalHandOffTest extends BasePlatformTestCase {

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
        CopyPasteManager.getInstance().setContents(new StringSelection("before"));
    }

    private static String clipboard() {
        return CopyPasteManager.getInstance().getContents(DataFlavor.stringFlavor);
    }

    public void testTheTerminalGetsTheConfiguredCli() {
        List<String> lines = TerminalHandOffTestSupport.handOffs(getProject(), getTestRootDisposable(), CONFIGURED, true);
        int[] opened = {0};

        OpenSpecTerminalLauncher.handOff(getProject(), "openspec update", CliCommands.updateInTerminal(),
                () -> opened[0]++, line -> fail("the terminal opened"));

        assertEquals(List.of(CONFIGURED_UPDATE), lines);
        assertEquals("the tab keeps its short name, not the path", List.of("openspec update"),
                TerminalHandOffTestSupport.tabs());
        assertEquals(1, opened[0]);
        assertEquals("the clipboard is left alone", "before", clipboard());
        assertTrue(raised.isEmpty());
    }

    public void testWithNoTerminalTheSameLineIsCopiedAndTheNoticeSaysSo() {
        TerminalHandOffTestSupport.handOffs(getProject(), getTestRootDisposable(), CONFIGURED, false);

        OpenSpecTerminalLauncher.handOff(getProject(), "openspec update", CliCommands.updateInTerminal(),
                () -> fail("no terminal opened"), null);

        assertEquals(CONFIGURED_UPDATE, clipboard());
        assertEquals(List.of(OpenSpecTerminalLauncher.fallbackMessage(CONFIGURED_UPDATE)),
                raised.stream().map(Notification::getContent).toList());
    }

    public void testACallersOwnNoticeGetsTheCopiedLine() {
        TerminalHandOffTestSupport.handOffs(getProject(), getTestRootDisposable(), CONFIGURED, false);
        List<String> copied = new ArrayList<>();

        OpenSpecTerminalLauncher.handOff(getProject(), "OpenSpec", CliCommands.pickWorkflowsInTerminal(), null,
                copied::add);

        String line = "'/opt/openspec 2.4/bin/openspec' config profile";
        assertEquals(List.of(line), copied);
        assertEquals(line, clipboard());
        assertTrue("the caller's notice replaces the default one", raised.isEmpty());
    }

    public void testWithNoDetectedCliTheTerminalFindsOpenspecOnItsPath() {
        List<String> lines = TerminalHandOffTestSupport.handOffs(getProject(), getTestRootDisposable(), null, true);

        OpenSpecTerminalLauncher.handOff(getProject(), "openspec update", CliCommands.updateInTerminal(), null, null);

        assertEquals(List.of("openspec update"), lines);
    }

    public void testTheShellSettingDecidesTheQuoting() {
        List<String> lines = TerminalHandOffTestSupport.handOffs(getProject(), getTestRootDisposable(), CONFIGURED, true);
        OpenSpecTerminalLauncher.setShellForTest("/opt/homebrew/bin/pwsh -NoLogo");

        OpenSpecTerminalLauncher.handOff(getProject(), "openspec init", CliCommands.initInTerminal(), null, null);

        assertEquals(List.of("& '/opt/openspec 2.4/bin/openspec' init --scope global"), lines);
    }

    public void testTheTerminalsOwnShellSettingIsRead() {
        if (com.intellij.openapi.util.SystemInfo.isWindows) return;
        List<String> lines = TerminalHandOffTestSupport.handOffs(getProject(), getTestRootDisposable(), CONFIGURED, true);
        OpenSpecTerminalLauncher.setShellForTest(null);
        String shell = org.jetbrains.plugins.terminal.TerminalProjectOptionsProvider.getInstance(getProject()).getShellPath();
        TerminalCommand.Shell family = TerminalCommand.shellOf(shell, getProject().getBasePath(), false);

        OpenSpecTerminalLauncher.handOff(getProject(), "openspec update", CliCommands.updateInTerminal(), null, null);

        assertEquals("the line follows the IDE's shell setting (" + shell + ")",
                List.of(TerminalCommand.line(CONFIGURED, family, "update")), lines);
        assertTrue("anti-vacuity: the configured path is quoted, not dropped", lines.get(0).contains(CONFIGURED));
    }

    public void testAClosedProjectGetsNoTerminal() {
        List<String> lines = TerminalHandOffTestSupport.handOffs(getProject(), getTestRootDisposable(), CONFIGURED, true);
        com.intellij.mock.MockProject closed = new com.intellij.mock.MockProject(null, getTestRootDisposable());
        com.intellij.openapi.util.Disposer.dispose(closed);
        assertTrue(closed.isDisposed());

        OpenSpecTerminalLauncher.handOff(closed, "openspec update", CliCommands.updateInTerminal(),
                () -> fail("no terminal for a closed project"), line -> fail("nothing copied for a closed project"));

        assertTrue(lines.isEmpty());
        assertEquals("before", clipboard());
    }

    /**
     * Customize workflows runs inside the modal Settings dialog. The shell is read on a pooled thread, so the terminal
     * opens from a later EDT event: posted without the dialog's modality, it would wait until Settings closes.
     */
    public void testTheTerminalOpensWhileAModalDialogIsUp() throws Exception {
        List<String> lines = TerminalHandOffTestSupport.handOffs(getProject(), getTestRootDisposable(), CONFIGURED, true);
        OpenSpecTerminalLauncher.setHandOffInlineForTest(false);
        Object dialog = new Object();
        int[] opened = {0};
        boolean openedWhileModal;
        com.intellij.openapi.application.impl.LaterInvocator.enterModal(dialog);
        try {
            OpenSpecTerminalLauncher.handOff(getProject(), "OpenSpec", CliCommands.pickWorkflowsInTerminal(),
                    () -> opened[0]++, null);
            long end = System.currentTimeMillis() + 10_000;
            while (lines.isEmpty() && System.currentTimeMillis() < end) {
                com.intellij.testFramework.PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
                Thread.sleep(20);
            }
            openedWhileModal = !lines.isEmpty() && opened[0] == 1;
        } finally {
            com.intellij.openapi.application.impl.LaterInvocator.leaveModal(dialog);
            com.intellij.testFramework.PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
        }

        assertEquals("the hand-off must arrive at all", List.of("'/opt/openspec 2.4/bin/openspec' config profile"), lines);
        assertTrue("the terminal must open while the dialog is up, not after it closes", openedWhileModal);
    }

    /** The scan behind the modal test: every invokeLater in the launcher passes a modality. */
    public void testEveryInvokeLaterInTheLauncherPassesAModality() throws Exception {
        List<com.johnnyblabs.openspec.ModalityCallScanner.Call> calls = com.johnnyblabs.openspec.ModalityCallScanner.calls(
                com.johnnyblabs.openspec.ModalityCallScanner.mainSource("util/OpenSpecTerminalLauncher.java"));
        assertFalse("anti-vacuity: the launcher posts back to the EDT", calls.isEmpty());
        assertEquals(List.of(), calls.stream().filter(c -> !c.hasSecondArgument()).map(c -> "line " + c.line()).toList());
    }
}
