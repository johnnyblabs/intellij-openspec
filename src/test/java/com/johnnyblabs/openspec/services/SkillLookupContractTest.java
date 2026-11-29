package com.johnnyblabs.openspec.services;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.jetbrains.annotations.Nullable;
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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Contract test: the skill lookup against each release's own verdicts ({@code fixtures/cli/<v>/skill-lookup/}, by
 * {@code scripts/capture-skill-lookup.py}). Each case is rebuilt on disk: the lookup on that release finds the skill
 * exactly when upstream's {@code getToolSkillStatus} counts it for a tool its {@code getConfiguredTools} keeps (the
 * 2.1+ alias rule), and the copy it finds is the one upstream's {@code getToolVersionStatus} reads (named by its stamp).
 */
@CliFixtureSuite
class SkillLookupContractTest {

    static final List<String> RELEASES = List.of("1.6.0", "1.7.0", "1.8.0", "1.10.0", "1.11.0", "1.14.0", "1.17.0",
            "2.0.0", "2.1.0", "2.1.1", "2.2.0");
    /** The captured cases per release: an exact guard, so a re-capture that loses cases fails. */
    static final Map<String, Integer> CASES = Map.ofEntries(Map.entry("1.6.0", 92), Map.entry("1.7.0", 103),
            Map.entry("1.8.0", 261), Map.entry("1.10.0", 271), Map.entry("1.11.0", 271), Map.entry("1.14.0", 340),
            Map.entry("1.17.0", 340), Map.entry("2.0.0", 995), Map.entry("2.1.0", 1660), Map.entry("2.1.1", 1660),
            Map.entry("2.2.0", 1660));
    /** Upstream tools the plugin doesn't list, whose cases are skipped; a ceiling, so no tool silently goes missing. */
    static final int SKIPPED_TOOLS_CEILING = 2;

    @TempDir
    Path tmp;

    static JsonObject doc(String version) throws IOException {
        return JsonParser.parseString(Files.readString(
                FixtureVersions.CLI.resolve(version).resolve("skill-lookup/cases.json"))).getAsJsonObject();
    }

    /** Upstream's tool value as the plugin's tool: by id, else by the CLI id (Devin was {@code windsurf}). */
    static @Nullable AiToolRegistry.AiTool tool(String value) {
        AiToolRegistry.AiTool byId = AiToolRegistry.byId(value);
        if (byId != null) return byId;
        return AiToolRegistry.all().stream().filter(t -> value.equals(t.cliId())).findFirst().orElse(null);
    }

    @Test
    void everyReleaseIsCaptured() throws IOException {
        for (String v : RELEASES) {
            JsonObject d = doc(v);
            assertEquals(v, d.get("cliVersion").getAsString());
            assertEquals(CASES.get(v), d.getAsJsonArray("cases").size(), v + ": an exact guard on the captured cases");
        }
    }

    /** 2.1.0, 2.1.1 and 2.2.0 run the same detection file; 2.1.1 differs only in the list it reads. */
    @Test
    void theTwoOneDetectionFileIsTheSameOnEveryTwoOneRelease() throws IOException {
        String file = "shared/tool-detection.js";
        JsonElement newest = doc("2.2.0").getAsJsonObject("sha256").get(file);
        for (String v : List.of("2.1.0", "2.1.1")) assertEquals(newest, doc(v).getAsJsonObject("sha256").get(file), v);
    }

    record Built(Path project, Path home, Path skillFile) {
    }

    /** The case on disk: its copies (stamped), links and tool list. */
    Built build(String id, JsonObject c) throws IOException {
        Path root = Files.createDirectories(tmp.resolve(id));
        Path project = Files.createDirectories(root.resolve("project"));
        Path home = Files.createDirectories(root.resolve("home"));
        for (JsonElement el : c.getAsJsonArray("files")) {
            JsonObject f = el.getAsJsonObject();
            String dir = f.get("dir").getAsString();
            Path base = (dir.startsWith("p:") ? project : home).resolve(dir.substring(2));
            Path spot = base.resolve("openspec-explore");
            Files.createDirectories(spot.getParent());
            String stamp = f.get("stamp").getAsString();
            String shape = f.get("shape").getAsString();
            if (shape.equals("copy")) {
                Files.createDirectories(spot);
                Files.writeString(spot.resolve("SKILL.md"), skill(stamp));
                continue;
            }
            Path shared = Files.createDirectories(project.resolve(".agents/skills/openspec-explore"));
            Files.writeString(shared.resolve("SKILL.md"), skill("shared-" + stamp));
            Path rel = spot.getParent().relativize(shared);
            switch (shape) {
                case "link" -> link(spot, rel);
                case "broken" -> link(spot, Path.of(rel + "-missing"));
                case "text" -> Files.writeString(spot, rel.toString().replace('\\', '/'));
                default -> fail("shape " + shape);
            }
        }
        if (c.has("marker") && !c.get("marker").isJsonNull()) {
            Files.createDirectories(project.resolve(".agents/skills"));
            Files.writeString(project.resolve(".agents/skills/.openspec-target"), c.get("marker").getAsString());
        }
        return new Built(project, home, null);
    }

