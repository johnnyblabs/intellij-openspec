package com.johnnyblabs.openspec.integration;

import com.intellij.notification.NotificationType;
import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.services.ChangeService;
import com.johnnyblabs.openspec.util.OpenSpecNotifier;
import org.mockito.MockedStatic;

import java.io.InputStream;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

/**
 * End-to-end reproduction of the change-metadata tolerance bug through the real {@link ChangeService}.
 * Writes a captured 1.7.0 {@code .openspec.yaml} into a change dir and asserts both symptoms are gone:
 * a CLI-valid file carrying newer keys loads to non-null metadata and fires NO parse-error balloon; a
 * genuinely malformed file still degrades to null metadata and fires exactly one warning (the positive
 * control proving the never()-assertion above can actually fail).
 */
public class ChangeServiceMetadataToleranceTest extends OpenSpecIntegrationTestBase {

    private static byte[] fixture(String name) {
        String path = "/fixtures/cli/1.7.0/change-metadata/" + name;
        try (InputStream is = ChangeServiceMetadataToleranceTest.class.getResourceAsStream(path)) {
            if (is == null) {
                throw new IllegalStateException("Fixture not found: " + path);
            }
            return is.readAllBytes();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void writeChange(String name, byte[] metaBytes) throws Exception {
        VirtualFile changesDir = getChangesDir();
        assertNotNull("changes dir", changesDir);
        WriteAction.runAndWait(() -> {
            VirtualFile dir = changesDir.createChildDirectory(this, name);
            VirtualFile meta = dir.createChildData(this, ".openspec.yaml");
            meta.setBinaryContent(metaBytes);
        });
    }

    private static Change byName(List<Change> changes, String name) {
        return changes.stream().filter(c -> name.equals(c.getName())).findFirst().orElse(null);
    }

    public void testValidGoalFileLoadsWithoutBalloon() throws Exception {
        writeChange("goal-change", fixture("new-change-goal.openspec.yaml"));
        ChangeService changeService = getProject().getService(ChangeService.class);

        try (MockedStatic<OpenSpecNotifier> notif = mockStatic(OpenSpecNotifier.class)) {
            List<Change> changes = changeService.getActiveChanges();

            Change goal = byName(changes, "goal-change");
            assertNotNull("goal-change discovered", goal);
            assertNotNull("metadata parsed (not dropped)", goal.getMetadata());
            assertEquals("spec-driven", goal.getMetadata().getSchema());
            assertEquals("Honor upstream change metadata so a CLI-valid file never red-flags",
                    goal.getMetadata().getGoal());

            // The regression: no ".openspec.yaml parse error" balloon for a CLI-valid file.
            notif.verify(() -> OpenSpecNotifier.notify(
                    any(Project.class), any(), any(), contains(".openspec.yaml parse error"),
                    any(NotificationType.class)), never());
        }
    }

    public void testMalformedFileStillWarns() throws Exception {
        writeChange("broken-change", fixture("malformed.openspec.yaml"));
        ChangeService changeService = getProject().getService(ChangeService.class);

        try (MockedStatic<OpenSpecNotifier> notif = mockStatic(OpenSpecNotifier.class)) {
            List<Change> changes = changeService.getActiveChanges();

            Change broken = byName(changes, "broken-change");
            assertNotNull("broken-change still discovered", broken);
            assertNull("genuinely malformed YAML yields null metadata", broken.getMetadata());

            // Positive control: a real syntax error DOES still warn (so the never() assertion can fail).
            notif.verify(() -> OpenSpecNotifier.notify(
                    any(Project.class), any(), any(), contains(".openspec.yaml parse error"),
                    any(NotificationType.class)));
        }
    }

    private void rewrite(String name, byte[] metaBytes) throws Exception {
        VirtualFile meta = getChangesDir().findChild(name).findChild(".openspec.yaml");
        WriteAction.runAndWait(() -> meta.setBinaryContent(metaBytes));
    }

    private static void verifyWarnings(MockedStatic<OpenSpecNotifier> notif, String name, int count) {
        notif.verify(() -> OpenSpecNotifier.notify(any(Project.class), any(), any(),
                contains(".openspec.yaml parse error in '" + name + "'"), any(NotificationType.class)), times(count));
    }

    // Each test uses its own change name: ChangeService is a project service, and the light project outlives a test.

    public void testAMalformedFileWarnsOncePerContent() throws Exception {
        String name = "warn-once-change";
        byte[] a = fixture("malformed.openspec.yaml");
        // The captured file is a deliberate user typo, not a CLI shape; B is the same typo with an edit after it.
        byte[] b = (new String(a, java.nio.charset.StandardCharsets.UTF_8) + "\n# edited\n")
                .getBytes(java.nio.charset.StandardCharsets.UTF_8);
        writeChange(name, a);
        ChangeService changeService = getProject().getService(ChangeService.class);

        try (MockedStatic<OpenSpecNotifier> notif = mockStatic(OpenSpecNotifier.class)) {
            assertNull(byName(changeService.getActiveChanges(), name).getMetadata());
            assertNull(byName(changeService.getActiveChanges(), name).getMetadata());
            verifyWarnings(notif, name, 1);

            rewrite(name, b);
            assertNull("B is still malformed", byName(changeService.getActiveChanges(), name).getMetadata());
            verifyWarnings(notif, name, 2);

            rewrite(name, fixture("baseline-schema-created.openspec.yaml"));
            assertNotNull("fixed", byName(changeService.getActiveChanges(), name).getMetadata());
            verifyWarnings(notif, name, 2);

            // The text last warned about: it warns again only because the fix was remembered.
            rewrite(name, b);
            assertNull(byName(changeService.getActiveChanges(), name).getMetadata());
            verifyWarnings(notif, name, 3);
        }
    }

    public void testHasActiveChangesFollowsTheChangeListAndReadsNoMetadata() throws Exception {
        ChangeService changeService = getProject().getService(ChangeService.class);
        VirtualFile changesDir = getChangesDir();

        assertTrue("the fixture project has an active change", changeService.hasActiveChanges());
        assertEquals(!changeService.getActiveChanges().isEmpty(), changeService.hasActiveChanges());

        WriteAction.runAndWait(() -> {
            for (VirtualFile child : changesDir.getChildren()) {
                if (!child.getName().equals("archive")) child.delete(this);
            }
            changesDir.createChildData(this, "notes.md");
            if (changesDir.findChild("archive") == null) changesDir.createChildDirectory(this, "archive");
        });
        assertFalse("only archive/ and a plain file", changeService.hasActiveChanges());
        assertEquals(!changeService.getActiveChanges().isEmpty(), changeService.hasActiveChanges());

        String name = "has-active-change";
        writeChange(name, fixture("malformed.openspec.yaml"));
        try (MockedStatic<OpenSpecNotifier> notif = mockStatic(OpenSpecNotifier.class)) {
            assertTrue(changeService.hasActiveChanges());
            verifyWarnings(notif, name, 0);
            // Positive control: reading the list does read the metadata.
            assertFalse(changeService.getActiveChanges().isEmpty());
            verifyWarnings(notif, name, 1);
        }

        WriteAction.runAndWait(() -> changesDir.delete(this));
        assertFalse("no changes folder", changeService.hasActiveChanges());
        assertEquals(!changeService.getActiveChanges().isEmpty(), changeService.hasActiveChanges());
    }

    public void testAMalformedFileThatGoesAndComesBackWarnsAgain() throws Exception {
        String name = "comes-back-change";
        byte[] a = fixture("malformed.openspec.yaml");
        writeChange(name, a);
        ChangeService changeService = getProject().getService(ChangeService.class);

        try (MockedStatic<OpenSpecNotifier> notif = mockStatic(OpenSpecNotifier.class)) {
            changeService.getActiveChanges();
            verifyWarnings(notif, name, 1);

            // Gone (a branch switch, or the change deleted), then back with the same typo.
            WriteAction.runAndWait(() -> getChangesDir().findChild(name).delete(this));
            assertNull(byName(changeService.getActiveChanges(), name));
            writeChange(name, a);
            changeService.getActiveChanges();
            verifyWarnings(notif, name, 2);
        }
    }

    public void testReadingTheActiveListKeepsAnArchivedFilesWarning() throws Exception {
        String name = "2026-01-01-archived-broken";
        VirtualFile changesDir = getChangesDir();
        WriteAction.runAndWait(() -> {
            VirtualFile archive = changesDir.findChild("archive");
            if (archive == null) archive = changesDir.createChildDirectory(this, "archive");
            archive.createChildDirectory(this, name).createChildData(this, ".openspec.yaml")
                    .setBinaryContent(fixture("malformed.openspec.yaml"));
        });
        ChangeService changeService = getProject().getService(ChangeService.class);

        try (MockedStatic<OpenSpecNotifier> notif = mockStatic(OpenSpecNotifier.class)) {
            changeService.getArchivedChanges();
            changeService.getActiveChanges(); // its folder holds archive/, whose files it must not forget
            changeService.getArchivedChanges();
            verifyWarnings(notif, name, 1);
        }
    }
}
