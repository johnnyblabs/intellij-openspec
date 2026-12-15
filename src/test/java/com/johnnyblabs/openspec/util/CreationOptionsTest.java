package com.johnnyblabs.openspec.util;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * What {@link CreationOptions} offers for each kind of project and CLI, and which flags each item passes. The preset
 * names and schemas are the {@code new-change-presets} capture's ({@code team} then {@code other}; {@code local-flow}
 * and {@code spec-driven}); {@link NewChangePresetsContractTest} holds the CLI to what each flag does.
 */
class CreationOptionsTest {

    static final List<String> PRESETS = List.of("team", "other");
    static final List<String> SCHEMAS = List.of("local-flow", "spec-driven");

    private static List<String> labels(CreationOptions.Built built) {
        return built.items().stream().map(CreationOptions.Item::label).toList();
    }

    private static ChangeCreation preselected(CreationOptions.Built built) {
        return built.items().get(built.selected()).creation();
    }

    @Test
    void linkedPresetsComeFirstAndTheDefaultPassesNoFlag() {
        for (String release : FixtureVersions.atLeast(FixtureVersions.versionsWith("new-change-presets"),
                OperationLifecycle.PRESET_FLOOR)) {
            CreationOptions.Built built = CreationOptions.build(PRESETS, true, SCHEMAS, release, true, "local-flow");
            assertEquals(List.of("team (default)", "other (preset)", "local-flow (schema, no preset)",
                    "spec-driven (schema, no preset)"), labels(built), release);
            assertEquals(ChangeCreation.DEFAULT, preselected(built), "the Settings default schema doesn't win: " + release);
            assertEquals(new ChangeCreation.Preset("other"), built.items().get(1).creation());
            assertEquals(new ChangeCreation.Schema("spec-driven"), built.items().get(3).creation());
            assertTrue(built.visible());
            assertTrue(built.presetsOffered());
            assertNull(built.notice());
        }
    }

    /** An undetected release counts as the target release, as {@link CliArgs} resolves it. */
    @Test
    void anUndetectedReleaseFollowsTheTargetRelease() {
        CreationOptions.Built built = CreationOptions.build(PRESETS, true, SCHEMAS, null, true, "");
        boolean targetHasPresets = CliVersion.atLeast(PluginVersions.targetCliVersion(), OperationLifecycle.PRESET_FLOOR);
        assertEquals(targetHasPresets, built.presetsOffered());
        if (!targetHasPresets) {
            assertTrue(built.notice().contains("version couldn't be read"), built.notice());
            assertFalse(built.notice().contains("null"), built.notice());
        }
    }

    @Test
    void oneSchemaAndOnePresetStillShowTheSelector() {
        CreationOptions.Built built = CreationOptions.build(List.of("team"), true, List.of("spec-driven"), "2.4.1", true, "");
        assertTrue(built.visible(), "the preset can be opted out of");
        assertEquals(List.of("team (default)", "spec-driven (schema, no preset)"), labels(built));
    }

    @Test
    void aPresetsKeyWithUnreadableNamesStillDefaultsToThePreset() {
        CreationOptions.Built built = CreationOptions.build(List.of(), true, SCHEMAS, "2.4.1", true, "spec-driven");
        assertEquals("Default (first linked preset)", labels(built).get(0));
        assertEquals(ChangeCreation.DEFAULT, preselected(built));
        assertTrue(built.presetsOffered());
    }

    @Test
    void belowPresetsTheSchemasAreOfferedAndTheNoticeNamesTheRelease() {
        CreationOptions.Built built = CreationOptions.build(PRESETS, true, SCHEMAS, "2.3.0", true, "spec-driven");
        assertEquals(SCHEMAS, labels(built));
        assertEquals(new ChangeCreation.Schema("spec-driven"), preselected(built));
        assertFalse(built.presetsOffered());
        assertEquals("This project links presets (team, other). OpenSpec 2.3.0 ignores them, so this change gets a"
                + " schema, without the presets' rules or actions. Update OpenSpec to 2.4 or later to use them.",
                built.notice());
    }

    @Test
    void withoutTheCliTheNoticeNamesThePluginsScaffold() {
        CreationOptions.Built built = CreationOptions.build(PRESETS, true, List.of("spec-driven"), null, false, "");
        assertFalse(built.visible());
        assertEquals("This project links presets (team, other). Without OpenSpec, the plugin creates a plain change"
                + " with a schema and none of the presets' rules or actions.", built.notice());
    }

    @Test
    void theNoticeShowsEvenWhenTheSelectorDoesnt() {
        CreationOptions.Built built = CreationOptions.build(List.of("team"), true, List.of("spec-driven"), "2.3.0", true, "");
        assertFalse(built.visible());
        assertNotNull(built.notice());
    }

    @Test
    void withNoPresetsItIsTheSchemasAsBefore() {
        CreationOptions.Built several = CreationOptions.build(List.of(), false, SCHEMAS, "2.4.1", true, "spec-driven");
        assertEquals(SCHEMAS, labels(several));
        assertEquals(new ChangeCreation.Schema("spec-driven"), preselected(several));
        assertTrue(several.visible());
        assertNull(several.notice());
        assertEquals(0, CreationOptions.build(List.of(), false, SCHEMAS, "2.4.1", true, "").selected());
        assertFalse(CreationOptions.build(List.of(), false, List.of("spec-driven"), "2.4.1", true, "").visible());
    }

    @Test
    void longPresetListsAreShortened() {
        assertEquals("a, b, c and 2 more", CreationOptions.names(List.of("a", "b", "c", "d", "e")));
        assertEquals("a, b, c", CreationOptions.names(List.of("a", "b", "c")));
    }

    @Test
    void eachCreationsHandoffNoteAndFlag() {
        assertNull(ChangeCreation.DEFAULT.handoffNote());
        assertEquals("preset: other", new ChangeCreation.Preset("other").handoffNote());
        assertEquals("schema: local-flow", new ChangeCreation.Schema("local-flow").handoffNote());
        assertEquals(ChangeCreation.DEFAULT, ChangeCreation.ofSchema(" "));
        assertEquals(new ChangeCreation.Schema("x"), ChangeCreation.ofSchema(" x "));
    }

    /** Hand-written: config.yaml is the user's input, in any YAML style; the order is the CLI's (the contract test). */
    @Test
    void linkedPresetNamesReadsEveryStyleAndIgnoresWhatItCantRead() {
        assertEquals(List.of("team", "other", "third"), ConfigYaml.linkedPresetNames("""
                schema: spec-driven
                presets:
                  - path: /a
                    use:
                      - team
                      - other
                  - repo: https://example.com/p.git
                    sha: "0123456789012345678901234567890123456789"
                    use: [third]
                """));
        assertEquals(List.of(), ConfigYaml.linkedPresetNames("schema: spec-driven\n"));
        assertEquals(List.of(), ConfigYaml.linkedPresetNames("presets: team\n"), "not a list");
        assertEquals(List.of(), ConfigYaml.linkedPresetNames("presets: [unclosed\n"), "not YAML");
        assertEquals(List.of("ok"), ConfigYaml.linkedPresetNames("presets:\n  - nope\n  - use: [ok, 3, '']\n"));
        assertEquals(List.of("team"), ConfigYaml.linkedPresetNames(
                "lifecycle:\n  actions: {}\npresets:\n  - path: /a\n    use: [team]\n"), "beside a lifecycle block");
    }
}
