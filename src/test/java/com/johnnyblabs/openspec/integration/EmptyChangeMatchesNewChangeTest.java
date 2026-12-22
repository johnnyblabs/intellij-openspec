package com.johnnyblabs.openspec.integration;

import com.johnnyblabs.openspec.util.FixtureVersions;
import com.intellij.openapi.vfs.VirtualFile;
import com.johnnyblabs.openspec.scaffolding.ScaffoldingService;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Without the CLI, Propose and New Change create a change as {@code openspec new change} does. The oracle is what the
 * real CLI left in the change folder, captured for 1.17.0 and 2.1.1 by {@code scripts/capture-new-change-fixtures.py}
 * ({@code new-change-past-apply/change-files.txt} and {@code openspec-yaml-keys.txt}).
 */
public class EmptyChangeMatchesNewChangeTest extends OpenSpecIntegrationTestBase {

    private static List<String> captured(String version, String name) throws Exception {
        return Files.readAllLines(Path.of("src/test/resources/fixtures/cli", version, "new-change-past-apply", name))
                .stream().map(String::strip).filter(l -> !l.isEmpty()).toList();
    }

    private static Set<String> keys(String yaml) {
        return yaml.lines().filter(l -> !l.isBlank() && !l.startsWith(" ") && !l.startsWith("#") && l.contains(":"))
                .map(l -> l.substring(0, l.indexOf(':'))).collect(Collectors.toCollection(TreeSet::new));
    }

    public void testItWritesWhatNewChangeWrites() throws Exception {
        ScaffoldingService scaffolding = getProject().getService(ScaffoldingService.class);
        VirtualFile change = scaffolding.createEmptyChange("alpha", null);

        Set<String> created = Arrays.stream(change.getChildren()).map(VirtualFile::getName)
                .collect(Collectors.toCollection(TreeSet::new));
        String yaml = new String(change.findChild(".openspec.yaml").contentsToByteArray());
        for (String version : FixtureVersions.versionsWith("new-change-past-apply",
                List.of("1.17.0", "2.1.1", "2.2.0", "2.3.0"))) {
            assertEquals("the files CLI " + version + " left", new TreeSet<>(captured(version, "change-files.txt")), created);
            assertEquals("the .openspec.yaml keys CLI " + version + " wrote",
                    new TreeSet<>(captured(version, "openspec-yaml-keys.txt")), keys(yaml));
        }
        assertTrue(yaml, yaml.contains("schema: spec-driven"));
    }

