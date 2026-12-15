package com.johnnyblabs.openspec.services;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.model.ChangeMetadata;
import com.johnnyblabs.openspec.util.CliFixtures;
import com.johnnyblabs.openspec.util.CliYaml;
import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.util.OperationLifecycle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Hand-written change metadata with a {@code preset:} (2.4.0) against what each release's {@code status} makes of it
 * ({@code fixtures/cli/<v>/new-change-presets/change-metadata/}): the plugin's read of the metadata, what Explore names,
 * and the whole-change refusal 2.4 gives an unlinked or unreadable preset, word for word.
 */
@CliFixtureSuite
class ChangeMetadataPresetContractTest {

    static final List<String> CAPTURED = FixtureVersions.versionsWith("new-change-presets/change-metadata",
            List.of("2.3.0", "2.4.0", "2.4.1"));
    static final List<String> CHANGES = List.of("m-preset", "m-both", "m-unlinked", "m-empty", "m-neither",
            "m-preset-unknown-schema", "m-non-kebab", "m-unparseable");

    @TempDir
    Path tmp;

    private static String text(String v, String file) {
        return CliFixtures.text(v + "/new-change-presets/" + file);
    }

    private static JsonObject status(String v, String change) {
        return JsonParser.parseString(text(v, "change-metadata/" + change + ".status.json")).getAsJsonObject();
    }

    @SuppressWarnings("unchecked")
    private static ChangeMetadata metadata(String v, String change) {
        return ChangeMetadata.fromMap((Map<String, Object>) CliYaml.load(text(v, "change-metadata/" + change + ".openspec.yaml")));
    }

    /** The plugin's check for the captured project: its config.yaml, whose links name a collection that isn't here. */
    private RetirementMarkers.SchemaCheck check(String v) throws Exception {
        Path root = tmp.resolve(v);
        Files.createDirectories(root.resolve("openspec"));
        Files.writeString(root.resolve("openspec/config.yaml"), text(v, "config.yaml"));
        return SpecSyncService.schemaCheck(root.resolve("openspec"), tmp.resolve("no-user-schemas"), n -> false);
    }

    @Test
    void theMetadataCarriesThePresetAsWritten() {
        for (String v : CAPTURED) {
            for (String c : CHANGES) {
                if (c.equals("m-unparseable")) continue; // not YAML: the metadata parser reports it, as before
                String raw = text(v, "change-metadata/" + c + ".openspec.yaml");
                Object written = ((Map<?, ?>) CliYaml.load(raw)).get("preset");
                assertEquals(written instanceof String s ? s : null, metadata(v, c).getPreset(), v + " " + c);
            }
        }
    }

    /** Where 2.4's status names a preset, Explore names it; before 2.4 the schema it used. */
    @Test
    void exploreNamesWhatStatusResolves() {
        for (String v : CAPTURED) {
            for (String c : List.of("m-preset", "m-both", "m-preset-unknown-schema")) {
                JsonObject s = status(v, c);
                String named = ExploreContextService.schemaOrPreset(metadata(v, c), v);
                if (s.has("preset")) {
                    assertEquals("preset " + s.get("preset").getAsString(), named, v + " " + c);
                } else if (s.has("schemaName")) {
                    assertEquals(s.get("schemaName").getAsString(), named, v + " " + c);
                } else {
                    // 2.3 rejects a preset-only change; the plugin names what's written, the schema, or nothing.
                    assertEquals(metadata(v, c).getSchema(), named, v + " " + c);
                }
            }
        }
    }

    /** 2.4's refusal for a preset it can't use: the plugin's text is the CLI's message and fix, its path aside. */
    @Test
    void anUnlinkedOrUnreadablePresetIsRefusedInTheClisWords() throws Exception {
        for (String v : FixtureVersions.atLeast(CAPTURED, OperationLifecycle.PRESET_FLOOR)) {
            RetirementMarkers.SchemaCheck check = check(v);
            for (String c : CHANGES) {
                JsonObject s = status(v, c);
                String raw = text(v, "change-metadata/" + c + ".openspec.yaml");
                String metadataPath = "/fixture/demo-project/openspec/changes/" + c + "/.openspec.yaml";
                String refusal = RetirementMarkers.presetRefusal(raw, check, c, metadataPath, v);
                String code = s.has("status") && s.get("status").isJsonArray() && !s.getAsJsonArray("status").isEmpty()
                        ? s.getAsJsonArray("status").get(0).getAsJsonObject().get("code").getAsString() : null;
                if ("preset_not_linked".equals(code) || "preset_unreadable".equals(code)) {
                    JsonObject first = s.getAsJsonArray("status").get(0).getAsJsonObject();
                    assertEquals(first.get("message").getAsString() + " " + first.get("fix").getAsString(), refusal,
                            v + " " + c);
                } else {
                    assertNull(refusal, v + " " + c + ": status didn't refuse it for its preset");
                }
            }
        }
        for (String v : FixtureVersions.below(CAPTURED, OperationLifecycle.PRESET_FLOOR)) {
            assertNull(RetirementMarkers.presetRefusal(text(v, "change-metadata/m-unlinked.openspec.yaml"), check(v),
                    "m-unlinked", "x", v), "no preset rules before 2.4.0");
        }
    }

    /** The validator's half: 2.4's validate refuses the same changes with the same text (captured: m-*.validate.json). */
    @Test
    void validateRefusesTheSameChangesInTheSameWords() throws Exception {
        for (String v : FixtureVersions.atLeast(CAPTURED, OperationLifecycle.PRESET_FLOOR)) {
            RetirementMarkers.SchemaCheck check = check(v);
            for (String c : CHANGES) {
                JsonObject validate = JsonParser.parseString(text(v, "change-metadata/" + c + ".validate.json")).getAsJsonObject();
                String refusal = RetirementMarkers.presetRefusal(text(v, "change-metadata/" + c + ".openspec.yaml"), check, c,
                        "/fixture/demo-project/openspec/changes/" + c + "/.openspec.yaml", v);
                if (validate.has("status") && validate.get("status").isJsonArray() && !validate.getAsJsonArray("status").isEmpty()) {
                    JsonObject first = validate.getAsJsonArray("status").get(0).getAsJsonObject();
                    assertEquals(first.get("message").getAsString() + " " + first.get("fix").getAsString(), refusal, v + " " + c);
                } else {
                    assertNull(refusal, v + " " + c + ": validate didn't refuse it");
                }
            }
        }
    }
}
