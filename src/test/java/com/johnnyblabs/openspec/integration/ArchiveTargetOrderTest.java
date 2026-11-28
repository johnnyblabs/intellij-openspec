package com.johnnyblabs.openspec.integration;

import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.vfs.VfsUtil;
import com.johnnyblabs.openspec.dialogs.BulkArchiveDialogTestAccess;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.services.ArchiveRefusedException;
import com.johnnyblabs.openspec.services.ChangeService;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import com.johnnyblabs.openspec.util.CliRunner;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Archive into an existing archive folder, per release: what the plugin writes, refuses and tells the user, against
 * the captures in {@code fixtures/cli/archive-<version>/existing-target-*}. The clock is in the captures' zone, where
 * the local date (2026-10-18) is a day after the UTC date (2026-10-17), so a release's date rule shows.
 */
public class ArchiveTargetOrderTest extends OpenSpecIntegrationTestBase {

    private static final Path CLI = Path.of("src/test/resources/fixtures/cli");
    private static final Clock KIRITIMATI = Clock.fixed(Instant.parse("2026-10-17T12:00:00Z"), ZoneId.of("Pacific/Kiritimati"));
    private static final String UTC_DAY = "2026-10-17";
    private static final String LOCAL_DAY = "2026-10-18";

    private final List<List<String>> calls = new ArrayList<>();

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        service().setClockForTest(KIRITIMATI);
        CliDetectionTestSupport.fakeUnavailable(detection());
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            service().setArchiveCliForTest(null);
            service().setClockForTest(null);
            service().setSyncCheckForTest(null);
            CliDetectionTestSupport.fakeUnavailable(detection());
        } finally {
            super.tearDown();
        }
    }

    private ChangeService service() {
        return getProject().getService(ChangeService.class);
    }

    private CliDetectionService detection() {
        return getProject().getService(CliDetectionService.class);
    }

    private static String fixture(String release, String name, String file) throws Exception {
        return Files.readString(CLI.resolve("archive-" + release).resolve(name).resolve(file)).replace("\r\n", "\n");
    }

    /** A change {@code name} with the capture's main spec and delta for {@code demo}, or no delta when it has none. */
    private Change changeFromCapture(String name, String release, String captureCase) throws Exception {
        myFixture.addFileToProject("openspec/specs/demo/spec.md", fixture(release, captureCase, "demo/main-before.md"));
        myFixture.addFileToProject("openspec/changes/" + name + "/proposal.md", "## Why\n\nx\n");
        String delta = fixture(release, captureCase, "demo/delta.md");
        if (!delta.isEmpty()) myFixture.addFileToProject("openspec/changes/" + name + "/specs/demo/spec.md", delta);
        return change(name);
    }

    private Change change(String name) {
        return service().getActiveChanges().stream().filter(c -> c.getName().equals(name)).findFirst().orElseThrow();
    }

    private boolean active(String name) {
        return service().getActiveChanges().stream().anyMatch(c -> c.getName().equals(name));
    }

    private void archiveFolder(String folder) throws Exception {
        WriteAction.runAndWait(() -> VfsUtil.createDirectoryIfMissing(getChangesDir(), "archive/" + folder));
    }

    private String mainSpec() throws Exception {
        return new String(myFixture.findFileInTempDir("openspec/specs/demo/spec.md").contentsToByteArray(),
                StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private ArchiveRefusedException refusedArchive(Change change, boolean sync) throws Exception {
        try {
            offEdt(() -> service().archiveChange(change, sync));
        } catch (ArchiveRefusedException e) {
            return e;
        }
        fail("an existing archive folder must refuse the archive");
        return null;
    }

    /** The CLI stub answers every call with one captured run. */
    private void cliAnswers(String release, String captureCase) throws Exception {
        String stdout = fixture(release, captureCase, "archive.json")
                .replace("<UTC_DATE>", UTC_DAY).replace("<LOCAL_DATE>", LOCAL_DAY);
        int exit = Integer.parseInt(fixture(release, captureCase, "exit.txt").strip());
        service().setArchiveCliForTest((project, cliArgs) -> {
            calls.add(cliArgs.requested());
            return new CliRunner.CliResult(exit, stdout, "");
        });
    }

    // --- The plugin's own archive on CLI 1.4: specs first, then the refusal, as 1.4 does ---

    // The 1.4 archives that sync write with java.nio, so they run on a real disk: ArchiveTargetOrderOnDiskTest.

    public void testOn14WithoutSyncNothingIsWrittenAndTheLeadIsAbsent() throws Exception {
        CliDetectionTestSupport.fakeAvailable(detection(), "1.4.1");
        Change c1 = changeFromCapture("c1", "1.4.1", "existing-target-skip-specs");
        archiveFolder(UTC_DAY + "-c1");
        String before = mainSpec();

        ArchiveRefusedException e = refusedArchive(c1, false);

        assertEquals(before, mainSpec());
        assertEquals("Archive '" + UTC_DAY + "-c1' already exists. "
                + "Rename or remove the existing archive folder, then archive again.", e.describe());
    }

    public void testOn14ADatedNameGetsASecondDate() throws Exception {
        CliDetectionTestSupport.fakeAvailable(detection(), "1.4.1");
        assertEquals(UTC_DAY + "-2026-01-02-c1", service().archiveTargetName("2026-01-02-c1"));
    }

    // --- No CLI: the target release's rules, the folder checked before anything is written ---

    public void testWithNoCliTheExistingFolderIsRefusedBeforeAnySpecIsWritten() throws Exception {
        Change c1 = changeFromCapture("c1", "2.2.0", "existing-target-local");
        archiveFolder(LOCAL_DAY + "-c1");
        String before = mainSpec();

        ArchiveRefusedException e = refusedArchive(c1, true);

        assertEquals(before, mainSpec());
        assertTrue("still active", active("c1"));
        assertFalse(e.describe(), e.describe().contains("main specs were updated"));
    }

    // --- CLI 1.5–1.7: the CLI writes, then refuses; its --json refusal doesn't say so, the plugin does ---

    public void testOn16ACliRefusalAfterWritingLeadsWithTheConsequenceAndSaysToRetryWithoutSyncing() throws Exception {
        CliDetectionTestSupport.fakeAvailable(detection(), "1.6.0");
        Change c1 = changeFromCapture("c1", "1.6.0", "existing-target-utc");
        cliAnswers("1.6.0", "existing-target-utc");

        ArchiveRefusedException e = refusedArchive(c1, true);

        // 1.6 would re-apply the delta on a second sync and its merge would refuse (existing-target-already-applied).
        assertEquals("The main specs were updated, but 'c1' was not archived and is still active. "
                + "Archive '" + UTC_DAY + "-c1' already exists. "
                + "Rename or remove the existing archive folder, then archive again without syncing: "
                + "the main specs already have this change.", e.describe());
    }

    public void testOn17ACliRefusalAfterWritingSaysToArchiveAgain() throws Exception {
        CliDetectionTestSupport.fakeAvailable(detection(), "1.7.0");
        Change c1 = changeFromCapture("c1", "1.7.0", "existing-target-local");
        cliAnswers("1.7.0", "existing-target-local");

        ArchiveRefusedException e = refusedArchive(c1, true);

        // 1.7 skips a delta already applied, so archiving again with sync works.
        assertEquals("The main specs were updated, but 'c1' was not archived and is still active. "
                + "Archive '" + LOCAL_DAY + "-c1' already exists. "
                + "Rename or remove the existing archive folder, then archive again.", e.describe());
    }

    public void testOn16ACliRefusalWithoutSyncHasNoLead() throws Exception {
        CliDetectionTestSupport.fakeAvailable(detection(), "1.6.0");
        Change c1 = changeFromCapture("c1", "1.6.0", "existing-target-skip-specs");
        cliAnswers("1.6.0", "existing-target-skip-specs");

        ArchiveRefusedException e = refusedArchive(c1, false);

        assertEquals("Archive '" + UTC_DAY + "-c1' already exists. "
                + "Rename or remove the existing archive folder, then archive again.", e.describe());
    }

    public void testOn16ACliRefusalOfAChangeWithNothingToWriteHasNoLead() throws Exception {
        CliDetectionTestSupport.fakeAvailable(detection(), "1.6.0");
        Change c1 = changeFromCapture("c1", "1.6.0", "existing-target-no-delta");
        cliAnswers("1.6.0", "existing-target-no-delta");

        ArchiveRefusedException e = refusedArchive(c1, true);

        assertFalse(e.describe(), e.describe().contains("main specs were updated"));
    }

    public void testOn17ACliRefusalOfDeltasAlreadyAppliedHasNoLead() throws Exception {
        CliDetectionTestSupport.fakeAvailable(detection(), "1.7.0");
        Change c1 = changeFromCapture("c1", "1.7.0", "existing-target-already-applied");
        cliAnswers("1.7.0", "existing-target-already-applied");

        ArchiveRefusedException e = refusedArchive(c1, true);

        assertFalse(e.describe(), e.describe().contains("main specs were updated"));
    }

    public void testOn16ASyncCheckThatFailsStillLetsTheCliDecide() throws Exception {
        CliDetectionTestSupport.fakeAvailable(detection(), "1.6.0");
        Change c1 = changeFromCapture("c1", "1.6.0", "existing-target-utc");
        cliAnswers("1.6.0", "existing-target-utc");
        service().setSyncCheckForTest(name -> {
            throw new IllegalStateException("unreadable delta");
        });

        ArchiveRefusedException e = refusedArchive(c1, true);

        assertEquals("the CLI still ran", 1, calls.size());
        assertEquals("Archive '" + UTC_DAY + "-c1' already exists. "
                + "Rename or remove the existing archive folder, then archive again.", e.describe());
    }

    public void testFrom18ACliRefusalHasNoLead() throws Exception {
        CliDetectionTestSupport.fakeAvailable(detection(), "1.8.0");
        Change c1 = changeFromCapture("c1", "1.8.0", "existing-target-local");
        cliAnswers("1.8.0", "existing-target-local");

        ArchiveRefusedException e = refusedArchive(c1, true);

        assertEquals("Archive '" + LOCAL_DAY + "-c1' already exists. "
                + "Rename or remove the existing archive folder, then archive again.", e.describe());
    }

    // --- Bulk Archive ---

    private List<String> bulk(List<Change> changes, java.util.function.Consumer<String> beforeRecheck) throws Exception {
        return offEdt(() -> BulkArchiveDialogTestAccess.archiveAllWithProductionArchiver(
                getProject(), changes, ModalityState.nonModal(), beforeRecheck));
    }

    private Change plain(String name) {
        myFixture.addFileToProject("openspec/changes/" + name + "/proposal.md", "## Why\n\nx\n");
        return change(name);
    }

    public void testBulkOn22BlocksAnExistingFolderAndASharedOneBeforeAnythingRuns() throws Exception {
        CliDetectionTestSupport.fakeAvailable(detection(), "2.2.0");
        service().setArchiveCliForTest((project, cliArgs) -> {
            throw new AssertionError("a blocked change must not be archived: " + cliArgs.requested());
        });
        Change c1 = changeFromCapture("c1", "2.2.0", "existing-target-local");
        archiveFolder(LOCAL_DAY + "-c1");
        Change dated = plain(LOCAL_DAY + "-x");
        Change bare = plain("x"); // resolves to the same folder today
        String before = mainSpec();

        List<String> rows = bulk(List.of(c1, dated, bare), name -> { });

        assertEquals(List.of(
                "Blocked: Archive directory already exists: " + LOCAL_DAY + "-c1",
                "Blocked: Archive directory already exists: " + LOCAL_DAY + "-x (also the target of x)",
                "Blocked: Archive directory already exists: " + LOCAL_DAY + "-x (also the target of " + LOCAL_DAY + "-x)"), rows);
        assertEquals("no spec synced", before, mainSpec());
    }

    public void testBulkOn18BlocksAnExistingFolderWithTheArchivesOwnWords() throws Exception {
        CliDetectionTestSupport.fakeAvailable(detection(), "1.8.0");
        service().setArchiveCliForTest((project, cliArgs) -> {
            throw new AssertionError("a blocked change must not be archived: " + cliArgs.requested());
        });
        Change c1 = changeFromCapture("c1", "1.8.0", "existing-target-local");
        archiveFolder(LOCAL_DAY + "-c1");

        assertEquals(List.of("Blocked: Archive '" + LOCAL_DAY + "-c1' already exists."), bulk(List.of(c1), name -> { }));
    }

    public void testBulkOn1130ASharedFolderIsNotBlockedEarly() throws Exception {
        CliDetectionTestSupport.fakeAvailable(detection(), "1.13.0");
        String success = fixture("2.2.0", "modified-ok", "archive.json").replace("<LOCAL_DATE>", LOCAL_DAY);
        String refusal = fixture("1.8.0", "existing-target-local", "archive.json").replace("<LOCAL_DATE>", LOCAL_DAY)
                .replace(LOCAL_DAY + "-c1", LOCAL_DAY + "-x");
        service().setArchiveCliForTest((project, cliArgs) -> {
            calls.add(cliArgs.requested());
            return calls.size() == 1 ? new CliRunner.CliResult(0, success, "") : new CliRunner.CliResult(1, refusal, "");
        });
        Change dated = plain(LOCAL_DAY + "-x");
        Change bare = plain("x");

        List<String> rows = bulk(List.of(dated, bare), name -> { });

        assertEquals("both ran: 1.13.0's workflow has no early block for a shared folder", 2, calls.size());
        assertEquals("Done", rows.get(0));
        assertTrue(rows.get(1), rows.get(1).startsWith("Failed: Archive '" + LOCAL_DAY + "-x' already exists."));
    }

    public void testBulkOn16TheCliDecidesAnExistingFolder() throws Exception {
        CliDetectionTestSupport.fakeAvailable(detection(), "1.6.0");
        Change c1 = changeFromCapture("c1", "1.6.0", "existing-target-utc");
        archiveFolder(UTC_DAY + "-c1");
        cliAnswers("1.6.0", "existing-target-utc");

        List<String> rows = bulk(List.of(c1), name -> { });

        assertEquals("no early block and no block from the re-check: the CLI ran", 1, calls.size());
        assertTrue(rows.get(0), rows.get(0).startsWith("Failed: The main specs were updated, but 'c1' was not archived"));
        assertTrue(rows.get(0), rows.get(0).endsWith("then archive again without syncing: the main specs already have this change."));
    }

    public void testBulkOn22ASharedFolderOutranksAnExistingOneAndNamesEveryOtherChange() throws Exception {
        CliDetectionTestSupport.fakeAvailable(detection(), "2.2.0");
        service().setArchiveCliForTest((project, cliArgs) -> {
            throw new AssertionError("a blocked change must not be archived: " + cliArgs.requested());
        });
        archiveFolder(LOCAL_DAY + "-x");
        Change dated = plain(LOCAL_DAY + "-x");
        Change bare = plain("x");

        List<String> rows = bulk(List.of(dated, bare), name -> { });

        // Only a dated name and its bare form can share a folder, so at most one other change is named.
        assertEquals("the shared reason comes first, though the folder also exists",
                "Blocked: Archive directory already exists: " + LOCAL_DAY + "-x (also the target of x)", rows.get(0));
    }

    public void testBulkAFolderThatAppearsMidRunFailsThatChangeAndTheNextStillArchives() throws Exception {
        Change first = plain("first");
        Change second = plain("second");

        List<String> rows = bulk(List.of(first, second), name -> {
            if (name.equals("first")) {
                try {
                    archiveFolder(LOCAL_DAY + "-first");
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
        });

        assertEquals(List.of("Failed: Archive directory already exists: " + LOCAL_DAY + "-first", "Done"), rows);
        assertTrue("left active", active("first"));
    }
}
