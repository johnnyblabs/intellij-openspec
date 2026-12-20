package com.johnnyblabs.openspec.services;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Contract test: where the CLI looks on this machine, per environment ({@code fixtures/cli/<v>/machine-homes/}, by
 * {@code scripts/capture-machine-homes.py}). Each case is rebuilt on disk and the plugin's readers get the same
 * environment, home and working directory upstream's own modules ran with. The home folder, every machine folder,
 * the config folder, the home-folder check, the skills {@code readGlobalSkills} found and the tools
 * {@code detectAgents} called installed must all be upstream's.
 */
@CliFixtureSuite
class MachineHomesContractTest {

    static final List<String> RELEASES = FixtureVersions.versionsWith("machine-homes", List.of("2.1.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1"));
    /** Every captured case, the same on each release: an exact guard. */
    static final Set<String> CASES = new TreeSet<>(List.of("default",
            "claude-config-dir-moved", "claude-config-dir-default-only", "autohand-home-moved", "autohand-home-default-only",
            "grok-home-moved", "grok-home-default-only", "hermes-home-moved", "hermes-home-default-only",
            "vibe-home-moved", "vibe-home-default-only", "reasonix-home-moved", "reasonix-home-default-only",
            "codex-home-moved", "codex-home-default-only", "sarvam-home-moved", "sarvam-home-default-only",
            "claude-config-dir-padded", "claude-config-dir-blank", "claude-config-dir-empty", "claude-config-dir-relative",
            "xdg-config-home-moved", "xdg-config-home-spaces", "xdg-config-home-empty", "appdata-zed", "flatpak-zed",
            "windows-appdata", "windows-no-appdata", "windows-reasonix-home", "openclaw-clawdbot", "openclaw-moltbot",
            "openclaw-both", "home-and-userprofile-apart", "home-empty", "home-unset", "project-is-home",
            "home-is-link-to-project", "absolute-etc-codex", "absolute-zcode-app", "absolute-minimax-app"));
    private static final String ACCOUNT_HOME = "/account-home";

    @TempDir
    Path tmp;

    static JsonObject json(Path p) throws IOException {
        return JsonParser.parseString(Files.readString(p)).getAsJsonObject();
    }

    static Path dir(String version) {
        return FixtureVersions.CLI.resolve(version).resolve("machine-homes");
    }

