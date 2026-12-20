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

    static final List<String> RELEASES = FixtureVersions.versionsWith("skill-lookup/cases.json", List.of("1.6.0", "1.7.0", "1.8.0",
            "1.10.0", "1.11.0", "1.14.0", "1.17.0", "2.0.0", "2.1.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1"));
    /** The captured cases per release: an exact guard, so a re-capture that loses cases fails. */
    static final Map<String, Integer> CASES = Map.ofEntries(Map.entry("1.6.0", 92), Map.entry("1.7.0", 103),
            Map.entry("1.8.0", 261), Map.entry("1.10.0", 271), Map.entry("1.11.0", 271), Map.entry("1.14.0", 340),
            Map.entry("1.17.0", 340), Map.entry("2.0.0", 1041), Map.entry("2.1.0", 1735), Map.entry("2.1.1", 1735),
            Map.entry("2.2.0", 1735), Map.entry("2.3.0", 1735),
            Map.entry("2.4.0", 1735), Map.entry("2.4.1", 1735));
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
        assertEquals(new java.util.TreeSet<>(RELEASES), new java.util.TreeSet<>(CASES.keySet()),
                "add a CASES row for each captured release");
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
            // A case's files are the looked-up skill unless one names another (the 2.2 router).
            String name = f.has("skill") ? f.get("skill").getAsString() : "openspec-explore";
            Path spot = base.resolve(name);
            Files.createDirectories(spot.getParent());
            String stamp = f.get("stamp").getAsString();
            String shape = f.get("shape").getAsString();
            if (shape.equals("copy")) {
                Files.createDirectories(spot);
                Files.writeString(spot.resolve("SKILL.md"), skill(name, stamp));
                continue;
            }
            Path shared = Files.createDirectories(project.resolve(".agents/skills/openspec-explore"));
            Files.writeString(shared.resolve("SKILL.md"), skill("openspec-explore", "shared-" + stamp));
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

    /**
     * Whether upstream finds the looked-up {@code openspec-explore} for the case: {@code getToolSkillStatus} counts the
     * tool and {@code getConfiguredTools} keeps it. A case that also holds the router can be counted through the router
     * alone, so there the capture's {@code explore} verdict (the count dropping without the explore copies) decides.
     */
    static boolean counted(JsonObject o) {
        boolean counted = o.get("configured").getAsBoolean() && o.get("listed").getAsBoolean();
        return o.has("explore") ? counted && o.get("explore").getAsBoolean() : counted;
    }

    static String skill(String name, String stamp) {
        return "---\nname: " + name + "\ndescription: case\nmetadata:\n  author: openspec\n  generatedBy: \""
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
                    .append(f.getAsJsonObject().get("shape").getAsString());
            if (f.getAsJsonObject().has("skill")) files.append(' ').append(f.getAsJsonObject().get("skill").getAsString());
            files.append(')');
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
     * With no CLI, a project whose files read as 2.x follows the target release: every target case whose layout reads
     * as 2.x ({@link DetectionRules#fromDisk}) gets the target's verdict through the no-CLI path. One test, every
     * difference listed.
     */
    @Test
    void withNoCliA2xLayoutGetsTheTargetReleasesVerdict() throws IOException {
        String target = com.johnnyblabs.openspec.util.CliFixtures.targetVersion();
        assertEquals(target, SkillLocator.NEWEST, "the no-CLI rules follow the target release");
        List<String> wrong = new ArrayList<>();
        int checked = 0;
        for (Object[] c : cases().filter(c -> c[0].equals(target)).toList()) {
            JsonObject o = (JsonObject) c[2];
            AiToolRegistry.AiTool tool = tool(o.get("tool").getAsString());
            if (tool == null) continue; // a tool the plugin doesn't list (bounded by almostEveryCapturedToolIsThePlugins)
            Built b;
            try {
                b = build("nocli-" + c[1], o);
            } catch (org.opentest4j.TestAbortedException linksUnavailable) {
                continue; // a link case on a machine that can't make links: the other cases still run
            }
            if (!DetectionRules.fromDisk(b.project()).is2x()) continue; // reads as 1.x with no CLI
            HomeSkills home = HomeSkills.scan(b.home(), MachineEnvForTest.at(b.home()));
            Path found = SkillLocator.findInProject(b.project(), home, tool, "openspec-explore", null);
            boolean counted = counted(o);
            checked++;
            if (counted != (found != null)) wrong.add(label(c) + ": expected " + (counted ? "found" : "none") + ", got " + found);
        }
        assertTrue(checked > 0, "no " + target + " case reads as 2.x with no CLI");
        assertEquals(List.of(), wrong, wrong.size() + " of " + checked + " cases differ:\n" + String.join("\n", wrong));
    }

    /**
     * Every captured case of each release: the lookup finds a skill exactly when that release counts one, and reads
     * the copy it reads. One test per release, every difference listed.
     */
    @TestFactory
    Stream<DynamicTest> theLookupFindsWhatEachReleaseCountsAndReadsTheCopyItReads() {
        return RELEASES.stream().map(v -> DynamicTest.dynamicTest(v, () -> {
            List<String> wrong = new ArrayList<>();
            int checked = 0;
            for (Object[] c : cases().filter(c -> c[0].equals(v)).toList()) {
                JsonObject o = (JsonObject) c[2];
                AiToolRegistry.AiTool tool = tool(o.get("tool").getAsString());
                if (tool == null) continue; // a tool the plugin doesn't list (bounded by almostEveryCapturedToolIsThePlugins)
                Built b;
                try {
                    b = build(v.replace('.', '_') + "-" + c[1], o);
                } catch (org.opentest4j.TestAbortedException linksUnavailable) {
                    continue; // a link case on a machine that can't make links: the other cases still run
                }
                HomeSkills home = HomeSkills.scan(b.home(), MachineEnvForTest.at(b.home()));
                Path found = SkillLocator.findInProject(b.project(), home, tool, "openspec-explore", v);
                // Counted by getToolSkillStatus, and a tool getConfiguredTools keeps (2.1+ drops an unlisted alias).
                boolean counted = counted(o);
                checked++;
                if (counted != (found != null)) {
                    wrong.add(label(c) + ": expected " + (counted ? "found" : "none") + ", got " + found);
                } else if (found != null && o.has("read") && !o.get("read").isJsonNull()
                        && !o.get("read").getAsString().equals(stamp(found))) {
                    wrong.add(label(c) + ": read " + stamp(found) + ", upstream reads " + o.get("read").getAsString());
                }
            }
            assertTrue(checked > 0, v + ": no case checked");
            assertEquals(List.of(), wrong, v + ": " + wrong.size() + " of " + checked + " cases differ:\n"
                    + String.join("\n", wrong));
        }));
    }
}
