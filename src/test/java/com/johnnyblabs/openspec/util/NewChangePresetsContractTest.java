package com.johnnyblabs.openspec.util;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/**
 * How {@code new change} and {@code instructions create} treat linked presets, on every captured release
 * ({@code <v>/new-change-presets/}, {@code scripts/capture-lifecycle.py --new-change-only}): what the creation choice
 * ({@link ChangeCreation}) and the linked preset names ({@link ConfigYaml#linkedPresetNames}) rely on.
 */
@CliFixtureSuite
class NewChangePresetsContractTest {

    static final String FAMILY = "new-change-presets";
    static final List<String> CAPTURED = FixtureVersions.versionsWith(FAMILY, List.of("2.3.0", "2.4.0", "2.4.1"));
    static final List<String> PRESET_RELEASES = FixtureVersions.atLeast(CAPTURED, OperationLifecycle.PRESET_FLOOR);
    static final List<String> BEFORE_PRESETS = FixtureVersions.below(CAPTURED, OperationLifecycle.PRESET_FLOOR);

    private static String text(String v, String file) {
        return CliFixtures.text(v + "/" + FAMILY + "/" + file);
    }

    private static int exit(String v, String stem) {
        return Integer.parseInt(text(v, stem + ".exit").strip());
    }

    private static JsonObject json(String v, String stem) {
        return JsonParser.parseString(text(v, stem + ".json")).getAsJsonObject();
    }

    /** The {@code .openspec.yaml} the step's change got, without its date. */
    private static String metadata(String v, String stem) {
        return text(v, stem + ".openspec.yaml").replace("created: <date>\n", "");
    }

    private static String code(String v, String stem) {
        return json(v, stem).getAsJsonArray("status").get(0).getAsJsonObject().get("code").getAsString();
    }

    @Test
    void everyReleaseHasTheCases() {
        assertTrue(CAPTURED.size() >= 3, CAPTURED.toString());
        assertFalse(PRESET_RELEASES.isEmpty());
        assertFalse(BEFORE_PRESETS.isEmpty());
    }

    /** No flag gives the first linked preset, and its schema wins over config.yaml's: the default item passes neither flag. */
    @Test
    void withNoFlagTheChangeGetsTheFirstLinkedPresetAndItsSchema() {
        for (String v : PRESET_RELEASES) {
            JsonObject change = json(v, "new-change").getAsJsonObject("change");
            assertEquals("team", change.get("preset").getAsString(), v);
            assertEquals("team-flow", change.get("schema").getAsString(), v);
            assertEquals("preset: team\n", metadata(v, "new-change"), v);
            assertEquals("preset: team\n", metadata(v, "new-change-text"), v);
            assertTrue(text(v, "new-change-text.txt").contains("Preset: team"), v);
            assertTrue(text(v, "config.yaml").contains("schema: spec-driven"), "config.yaml's own schema loses to the preset's");
            assertEquals("team", json(v, "instructions-create").get("preset").getAsString(), v);
            // Naming the first preset is the same change: why the default item can pass no flag.
            assertEquals(metadata(v, "new-change"), metadata(v, "new-change-preset-first"), v);
        }
    }

    @Test
    void presetPicksAnotherLinkedPreset() {
        for (String v : PRESET_RELEASES) {
            JsonObject change = json(v, "new-change-preset").getAsJsonObject("change");
            assertEquals("other", change.get("preset").getAsString(), v);
            assertEquals("preset: other\n", metadata(v, "new-change-preset"), v);
            assertEquals("preset: other\n", metadata(v, "new-change-preset-text"), v);
            assertEquals("other", json(v, "instructions-create-preset").get("preset").getAsString(), v);
            assertEquals(0, exit(v, "instructions-create-preset"), v);
        }
    }

    @Test
    void schemaMeansNoPreset() {
        for (String v : CAPTURED) {
            assertEquals("schema: local-flow\n", metadata(v, "new-change-schema"), v);
            assertEquals("schema: local-flow\n", metadata(v, "new-change-schema-text"), v);
            assertFalse(json(v, "new-change-schema").getAsJsonObject("change").has("preset"), v);
        }
        for (String v : PRESET_RELEASES) {
            assertFalse(json(v, "instructions-create-schema").has("preset"), v);
        }
    }

    /** Why the selector never offers both at once, and why a preset it lists must be linked. */
    @Test
    void bothFlagsAndAnUnlinkedPresetAreRefused() {
        for (String v : PRESET_RELEASES) {
            for (String stem : List.of("new-change-preset-and-schema", "instructions-create-preset-and-schema")) {
                assertEquals(1, exit(v, stem), v + " " + stem);
                assertEquals("preset_and_schema", code(v, stem), v + " " + stem);
            }
            for (String stem : List.of("new-change-preset-unlinked", "instructions-create-preset-unlinked")) {
                assertEquals(1, exit(v, stem), v + " " + stem);
                assertEquals("preset_not_linked", code(v, stem), v + " " + stem);
            }
            assertEquals(1, exit(v, "instructions-proposal-preset"), "--preset works only with create");
        }
    }

