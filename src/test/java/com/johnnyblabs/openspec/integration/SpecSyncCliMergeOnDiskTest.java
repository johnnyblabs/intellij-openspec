package com.johnnyblabs.openspec.integration;

import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.testFramework.HeavyPlatformTestCase;
import com.johnnyblabs.openspec.model.SpecSyncResult;
import com.johnnyblabs.openspec.services.CliArchiveMerge;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import com.johnnyblabs.openspec.services.SpecMerge;
import com.johnnyblabs.openspec.services.SpecSyncService;
import com.johnnyblabs.openspec.services.SpecSyncTestAccess;
import com.johnnyblabs.openspec.util.CliRunner;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Sync with a CLI detected computes through that CLI's archive on a copy, on a real disk: what it wrote is what Sync
 * shows, the retirement marker the user is about to add reaches the copy, and a CLI that can't run falls back to the
 * plugin's own merge. The CLI here is a stand-in launcher; the real CLIs run in CliArchiveMergeContractTest.
 */
public class SpecSyncCliMergeOnDiskTest extends HeavyPlatformTestCase {

    private Path base;
    private final List<String> yamlSeen = new ArrayList<>();

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        base = Path.of(getProject().getBasePath());
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), "2.2.0");
        Files.createDirectories(base.resolve("openspec/specs/demo"));
        Files.createDirectories(base.resolve("openspec/changes/c1/specs/demo"));
        Files.writeString(base.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(base.resolve("openspec/specs/demo/spec.md"), "# demo Specification\n\n## Purpose\nP.\n\n"
                + "## Requirements\n\n### Requirement: A\nT.\n\n#### Scenario: S\n- **WHEN** x\n- **THEN** y\n");
        Files.writeString(base.resolve("openspec/changes/c1/.openspec.yaml"), "schema: spec-driven\n");
        Files.writeString(base.resolve("openspec/changes/c1/specs/demo/spec.md"), "## REMOVED Requirements\n\n"
                + "### Requirement: A\n**Reason**: gone\n**Migration**: none\n");
        VfsUtil.markDirtyAndRefresh(false, true, true, LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base));
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            SpecSyncTestAccess.setLauncher(sync(), null);
            CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        } finally {
            super.tearDown();
        }
    }

    private SpecSyncService sync() {
        return getProject().getService(SpecSyncService.class);
    }

    /** A stand-in CLI that retires the spec when the copy's metadata declares the marker, as the release does. */
    private CliArchiveMerge.Launcher retiringWhenMarked() {
        return (dir, args) -> {
            try {
                Path os = dir.resolve("openspec");
                String yaml = Files.readString(os.resolve("changes/c1/.openspec.yaml"));
                yamlSeen.add(yaml);
                if (!yaml.contains("retire_capabilities: true")) {
                    return new CliRunner.CliResult(1, "{\"archive\":null,\"status\":[{\"severity\":\"error\",\"code\":"
                            + "\"archive_spec_update_failed\",\"message\":\"demo: needs retire_capabilities\"}]}", "");
                }
                Files.delete(os.resolve("specs/demo/spec.md"));
                Files.move(os.resolve("changes/c1"), Files.createDirectories(os.resolve("changes/archive")).resolve("x-c1"));
                // The release's own answer to a merge it archived.
                return new CliRunner.CliResult(0, com.johnnyblabs.openspec.util.CliFixtures.text(
                        "archive-2.2.0/added-ok/archive.json"), "");
            } catch (java.io.IOException e) {
                throw new CliRunner.CliException(e.getMessage(), e);
            }
        };
    }

    public void testWhatTheCliDecidesIsWhatSyncShows() {
        SpecSyncTestAccess.setLauncher(sync(), retiringWhenMarked());

        SpecSyncResult r = sync().computeSync("c1").get(0);

        assertEquals(List.of("demo: needs retire_capabilities"), r.refusals());
        assertFalse(r.retired());
        assertFalse("the project's metadata has no marker", yamlSeen.get(0).contains("retire_capabilities"));
    }

    public void testTheMarkerTheUserIsAddingReachesTheCopyOnly() throws Exception {
        SpecSyncTestAccess.setLauncher(sync(), retiringWhenMarked());

        SpecSyncResult r = sync().computeSync("c1", new SpecMerge.RetirementMarker(true, null)).get(0);

        assertTrue(String.valueOf(r.refusals()), r.retired());
        assertEquals(List.of(), r.refusals());
        assertTrue(yamlSeen.get(0).contains("retire_capabilities: true"));
        assertFalse(Files.readString(base.resolve("openspec/changes/c1/.openspec.yaml")).contains("retire_capabilities"));
        assertTrue("the project is untouched", Files.isRegularFile(base.resolve("openspec/specs/demo/spec.md")));
    }

    public void testACliThatCannotRunFallsBackToThePluginsMerge() {
        SpecSyncTestAccess.setLauncher(sync(), (dir, args) -> {
            throw new CliRunner.CliException("node not found");
        });

        SpecSyncResult r = sync().computeSync("c1").get(0);
        SpecSyncResult again = sync().computeSync("c1").get(0);

        // The plugin's 2.2.0 merge refuses an unmarked removal of the last requirement, as 2.2.0 does.
        assertEquals(1, r.refusals().size());
        assertTrue(r.refusals().get(0), r.refusals().get(0).contains("retire_capabilities"));
        assertEquals(r.refusals(), again.refusals());
    }
}
