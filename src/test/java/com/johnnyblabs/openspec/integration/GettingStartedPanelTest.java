package com.johnnyblabs.openspec.integration;

import com.johnnyblabs.openspec.settings.OpenSpecSettings;
import com.johnnyblabs.openspec.toolwindow.GettingStartedPanel;

/**
 * Integration test for GettingStartedPanel state detection.
 * Uses the real IntelliJ project fixture with openspec/ directory.
 */
public class GettingStartedPanelTest extends OpenSpecIntegrationTestBase {

    public void testDetectsReadyWhenChangesExist() {
        // The test fixture has an initialized openspec/ project with changes
        OpenSpecSettings settings = OpenSpecSettings.getInstance(getProject());
        settings.setPreferredDeliveryMethod("clipboard");

        GettingStartedPanel panel = new GettingStartedPanel(getProject());
        assertEquals(GettingStartedPanel.State.READY, panel.detectState());
    }

    public void testDetectsNoAiConfiguredWhenDeliveryMethodEmpty() {
        // Remove all changes and archives so the state check reaches NO_AI_CONFIGURED
        com.intellij.openapi.vfs.VirtualFile changesDir = myFixture.findFileInTempDir("openspec/changes");
        if (changesDir != null) {
            try {
                com.intellij.openapi.application.WriteAction.run(() -> {
                    for (com.intellij.openapi.vfs.VirtualFile child : changesDir.getChildren()) {
                        if (child.isDirectory()) {
                            child.delete(this);
                        }
                    }
                });
            } catch (Exception e) {
                fail("Failed to clean changes dir: " + e.getMessage());
            }
        }

        OpenSpecSettings settings = OpenSpecSettings.getInstance(getProject());
        settings.setPreferredDeliveryMethod("");

        GettingStartedPanel panel = new GettingStartedPanel(getProject());
        assertEquals(GettingStartedPanel.State.NO_AI_CONFIGURED, panel.detectState());
    }

    public void testDetectsNoChangesWhenDeliveryConfiguredButNoChanges() {
        // Remove all changes from the fixture
        com.intellij.openapi.vfs.VirtualFile changesDir = myFixture.findFileInTempDir("openspec/changes");
        if (changesDir != null) {
            for (com.intellij.openapi.vfs.VirtualFile child : changesDir.getChildren()) {
                if (child.isDirectory() && !"archive".equals(child.getName())) {
                    try {
                        com.intellij.openapi.application.WriteAction.run(() -> child.delete(this));
                    } catch (Exception e) {
                        fail("Failed to delete change dir: " + e.getMessage());
                    }
                }
            }
        }

        OpenSpecSettings settings = OpenSpecSettings.getInstance(getProject());
        settings.setPreferredDeliveryMethod("clipboard");

        GettingStartedPanel panel = new GettingStartedPanel(getProject());
        assertEquals(GettingStartedPanel.State.NO_CHANGES, panel.detectState());
    }

    public void testDetectsReadyWhenOnlyArchivedChangesExist() {
        // Remove active changes but keep archive with content
        com.intellij.openapi.vfs.VirtualFile changesDir = myFixture.findFileInTempDir("openspec/changes");
        if (changesDir != null) {
            try {
                com.intellij.openapi.application.WriteAction.run(() -> {
                    // Remove active changes
                    for (com.intellij.openapi.vfs.VirtualFile child : changesDir.getChildren()) {
                        if (child.isDirectory() && !"archive".equals(child.getName())) {
                            child.delete(this);
                        }
                    }
                    // Ensure archive exists with content
                    com.intellij.openapi.vfs.VirtualFile archive = changesDir.findChild("archive");
                    if (archive == null) {
                        archive = changesDir.createChildDirectory(this, "archive");
                    }
                    if (archive.getChildren().length == 0) {
                        archive.createChildDirectory(this, "2026-01-01-old-change");
                    }
                });
            } catch (Exception e) {
                fail("Failed to setup archive: " + e.getMessage());
            }
        }

        OpenSpecSettings settings = OpenSpecSettings.getInstance(getProject());
        settings.setPreferredDeliveryMethod("clipboard");

        GettingStartedPanel panel = new GettingStartedPanel(getProject());
        assertEquals(GettingStartedPanel.State.READY, panel.detectState());
    }

    public void testDetectsReadyWithArchivesEvenWithoutDeliveryMethod() {
        // Archive exists but no delivery method — should still be READY
        // because the project has been actively used
        com.intellij.openapi.vfs.VirtualFile changesDir = myFixture.findFileInTempDir("openspec/changes");
        if (changesDir != null) {
            try {
                com.intellij.openapi.application.WriteAction.run(() -> {
                    for (com.intellij.openapi.vfs.VirtualFile child : changesDir.getChildren()) {
                        if (child.isDirectory() && !"archive".equals(child.getName())) {
                            child.delete(this);
                        }
                    }
                    com.intellij.openapi.vfs.VirtualFile archive = changesDir.findChild("archive");
                    if (archive == null) {
                        archive = changesDir.createChildDirectory(this, "archive");
                    }
                    if (archive.getChildren().length == 0) {
                        archive.createChildDirectory(this, "2026-01-01-old-change");
                    }
                });
            } catch (Exception e) {
                fail("Failed to setup archive: " + e.getMessage());
            }
        }

        OpenSpecSettings settings = OpenSpecSettings.getInstance(getProject());
        settings.setPreferredDeliveryMethod("");

        GettingStartedPanel panel = new GettingStartedPanel(getProject());
        assertEquals(GettingStartedPanel.State.READY, panel.detectState());
    }

