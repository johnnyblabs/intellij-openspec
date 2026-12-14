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

/** A terminal hand-off that can't open a terminal copies the command, as its notice says, and says so. */
public class OpenSpecTerminalLaunchOrCopyTest extends BasePlatformTestCase {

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

    @Override
    protected void tearDown() throws Exception {
        try {
            OpenSpecTerminalLauncher.setLaunchForTest(null);
        } finally {
            super.tearDown();
        }
    }

    private static String clipboard() {
        return CopyPasteManager.getInstance().getContents(DataFlavor.stringFlavor);
    }

    public void testWithNoTerminalTheCommandIsCopiedAndTheNoticeSaysSo() {
        CopyPasteManager.getInstance().setContents(new StringSelection("before"));
        OpenSpecTerminalLauncher.setLaunchForTest(command -> false);

        assertFalse(OpenSpecTerminalLauncher.launchOrCopy(getProject(), "openspec update", "openspec update"));

        assertEquals("openspec update", clipboard());
        assertEquals(List.of(OpenSpecTerminalLauncher.fallbackMessage("openspec update")),
                raised.stream().map(Notification::getContent).toList());
    }

    public void testAnOpenedTerminalLeavesTheClipboardAlone() {
        CopyPasteManager.getInstance().setContents(new StringSelection("before"));
        List<String> launched = new ArrayList<>();
        OpenSpecTerminalLauncher.setLaunchForTest(command -> launched.add(command));

        assertTrue(OpenSpecTerminalLauncher.launchOrCopy(getProject(), "openspec update", "openspec update"));

        assertEquals(List.of("openspec update"), launched);
        assertEquals("before", clipboard());
        assertTrue(raised.isEmpty());
    }
}
