package com.johnnyblabs.openspec.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Which schema {@code openspec new change} gives a change with no {@code --schema}, replayed for every captured layout
 * and release ({@code new-change-schema/scenarios.json}, from {@code scripts/capture-new-change-schema.py}):
 * {@link ConfigYaml#newChangeSchema} names the schema the change recorded, or the one the CLI refused; and the selector
 * {@link CreationOptions} builds from the captured schema list puts it first, passing no flag, with the CLI's own
 * {@code Unknown schema} line as its notice exactly where the CLI printed it.
 */
@CliFixtureSuite
class NewChangeSchemaContractTest {

    private static final String FIXTURE = "new-change-schema/scenarios.json";
    /** Either side of each rule: 2.3.0 reads the lifecycle block apart; 1.9.0 lists a followed store's schemas. */
    private static final List<String> REQUIRED = List.of("1.3.0", "1.5.0", "1.8.0", "1.9.0", "2.2.0", "2.3.0", "2.4.1");
    private static final Pattern UNKNOWN = Pattern.compile("(Unknown schema '(.*)'\\. Available: .*)$", Pattern.MULTILINE);
    /** The schema folders each layout's project holds ({@code schemas/<name>/schema.yaml}); a store holds its own. */
    private static Set<String> onDisk(String name) {
        Set<String> folders = new java.util.HashSet<>(Set.of("alpha-flow", "beta-flow", "zeta-flow"));
        if (name.startsWith("mixed-case")) folders.add("Gamma-flow");
        if (name.equals("broken-schema")) folders.add("broken-flow");
        if (name.equals("store-followed")) return Set.of("store-flow");
        return folders;
    }

    private static final Set<String> LAYOUTS = Set.of("mixed-case-unknown", "mixed-case-listed", "broken-schema", "schema-second", "schema-last", "schema-first", "schema-builtin",
            "quoted", "no-schema-key", "no-config", "empty-config", "schema-null", "schema-empty", "schema-blank",
            "schema-number", "schema-list", "schema-unknown", "schema-trailing-space", "schema-yes", "schema-on",
            "schema-tilde", "schema-hex", "schema-map", "root-list", "root-scalar", "yml-only",
            "yaml-unparseable-beside-yml", "yaml-and-yml", "unparseable", "beside-lifecycle");
    /** The store's own config, set up by the capture: a followed pointer's change takes its schema. */
    private static final String STORE_CONFIG = "schema: store-flow\n";

    static Stream<Object[]> layouts() throws IOException {
        List<Object[]> out = new ArrayList<>();
        for (String version : FixtureVersions.versionsWith(FIXTURE, REQUIRED)) {
            for (JsonElement e : read(version).getAsJsonArray("layouts")) {
                JsonObject layout = e.getAsJsonObject();
                out.add(new Object[]{version, layout.get("name").getAsString(), layout});
            }
        }
        return out.stream();
    }

    private static JsonObject read(String version) throws IOException {
        return JsonParser.parseString(Files.readString(FixtureVersions.CLI.resolve(version).resolve(FIXTURE))).getAsJsonObject();
    }

    @Test
    void everyLayoutIsCapturedOnEveryRelease() throws IOException {
        for (String version : FixtureVersions.versionsWith(FIXTURE, REQUIRED)) {
            Set<String> names = new TreeSet<>();
            for (JsonElement e : read(version).getAsJsonArray("layouts")) names.add(e.getAsJsonObject().get("name").getAsString());
            Set<String> expected = new TreeSet<>(LAYOUTS);
            if (CliVersion.atLeast(version, "1.5.0")) expected.addAll(Set.of("store-followed", "store-ignored"));
            assertEquals(expected, names, version);
        }
    }

    /**
     * The config the CLI reads for the layout: the store's where the pointer is followed, else the project's own
     * {@code config.yaml}, else {@code config.yml} ({@code OpenSpecFileUtil.rootConfigText}'s order), else none.
     */
    private static String configRead(String name, JsonObject layout) {
        if (name.equals("store-followed")) return STORE_CONFIG;
        JsonElement config = layout.get("config");
        if (config.isJsonNull()) return "";
        if (config.isJsonPrimitive()) return config.getAsString();
        JsonObject files = config.getAsJsonObject();
        return files.has("config.yaml") ? files.get("config.yaml").getAsString() : files.get("config.yml").getAsString();
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("layouts")
    void theDefaultIsTheSchemaTheCliGaveTheChange(String version, String name, JsonObject layout) {
        JsonObject run = layout.getAsJsonObject("run");
        Matcher refused = UNKNOWN.matcher(run.get("stderr").getAsString());
        String expected;
        if (!layout.get("change_schema").isJsonNull()) {
            assertEquals(0, run.get("exit").getAsInt(), version + " " + name);
            expected = layout.get("change_schema").getAsString();
        } else if (name.equals("broken-schema") && !refused.find(0)) {
            // From 1.13 the CLI reads the named schema's file and fails on it: the name is kept, the failure is
            // the schema's, not an unknown name, so the dialog doesn't predict it.
            assertTrue(run.get("stderr").getAsString().contains("broken-flow/schema.yaml"), run.toString());
            expected = "broken-flow";
        } else {
            assertTrue(refused.find(), "no change, and no Unknown schema line: " + run);
            expected = refused.group(2);
        }
        String schema = ConfigYaml.newChangeSchema(configRead(name, layout), version);
        assertEquals(expected, schema, version + " " + name);

        // The selector, from the list `openspec schemas --json` gave.
        JsonObject schemas = layout.getAsJsonObject("schemas");
        assertEquals(0, schemas.get("exit").getAsInt());
        List<String> listed = new ArrayList<>();
        for (JsonElement s : JsonParser.parseString(schemas.get("stdout").getAsString()).getAsJsonArray()) {
            listed.add(s.getAsJsonObject().get("name").getAsString());
        }
        CreationOptions.Built built = CreationOptions.build(List.of(), false, true, listed, version, true, schema,
                name.equals("store-followed"), onDisk(name).contains(schema));
        CreationOptions.Item first = built.items().get(built.selected());
        assertEquals(0, built.selected());
        assertEquals(schema + " (default)", first.label());
        assertEquals(ChangeCreation.DEFAULT, first.creation(), "the default passes no --schema");
        assertEquals(1, built.items().stream().filter(i -> i.label().equals(schema) || i.label().equals(schema + " (default)")).count(),
                "the default is listed once: " + built.items());
        if (refused.find(0)) {
            assertNotNull(built.notice(), "the CLI refused the default: " + refused.group(1));
            assertTrue(built.notice().contains(": " + refused.group(1) + ". Pick another schema"),
                    "the CLI's own words, its list in the CLI's order: " + built.notice());
        } else {
            assertNull(built.notice(), "the CLI took the default: nothing to warn about");
        }
    }
}