    @Test
    void theCapturedCasesAreExactlyTheMatrix() throws IOException {
        for (String v : RELEASES) {
            Set<String> found = new TreeSet<>();
            try (Stream<Path> files = Files.list(dir(v))) {
                files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".json") && !n.equals("package.json"))
                        .forEach(n -> found.add(n.substring(0, n.length() - 5)));
            }
            assertEquals(CASES, found, v);
        }
    }

    /** The bundled skills package of each release; 2.3.0 moves to 1.9.0, whose agent table is 1.8.1's. */
    static final Map<String, String> SKILLS_PACKAGE = Map.of("2.1.0", "1.8.1", "2.1.1", "1.8.1", "2.2.0", "1.8.1",
            "2.3.0", "1.9.0", "2.4.0", "1.9.0", "2.4.1", "1.9.1");

    /**
     * One rule set: the files the rules live in are the same on every release that reads machine skills. The skills
     * package's chunk ({@code remove.mjs}) is the same within one package version; 1.9.0 changes it for other reasons
     * (a rename option, a lock-file timeout) and keeps the agent table, as the identical case verdicts show. With one
     * release per new package, the chunk comparison only bites from that package's second release; the agent table itself
     * is held on every release by {@link #everyReleaseBundlesTheAgentTableTheShippedListsWereWrittenFrom}.
     */
    @Test
    void theRulesAreTheSameFilesOnEveryRelease() throws IOException {
        assertEquals(SKILLS_PACKAGE.keySet(), new TreeSet<>(RELEASES), "every captured release has its package pinned");
        Map<String, JsonObject> firstOfPackage = new HashMap<>();
        JsonObject oldest = json(dir(RELEASES.get(0)).resolve("package.json"));
        for (String v : RELEASES) {
            JsonObject meta = json(dir(v).resolve("package.json"));
            String pkg = meta.get("skillsPackage").getAsString();
            assertEquals(SKILLS_PACKAGE.get(v), pkg, v);
            JsonObject first = firstOfPackage.computeIfAbsent(pkg, k -> meta);
            String chunk = "skills/dist/_chunks/remove.mjs";
            assertEquals(first.getAsJsonObject("sha256").get(chunk), meta.getAsJsonObject("sha256").get(chunk), v + " " + chunk);
            for (String file : List.of("skills/dist/_chunks/libs/xdg-basedir.mjs", "dist/core/global-config.js")) {
                assertEquals(oldest.getAsJsonObject("sha256").get(file), meta.getAsJsonObject("sha256").get(file), v + " " + file);
            }
        }
    }

    /** The shipped lists, each written from one release, named in its header. */
    static final List<Path> SHIPPED_LISTS = List.of(Path.of("src/main/resources/openspec/machine-skills-folders.txt"),
            Path.of("src/main/resources/openspec/machine-tool-markers.txt"));

    /** The release a shipped list says it was written from ({@code ... from CLI 2.3.0 ...}). */
    static String writtenFrom(Path list) throws IOException {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("Written by scripts/capture-machine-homes\\.py from CLI (\\d+\\.\\d+\\.\\d+)")
                .matcher(Files.readString(list));
        assertTrue(m.find(), list + " names the release it was written from");
        return m.group(1);
    }

    /**
     * The shipped folder and marker lists come from one release, yet must hold for every release the plugin supports.
     * They do only while every release bundles the same agent table: the folders and flags it lists, and the source
     * that decides the folders and the installed check (which no JSON shows). A release whose table differs fails here,
     * naming the agent, so the lists are re-examined before it is supported.
     */
    @Test
    void everyReleaseBundlesTheAgentTableTheShippedListsWereWrittenFrom() throws IOException {
        String source = writtenFrom(SHIPPED_LISTS.get(0));
        for (Path list : SHIPPED_LISTS) assertEquals(source, writtenFrom(list), list + ": both lists come from one release");
        JsonObject reference = json(dir(source).resolve("package.json"));
        Map<String, JsonElement> referenceAgents = agents(reference);
        assertTrue(reference.get("agentCount").getAsInt() >= 79, "sanity: the table holds every agent");
        assertEquals(referenceAgents.size(), reference.get("agentCount").getAsInt());
        assertNotNull(reference.get("agentRulesSha256"), "the reference release records its rules hash");
        for (String v : RELEASES) {
            JsonObject meta = json(dir(v).resolve("package.json"));
            Map<String, JsonElement> found = agents(meta);
            Set<String> ids = new TreeSet<>(referenceAgents.keySet());
            ids.addAll(found.keySet());
            for (String id : ids) {
                assertEquals(referenceAgents.get(id), found.get(id), v + ": agent " + id + " differs from CLI " + source + "'s");
            }
            assertEquals(reference.get("agentRulesSha256"), meta.get("agentRulesSha256"),
                    v + ": the source deciding the agents' folders or installed check differs from CLI " + source + "'s");
        }
    }

    private static Map<String, JsonElement> agents(JsonObject meta) {
        Map<String, JsonElement> out = new TreeMap<>();
        for (JsonElement a : meta.getAsJsonArray("agentTable")) out.put(a.getAsJsonObject().get("id").getAsString(), a);
        return out;
    }

    /** The tool ids each installer agent maps to, from the captured markers (only tickable tools count). */
    static Map<String, Set<String>> toolsOfAgent(String version) throws IOException {
        Map<String, Set<String>> out = new HashMap<>();
        JsonObject doc = json(FixtureVersions.CLI.resolve(version).resolve("skills-scope/machine-markers.json"));
        for (JsonElement el : doc.getAsJsonArray("entries")) {
            JsonObject e = el.getAsJsonObject();
            if (!e.has("agents")) continue;
            for (JsonElement a : e.getAsJsonArray("agents")) {
                Set<String> tools = out.computeIfAbsent(a.getAsString(), k -> new TreeSet<>());
                e.getAsJsonArray("tools").forEach(t -> tools.add(t.getAsString()));
            }
        }
        return out;
    }

    /** A case rebuilt: its scratch folder, the CLI environment the plugin would build, and what upstream found. */
    record Rebuilt(Path scratch, Path project, CliMachineEnvironment machine, JsonObject result) {
        /** Upstream's path on disk, resolved here, not by the code under test: a relative one against the project. */
        Path upstream(String path) {
            Path p = Path.of(path.replace("<scratch>", scratch.toString()).replace("<account-home>", ACCOUNT_HOME));
            return (p.isAbsolute() ? p : project.resolve(p)).normalize();
        }
    }

    Rebuilt rebuild(String version, String name) throws IOException {
        JsonObject record = json(dir(version).resolve(name + ".json"));
        JsonObject c = record.getAsJsonObject("case");
        JsonObject result = record.getAsJsonObject("result");
        Path scratch = Files.createDirectories(tmp.resolve(version + "-" + name)).toRealPath();
        Path project = Files.createDirectories(scratch.resolve("project"));
        Path home = scratch.resolve("home");
        String mode = c.has("home") ? c.get("home").getAsString() : "scratch";
        switch (mode) {
            case "project" -> home = project;
            case "link" -> {
                try {
                    Files.createSymbolicLink(home, project);
                } catch (IOException | UnsupportedOperationException e) {
                    assumeTrue(false, "links can't be made here: " + e);
                }
            }
            default -> Files.createDirectories(home);
        }
        Path h = home;
        java.util.function.Function<String, String> sub = s -> s.replace("<scratch>", scratch.toString())
                .replace("<home>", h.toString()).replace("<project>", project.toString());
        try {
            if (c.has("dirs")) for (JsonElement d : c.getAsJsonArray("dirs")) Files.createDirectories(Path.of(sub.apply(d.getAsString())));
            if (c.has("files")) {
                for (JsonElement f : c.getAsJsonArray("files")) {
                    Path p = Path.of(sub.apply(f.getAsString()));
                    Files.createDirectories(p.getParent());
                    Files.writeString(p, "---\nname: openspec-explore\ndescription: x\n---\n");
                }
            }
        } catch (java.nio.file.InvalidPathException e) {
            // Windows can't hold a folder named "  " (xdg-config-home-spaces): no tool could make one there either.
            assumeTrue(false, "this platform can't hold the case's paths: " + e.getMessage());
        }
        Map<String, String> env = new HashMap<>();
        if (c.has("env")) for (var e : c.getAsJsonObject("env").entrySet()) env.put(e.getKey(), sub.apply(e.getValue().getAsString()));
        switch (mode) {
            case "empty" -> env.put("HOME", "");
            case "unset" -> { }
            default -> env.put("HOME", home.toString());
        }
        boolean windows = c.has("platform") && c.get("platform").getAsString().equals("win32");
        // Under a faked Windows platform os.homedir() stays this machine's (the capture ran on macOS or Linux), so the
        // captured home is given; the Windows home rule itself is homeOnWindowsIsUserProfile's.
        String homedir = windows ? h.toString() : CliMachineEnvironment.homedir(env, false, ACCOUNT_HOME);
        return new Rebuilt(scratch, project, new CliMachineEnvironment(env, windows, homedir, project), result);
    }

    static Stream<String[]> all() {
        return RELEASES.stream().flatMap(v -> CASES.stream().map(c -> new String[]{v, c}));
    }

    @TestFactory
    Stream<DynamicTest> theHomeFolderIsTheClis() {
        return all().map(c -> DynamicTest.dynamicTest(c[0] + "/" + c[1], () -> {
            Rebuilt r = rebuild(c[0], c[1]);
            assertEquals(r.upstream(r.result().get("homedir").getAsString()), r.machine().path(r.machine().home()));
        }));
    }

    @TestFactory
    Stream<DynamicTest> everyMachineFolderIsTheClis() {
        return all().map(c -> DynamicTest.dynamicTest(c[0] + "/" + c[1], () -> {
            Rebuilt r = rebuild(c[0], c[1]);
            Set<Path> upstream = new TreeSet<>();
            for (var e : r.result().getAsJsonObject("folders").entrySet()) upstream.add(r.upstream(e.getValue().getAsString()));
            Set<Path> plugin = new TreeSet<>();
            for (MachineSkillFolders.Folder f : MachineSkillFolders.all()) plugin.add(f.resolve(r.machine()));
            assertEquals(upstream, plugin);
        }));
    }

    @TestFactory
    Stream<DynamicTest> theConfigFolderIsTheClis() {
        return all().map(c -> DynamicTest.dynamicTest(c[0] + "/" + c[1], () -> {
            Rebuilt r = rebuild(c[0], c[1]);
            assertEquals(r.upstream(r.result().get("configDir").getAsString()), r.machine().globalConfigDir());
        }));
    }

    @TestFactory
    Stream<DynamicTest> theHomeFolderCheckIsTheClis() {
        return all().map(c -> DynamicTest.dynamicTest(c[0] + "/" + c[1], () -> {
            Rebuilt r = rebuild(c[0], c[1]);
            assertEquals(r.result().get("isHomeFolder").getAsBoolean(), r.machine().isHomeFolder(r.project()));
        }));
    }

    @TestFactory
    Stream<DynamicTest> theMachineSkillsAreTheOnesTheCliFinds() {
        return all().map(c -> DynamicTest.dynamicTest(c[0] + "/" + c[1], () -> {
            Rebuilt r = rebuild(c[0], c[1]);
            if (!r.result().has("globalSkills")) return; // HOME unset: the capture read nothing in this account's home
            boolean upstream = r.result().getAsJsonObject("globalSkills").getAsJsonArray("skills").size() > 0;
            // The home folder's own files don't decide this; only the machine folders do.
            HomeSkills scanned = HomeSkills.scan(r.scratch().resolve("nowhere"), r.machine());
            assertEquals(upstream, scanned.holdsAnyOnMachine(List.of("openspec-explore")));
        }));
    }

    @TestFactory
    Stream<DynamicTest> theToolsInstalledOnTheMachineAreTheOnesTheCliDetects() {
        return all().map(c -> DynamicTest.dynamicTest(c[0] + "/" + c[1], () -> {
            Rebuilt r = rebuild(c[0], c[1]);
            if (!r.result().has("detected")) return;
            Map<String, Set<String>> toolsOf = toolsOfAgent(c[0]);
            Set<String> upstream = new TreeSet<>();
            for (JsonElement a : r.result().getAsJsonArray("detected")) upstream.addAll(toolsOf.getOrDefault(a.getAsString(), Set.of()));
            JsonObject spec = json(dir(c[0]).resolve(c[1] + ".json")).getAsJsonObject("case");
            // The absolute markers are real paths on this machine: whatever they say here, they say on both sides.
            Set<String> onThisHost = new TreeSet<>();
            for (MachineToolMarkers.Marker m : MachineToolMarkers.all()) {
                if (m.base().equals("absolute") && Files.exists(Path.of(m.path()))) onThisHost.addAll(m.tools());
            }
            if (spec.has("pretend")) {
                // A path the capture couldn't create: the marker that names it resolves to it, with upstream's tools.
                String pretended = spec.getAsJsonArray("pretend").get(0).getAsString();
                List<MachineToolMarkers.Marker> named = MachineToolMarkers.all().stream()
                        .filter(m -> m.base().equals("absolute") && m.path().equals(pretended)).toList();
                assertEquals(1, named.size(), pretended);
                assertEquals(Path.of(pretended).toAbsolutePath().normalize(), named.get(0).resolve(r.machine()));
                assertEquals(upstream, new TreeSet<>(named.get(0).tools()));
                return;
            }
            upstream.addAll(onThisHost);
            assertEquals(upstream, new TreeSet<>(MachineToolMarkers.installed(r.machine())));
        }));
    }

    /**
     * Each tool's machine skills are in the folder upstream installs them to ({@code installGlobalSkills}:
     * {@code dirs.get(installerAgent(tool).id) ?? dirs.get('universal')}), which {@link MachineSkillFolders#of} names.
     */
    @Test
    void eachToolsMachineFolderIsTheOneUpstreamInstallsTo() throws IOException {
        for (String v : RELEASES) {
            Rebuilt r = rebuild(v, "default");
            JsonObject folders = r.result().getAsJsonObject("folders");
            int checked = 0;
            for (var e : r.result().getAsJsonObject("installer").entrySet()) {
                AiToolRegistry.AiTool tool = AiToolRegistry.byId(e.getKey());
                if (tool == null) continue; // a tool the plugin doesn't list yet
                String agent = e.getValue().getAsString();
                JsonElement dir = folders.has(agent) ? folders.get(agent) : folders.get("universal");
                MachineSkillFolders.Folder folder = MachineSkillFolders.of(tool.id());
                assertNotNull(folder, v + " " + tool.id());
                assertEquals(r.upstream(dir.getAsString()), folder.resolve(r.machine()), v + " " + tool.id());
                checked++;
            }
            assertTrue(checked > 50, v + ": tools checked " + checked);
        }
    }

    /** A variable-only marker names nothing while its variable is unset or blank. */
    @Test
    void anEnvOnlyMarkerWithItsVariableUnsetNamesNothing() {
        CliMachineEnvironment unset = new CliMachineEnvironment(Map.of(), false, "/h", null);
        CliMachineEnvironment blank = new CliMachineEnvironment(Map.of("APPDATA", " "), false, "/h", null);
        for (CliMachineEnvironment m : List.of(unset, blank)) assertNull(m.resolve("envOnly:APPDATA", "Zed"));
        assertNotNull(new CliMachineEnvironment(Map.of("APPDATA", "/a"), false, "/h", null).resolve("envOnly:APPDATA", "Zed"));
    }

    @Test
    void aValueNoPathCanHoldNamesNothing() {
        assertNull(new CliMachineEnvironment(Map.of(), false, "/h", null).path("a\u0000b"));
    }

    /** Node's POSIX path.join knows only "/"; JavaScript's trim strips the no-break space and a BOM too. */
    @Test
    void joinsAndTrimsAreNodes() {
        CliMachineEnvironment posix = new CliMachineEnvironment(Map.of(), false, "/h", null);
        CliMachineEnvironment windows = new CliMachineEnvironment(Map.of(), true, "/h", null);
        assertEquals("a\\/b", posix.join("a\\", "b"));
        assertEquals("a\\b", windows.join("a\\", "b"));
        assertEquals("a/b", posix.join("a/", "b"));
        assertEquals("/moved", CliMachineEnvironment.jsTrim("\u00A0\uFEFF /moved\u3000\n"));
        assertEquals("/moved/skills", new CliMachineEnvironment(Map.of("CLAUDE_CONFIG_DIR", "\u00A0/moved"), false, "/h", null)
                .root("env:CLAUDE_CONFIG_DIR=.claude") + "/skills");
    }

    /** Node's os.homedir(): Windows reads USERPROFILE, else the profile folder; HOME isn't read there. */
    @Test
    void homeOnWindowsIsUserProfile() {
        assertEquals("C:/Users/u", CliMachineEnvironment.homedir(Map.of("USERPROFILE", "C:/Users/u", "HOME", "/h"), true, "/acct"));
        assertEquals("/acct", CliMachineEnvironment.homedir(Map.of("USERPROFILE", "", "HOME", "/h"), true, "/acct"));
        assertEquals("/acct", CliMachineEnvironment.homedir(Map.of("HOME", "/h"), true, "/acct"));
    }
}
