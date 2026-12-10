package com.johnnyblabs.openspec.services;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The parts of {@link SyncAssessment} the archive captures don't reach: none of the archive corpus's cases retires an
 * existing spec. The results come from the plugin's real merge ({@link SpecSyncService#results}) for the target release.
 */
class SyncAssessmentTest {

    private static final String MAIN = """
            # demo Specification

            ## Purpose
            Demo capability used to check which specs a sync would retire before archiving.

            ## Requirements

            ### Requirement: Works
            The system SHALL work.

            #### Scenario: It works
            - **WHEN** used
            - **THEN** it works
            """;

    private static final String REMOVE_LAST = "## REMOVED Requirements\n\n### Requirement: Works\n**Reason**: Gone.\n"
            + "**Migration**: None.\n";

    private static SyncAssessment assess(SpecMerge.RetirementMarker marker) {
        return SyncAssessment.of(SpecSyncService.results("c1", Map.of("demo", REMOVE_LAST), cap -> MAIN,
                cap -> "openspec/specs/" + cap + "/spec.md", "2.3.0", marker, null), "2.3.0");
    }

    @Test
    void aChangeThatRetiresASpecNamesIt() {
        SyncAssessment a = assess(new SpecMerge.RetirementMarker(true, null));
        assertEquals(SyncAssessment.State.NEEDS_SYNC, a.state(), "a retirement deletes a spec: there is a sync to do");
        assertEquals(List.of("demo"), a.retiring());
        assertEquals(List.of(), a.refusals());
    }

    @Test
    void withoutTheMarkerTheSyncIsRefusedAndTheRefusalIsCarried() {
        SyncAssessment a = assess(SpecMerge.RetirementMarker.NONE);
        assertEquals(SyncAssessment.State.NEEDS_SYNC, a.state());
        assertEquals(List.of(), a.retiring());
        assertEquals(1, a.refusals().size(), a.refusals().toString());
    }
}
