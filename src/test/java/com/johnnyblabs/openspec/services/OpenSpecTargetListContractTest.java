package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.CliFixtureSuite;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.services.SkillToolList.Entry;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link SkillToolList} reads every {@code .openspec-target} a real CLI wrote ({@code fixtures/cli/<version>/detect/}).
 * Each 2.x case with a list sets up exactly the tools it lists, every one with its files present, so upstream's own
 * detection verdict is the list's content; a 1.x file names the tool that rendered the shared folder, its owner.
 */
@CliFixtureSuite
class OpenSpecTargetListContractTest {

    /** Hand-made router-only layouts whose set-up verdict isn't the list's: it turns on the release's skill names. */
    static final Set<String> ROUTER_NOT_LISTED = Set.of("router-own-files-file", "router-own-files-link",
            "router-own-files-dangling-link", "router-unlisted-own-skills");

    /** Hand-made router-only layouts whose list names a linked tool without {@code own-files}. */
    static final Set<String> ROUTER_HAND_LISTS = Set.of("router-listed-shared-only", "router-own-beside-shared-skill");


    static final Set<String> REQUIRED = Set.of("1.14.3", "1.16.1", "1.17.0", "2.0.0", "2.1.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1");

    @TempDir
    Path tmp;

    @TestFactory
    Stream<DynamicTest> readsEveryCapturedList() throws IOException {
        List<DynamicTest> tests = new ArrayList<>();
        int lists2x = 0;
        for (String v : FixtureVersions.versionsWith("detect", REQUIRED)) {
            List<Path> cases;
            try (Stream<Path> dirs = Files.list(FixtureVersions.CLI.resolve(v).resolve("detect"))) {
                cases = dirs.sorted().toList();
            }
            for (Path c : cases) {
                JsonObject layout = JsonParser.parseString(Files.readString(c.resolve("layout.json"))).getAsJsonObject();
                JsonElement target = layout.getAsJsonObject("project").get(".agents/skills/" + SkillToolList.FILE);
                if (target == null) continue;
                String content = target.getAsString();
                List<String> detected = new ArrayList<>();
                for (JsonElement id : JsonParser.parseString(Files.readString(c.resolve("detected.json"))).getAsJsonArray()) {
                    detected.add(id.getAsString());
                }
                boolean is2x = v.startsWith("2.");
                if (is2x) lists2x++;
                tests.add(DynamicTest.dynamicTest(v + "/" + c.getFileName(), () -> {
                    DetectionRules rules = DetectionRules.forVersion(v);
                    Path project = tmp.resolve(v).resolve(c.getFileName().toString());
                    Files.createDirectories(SkillToolList.path(project).getParent());
                    Files.writeString(SkillToolList.path(project), content);
                    List<String> ids = is2x ? SkillToolList.ids(SkillToolList.entries(project, rules))
                            : SkillToolList.listed(project, v);
                    if (is2x) {
                        assertTrue(detected.containsAll(ids), "every listed tool is detected: " + ids + " vs " + detected);
                        // A case made by init alone sets up exactly the tools it lists. The builtin-add-* cases also
                        // hold a tool folder the plugin created without the CLI, detected from that folder, not the list,
                        // own-files-links-removed deletes a listed tool's links after init, and in ROUTER_NOT_LISTED the
                        // only skill is the router, which sets up a listed tool from 2.2.0 or detects an unlisted one.
                        String name = c.getFileName().toString();
                        if (!name.startsWith("builtin-add-") && !ROUTER_NOT_LISTED.contains(name)
                                && !name.equals("own-files-links-removed")) {
                            // Upstream's set-up verdict: Trae CN's folder also makes Trae available, but only the listed
                            // one is set up.
                            List<String> configured = configured(c, detected);
                            List<String> listed = ids.stream().sorted().toList();
                            assertTrue(configured.containsAll(listed), "every listed tool is set up: " + listed + " vs " + configured);
                            // Upstream also sets up a tool the list leaves out through its own folders (skillDirsForTool,
                            // dist/core/shared/tool-detection.js, 2.3.0 :90-101, the same from 2.0.0 :88). Only the older-folder route is accepted here, deliberately
                            // narrowly: a case set up another way fails until it is looked at.
                            for (String t : configured) {
                                if (listed.contains(t)) continue;
                                assertTrue(setUpThroughAnOlderFolder(layout, t, v),
                                        t + " is set up but not listed, and none of its older folders holds a " + v + " skill");
                                exemptedUnlisted.add(v + "/" + name + ":" + t);
                            }
                        }
                        // own-files marks a tool OpenSpec gave files of its own: on 2.x, its links (no commands). The
                        // ROUTER_HAND_LISTS name a linked tool without the mark init would write.
                        Set<String> linked = linkedTools(v);
                        for (Entry e : ROUTER_HAND_LISTS.contains(name) ? List.<Entry>of() : SkillToolList.entries(project, rules)) {
                            if (!linked.contains(e.id()) && !unlinked(v).contains(e.id())) continue;
                            assertEquals(linked.contains(e.id()), e.ownFiles(),
                                    e.id() + " is own-files exactly when CLI " + v + " links it");
                        }
                    } else if (!com.johnnyblabs.openspec.util.CliVersion.atLeast(v, "1.8.0")) {
                        assertEquals(List.of(), ids, "no release before 1.8 reads the file");
                    } else {
                        // 1.x reconciliation always yields one owner of the shared folder.
                        assertEquals(1, ids.size(), "one owner: " + ids);
                        // A marker init wrote names the tool it set the shared folder up for, its owner, when the
                        // release gives that tool the folder (Amp joined it in 1.14; tool-list.json covers the rest).
                        AiToolRegistry.AiTool named = AiToolRegistry.byId(content.strip());
                        if (named != null && AiToolRegistry.acceptedBy(named, v)
                                && ".agents".equals(AiToolRegistry.asOf1x(named, v).skillsDir())) {
                            assertEquals(List.of(content.strip()), ids, "a 1.x marker names its owner: " + content);
                        }
                    }
                }));
            }
        }
        assertTrue(lists2x >= 40, "sanity: the 2.x captures hold lists");
        // Runs last: the older-folder exception holds exactly the captured Antigravity case on every 2.x release, so it
        // can't widen without this failing.
        tests.add(DynamicTest.dynamicTest("unlisted set-up tools are only the known older-folder case", () -> {
            Set<String> expected = new TreeSet<>();
            for (String v : FixtureVersions.atLeast(FixtureVersions.versionsWith("detect/antigravity-legacy-skill-beside-agents-owner",
                    List.of("2.0.0", "2.1.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1")), "2.0.0")) {
                expected.add(v + "/antigravity-legacy-skill-beside-agents-owner:antigravity");
            }
            assertEquals(expected, exemptedUnlisted);
        }));
        return tests.stream();
    }