    /**
     * Without a CLI the scaffold follows the target release's check: every name that release's {@code new change}
     * refused ({@code new-change-names}, after {@code --} for a leading hyphen) is refused in its words, and nothing is
     * written under that name or a rewritten one. A name it accepted is created as is.
     */
    public void testItRefusesTheNamesNewChangeRefusesAndWritesNothing() throws Exception {
        com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeUnavailable(
                getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class));
        String release = com.johnnyblabs.openspec.validation.ValidationRelease.followed(getProject());
        assertTrue("the target release is captured", FixtureVersions.versionsWith("new-change-names").contains(release));
        com.google.gson.JsonArray rows = com.google.gson.JsonParser.parseString(Files.readString(
                Path.of("src/test/resources/fixtures/cli", release, "new-change-names", "cases.json")))
                .getAsJsonObject().getAsJsonArray("names");
        ScaffoldingService scaffolding = getProject().getService(ScaffoldingService.class);
        // No changes/ folder, so a write before the check (creating it) would show.
        VirtualFile existing = com.johnnyblabs.openspec.util.OpenSpecFileUtil.getChangesDir(getProject());
        if (existing != null) com.intellij.openapi.application.WriteAction.runAndWait(() -> existing.delete(this));
        assertNull(com.johnnyblabs.openspec.util.OpenSpecFileUtil.getChangesDir(getProject()));
        int refused = 0;
        for (com.google.gson.JsonElement e : rows) {
            com.google.gson.JsonObject row = e.getAsJsonObject();
            String name = row.get("name").getAsString();
            String stderr = row.get("stderr").getAsString();
            if (row.get("exit").getAsInt() == 0 || !stderr.contains("✖ Error: ")) continue;
            String message = stderr.substring(stderr.indexOf("✖ Error: ") + "✖ Error: ".length()).lines().findFirst().orElseThrow();
            VirtualFile changes = com.johnnyblabs.openspec.util.OpenSpecFileUtil.getChangesDir(getProject());
            Set<String> before = changes == null ? Set.of() : Arrays.stream(changes.getChildren()).map(VirtualFile::getName)
                    .collect(Collectors.toCollection(TreeSet::new));
            try {
                scaffolding.createEmptyChange(name, null);
                fail(name + ": created");
            } catch (java.io.IOException ex) {
                assertEquals(name, message, ex.getMessage());
            }
            changes = com.johnnyblabs.openspec.util.OpenSpecFileUtil.getChangesDir(getProject());
            assertNull(name + ": not even changes/ is created", changes);
            Set<String> after = changes == null ? Set.of() : Arrays.stream(changes.getChildren()).map(VirtualFile::getName)
                    .collect(Collectors.toCollection(TreeSet::new));
            assertEquals(name + ": nothing written", before, after);
            refused++;
        }
        assertTrue("refused " + refused, refused >= 20);
        assertEquals("2fa-login", scaffolding.createEmptyChange("2fa-login", null).getName());
    }

    public void testItUsesTheChosenSchema() throws Exception {
        ScaffoldingService scaffolding = getProject().getService(ScaffoldingService.class);
        VirtualFile change = scaffolding.createEmptyChange("beta", "research-first");
        String yaml = new String(change.findChild(".openspec.yaml").contentsToByteArray());
        assertTrue(yaml, yaml.contains("schema: research-first"));
    }

    /**
     * With no schema chosen, the schema {@code new change} gave a change with no flag, on every captured layout of the
     * newest capture ({@code new-change-schema}), the {@code .openspec.yaml} as it wrote it: never the Settings
     * default, which is set here to a schema that would win if it were read. A name the CLI refused: one that can't be
     * written and read back the same (blank, padded) is refused here too; another is written, as the scaffold has no
     * schema list to check it against.
     */
    public void testWithNoSchemaChosenItUsesTheSchemaNewChangeWould() throws Exception {
        String version = FixtureVersions.versionsWith("new-change-schema/scenarios.json", List.of("2.4.1")).getLast();
        com.google.gson.JsonObject capture = com.google.gson.JsonParser.parseString(Files.readString(
                Path.of("src/test/resources/fixtures/cli", version, "new-change-schema/scenarios.json"))).getAsJsonObject();
        com.johnnyblabs.openspec.settings.OpenSpecSettings.getInstance(getProject()).setDefaultSchema("alpha-flow");
        ScaffoldingService scaffolding = getProject().getService(ScaffoldingService.class);
        VirtualFile openspec = getConfigFile().getParent();
        int checked = 0;
        for (com.google.gson.JsonElement e : capture.getAsJsonArray("layouts")) {
            com.google.gson.JsonObject layout = e.getAsJsonObject();
            String name = layout.get("name").getAsString();
            if (name.startsWith("store-")) continue;   // the store's config: the root resolver's ground
            java.util.Map<String, String> files = new java.util.LinkedHashMap<>();
            com.google.gson.JsonElement config = layout.get("config");
            if (config.isJsonPrimitive()) files.put("config.yaml", config.getAsString());
            else if (config.isJsonObject()) config.getAsJsonObject().entrySet().forEach(f -> files.put(f.getKey(), f.getValue().getAsString()));
            com.intellij.openapi.application.WriteAction.runAndWait(() -> {
                for (String file : List.of("config.yaml", "config.yml")) {
                    VirtualFile old = openspec.findChild(file);
                    if (old != null) old.delete(this);
                }
                for (var f : files.entrySet()) com.intellij.openapi.vfs.VfsUtil.saveText(openspec.createChildData(this, f.getKey()), f.getValue());
            });
            String change = "add-" + name;
            if (!layout.get("change_yaml").isJsonNull()) {
                VirtualFile dir = scaffolding.createEmptyChange(change, null);
                String yaml = new String(dir.findChild(".openspec.yaml").contentsToByteArray())
                        .replaceAll("(?m)^created:.*$", "created: <DATE>");
                assertEquals(version + " " + name, layout.get("change_yaml").getAsString(), yaml);
            } else if (name.equals("broken-schema")) {
                // From 1.13 the CLI stops on the schema's unparseable schema.yaml; the scaffold doesn't read schema
                // files, so it records the name, as 1.3.0 to 1.9.0 did.
                VirtualFile dir = scaffolding.createEmptyChange(change, null);
                assertTrue(new String(dir.findChild(".openspec.yaml").contentsToByteArray()).startsWith("schema: broken-flow\n"));
            } else {
                String refused = java.util.regex.Pattern.compile("Unknown schema '(.*)'\\.").matcher(
                        layout.getAsJsonObject("run").get("stderr").getAsString()).results().findFirst().orElseThrow().group(1);
                if (!com.johnnyblabs.openspec.util.ConfigYaml.writableSchema(refused)) {
                    try {
                        scaffolding.createEmptyChange(change, null);
                        fail(name + ": a name that doesn't read back the same names no schema, and the CLI refused it");
                    } catch (java.io.IOException expected) {
                        assertTrue(expected.getMessage(), expected.getMessage().contains("'" + refused + "'"));
                    }
                } else {
                    VirtualFile dir = scaffolding.createEmptyChange(change, null);
                    assertTrue(name, new String(dir.findChild(".openspec.yaml").contentsToByteArray())
                            .startsWith("schema: " + refused + "\n"));
                }
            }
            checked++;
        }
        assertEquals(30, checked);
    }
}
