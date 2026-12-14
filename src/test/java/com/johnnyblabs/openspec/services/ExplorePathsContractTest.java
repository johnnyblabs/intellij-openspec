package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.services.AiToolRegistry.AiTool;
import com.johnnyblabs.openspec.util.CliVersion;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The explore skill and command paths the plugin gives for each release equal what {@code openspec init --tools <id>}
 * wrote on that release, for every tool and delivery mode ({@code fixtures/cli/<v>/explore/listing-*.txt}, from
 * {@code scripts/capture-explore-fixtures.py}). The listing is the oracle; {@link AiToolRegistry#skillPath(AiTool,
 * String, String)} and {@link AiToolRegistry#exploreCommandPath(AiTool, String)} are the subject.
 */
@CliFixtureSuite
class ExplorePathsContractTest {

    static final Set<String> RELEASES = Set.of("1.3.0", "1.4.0", "1.6.0", "1.7.0", "1.8.0", "1.9.0", "1.10.0", "1.11.0",
            "1.12.0", "1.13.1", "1.13.2", "1.14.0", "1.14.3", "1.15.0", "1.16.0", "1.16.1", "1.17.0", "2.0.0", "2.1.0",
            "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1");
    static final String SKILL = WorkflowInvocation.EXPLORE_SKILL;

    /** One delivery's listing: per release tool id, the project files and links, and the home files init wrote. */
    record Listing(Map<String, Set<String>> files, Map<String, Set<String>> links, Map<String, Set<String>> home) {
        Set<String> files(String id) {
            return files.getOrDefault(id, Set.of());
        }

        Set<String> tools() {
            Set<String> out = new TreeSet<>(files.keySet());
            out.addAll(links.keySet());
            out.addAll(home.keySet());
            return out;
        }
    }

    static Listing listing(String release, String delivery) throws IOException {
        Map<String, Set<String>> files = new HashMap<>(), links = new HashMap<>(), home = new HashMap<>();
        Path file = FixtureVersions.CLI.resolve(release).resolve("explore").resolve("listing-" + delivery + ".txt");
        for (String line : Files.readAllLines(file)) {
            if (line.isBlank()) continue;
            String[] parts = line.split(" ", 3);
            boolean link = parts[2].contains(" -> ");
            String path = link ? parts[2].substring(0, parts[2].indexOf(" -> ")) : parts[2];
            Map<String, Set<String>> into = parts[1].equals("H") ? home : link ? links : files;
            into.computeIfAbsent(parts[0], k -> new TreeSet<>()).add(path);
        }
        return new Listing(files, links, home);
    }

    /** The delivery modes the release has: three on 1.x, skills only from 2.0. */
    static List<String> deliveries(String release) {
        return CliVersion.atLeast(release, "2.0.0") ? List.of("skills") : List.of("both", "skills", "commands");
    }

    /** The plugin's tool for the id {@code release} gives it (1.6's {@code windsurf} is Devin). */
    static @Nullable AiTool tool(String release, String id) {
        for (AiTool t : AiToolRegistry.all()) {
            if (AiToolRegistry.acceptedBy(t, release) && AiToolRegistry.asOf1x(t, release).cliId().equals(id)) return t;
        }
        // A tool whose CLI id is an alias (Devin's record keeps `windsurf`): by its id, but only if the release has it.
        AiTool byId = AiToolRegistry.byId(id);
        return byId != null && AiToolRegistry.acceptedBy(byId, release) ? byId : null;
    }

    /** Files init writes in the home directory the plugin deliberately doesn't read: Codex's prompts on 1.3–1.6. */
    static Set<String> homeExceptions(String release, AiTool tool, String delivery) {
        boolean prompts = "codex".equals(tool.id()) && !CliVersion.atLeast(release, "1.7.0") && !delivery.equals("skills");
        return prompts ? Set.of(".codex/prompts/opsx-explore.md") : Set.of();
    }

    @TestFactory
    Stream<DynamicTest> everyCapturedReleaseWritesWhereThePluginLooks() {
        List<String> releases = FixtureVersions.versionsWith("explore/listing-skills.txt", RELEASES);
        assertEquals(new TreeSet<>(RELEASES), new TreeSet<>(releases), "every captured release is replayed");
        return releases.stream().map(v -> DynamicTest.dynamicTest(v, () -> {
            List<String> wrong = new ArrayList<>();
            List<Listing> modes = new ArrayList<>();
            for (String delivery : deliveries(v)) {
                Listing listing = listing(v, delivery);
                modes.add(listing);
                for (String id : listing.tools()) {
                    AiTool tool = tool(v, id);
                    if (tool == null) {
                        wrong.add(delivery + ": no plugin tool for " + id);
                        continue;
                    }
                    String skill = AiToolRegistry.skillPath(tool, SKILL, v);
                    String command = AiToolRegistry.exploreCommandPath(tool, v);
                    Set<String> written = listing.files(id);
                    // On 2.x a tool's own link folder can hold a copy instead of a link (Eve's agent/skills always does): the
                    // plugin's link-folder table names it (SkillLinkDirs, contract-tested with the skills layout).
                    DetectionRules rules = DetectionRules.forVersion(v);
                    String linkCopy = rules != null && rules.is2x() ? SkillLinkDirs.linkPath(rules.linkLine(), tool.id(), SKILL) : null;
                    String linkCopyFile = linkCopy == null ? null : linkCopy + "/SKILL.md";
                    // Every explore file init wrote in the project is the plugin's skill or command path...
                    for (String path : written) {
                        if (!path.equals(skill) && !path.equals(command) && !path.equals(linkCopyFile)) {
                            wrong.add(delivery + ": " + id + " wrote " + path + "; plugin skill " + skill + ", command " + command);
                        }
                    }
                    // ...and each path the plugin gives was written, as the delivery mode says.
                    if (!delivery.equals("commands") && skill != null && !written.contains(skill)) {
                        wrong.add(delivery + ": " + id + " has no " + skill + "; wrote " + written);
                    }
                    if (!delivery.equals("skills") && command != null && !written.contains(command)) {
                        wrong.add(delivery + ": " + id + " has no " + command + "; wrote " + written);
                    }
                    // Home files: a global-only tool's skill, or a recorded exception; nothing else.
                    Set<String> expectedHome = new TreeSet<>(homeExceptions(v, tool, delivery));
                    // Global-only by that release's rules (MiniMax Code became a project tool in 2.1).
                    String global = rules != null && rules.is2x() ? rules.globalSkillsDir(tool) : tool.globalSkillsDir();
                    String project = rules != null && rules.is2x() ? rules.skillsDir(tool) : AiToolRegistry.asOf1x(tool, v).skillsDir();
                    if (project == null && global != null && !delivery.equals("commands")) {
                        expectedHome.add(global + "/skills/" + SKILL + "/SKILL.md");
                    }
                    Set<String> home = listing.home().getOrDefault(id, Set.of());
                    if (!expectedHome.equals(home)) wrong.add(delivery + ": " + id + " wrote at home " + home + ", expected " + expectedHome);
                }
            }
            if (modes.size() == 3) {
                assertNotEquals(modes.get(0), modes.get(1), v + ": delivery skills changed nothing");
                assertNotEquals(modes.get(0), modes.get(2), v + ": delivery commands changed nothing");
            }
            assertEquals(List.of(), wrong, v + ":\n" + String.join("\n", wrong));
        }));
    }

    /** Every tool the release has (and init takes) was captured; before 1.8 init has no `agents`. */
    @TestFactory
    Stream<DynamicTest> everyToolOfTheReleaseWasCaptured() {
        return FixtureVersions.versionsWith("explore/listing-skills.txt", RELEASES).stream()
                .filter(v -> Files.isRegularFile(FixtureVersions.CLI.resolve(v).resolve("ai-tools.json")))
                .map(v -> DynamicTest.dynamicTest(v, () -> {
                    Set<String> dump = new TreeSet<>();
                    String json = Files.readString(FixtureVersions.CLI.resolve(v).resolve("ai-tools.json"));
                    for (var e : com.google.gson.JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("tools")) {
                        dump.add(e.getAsJsonObject().get("value").getAsString());
                    }
                    Set<String> missing = new TreeSet<>(dump);
                    missing.removeAll(listing(v, "skills").tools());
                    Set<String> expected = CliVersion.atLeast(v, "1.8.0") ? Set.of() : Set.of(AiToolRegistry.UNIVERSAL_ID);
                    assertEquals(expected, missing, v);
                }));
    }

    /**
     * 1.13.2 has no registry dump (its tool list came from init's own refusal of an unknown tool): it has every tool
     * 1.13.1's dump has, so the list the capture used dropped none.
     */
    @Test
    void theRelease1132CaptureHasEveryToolOf1131() throws IOException {
        Set<String> dump = new TreeSet<>();
        String json = Files.readString(FixtureVersions.CLI.resolve("1.13.1").resolve("ai-tools.json"));
        for (var e : com.google.gson.JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("tools")) {
            dump.add(e.getAsJsonObject().get("value").getAsString());
        }
        Set<String> missing = new TreeSet<>(dump);
        missing.removeAll(listing("1.13.2", "skills").tools());
        assertEquals(Set.of(), missing);
    }

    /** The boundaries the spec names, read from the captures on either side of each. */
    @Test
    void theNamedBoundariesAreTheCaptured() throws IOException {
        assertBoundary("codex", "skill", "1.7.0", "1.8.0");
        assertBoundary("kimi", "skill", "1.6.0", "1.7.0");
        assertBoundary("antigravity", "skill", "1.10.0", "1.11.0");
        assertBoundary("antigravity", "command", "1.10.0", "1.11.0");
        assertBoundary("kilocode", "command", "1.13.1", "1.13.2");
        assertBoundary("qwen", "command", "1.6.0", "1.7.0");
        assertBoundary("devin", "command", "1.6.0", "1.7.0");
        assertNull(AiToolRegistry.exploreCommandPath(AiToolRegistry.byId("trae"), "1.4.0"), "no Trae command before 1.6");
        assertNotNull(AiToolRegistry.exploreCommandPath(AiToolRegistry.byId("trae"), "1.6.0"));
    }

    /** {@code id}'s path differs across the boundary, and on each side is the one init wrote. */
    private static void assertBoundary(String id, String kind, String before, String after) throws IOException {
        AiTool tool = AiToolRegistry.byId(id);
        String old = kind.equals("skill") ? AiToolRegistry.skillPath(tool, SKILL, before) : AiToolRegistry.exploreCommandPath(tool, before);
        String now = kind.equals("skill") ? AiToolRegistry.skillPath(tool, SKILL, after) : AiToolRegistry.exploreCommandPath(tool, after);
        assertNotEquals(old, now, id + " " + kind + " changes at " + after);
        assertTrue(written(before, tool).contains(old), id + " " + before + ": " + old);
        assertTrue(written(after, tool).contains(now), id + " " + after + ": " + now);
    }

    /** The project files init wrote for {@code tool} on {@code release}, under whichever id that release gave it. */
    private static Set<String> written(String release, AiTool tool) throws IOException {
        Listing listing = listing(release, "both");
        for (String id : listing.tools()) if (tool.equals(tool(release, id))) return listing.files(id);
        return Set.of();
    }

    /** With no CLI the paths are the newest, as before. */
    @Test
    void withNoCliThePathsAreTheNewest() {
        for (AiTool tool : AiToolRegistry.all()) {
            assertEquals(AiToolRegistry.skillPath(tool, SKILL), AiToolRegistry.skillPath(tool, SKILL, (String) null), tool.id());
            assertEquals(AiToolRegistry.exploreCommandPath(tool), AiToolRegistry.exploreCommandPath(tool, null), tool.id());
        }
    }
}
