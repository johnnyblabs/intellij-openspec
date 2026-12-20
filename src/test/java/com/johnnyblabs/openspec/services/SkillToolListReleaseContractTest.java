package com.johnnyblabs.openspec.services;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The tools {@code .agents/skills/.openspec-target} names, as each release's own readers return them
 * ({@code tool-list.json}, from {@code scripts/capture-tool-list.py}): on 2.x {@code readSkillToolList} and
 * {@code readListedToolsWithOwnFiles}, with the inference from a 1.17-generated skill and (2.1.1+) a
 * {@code skills-lock.json}; on 1.8 to 1.17 the tools {@code isSharedSkillTargetActive} accepts for skill lookup.
 */
@CliFixtureSuite
class SkillToolListReleaseContractTest {

    static final Set<String> RELEASES = Set.of("1.8.0", "1.10.0", "1.11.0", "1.14.3", "1.17.0", "2.0.0", "2.1.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1");
    @TempDir
    Path tmp;

    private Path layOut(String v, int n, JsonObject c) throws IOException {
        Path project = tmp.resolve(v).resolve(String.valueOf(n));
        Files.createDirectories(SkillToolList.path(project).getParent());
        Files.write(SkillToolList.path(project), c.get("content").getAsString().getBytes(StandardCharsets.UTF_8));
        if (c.has("files")) {
            for (var f : c.getAsJsonObject("files").entrySet()) {
                Path file = project.resolve(f.getKey());
                Files.createDirectories(file.getParent());
                Files.write(file, f.getValue().getAsString().getBytes(StandardCharsets.UTF_8));
            }
        }
        return project;
    }

    private static List<String> strings(JsonObject o, String key) {
        List<String> out = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray(key)) out.add(e.getAsString());
        return out;
    }

    private static String describe(JsonObject c) {
        JsonObject d = c.deepCopy();
        if (d.has("files")) d.add("files", new com.google.gson.JsonPrimitive(String.join(",", c.getAsJsonObject("files").keySet())));
        return d.toString();
    }

    @Test
    void theListIsReadAsEachReleaseReadsIt() throws IOException {
        List<String> wrong = new ArrayList<>();
        int cases = 0, oneX = 0, inferred = 0;
        for (String v : FixtureVersions.versionsWith("tool-list.json", RELEASES)) {
            JsonObject capture = JsonParser.parseString(Files.readString(FixtureVersions.CLI.resolve(v).resolve("tool-list.json")))
                    .getAsJsonObject();
            int n = 0;
            for (JsonElement e : capture.getAsJsonArray("cases")) {
                JsonObject c = e.getAsJsonObject();
                Path project = layOut(v, n++, c);
                List<String> plugin = SkillToolList.listed(project, v);
                if (v.startsWith("2.")) {
                    List<String> expected = new ArrayList<>(new LinkedHashSet<>(strings(c, "listed"))); // the plugin merges repeats
                    if (!expected.equals(plugin)) wrong.add(v + " " + describe(c) + ": plugin listed " + plugin);
                    // Upstream marks own-files for any first token; it only asks about tools its registry has.
                    Set<String> own = new TreeSet<>(strings(c, "ownFiles"));
                    own.retainAll(expected);
                    Set<String> pluginOwn = new TreeSet<>();
                    for (SkillToolList.Entry en : SkillToolList.entries(project, DetectionRules.forVersion(v))) {
                        if (en.ownFiles()) pluginOwn.add(en.id());
                    }
                    if (!own.equals(pluginOwn)) wrong.add(v + " " + describe(c) + ": plugin own-files " + pluginOwn);
                    if (c.get("content").getAsString().isBlank() && !expected.isEmpty()) inferred++;
                } else {
                    oneX++;
                    if (!strings(c, "active").equals(plugin)) wrong.add(v + " " + describe(c) + ": plugin owner " + plugin);
                }
                cases++;
            }
        }
        assertEquals(List.of(), wrong, String.join("\n", wrong));
        // Inferred with an empty list: on each 2.x release Codex and agents from 1.17's skills, and agents from the lock
        // on 2.1.1 and 2.2.0.
        assertTrue(cases >= 9 * 28 && oneX >= 5 * 28 && inferred >= 4 * 2 + 2,
                "sanity: " + cases + " cases, " + oneX + " on 1.x, " + inferred + " inferred on 2.x");
    }

    /** No release before 1.8 reads the file (1.7.0 has no shared-skill-target module): it names nothing then. */
    @Test
    void before18TheFileNamesNothing() throws IOException {
        Path project = tmp.resolve("old");
        Files.createDirectories(SkillToolList.path(project).getParent());
        Files.writeString(SkillToolList.path(project), "codex\n");
        for (String v : List.of("1.3.0", "1.7.0")) assertEquals(List.of(), SkillToolList.listed(project, v), v);
        assertEquals(List.of("codex"), SkillToolList.listed(project, "1.8.0"), "sanity: from 1.8 it names its owner");
    }

    /** The 1.x shared folder's tools match by the plugin's id, which is upstream's id for each of them. */
    @Test
    void theSharedFoldersToolsHaveUpstreamsIds() throws IOException {
        JsonObject capture = JsonParser.parseString(Files.readString(FixtureVersions.CLI.resolve("1.17.0").resolve("tool-list.json")))
                .getAsJsonObject();
        List<String> group = strings(capture.getAsJsonArray("cases").get(0).getAsJsonObject(), "group");
        assertTrue(group.size() >= 6, "sanity: " + group);
        for (String id : group) {
            AiToolRegistry.AiTool tool = AiToolRegistry.byId(id);
            assertNotNull(tool, id);
            assertEquals(id, tool.cliId(), id);
        }
    }
}