    private static void link(Path spot, Path target) {
        try {
            Files.createSymbolicLink(spot, target);
        } catch (IOException | UnsupportedOperationException e) {
            assumeTrue(false, "links can't be made here: " + e);
        }
    }

    static String skill(String stamp) {
        return "---\nname: openspec-explore\ndescription: case\nmetadata:\n  author: openspec\n  generatedBy: \""
                + stamp + "\"\n---\n\nCase.\n";
    }

    static @Nullable String stamp(Path skillFile) throws IOException {
        for (String line : Files.readAllLines(skillFile)) {
            String t = line.strip();
            if (t.startsWith("generatedBy:")) return t.substring("generatedBy:".length()).strip().replace("\"", "");
        }
        return null;
    }

    static Stream<Object[]> cases() {
        List<Object[]> all = new ArrayList<>();
        for (String v : RELEASES) {
            try {
                JsonObject d = doc(v);
                int i = 0;
                for (JsonElement el : d.getAsJsonArray("cases")) all.add(new Object[]{v, i++, el.getAsJsonObject()});
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
        return all.stream();
    }

    static String label(Object[] c) {
        JsonObject o = (JsonObject) c[2];
        StringBuilder files = new StringBuilder();
        for (JsonElement f : o.getAsJsonArray("files")) {
            files.append(f.getAsJsonObject().get("dir").getAsString()).append('(')
                    .append(f.getAsJsonObject().get("shape").getAsString()).append(')');
        }
        return c[0] + " " + o.get("tool").getAsString() + " " + o.get("list").getAsString() + " " + files;
    }

    @Test
    void almostEveryCapturedToolIsThePlugins() throws IOException {
        Set<String> unknown = new TreeSet<>();
        for (String v : RELEASES) {
            for (JsonElement el : doc(v).getAsJsonArray("cases")) {
                String id = el.getAsJsonObject().get("tool").getAsString();
                if (tool(id) == null) unknown.add(id);
            }
        }
        assertTrue(unknown.size() <= SKIPPED_TOOLS_CEILING, "skipped: " + unknown);
    }

    /**
     * With no CLI, a project whose files read as 2.x follows the target release: every 2.2.0 case whose layout reads
     * as 2.x ({@link DetectionRules#fromDisk}) gets 2.2.0's verdict through the no-CLI path.
     */
    @TestFactory
    Stream<DynamicTest> withNoCliA2xLayoutGetsTheTargetReleasesVerdict() {
        return cases().filter(c -> c[0].equals("2.2.0")).map(c -> DynamicTest.dynamicTest(label(c), () -> {
            JsonObject o = (JsonObject) c[2];
            AiToolRegistry.AiTool tool = tool(o.get("tool").getAsString());
            assumeTrue(tool != null, "a tool the plugin doesn't list");
            Built b = build("nocli-" + c[1], o);
            assumeTrue(DetectionRules.fromDisk(b.project()).is2x(), "this layout reads as 1.x with no CLI");
            HomeSkills home = HomeSkills.scan(b.home(), MachineEnvForTest.at(b.home()));
            Path found = SkillLocator.findInProject(b.project(), home, tool, "openspec-explore", null);
            boolean counted = o.get("configured").getAsBoolean() && o.get("listed").getAsBoolean();
            assertEquals(counted, found != null, "found " + found);
        }));
    }

    @TestFactory
    Stream<DynamicTest> theLookupFindsWhatEachReleaseCountsAndReadsTheCopyItReads() {
        return cases().map(c -> DynamicTest.dynamicTest(label(c), () -> {
            String v = (String) c[0];
            JsonObject o = (JsonObject) c[2];
            AiToolRegistry.AiTool tool = tool(o.get("tool").getAsString());
            assumeTrue(tool != null, "a tool the plugin doesn't list: " + o.get("tool").getAsString());
            Built b = build(v.replace('.', '_') + "-" + c[1], o);
            HomeSkills home = HomeSkills.scan(b.home(), MachineEnvForTest.at(b.home()));
            Path found = SkillLocator.findInProject(b.project(), home, tool, "openspec-explore", v);
            // Counted by getToolSkillStatus, and a tool getConfiguredTools keeps (2.1+ drops an unlisted alias).
            boolean counted = o.get("configured").getAsBoolean() && o.get("listed").getAsBoolean();
            assertEquals(counted, found != null, "found " + found);
            if (found != null && o.has("read") && !o.get("read").isJsonNull()) {
                assertEquals(o.get("read").getAsString(), stamp(found), "the copy upstream reads");
            }
        }));
    }
}
