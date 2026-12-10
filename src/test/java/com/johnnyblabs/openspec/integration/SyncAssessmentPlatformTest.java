package com.johnnyblabs.openspec.integration;

import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.vfs.VirtualFile;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import com.johnnyblabs.openspec.services.SpecSyncService;
import com.johnnyblabs.openspec.services.SyncAssessment;

import java.util.List;

/**
 * {@link SpecSyncService#assess} on a real project, as the Archive buttons call it: it reads the change's deltas and
 * the main specs from disk and returns the state the archive question follows. No CLI is detected, so the plugin's
 * merge for its target release decides. (The light project is shared: everything written here is deleted after.)
 */
public class SyncAssessmentPlatformTest extends OpenSpecIntegrationTestBase {

    private static final String MAIN = """
            # zz-assess Specification

            ## Purpose
            A capability used to check the archive question's sync state on disk.

            ## Requirements

            ### Requirement: Works
            The system SHALL work.

            #### Scenario: It works
            - **WHEN** used
            - **THEN** it works
            """;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        myFixture.addFileToProject("openspec/specs/zz-assess/spec.md", MAIN);
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            WriteAction.runAndWait(() -> {
                for (String path : List.of("openspec/specs/zz-assess", "openspec/specs/zz-assess-new",
                        "openspec/changes/zz-assess-change")) {
                    VirtualFile f = myFixture.findFileInTempDir(path);
                    if (f != null) f.delete(this);
                }
            });
        } finally {
            super.tearDown();
        }
    }

    private SyncAssessment assess(String cap, String delta) throws Exception {
        return assess(cap, delta, "");
    }

    private SyncAssessment assess(String cap, String delta, String meta) throws Exception {
        myFixture.addFileToProject("openspec/changes/zz-assess-change/.openspec.yaml",
                "schema: spec-driven\ncreated: 2026-10-17\n" + meta);
        myFixture.addFileToProject("openspec/changes/zz-assess-change/proposal.md", "## Why\n\nA check.\n");
        myFixture.addFileToProject("openspec/changes/zz-assess-change/specs/" + cap + "/spec.md", delta);
        return offEdt(() -> getProject().getService(SpecSyncService.class).assess("zz-assess-change"));
    }

    public void testAModifiedDeltaForACapabilityWithNoMainSpecIsBlocked() throws Exception {
        SyncAssessment a = assess("zz-assess-new", "## MODIFIED Requirements\n\n### Requirement: Fresh\nThe system SHALL "
                + "behave.\n\n#### Scenario: Behaves\n- **WHEN** used\n- **THEN** it behaves\n");
        assertEquals(SyncAssessment.State.BLOCKED, a.state());
        assertEquals(List.of(new SyncAssessment.Blocked("zz-assess-new",
                "only ADDED requirements can create a new main spec")), a.blocked());
    }

    public void testADeltaTheMainSpecAlreadyHoldsIsAlreadySynced() throws Exception {
        SyncAssessment a = assess("zz-assess", "## MODIFIED Requirements\n\n### Requirement: Works\nThe system SHALL "
                + "work.\n\n#### Scenario: It works\n- **WHEN** used\n- **THEN** it works\n");
        assertEquals(SyncAssessment.State.ALREADY_SYNCED, a.state());
    }

    /** A sync OpenSpec refuses for another reason (a MODIFIED requirement the spec lacks) still asks, with the reason. */
    public void testARefusedSyncCarriesTheRefusal() throws Exception {
        SyncAssessment a = assess("zz-assess", "## MODIFIED Requirements\n\n### Requirement: Missing\nThe system SHALL "
                + "be missing.\n\n#### Scenario: Missing\n- **WHEN** used\n- **THEN** it is missing\n");
        assertEquals(SyncAssessment.State.NEEDS_SYNC, a.state());
        assertEquals(a.refusals().toString(), 1, a.refusals().size());
        assertTrue(a.refusals().getFirst(), a.refusals().getFirst().contains("Missing"));
    }

    public void testANewRequirementNeedsASync() throws Exception {
        SyncAssessment a = assess("zz-assess", "## ADDED Requirements\n\n### Requirement: More\nThe system SHALL do "
                + "more.\n\n#### Scenario: More\n- **WHEN** used\n- **THEN** it does more\n");
        assertEquals(SyncAssessment.State.NEEDS_SYNC, a.state());
        assertEquals(List.of(), a.refusals());
    }
}
