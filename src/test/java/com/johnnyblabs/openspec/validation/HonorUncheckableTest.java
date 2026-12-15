package com.johnnyblabs.openspec.validation;

import com.johnnyblabs.openspec.services.RetirementMarkers;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The validator's skip_specs check reads a marker as loadable when it can't check a schema override, the laxer reading.
 * A change's preset keeps its own verdict: dropping it would turn a linked preset into "can't tell" and fail the
 * marker closed, an ERROR the CLI doesn't give.
 */
class HonorUncheckableTest {

    private static final RetirementMarkers.SchemaCheck CHECK = new RetirementMarkers.SchemaCheck() {
        @Override
        public RetirementMarkers.SchemaVerdict check(String name) {
            return RetirementMarkers.SchemaVerdict.CANNOT_LOAD;
        }

        @Override
        public RetirementMarkers.PresetVerdict preset(String name) {
            return name.equals("team") ? new RetirementMarkers.PresetVerdict(RetirementMarkers.PresetKind.LOADS, List.of("team"))
                    : new RetirementMarkers.PresetVerdict(RetirementMarkers.PresetKind.NOT_LINKED, List.of("team"));
        }
    };

    @Test
    void anUncheckableSchemaCountsAsLoadingAndThePresetKeepsItsVerdict() {
        RetirementMarkers.SchemaCheck lax = BuiltInValidator.honorUncheckable(CHECK);
        assertEquals(RetirementMarkers.SchemaVerdict.LOADS, lax.check("my-fork"));
        assertEquals(RetirementMarkers.PresetKind.LOADS, lax.preset("team").kind());
        assertEquals(RetirementMarkers.PresetKind.NOT_LINKED, lax.preset("nope").kind());
        // A skip_specs marker on a linked preset change is honored through the wrapper.
        assertEquals(true, RetirementMarkers.parse("preset: team\nskip_specs: true\n", lax, RetirementMarkers.SKIP_SPECS,
                "2.4.1").declared());
    }
}
