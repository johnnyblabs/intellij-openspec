package com.johnnyblabs.openspec.integration;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.testFramework.HeavyPlatformTestCase;
import com.intellij.testFramework.PlatformTestUtil;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.services.ArchiveJson;
import com.johnnyblabs.openspec.services.ArchiveRefusedException;
import com.johnnyblabs.openspec.services.ChangeService;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.Future;

/**
 * The plugin's own archive on CLI 1.4 with spec sync, into an existing archive folder, against the 1.4.1 capture: the
 * specs are written first and the folder refused after, as 1.4 does, and the message leads with that. On a real disk,
 * because the sync writes with java.nio. The clock's UTC date (2026-10-17) is a day before its local date, as in the
 * capture's zone, so 1.4's UTC naming shows.
 */
public class ArchiveTargetOrderOnDiskTest extends HeavyPlatformTestCase {

    private static final Path CLI = Path.of("src/test/resources/fixtures/cli/archive-1.4.1");
    private static final Clock KIRITIMATI = Clock.fixed(Instant.parse("2026-10-17T12:00:00Z"), ZoneId.of("Pacific/Kiritimati"));

    private Path base;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        base = Path.of(getProject().getBasePath());
        service().setClockForTest(KIRITIMATI);
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), "1.4.1");
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            service().setClockForTest(null);
            CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        } finally {
            super.tearDown();
        }
    }

    private ChangeService service() {
        return getProject().getService(ChangeService.class);
    }

    private static String fixture(String captureCase, String file) throws Exception {
        return Files.readString(CLI.resolve(captureCase).resolve(file)).replace("\r\n", "\n");
    }

    private Change projectFrom(String captureCase, String existingFolder) throws Exception {
        Files.createDirectories(base.resolve("openspec/specs/demo"));
        Files.createDirectories(base.resolve("openspec/changes/c1/specs/demo"));
        Files.createDirectories(base.resolve("openspec/changes/archive/" + existingFolder));
        Files.writeString(base.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(base.resolve("openspec/specs/demo/spec.md"), fixture(captureCase, "demo/main-before.md"));
        Files.writeString(base.resolve("openspec/changes/c1/proposal.md"), "## Why\n\nx\n");
        Files.writeString(base.resolve("openspec/changes/c1/specs/demo/spec.md"), fixture(captureCase, "demo/delta.md"));
        VfsUtil.markDirtyAndRefresh(false, true, true, LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base));
        return service().getActiveChanges().stream().filter(c -> c.getName().equals("c1")).findFirst().orElseThrow();
    }

    private Object archive(Change change) throws Exception {
        Object[] box = new Object[1];
        Future<?> work = ApplicationManager.getApplication().executeOnPooledThread(() -> {
            try {
                box[0] = service().archiveChange(change, true);
            } catch (Exception e) {
                box[0] = e;
            }
        });
        long end = System.currentTimeMillis() + 20_000;
        while (System.currentTimeMillis() < end && !work.isDone()) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(10);
        }
        assertTrue("timed out", work.isDone());
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
        return box[0];
    }

    public void testTheSpecsAreSyncedThenTheExistingFolderIsRefusedAndTheMessageLeadsWithIt() throws Exception {
        Change c1 = projectFrom("existing-target-utc", "2026-10-17-c1");

        Object result = archive(c1);

        assertTrue(String.valueOf(result), result instanceof ArchiveRefusedException);
        // 1.4 wrote the delta before refusing (its capture's main-after-refusal holds "Requirement: New"), and so must the
        // plugin. The exact bytes differ: 1.4 lays the merged spec out without the blank lines newer releases write,
        // the merge-by-release gap tracked separately.
        String written = Files.readString(base.resolve("openspec/specs/demo/spec.md")).replace("\r\n", "\n");
        assertTrue(fixture("existing-target-utc", "demo/main-after-refusal.md").contains("### Requirement: New"));
        assertTrue("the delta was written before the refusal:\n" + written, written.contains("### Requirement: New"));
        assertFalse(written.equals(fixture("existing-target-utc", "demo/main-before.md")));
        assertEquals("the same requirements as 1.4 wrote, blank lines aside",
                withoutBlankLines(fixture("existing-target-utc", "demo/main-after-refusal.md")), withoutBlankLines(written));
        assertTrue("still active", Files.isDirectory(base.resolve("openspec/changes/c1")));
        assertEquals("The main specs were updated, but 'c1' was not archived and is still active. "
                + "Archive '2026-10-17-c1' already exists. "
                + "Rename or remove the existing archive folder, then archive again without syncing: "
                + "the main specs already have this change.",
                ((ArchiveRefusedException) result).describe());
    }

    private static String withoutBlankLines(String s) {
        return String.join("\n", s.lines().filter(l -> !l.isBlank()).toList());
    }

    public void testALocalDatedFolderDoesNotBlockIt() throws Exception {
        Change c1 = projectFrom("existing-target-local", "2026-10-18-c1");

        Object result = archive(c1);

        assertTrue(String.valueOf(result), result instanceof ArchiveJson.Outcome);
        assertEquals("1.4 names the folder by the UTC date", "2026-10-17-c1", ((ArchiveJson.Outcome) result).archivedAs());
    }
}
