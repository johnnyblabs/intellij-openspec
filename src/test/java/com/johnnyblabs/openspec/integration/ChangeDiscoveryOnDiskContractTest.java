package com.johnnyblabs.openspec.integration;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.testFramework.HeavyPlatformTestCase;
import com.intellij.testFramework.PlatformTestUtil;
import com.johnnyblabs.openspec.actions.OpenSpecListAction;
import com.johnnyblabs.openspec.dialogs.BulkArchiveDialogTestAccess;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.services.ArchiveRefusedException;
import com.johnnyblabs.openspec.services.ArchiveRules;
import com.johnnyblabs.openspec.services.ChangeService;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import com.johnnyblabs.openspec.toolwindow.GettingStartedPanel;
import com.johnnyblabs.openspec.util.CliVersion;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;
import com.johnnyblabs.openspec.util.SymlinkProbe;
import com.johnnyblabs.openspec.validation.BuiltInValidator;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Future;

import static com.johnnyblabs.openspec.integration.ChangeDiscoveryContractTest.RELEASES;
import static com.johnnyblabs.openspec.integration.ChangeDiscoveryContractTest.cases;
import static com.johnnyblabs.openspec.integration.ChangeDiscoveryContractTest.names;
import static com.johnnyblabs.openspec.integration.ChangeDiscoveryContractTest.validatedChanges;

/**
 * Contract test for symbolic links in the changes folder, on a real disk, since an in-memory project can't hold a
 * link: each {@code change-discovery} case that has one is written with its links ({@code links}: path -> target) and
 * replayed through the plugin, against what each release found ({@code scripts/capture-change-discovery.py}).
 * <ul>
 *   <li>a change folder that is a link is no change, active or archived, as {@code list}, {@code list --archived} and
 *       {@code validate --all} skip it;</li>
 *   <li>the entries of a changes folder that is itself a link are found, as {@code list} finds them;</li>
 *   <li>a link at a change's archive folder name counts as taken, resolving or not, and the refusal keeps the release's
 *       order, as the {@code target-link-*} cases' {@code archive} runs and {@code after} states show.</li>
 * </ul>
 */
public class ChangeDiscoveryOnDiskContractTest extends HeavyPlatformTestCase {

    private Path base;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        base = Path.of(getProject().getBasePath());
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

    /** Writes the case's tree and links under the project, replacing what an earlier case wrote, and refreshes it. */
    private JsonObject materialize(String release, String name) throws Exception {
        JsonObject c = cases(release).getAsJsonObject(name);
        for (String top : List.of("openspec", "elsewhere", "store", "real-openspec")) {
            Path p = base.resolve(top);
            if (Files.isSymbolicLink(p)) Files.delete(p);
            else FileUtil.delete(p.toFile());
        }
        for (Map.Entry<String, JsonElement> f : c.getAsJsonObject("files").entrySet()) {
            Path p = base.resolve(f.getKey());
            Files.createDirectories(p.getParent());
            Files.writeString(p, f.getValue().getAsString());
        }
        if (c.has("links")) {
            for (Map.Entry<String, JsonElement> l : c.getAsJsonObject("links").entrySet()) {
                Path link = base.resolve(l.getKey());
                Files.createDirectories(link.getParent());
                Files.createSymbolicLink(link, Path.of(l.getValue().getAsString()));
            }
        }
        refresh();
        return c;
    }

