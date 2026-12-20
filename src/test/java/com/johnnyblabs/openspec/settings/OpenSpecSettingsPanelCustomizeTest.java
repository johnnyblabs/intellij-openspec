package com.johnnyblabs.openspec.settings;

import com.intellij.notification.Notification;
import com.intellij.notification.NotificationType;
import com.intellij.notification.Notifications;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.johnnyblabs.openspec.util.OpenSpecTerminalLauncher;
import com.johnnyblabs.openspec.util.TerminalHandOffTestSupport;
import org.jetbrains.annotations.NotNull;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.util.ArrayList;
import java.util.List;

/** Customize workflows opens the CLI's picker through the CLI the plugin runs, in the terminal or on the clipboard. */
public class OpenSpecSettingsPanelCustomizeTest extends BasePlatformTestCase {

    private static final String PICKER = "'/opt/openspec 2.4/bin/openspec' config profile";
    private final List<Notification> raised = new ArrayList<>();

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(Notifications.TOPIC, new Notifications() {
            @Override
            public void notify(@NotNull Notification notification) {
                raised.add(notification);
            }
        });
        CopyPasteManager.getInstance().setContents(new StringSelection("before"));
    }

    public void testThePickerRunsTheConfiguredCliAndTheBannerWaits() {
        List<String> lines = TerminalHandOffTestSupport.handOffs(getProject(), getTestRootDisposable(),
                TerminalHandOffTestSupport.CONFIGURED, true);
        OpenSpecSettingsPanel panel = new OpenSpecSettingsPanel(getProject());
        assertFalse(panel.isCustomizeBannerVisible());

        panel.clickCustomizeWorkflowsForTest();

        assertEquals(List.of(PICKER), lines);
        assertEquals(List.of("OpenSpec"), TerminalHandOffTestSupport.tabs());
        assertTrue("the I'm done banner waits for the picker", panel.isCustomizeBannerVisible());
        assertTrue(raised.isEmpty());
    }

    public void testWithNoTerminalThePickerIsCopiedWithTheProfilesLink() {
        TerminalHandOffTestSupport.handOffs(getProject(), getTestRootDisposable(),
                TerminalHandOffTestSupport.CONFIGURED, false);
        OpenSpecSettingsPanel panel = new OpenSpecSettingsPanel(getProject());

        panel.clickCustomizeWorkflowsForTest();

        assertEquals(PICKER, CopyPasteManager.getInstance().getContents(DataFlavor.stringFlavor));
        assertFalse(panel.isCustomizeBannerVisible());
        assertEquals(1, raised.size());
        Notification n = raised.get(0);
        assertEquals(NotificationType.WARNING, n.getType());
        assertEquals("Customize workflows", n.getTitle());
        assertEquals(OpenSpecTerminalLauncher.fallbackMessage(PICKER), n.getContent());
        assertEquals(List.of("About profiles…"), n.getActions().stream().map(a -> a.getTemplateText()).toList());
    }
}