    /** The tools CLI {@code version}'s invocation matrix gives a {@code linkPath}. */
    static Set<String> linkedTools(String version) throws IOException {
        return matrixTools(version, true);
    }

    static Set<String> unlinked(String version) throws IOException {
        return matrixTools(version, false);
    }

    private static Set<String> matrixTools(String version, boolean linked) throws IOException {
        Set<String> out = new TreeSet<>();
        JsonObject matrix = JsonParser.parseString(Files.readString(
                FixtureVersions.CLI.resolve(version).resolve("workflow-invocations.json"))).getAsJsonObject();
        for (JsonElement r : matrix.getAsJsonArray("rows")) {
            JsonObject row = r.getAsJsonObject();
            boolean hasLink = row.has("linkPath") && !row.get("linkPath").isJsonNull();
            if (hasLink == linked) out.add(row.get("tool").getAsString());
        }
        return out;
    }

    // Hand-written list shapes (CRLF, blank lines, aliases, unknown ids, repeats, extra tokens) are replayed from
    // each release's own reader in SkillToolListReleaseContractTest (tool-list.json).

    /**
     * A real 2.0.0 marker with a {@code keep} line ({@code detect/user-skill-kept}: {@code init} over a user's own
     * {@code openspec-explore} keeps it and records that). The keep line names a skill, not a tool, so it is skipped.
     */
    @Test
    void aCaptured200KeepLineIsSkippedAndTheToolKept() throws IOException {
        Path layout = FixtureVersions.CLI.resolve("2.0.0/detect/user-skill-kept/layout.json");
        String marker = com.google.gson.JsonParser.parseString(Files.readString(layout)).getAsJsonObject()
                .getAsJsonObject("project").get(".agents/skills/" + SkillToolList.FILE).getAsString();
        assertTrue(marker.lines().anyMatch(l -> l.startsWith("keep ")), "sanity: the capture holds a keep line: " + marker);

        Path project = tmp.resolve("kept");
        Files.createDirectories(SkillToolList.path(project).getParent());
        Files.writeString(SkillToolList.path(project), marker);
        assertEquals(List.of(new Entry("claude", true)), SkillToolList.entries(project, DetectionRules.V2_0));
    }