    private void refresh() {
        VfsUtil.markDirtyAndRefresh(false, true, true, LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base));
    }

    private static JsonObject runOf(JsonObject c, String name) {
        return ChangeDiscoveryContractTest.run(c, name);
    }

    private static Set<String> namesOf(List<Change> changes) {
        Set<String> out = new TreeSet<>();
        changes.forEach(c -> out.add(c.getName()));
        return out;
    }

    /** What the plugin finds in each link case equals what every release found in it. */
    public void testEveryReleaseFindsTheChangesThePluginFinds() throws Exception {
        if (!SymlinkProbe.linksOrReturn(getName())) return;
        int compared = 0;
        for (String name : List.of("symlinked-change", "archived-link", "changes-dir-linked")) {
            for (String release : RELEASES) {
                JsonObject c = materialize(release, name);
                String at = release + "/" + name;
                assertEquals(at + " list", names(runOf(c, "list"), false), namesOf(service().getActiveChanges()));
                Set<String> validated = new TreeSet<>();
                for (Change change : service().getActiveChanges()) {
                    if (BuiltInValidator.validatedByAll(change, release)) validated.add(change.getName());
                }
                assertEquals(at + " validate --all", validatedChanges(runOf(c, "validateAll")), validated);
                Set<String> archived = namesOf(service().getArchivedChanges());
                if (CliVersion.atLeast(release, ChangeDiscoveryContractTest.ARCHIVED_FLAG_SINCE)) {
                    assertEquals(at + " list --archived", names(runOf(c, "listArchived"), true), archived);
                }
                compared++;
            }
        }
        assertEquals(3 * RELEASES.size(), compared);
    }

    public void testALinkedChangeIsOfferedNowhere() throws Exception {
        if (!SymlinkProbe.linksOrReturn(getName())) return;
        materialize(RELEASES.getLast(), "symlinked-change");
        FileUtil.delete(base.resolve("openspec/changes/add-visible").toFile());
        refresh();
        assertFalse("hasActiveChanges", service().hasActiveChanges());
        assertEmpty(service().getActiveChanges());
        assertEmpty(service().getWorkflowChanges());
        String listing = OpenSpecListAction.listing(getProject());
        assertFalse(listing, listing.contains("linked"));
        assertNotSame("Getting Started doesn't take the project as used", GettingStartedPanel.State.READY,
                GettingStartedPanel.detectState(getProject()));
    }

    public void testALinkedArchivedFolderIsNoArchivedChange() throws Exception {
        if (!SymlinkProbe.linksOrReturn(getName())) return;
        materialize(RELEASES.getLast(), "archived-link");
        assertEmpty(service().getArchivedChanges());
        assertFalse("Getting Started counts no archived change",
                ChangeService.hasArchivedChange(OpenSpecFileUtil.getArchiveDir(getProject())));
        // The case's real active change makes the project used; without it the archived link alone doesn't.
        FileUtil.delete(base.resolve("openspec/changes/add-visible").toFile());
        refresh();
        assertNotSame(GettingStartedPanel.State.READY, GettingStartedPanel.detectState(getProject()));
        String listing = OpenSpecListAction.listing(getProject());
        assertFalse(listing, listing.contains("2026-01-01-linked"));
    }

    /** The changes folder's entries are found when {@code openspec/} itself is a link, as when {@code changes/} is. */
    public void testAnOpenspecFolderThatIsALinkStillHoldsItsChanges() throws Exception {
        if (!SymlinkProbe.linksOrReturn(getName())) return;
        JsonObject c = materialize(RELEASES.getLast(), "changes-dir-linked");
        Files.move(base.resolve("openspec"), base.resolve("real-openspec"));
        Path changesLink = base.resolve("real-openspec/changes");
        Files.delete(changesLink);
        Files.move(base.resolve("store/changes"), changesLink);
        Files.createSymbolicLink(base.resolve("openspec"), Path.of("real-openspec"));
        refresh();
        assertEquals(names(runOf(c, "list"), false), namesOf(service().getActiveChanges()));
        assertEquals(Set.of("2026-01-01-archived"), namesOf(service().getArchivedChanges()));
    }

    /** The capture's date in UTC at noon, so every release's archive name is the one the link was made at. */
    private void clockAt(JsonObject c) {
        LocalDate date = LocalDate.parse(c.get("archiveName").getAsString().substring(0, 10));
        service().setClockForTest(Clock.fixed(date.atTime(12, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
    }

    /** A link at the archive name counts as taken under every release's rules, through the VFS and on disk alone. */
    public void testALinkAtTheArchiveTargetCountsAsTaken() throws Exception {
        if (!SymlinkProbe.linksOrReturn(getName())) return;
        for (String name : List.of("target-link-live", "target-link-broken")) {
            List<String> everyRule = new java.util.ArrayList<>(RELEASES);
            everyRule.add(null); // no CLI
            for (String rules : everyRule) {
                JsonObject c = materialize("2.4.1", name);
                clockAt(c);
                String at = name + " on " + rules;
                assertEquals(at, c.get("archiveName").getAsString(),
                        service().existingArchiveTarget("add-visible", ArchiveRules.of(rules)));
                // The link made after the VFS last saw the archive folder: the disk check alone must count it.
                Path link = base.resolve("openspec/changes/archive").resolve(c.get("archiveName").getAsString());
                String target = Files.readSymbolicLink(link).toString();
                Files.delete(link);
                refresh();
                Files.createSymbolicLink(link, Path.of(target));
                assertEquals(at + ", not yet refreshed", c.get("archiveName").getAsString(),
                        service().existingArchiveTarget("add-visible", ArchiveRules.of(rules)));
            }
        }
    }

    /** From 1.8.0, and with no CLI, the refusal comes before any spec write, as every release from 1.8.0 refuses. */
    public void testWithNoCliALinkAtTheTargetIsRefusedBeforeAnySpecIsWritten() throws Exception {
        if (!SymlinkProbe.linksOrReturn(getName())) return;
        for (String name : List.of("target-link-live", "target-link-broken")) {
            for (String release : RELEASES) {
                if (!CliVersion.atLeast(release, "1.8.0")) continue;
                JsonObject cli = cases(release).getAsJsonObject(name);
                assertEquals(release + " " + name, 1, runOf(cli, "archiveVisible").get("exit").getAsInt());
                assertTrue(release, runOf(cli, "archiveVisible").get("stderr").getAsString().contains("already exists"));
            }
            JsonObject c = materialize("2.4.1", name);
            clockAt(c);
            List<String> blocked = BulkArchiveDialogTestAccess.productionCheck(getProject(), "add-visible");
            assertTrue(name + ": Bulk Archive blocks it early: " + blocked,
                    blocked.stream().anyMatch(r -> r.contains(c.get("archiveName").getAsString())));
            Object result = archive();
            assertTrue(name + ": " + result, result instanceof ArchiveRefusedException);
            assertEquals(name + ": no spec written", c.getAsJsonObject("after").get("mainSpec").getAsString(), mainSpec());
            assertTrue(name + ": still active", Files.isDirectory(base.resolve("openspec/changes/add-visible")));
            assertTrue(name + ": the link is untouched", Files.isSymbolicLink(base.resolve("openspec/changes/archive")
                    .resolve(c.get("archiveName").getAsString())));
        }
    }

    /**
     * On 1.4 the plugin archives the change itself: the specs are written, then the link at the target refuses the
     * archive and the change stays active, as 1.3.0 wrote the specs and then refused a live link ("already exists")
     * or failed to move onto a broken one (ENOTDIR).
     */
    public void testOnCli14TheSpecsAreWrittenThenALinkAtTheTargetRefusesTheArchive() throws Exception {
        if (!SymlinkProbe.linksOrReturn(getName())) return;
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), "1.4.1");
        for (String name : List.of("target-link-live", "target-link-broken")) {
            JsonObject cli = cases("1.3.0").getAsJsonObject(name);
            assertEquals(name, 1, runOf(cli, "archiveVisible").get("exit").getAsInt());
            assertEquals(name, "folder", cli.getAsJsonObject("after").getAsJsonObject("changes").get("add-visible").getAsString());
            String before = cli.getAsJsonObject("files").get("openspec/specs/demo/spec.md").getAsString();
            String cliAfter = cli.getAsJsonObject("after").get("mainSpec").getAsString();
            assertFalse(name + ": 1.3.0 wrote the specs", before.equals(cliAfter));

            JsonObject c = materialize("1.3.0", name);
            clockAt(c);
            Object result = archive();
            assertTrue(name + ": " + result, result instanceof ArchiveRefusedException);
            assertTrue(name + ": " + ((ArchiveRefusedException) result).describe(),
                    ((ArchiveRefusedException) result).describe().startsWith("The main specs were updated, but 'add-visible' was not archived"));
            assertTrue(name + ": the requirement 1.3.0 added was written:\n" + mainSpec(),
                    cliAfter.contains("### Requirement: More") && mainSpec().contains("### Requirement: More"));
            assertTrue(name + ": still active", Files.isDirectory(base.resolve("openspec/changes/add-visible")));
            Path atTarget = base.resolve("openspec/changes/archive").resolve(c.get("archiveName").getAsString());
            assertTrue(name + ": the link at the target is untouched", Files.isSymbolicLink(atTarget));
            assertFalse(name + ": not moved into the archive under its own name",
                    Files.exists(base.resolve("openspec/changes/archive/add-visible"), java.nio.file.LinkOption.NOFOLLOW_LINKS));
            assertFalse(name + ": nothing moved through the link",
                    Files.exists(atTarget.resolve("proposal.md"), java.nio.file.LinkOption.NOFOLLOW_LINKS));
        }
    }

    private String mainSpec() throws Exception {
        return Files.readString(base.resolve("openspec/specs/demo/spec.md")).replace("\r\n", "\n");
    }

    private Object archive() throws Exception {
        Change change = service().getActiveChanges().stream().filter(x -> x.getName().equals("add-visible")).findFirst().orElseThrow();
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
        refresh();
        return box[0];
    }
}
