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
        presetsComeFirst("2.4.0");
        presetsComeFirst("2.4.1");
    }

    private static void presetsComeFirst(String release) {
        {
            CreationOptions.Built built = CreationOptions.build(PRESETS, true, true, SCHEMAS, release, true, "local-flow", false, false);
            assertEquals(List.of("team (default)", "other (preset)", "local-flow (schema, no preset)",
                    "spec-driven (schema, no preset)"), labels(built), release);
            assertEquals(ChangeCreation.DEFAULT, preselected(built), "a preset ranks ahead of the config's schema: " + release);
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
        CreationOptions.Built built = CreationOptions.build(PRESETS, true, true, SCHEMAS, null, true, "spec-driven", false, false);
        boolean targetHasPresets = CliVersion.atLeast(PluginVersions.targetCliVersion(), OperationLifecycle.PRESET_FLOOR);
        assertEquals(targetHasPresets, built.presetsOffered());
        if (!targetHasPresets) {
            assertTrue(built.notice().contains("version couldn't be read"), built.notice());
            assertFalse(built.notice().contains("null"), built.notice());
        }
    }

    /** While the root resolves, or its config can't be read, nothing says no preset is linked: the default passes no flag. */
    @Test
    void anUnknownConfigDefaultsToWhatOpenSpecChooses() {
        CreationOptions.Built built = CreationOptions.build(List.of(), false, false, SCHEMAS, "2.4.1", true, null, false, false);
        assertEquals(List.of("Default (as OpenSpec chooses)", "local-flow (schema, no preset)",
                "spec-driven (schema, no preset)"), labels(built));
        assertEquals(ChangeCreation.DEFAULT, preselected(built));
        CreationOptions.Built old = CreationOptions.build(List.of(), false, false, SCHEMAS, "2.3.0", true, null, false, false);
        assertEquals(List.of("Default (as OpenSpec chooses)", "local-flow", "spec-driven"), labels(old),
                "below 2.4 no preset can apply, and the default still passes no flag");
        assertEquals(ChangeCreation.DEFAULT, preselected(old));
        assertNull(old.notice());
    }

    @Test
    void aChoiceOfOneIsntShown() {
        CreationOptions.Built built = CreationOptions.build(List.of("team"), true, true, List.of(), "2.4.1", true, "spec-driven", false, false);
        assertEquals(List.of("team (default)"), labels(built));
        assertFalse(built.visible());
        assertEquals(ChangeCreation.DEFAULT, preselected(built));
    }

    @Test
    void oneSchemaAndOnePresetStillShowTheSelector() {
        CreationOptions.Built built = CreationOptions.build(List.of("team"), true, true, List.of("spec-driven"), "2.4.1", true, "spec-driven", false, false);
        assertTrue(built.visible(), "the preset can be opted out of");
        assertEquals(List.of("team (default)", "spec-driven (schema, no preset)"), labels(built));
    }

    @Test
    void aPresetsKeyWithUnreadableNamesStillDefaultsToThePreset() {
        CreationOptions.Built built = CreationOptions.build(List.of(), true, true, SCHEMAS, "2.4.1", true, "spec-driven", false, false);
        assertEquals("Default (first linked preset)", labels(built).get(0));
        assertEquals(ChangeCreation.DEFAULT, preselected(built));
        assertTrue(built.presetsOffered());
    }

    @Test
    void belowPresetsTheSchemasAreOfferedAndTheNoticeNamesTheRelease() {
        CreationOptions.Built built = CreationOptions.build(PRESETS, true, true, SCHEMAS, "2.3.0", true, "spec-driven", false, false);
        assertEquals(List.of("spec-driven (default)", "local-flow"), labels(built));
        assertEquals(ChangeCreation.DEFAULT, preselected(built));
        assertFalse(built.presetsOffered());
        assertEquals("This project links presets (team, other). OpenSpec 2.3.0 ignores them, so this change gets a"
                + " project schema, without the presets' schema, context, rules or lifecycle actions. Update OpenSpec to 2.4"
                + " or later to use them.", built.notice());
    }

    @Test
    void withoutTheCliTheNoticeNamesThePluginsScaffold() {
        CreationOptions.Built built = CreationOptions.build(PRESETS, true, true, List.of("spec-driven"), null, false, "spec-driven", false, false);
        assertFalse(built.visible());
        assertEquals("This project links presets (team, other). Without OpenSpec, the plugin creates a plain change"
                + " with a project schema, without the presets' schema, context, rules or lifecycle actions.", built.notice());
    }

    /** Presets need OpenSpec itself: without it, even a release that has them offers schemas only. */
    @Test
    void withoutTheCliNoReleaseOffersPresets() {
        CreationOptions.Built built = CreationOptions.build(PRESETS, true, true, SCHEMAS, "2.4.1", false, "spec-driven", false, false);
        assertFalse(built.presetsOffered());
        assertEquals(List.of("spec-driven (default)", "local-flow"), labels(built));
        assertTrue(built.notice().contains("Without OpenSpec"), built.notice());
    }

    @Test
    void theNoticeShowsEvenWhenTheSelectorDoesnt() {
        CreationOptions.Built built = CreationOptions.build(List.of("team"), true, true, List.of("spec-driven"), "2.3.0", true, "spec-driven", false, false);
        assertFalse(built.visible());
        assertNotNull(built.notice());
    }

    /** The capture's schemas ({@code new-change-schema}): the config names one listed second, which the CLI picks. */
    static final List<String> LISTED = List.of("alpha-flow", "beta-flow", "spec-driven", "zeta-flow");

    @Test
    void withNoPresetsTheConfigsSchemaIsTheDefaultAndPassesNoFlag() {
        CreationOptions.Built built = CreationOptions.build(List.of(), false, true, LISTED, "2.4.1", true, "beta-flow", false, false);
        assertEquals(List.of("beta-flow (default)", "alpha-flow", "spec-driven", "zeta-flow"), labels(built));
        assertEquals(0, built.selected());
        assertEquals(ChangeCreation.DEFAULT, preselected(built));
        assertEquals(new ChangeCreation.Schema("alpha-flow"), built.items().get(1).creation());
        assertTrue(built.visible());
        assertFalse(built.presetsOffered());
        assertNull(built.notice());
        assertFalse(CreationOptions.build(List.of(), false, true, List.of("spec-driven"), "2.4.1", true, "spec-driven",
                false, false).visible(), "one schema, and it's the default: nothing to choose");
    }

    @Test
    void aDefaultTheCliWillRefuseIsNamedAndTheNoticeQuotesTheCli() {
        // Upper case sorts first by code unit, as the CLI's Available list sorts; the selector keeps the list's order.
        List<String> listed = List.of("alpha-flow", "Beta", "spec-driven");
        CreationOptions.Built built = CreationOptions.build(List.of(), false, true, listed, "2.4.1", true, "missing-flow", false, false);
        assertEquals(List.of("missing-flow (default)", "alpha-flow", "Beta", "spec-driven"), labels(built));
        assertEquals(ChangeCreation.DEFAULT, preselected(built));
        assertEquals("The config names the schema 'missing-flow', which OpenSpec doesn't list, so creating the change with"
                + " the default will fail: Unknown schema 'missing-flow'. Available: Beta, alpha-flow, spec-driven. Pick"
                + " another schema, or fix schema: in the config.", built.notice());
        CreationOptions.Built one = CreationOptions.build(List.of(), false, true, List.of("spec-driven"), "2.4.1", true,
                "beta-flow ", false, false);
        assertTrue(one.visible(), "the one listed schema is the way out");
        assertTrue(one.notice().contains("Unknown schema 'beta-flow '. Available: spec-driven."), one.notice());
    }

    /** Before 1.9.0 {@code openspec schemas} lists the project's schemas where the root is a store, not the store's. */
    @Test
    void aStoresSchemaIsCalledUnknownOnlyWhereTheListIsTheStores() {
        assertNull(CreationOptions.build(List.of(), false, true, LISTED, "1.8.0", true, "store-flow", true, false).notice());
        assertTrue(CreationOptions.build(List.of(), false, true, LISTED, "1.9.0", true, "store-flow", true, false).notice()
                .contains("Unknown schema 'store-flow'. Available: alpha-flow, beta-flow, spec-driven, zeta-flow."));
        boolean targetListsTheStores = CliVersion.atLeast(PluginVersions.targetCliVersion(), "1.9.0");
        assertEquals(targetListsTheStores,
                CreationOptions.build(List.of(), false, true, LISTED, null, true, "store-flow", true, false).notice() != null,
                "an undetected release reads as the target");
        assertNotNull(CreationOptions.build(List.of(), false, true, LISTED, "1.8.0", true, "store-flow", false, false).notice(),
                "the project's own root: the list is its own");
    }

    /** A project schema on disk isn't called unknown: `schemas` leaves out one whose file doesn't parse (broken-schema). */
    @Test
    void aDefaultOnDiskIsntCalledUnknown() {
        assertNull(CreationOptions.build(List.of(), false, true, LISTED, "2.4.1", true, "broken-flow", false, true).notice());
    }

    @Test
    void withoutTheCliAnUnknownConfigIsTheProjectsSchema() {
        assertEquals("spec-driven (default)",
                labels(CreationOptions.build(List.of(), false, false, SCHEMAS, null, false, null, false, false)).get(0));
    }

    /** What the no-CLI scaffold can write as {@code schema: <name>} and read back the same, in the CLI's YAML 1.2. */
    @Test
    void writableSchemaIsAnyNameThatReadsBackTheSame() {
        for (String ok : List.of("beta-flow", "spec-driven", "Gamma-flow", "yes", "on", "x_y")) {
            assertTrue(ConfigYaml.writableSchema(ok), ok);
        }
        for (String bad : List.of("", " ", "beta-flow ", " beta", "~", "null", "3", "0x10", "true", "a: b", "#x", "[a]", "{a: b}")) {
            assertFalse(ConfigYaml.writableSchema(bad), bad);
        }
    }

    @Test
    void theNoticesJoin() {
        CreationOptions.Built built = CreationOptions.build(PRESETS, true, true, SCHEMAS, "2.3.0", true, "missing-flow", false, false);
        assertTrue(built.notice().startsWith("This project links presets"), built.notice());
        assertTrue(built.notice().contains("Unknown schema 'missing-flow'. Available: local-flow, spec-driven."), built.notice());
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
        assertTrue(ConfigYaml.linksPresets("presets: team\n"), "names it can't read still link presets");
        assertTrue(ConfigYaml.linksPresets("presets: [unclosed\n"), "nor can text it can't read rule them out");
        assertFalse(ConfigYaml.linksPresets("schema: spec-driven\n"));
    }
}