    /** Before 2.4.0 presets are ignored without a word, and --preset is unknown: what the notice tells the user. */
    @Test
    void beforePresetsTheyAreIgnoredAndTheFlagIsUnknown() throws Exception {
        for (String v : BEFORE_PRESETS) {
            assertEquals(0, exit(v, "new-change"), v);
            assertEquals("schema: spec-driven\n", metadata(v, "new-change"), v);
            assertFalse(CliFixtures.exists(v + "/" + FAMILY + "/new-change.stderr"), "no warning: " + v);
            for (String stem : List.of("new-change-preset", "new-change-preset-text", "instructions-create-preset")) {
                assertEquals(1, exit(v, stem), v + " " + stem);
                assertTrue(text(v, stem + ".stderr").contains("unknown option '--preset'"), v + " " + stem);
            }
            // The catalog refuses --preset before running on these releases, rather than send what they reject.
            CliArgs args = CliCommands.newChange("x", new ChangeCreation.Preset("other"));
            assertThrows(UnsupportedCliArgumentException.class, () -> args.resolve(v), v);
            assertEquals(List.of("new", "change", "x"), CliCommands.newChange("x", ChangeCreation.DEFAULT).resolve(v).argv());
        }
    }

    /** A preset's own schema is never listed: so the selector offers presets by name, not their schemas. */
    @Test
    void aCollectionsSchemaIsNotListedYetAChangeOnItResolves() {
        for (String v : PRESET_RELEASES) {
            Set<String> listed = new TreeSet<>();
            JsonParser.parseString(text(v, "schemas.json")).getAsJsonArray()
                    .forEach(e -> listed.add(e.getAsJsonObject().get("name").getAsString()));
            assertEquals(Set.of("local-flow", "spec-driven"), listed, v);
            assertEquals("team-flow", json(v, "status-by-default").get("schemaName").getAsString(), v);
            assertEquals(0, exit(v, "instructions-proposal-by-default"), v);
            assertEquals(1, exit(v, "templates-collection-schema"), v);
            assertEquals(1, exit(v, "schema-which-collection-schema"), v);
        }
    }

    /** The names the plugin reads are the CLI's, in its order: its default is the first. */
    @Test
    void theLinkedNamesAreTheCLIsInOrder() {
        for (String v : PRESET_RELEASES) {
            List<String> names = ConfigYaml.linkedPresetNames(text(v, "config.yaml"));
            assertEquals(List.of("team", "other"), names, v);
            assertEquals(json(v, "new-change").getAsJsonObject("change").get("preset").getAsString(), names.get(0), v);
            // What `preset add` writes: one merged link, flow style, above schema:.
            assertEquals(List.of("team", "other"), ConfigYaml.linkedPresetNames(text(v, "preset-add-config.yaml")), v);
        }
    }

    /** An empty or bare {@code presets:} links nothing, on every release: the change gets the project's schema. */
    @Test
    void anEmptyOrBarePresetsKeyLinksNothing() {
        for (String v : CAPTURED) {
            for (String c : List.of("presets-empty", "presets-null")) {
                assertEquals(0, exit(v, c + "/new-change"), v + " " + c);
                assertEquals("schema: spec-driven\n", metadata(v, c + "/new-change"), v + " " + c);
                String config = text(v, c + "/config.yaml");
                assertEquals(Boolean.TRUE, ConfigYaml.hasPresetsKey(config), "the key is there: " + c);
                assertFalse(ConfigYaml.linksPresets(config), v + " " + c);
                assertEquals(List.of(), ConfigYaml.linkedPresetNames(config), v + " " + c);
            }
        }
        for (String v : PRESET_RELEASES) {
            assertTrue(ConfigYaml.linksPresets(text(v, "config.yaml")), v);
        }
    }

    /** A pointer project's presets come from the store: the store's first link is the default. */
    @Test
    void aStorePointersDefaultIsTheStoresFirstPreset() {
        for (String v : PRESET_RELEASES) {
            String store = text(v, "store-pointer/store-config.yaml");
            List<String> names = ConfigYaml.linkedPresetNames(store);
            assertEquals(List.of("other", "team"), names, v);
            assertEquals(names.get(0), JsonParser.parseString(text(v, "store-pointer/new-change.json")).getAsJsonObject()
                    .getAsJsonObject("change").get("preset").getAsString(), v);
            assertEquals(List.of(), ConfigYaml.linkedPresetNames(text(v, "store-pointer/config.yaml")),
                    "the pointer itself links none");
            String refused = text(v, "store-pointer-links-presets/new-change.json");
            assertTrue(refused.contains("preset_link_invalid"), v);
        }
    }
}