    public void testEmptyArchiveDoesNotCountAsReady() {
        // Archive directory exists but is empty — should NOT be READY
        com.intellij.openapi.vfs.VirtualFile changesDir = myFixture.findFileInTempDir("openspec/changes");
        if (changesDir != null) {
            try {
                com.intellij.openapi.application.WriteAction.run(() -> {
                    for (com.intellij.openapi.vfs.VirtualFile child : changesDir.getChildren()) {
                        if (child.isDirectory()) {
                            child.delete(this);
                        }
                    }
                    // Create empty archive
                    changesDir.createChildDirectory(this, "archive");
                });
            } catch (Exception e) {
                fail("Failed to setup empty archive: " + e.getMessage());
            }
        }

        OpenSpecSettings settings = OpenSpecSettings.getInstance(getProject());
        settings.setPreferredDeliveryMethod("clipboard");

        GettingStartedPanel panel = new GettingStartedPanel(getProject());
        assertEquals(GettingStartedPanel.State.NO_CHANGES, panel.detectState());
    }

    /** The archive holds only {@code entries}, made by {@code make}, and there is no active change. */
    private void onlyInArchive(com.intellij.util.ThrowableConsumer<com.intellij.openapi.vfs.VirtualFile, java.io.IOException> make) {
        com.intellij.openapi.vfs.VirtualFile changesDir = myFixture.findFileInTempDir("openspec/changes");
        assertNotNull(changesDir);
        try {
            com.intellij.openapi.application.WriteAction.run(() -> {
                for (com.intellij.openapi.vfs.VirtualFile child : changesDir.getChildren()) child.delete(this);
                make.consume(changesDir.createChildDirectory(this, "archive"));
            });
        } catch (java.io.IOException e) {
            fail("Failed to set up the archive: " + e.getMessage());
        }
        OpenSpecSettings.getInstance(getProject()).setPreferredDeliveryMethod("clipboard");
    }

    public void testAHiddenFileInTheArchiveIsNotAnArchivedChange() {
        onlyInArchive(archive -> archive.createChildData(this, ".DS_Store"));
        assertEquals(GettingStartedPanel.State.NO_CHANGES, new GettingStartedPanel(getProject()).detectState());
    }

    public void testAHiddenFolderInTheArchiveIsNotAnArchivedChange() {
        // openspec list --archived and the CLI's archived-change discovery drop it (change-discovery captures).
        onlyInArchive(archive -> archive.createChildDirectory(this, ".trash"));
        assertEquals(GettingStartedPanel.State.NO_CHANGES, new GettingStartedPanel(getProject()).detectState());
    }

    public void testAFileInTheArchiveIsNotAnArchivedChange() {
        onlyInArchive(archive -> archive.createChildData(this, "notes.md"));
        assertEquals(GettingStartedPanel.State.NO_CHANGES, new GettingStartedPanel(getProject()).detectState());
    }

    public void testAnArchivedChangeBesideHiddenEntriesMakesTheProjectUsed() {
        onlyInArchive(archive -> {
            archive.createChildData(this, ".DS_Store");
            archive.createChildDirectory(this, "2026-01-01-old-change");
        });
        assertEquals(GettingStartedPanel.State.READY, new GettingStartedPanel(getProject()).detectState());
    }

    public void testAFolderNamedArchiveInTheArchiveIsNotAnArchivedChange() {
        // The reserved name is never a change, so Getting Started and the List action agree.
        onlyInArchive(archive -> archive.createChildDirectory(this, "archive"));
        assertEquals(GettingStartedPanel.State.NO_CHANGES, new GettingStartedPanel(getProject()).detectState());
    }

    public void testAnArchivedChangeInTheLegacyArchiveFolderMakesTheProjectUsed() {
        // openspec/archive/, read when changes/archive/ is absent (OpenSpecFileUtil.getArchiveDir), as List reads it.
        com.intellij.openapi.vfs.VirtualFile root = myFixture.findFileInTempDir("openspec");
        com.intellij.openapi.vfs.VirtualFile changesDir = root.findChild("changes");
        try {
            com.intellij.openapi.application.WriteAction.run(() -> {
                for (com.intellij.openapi.vfs.VirtualFile child : changesDir.getChildren()) child.delete(this);
                root.createChildDirectory(this, "archive").createChildDirectory(this, "2025-01-01-old");
            });
        } catch (java.io.IOException e) {
            fail(e.getMessage());
        }
        OpenSpecSettings.getInstance(getProject()).setPreferredDeliveryMethod("clipboard");
        assertEquals(GettingStartedPanel.State.READY, new GettingStartedPanel(getProject()).detectState());
    }
}
