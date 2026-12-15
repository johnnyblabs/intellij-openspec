package com.johnnyblabs.openspec.validation;

import com.johnnyblabs.openspec.services.RetirementMarkers;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The validator's skip_specs check reads a marker as loadable when it can't check a schema override or a preset (a
 * repo link only the CLI downloads), the laxer reading; a preset it knows isn't linked keeps that verdict. Dropping the
 * preset's verdict would fail a linked preset's marker closed, an ERROR the CLI doesn't give.
 */
class HonorUncheckableTest {

    private static final RetirementMarkers.SchemaCheck CHECK = new RetirementMarkers.SchemaCheck() {
        @Override
        public RetirementMarkers.SchemaVerdict check(String name) {
            return RetirementMarkers.SchemaVerdict.CANNOT_LOAD;
        }

        @Override
        public RetirementMarkers.PresetVerdict preset(String name) {
            return switch (name) {
                case "team" -> new RetirementMarkers.PresetVerdict(RetirementMarkers.PresetKind.LOADS, List.of("team", "remote"));
                case "remote" -> RetirementMarkers.PresetVerdict.UNCHECKED;
                default -> new RetirementMarkers.PresetVerdict(RetirementMarkers.PresetKind.NOT_LINKED, List.of("team", "remote"));
            };
        }
    };

    @Test
    void anUncheckableSchemaCountsAsLoadingAndThePresetKeepsItsVerdict() {
        RetirementMarkers.SchemaCheck lax = BuiltInValidator.honorUncheckable(CHECK);
        assertEquals(RetirementMarkers.SchemaVerdict.LOADS, lax.check("my-fork"));
        assertEquals(RetirementMarkers.PresetKind.LOADS, lax.preset("team").kind());
        assertEquals(RetirementMarkers.PresetKind.NOT_LINKED, lax.preset("nope").kind());
        assertEquals(RetirementMarkers.PresetKind.LOADS, lax.preset("remote").kind(), "a preset it can't check counts as loading");
        // A skip_specs marker on a linked preset change is honored through the wrapper.
        assertEquals(true, RetirementMarkers.parse("preset: team\nskip_specs: true\n", lax, RetirementMarkers.SKIP_SPECS,
                "2.4.1").declared());
    }
}