    @Test
    void noFileOrNoKnownToolReadsAsEmpty() throws IOException {
        assertEquals(List.of(), SkillToolList.entries(tmp, DetectionRules.V2_1_1));
        Files.createDirectories(SkillToolList.path(tmp).getParent());
        Files.writeString(SkillToolList.path(tmp), "");
        assertEquals(List.of(), SkillToolList.entries(tmp, DetectionRules.V2_1_1));
        Files.writeString(SkillToolList.path(tmp), "keep openspec-explore\n");
        assertEquals(List.of(), SkillToolList.entries(tmp, DetectionRules.V2_1_1));
    }

    @Test
    void aFolderWhereTheListShouldBeReadsAsEmpty() throws IOException {
        Files.createDirectories(SkillToolList.path(tmp));
        assertEquals(List.of(), SkillToolList.entries(tmp, DetectionRules.V2_1_1));
        assertEquals(List.of(), SkillToolList.listed(tmp, "2.2.0"));
    }

    @Test
    void only2xWritesSeveralToolsOrOwnFiles() {
        assertFalse(SkillToolList.looks2x("codex\n"));
        assertTrue(SkillToolList.looks2x("claude own-files\n"));
        assertTrue(SkillToolList.looks2x("antigravity\ncodex\n"));
    }

    /** What upstream counted as set up for the case ({@code configured.json}), or its detection where not captured. */
    private static List<String> configured(Path c, List<String> detected) throws java.io.IOException {
        Path file = c.resolve("configured.json");
        if (!Files.exists(file)) return detected;
        List<String> out = new ArrayList<>();
        for (JsonElement id : JsonParser.parseString(Files.readString(file)).getAsJsonArray()) {
            out.add(SkillToolList.ALIASES.getOrDefault(id.getAsString(), id.getAsString()));
        }
        return out;
    }

    /** The set-up tools a captured 2.x list leaves out, each through one of its older folders. */
    private final Set<String> exemptedUnlisted = new TreeSet<>();

    /** Whether one of {@code toolId}'s older folders holds one of release {@code v}'s skills in the captured layout. */
    private static boolean setUpThroughAnOlderFolder(JsonObject layout, String toolId, String v) {
        AiToolRegistry.AiTool tool = AiToolRegistry.byId(toolId);
        if (tool == null) return false;
        JsonObject files = layout.getAsJsonObject("project");
        for (String legacy : tool.legacySkillsDirs()) {
            for (String skill : AiToolRegistry.skillNames(v)) {
                if (files.has(legacy + "/skills/" + skill + "/SKILL.md")) return true;
            }
        }
        return false;
    }
}
