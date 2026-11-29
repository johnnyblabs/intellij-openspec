package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.model.SpecSyncResult;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** How Sync shows one capability of the CLI's merge ({@link SpecSyncService#fromCli}). */
class SpecSyncCliResultTest {

    static final String MAIN = "# demo Specification\n\n## Purpose\nP.\n\n## Requirements\n\n### Requirement: A\nT.\n\n#### Scenario: S\n- **WHEN** x\n- **THEN** y\n";
    static final String EMPTY = "# demo Specification\n\n## Purpose\nP.\n\n## Requirements\n";

    static final String REMOVE_A = "## REMOVED Requirements\n\n### Requirement: A\n**Reason**: gone\n**Migration**: none\n";

    static SpecSyncResult show(CliArchiveMerge.Outcome cli, boolean owner) {
        return show(cli, owner, SpecMerge.RetirementMarker.NONE);
    }

    static SpecSyncResult show(CliArchiveMerge.Outcome cli, boolean owner, SpecMerge.RetirementMarker marker) {
        SpecMerge.Result merged = SpecMerge.merge("demo", "c1", REMOVE_A, MAIN, "openspec/specs/demo/spec.md", "2.2.0", marker);
        return SpecSyncService.fromCli("demo", "openspec/specs/demo/spec.md", MAIN, merged, cli, owner);
    }

    @Test
    void aMergeShowsWhatTheCliWrote() {
        SpecSyncResult r = show(new CliArchiveMerge.Outcome(Map.of("demo", "new"), null, List.of("w"), false), false);
        assertEquals("new", r.projectedContent());
        assertEquals(List.of("w"), r.warnings());
        assertEquals(List.of(), r.refusals());
        assertFalse(r.retired());
    }

    @Test
    void aSpecTheCliDeletedIsARetirement() {
        Map<String, String> specs = new HashMap<>();
        specs.put("demo", null);
        SpecSyncResult r = show(new CliArchiveMerge.Outcome(specs, null, List.of(), false), false);
        assertTrue(r.retired());
        assertEquals("", r.projectedContent());
    }

    @Test
    void aRefusalLeavesTheSpecAndIsShownOnlyOnItsCapability() {
        var cli = new CliArchiveMerge.Outcome(Map.of(), "demo MODIFIED failed", List.of(), false);
        assertEquals(List.of("demo MODIFIED failed"), show(cli, true).refusals());
        assertEquals(List.of(), show(cli, false).refusals());
        assertEquals(MAIN, show(cli, true).projectedContent());
        assertFalse(show(cli, true).retired());
    }

    @Test
    void aSkippedValidationIsSaidFirstWithItsReason() {
        var cli = new CliArchiveMerge.Outcome(Map.of("demo", MAIN + "x"), null, List.of("w"), true, "Duplicate requirement");
        SpecSyncResult r = show(cli, false);
        assertEquals(String.format(SpecSyncService.VALIDATION_SKIPPED, " (Duplicate requirement)"), r.warnings().get(0));
        assertEquals("w", r.warnings().get(1));
        assertEquals(MAIN + "x", r.projectedContent());
    }

    @Test
    void withoutValidationAnUnmarkedEmptySpecIsRefusedWithTheRetirementReason() {
        var cli = new CliArchiveMerge.Outcome(Map.of("demo", EMPTY), null, List.of(), true, "x");
        SpecSyncResult r = show(cli, false);
        SpecMerge.Result merged = SpecMerge.merge("demo", "c1", REMOVE_A, MAIN, "openspec/specs/demo/spec.md", "2.2.0");
        assertEquals(List.of(merged.refusal()), r.refusals(), "the release's own refusal of an unmarked retirement");
        assertTrue(r.refusals().get(0).contains("retire_capabilities"));
        assertEquals(MAIN, r.projectedContent(), "nothing written");
        assertFalse(r.retired());
    }

    @Test
    void withoutValidationAMarkedEmptySpecIsRetiredAsTheSyncSkillRetiresIt() {
        var cli = new CliArchiveMerge.Outcome(Map.of("demo", EMPTY), null, List.of(), true, "x");
        SpecSyncResult r = show(cli, false, new SpecMerge.RetirementMarker(true, null));
        assertTrue(r.retired());
        assertEquals(List.of(), r.refusals());
    }

    @Test
    void withValidationTheCliDecidesAnEmptySpec() {
        var cli = new CliArchiveMerge.Outcome(Map.of("demo", EMPTY), null, List.of(), false);
        assertEquals(List.of(), show(cli, false).refusals());
    }

    @Test
    void aRefusalIsOwnedByTheCapabilityItNamesFirst() {
        assertEquals("beta", SpecSyncService.refusalOwner("beta MODIFIED failed for header", List.of("alpha", "beta")));
        assertEquals("alpha", SpecSyncService.refusalOwner("Validation failed", List.of("alpha", "beta")), "none named: the first");
    }
}
