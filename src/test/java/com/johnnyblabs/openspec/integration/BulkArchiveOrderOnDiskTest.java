package com.johnnyblabs.openspec.integration;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.testFramework.HeavyPlatformTestCase;
import com.intellij.testFramework.PlatformTestUtil;
import com.johnnyblabs.openspec.dialogs.BulkArchiveDialogTestAccess;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.services.ChangeService;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Bulk Archive applies changes oldest first by {@code created}, as the bulk-archive workflow applies conflicting
 * changes in chronological order, so the newer change's spec is the one left in the main spec. The plugin's own sync
 * and archive (no CLI), on a real disk because the sync writes with java.nio.
 */
public class BulkArchiveOrderOnDiskTest extends HeavyPlatformTestCase {

    private Path base;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        base = Path.of(getProject().getBasePath());
        CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
    }

    private void write(String path, String text) throws Exception {
        Path file = base.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private void modifyingChange(String name, String created, String text) throws Exception {
        write("openspec/changes/" + name + "/.openspec.yaml", "schema: spec-driven\ncreated: " + created + "\n");
        write("openspec/changes/" + name + "/proposal.md", "## Why\n\nx\n");
        write("openspec/changes/" + name + "/specs/api/spec.md", """
                ## MODIFIED Requirements

                ### Requirement: Endpoint
                %s

                #### Scenario: Called
                - **WHEN** called
                - **THEN** it answers
                """.formatted(text));
    }

    public void testTheNewerChangesSpecWinsWhateverTheListOrder() throws Exception {
        write("openspec/config.yaml", "schema: spec-driven\n");
        write("openspec/specs/api/spec.md", """
                # api Specification

                ## Purpose
                The API's endpoint, which both changes rewrite.

                ## Requirements

                ### Requirement: Endpoint
                The system SHALL serve the original endpoint.

                #### Scenario: Called
                - **WHEN** called
                - **THEN** it answers
                """);
        modifyingChange("add-graphql", "2026-02-01", "The system SHALL serve a GraphQL endpoint.");
        modifyingChange("add-rest-api", "2026-01-10", "The system SHALL serve a REST endpoint.");
        VfsUtil.markDirtyAndRefresh(false, true, true, LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base));

        List<Change> active = getProject().getService(ChangeService.class).getActiveChanges();
        List<Change> newestFirst = List.of(
                active.stream().filter(c -> c.getName().equals("add-graphql")).findFirst().orElseThrow(),
                active.stream().filter(c -> c.getName().equals("add-rest-api")).findFirst().orElseThrow());

        Future<List<String>> run = ApplicationManager.getApplication().executeOnPooledThread(() -> BulkArchiveDialogTestAccess
                .archiveAllWithProductionArchiver(getProject(), newestFirst, ModalityState.nonModal(), name -> { }));
        long end = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < end && !run.isDone()) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(20);
        }
        assertEquals(List.of("Done", "Done"), run.get(5, TimeUnit.SECONDS));

        String main = Files.readString(base.resolve("openspec/specs/api/spec.md"));
        assertTrue("the newer change (add-graphql) is applied last, so its text stays:\n" + main,
                main.contains("The system SHALL serve a GraphQL endpoint."));
        assertFalse(main, main.contains("REST endpoint"));
    }
}
