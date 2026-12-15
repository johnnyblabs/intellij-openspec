package com.johnnyblabs.openspec.root;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code openspec/.local/} is the CLI's own state (captured {@code store-root/local-state.json}): in {@code plocal}, a
 * planning root holding a store checkout there, {@code list --specs} and {@code validate --all} count only the
 * project's own spec, on every release. The plugin's rule ({@link OpenSpecFileUtil#inLocalState}) must leave exactly
 * those spec files, and no change, among the captured world's files.
 */
@CliFixtureSuite
class LocalStateContractTest {

    private static final String LOCAL_STATE = "store-root/local-state.json";

    @Test
    void everyReleaseCountsOnlyTheProjectsOwnSpecsAndThePluginAgrees() throws IOException {
        List<String> versions = FixtureVersions.versionsWith(LOCAL_STATE);
        assertTrue(versions.containsAll(List.of("1.5.0", "2.3.0", "2.4.0", "2.4.1")), versions.toString());
        for (String version : versions) {
            Set<String> cliSpecs = ids(run(version, "plocal-list-specs"), "specs");
            Set<String> cliValidated = ids(run(version, "plocal-validate-all"), "items");
            assertEquals(Set.of("own"), cliSpecs, version);
            assertEquals(cliSpecs, cliValidated, version);
            assertEquals(Set.of(), ids(run(version, "plocal-list-changes"), "changes"), version);

            JsonObject world = json(FixtureVersions.CLI.resolve(version).resolve("store-root/world.json")).getAsJsonObject();
            String openspec = "<W>/plocal/openspec";
            Set<String> pluginSpecs = new TreeSet<>();
            Set<String> pluginChanges = new TreeSet<>();
            List<String> inLocal = new ArrayList<>();
            for (Map.Entry<String, JsonElement> f : world.getAsJsonObject("files").entrySet()) {
                String path = "<W>/" + f.getKey();
                if (!path.startsWith(openspec + "/")) continue;
                if (OpenSpecFileUtil.inLocalState(openspec, path)) {
                    inLocal.add(path);
                    continue;
                }
                String rel = path.substring(openspec.length() + 1);
                if (rel.startsWith("specs/") && rel.endsWith("/spec.md")) pluginSpecs.add(rel.split("/")[1]);
                if (rel.startsWith("changes/") && rel.split("/").length > 2) pluginChanges.add(rel.split("/")[1]);
            }
            // Without this, a rule that excluded nothing would pass on a world whose .local held no files.
            assertTrue(inLocal.stream().anyMatch(p -> p.endsWith("/specs/broken/spec.md")), version + " " + inLocal);
            assertEquals(cliSpecs, pluginSpecs, version + ": the spec files the plugin treats as the project's");
            assertEquals(Set.of(), pluginChanges, version + ": the change folders the plugin treats as the project's");
        }
    }

    private static JsonObject run(String version, String name) throws IOException {
        for (JsonElement e : json(FixtureVersions.CLI.resolve(version).resolve(LOCAL_STATE)).getAsJsonArray()) {
            JsonObject o = e.getAsJsonObject();
            if (o.get("name").getAsString().equals(name)) {
                assertEquals(0, o.get("exit").getAsInt(), version + " " + name);
                return o.getAsJsonObject("result");
            }
        }
        throw new AssertionError(version + " has no run " + name);
    }

    private static Set<String> ids(JsonObject result, String key) {
        Set<String> ids = new TreeSet<>();
        for (JsonElement e : result.getAsJsonArray(key)) {
            JsonObject o = e.getAsJsonObject();
            ids.add(o.has("id") ? o.get("id").getAsString() : o.get("name").getAsString());
        }
        return ids;
    }

    private static JsonElement json(java.nio.file.Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file));
    }
}
