package com.johnnyblabs.openspec.services;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.FixtureLayout;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.util.List;
import java.util.Map;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link MissingWorkflow#stops} and {@link MissingWorkflow#profileSaved} against what the CLI wrote: the detection
 * layouts of 2.2.0 and 2.3.0 ({@code detect/}), the 2.2 to 2.3 update ({@code update-migration/router-from-2.2.0}),
 * machine-wide installs ({@code skills-scope/machine-only}), and the global config before and after {@code update}
 * ({@code profile-migration/}). Every case gets its own temporary project and home, never the real one.
 */
@CliFixtureSuite
class MissingWorkflowContractTest {

    @TempDir
    Path tmp;

    /** The {@code detect/} cases whose router was seeded by hand without its references, not written by {@code init}. */
    private static final Set<String> HAND_BUILT = Set.of("router-listed-shared-only", "router-own-files-file",
            "router-own-files-link", "router-skill-minimax-home", "router-skill-only", "router-skill-shared-only",
            "router-skills-lock", "router-unlisted-own-skills");

    private int run;

    private boolean stops(String version, JsonObject layout, JsonObject texts) throws IOException {
        return verdict(version, layout, texts) == Verdict.STOP;
    }

    /** What the plugin reads from a layout: a stop, a router that carries on, or no router the release counts. */
    enum Verdict { STOP, CARRY_ON, NO_ROUTER }

    private Verdict verdict(String version, JsonObject layout, JsonObject texts) throws IOException {
        Path root = tmp.resolve("case-" + run++);
        Path project = root.resolve("demo-project");
        Path home = root.resolve("home");
        FixtureLayout.materialize(layout, project, home, FixtureLayout.LinkMode.SYMLINK_OR_COPY, texts);
        HomeSkills skills = HomeSkills.scan(home, MachineEnvForTest.at(home));
        if (MissingWorkflow.routers(project, skills, version, () -> false).isEmpty()) return Verdict.NO_ROUTER;
        return MissingWorkflow.stops(project, skills, version, () -> false) ? Verdict.STOP : Verdict.CARRY_ON;
    }

    private static JsonObject json(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }

    /** Each {@code detect/} case of {@code version} holding a router file, by verdict. */
    private java.util.Map<Verdict, Set<String>> detectVerdicts(String version) throws IOException {
        java.util.Map<Verdict, Set<String>> out = new java.util.EnumMap<>(Verdict.class);
        for (Verdict v : Verdict.values()) out.put(v, new TreeSet<>());
        try (Stream<Path> cases = Files.list(FixtureVersions.CLI.resolve(version).resolve("detect"))) {
            for (Path dir : cases.sorted().toList()) {
                Path file = dir.resolve("layout.json");
                if (!Files.isRegularFile(file)) continue;
                if (!Files.readString(file).contains("skills/openspec/SKILL.md")) continue; // no router file at all
                out.get(verdict(version, json(file), null)).add(dir.getFileName().toString());
            }
        }
        return out;
    }

    /** The {@code detect/} cases whose router {@code init} (or {@code update}) wrote, by name. */
    private static final Set<String> INIT_WRITTEN = Set.of("agents-universal", "amp", "antigravity", "astrbot", "bob",
            "builtin-add-codex-folder-beside-claude", "builtin-add-cursor-beside-claude", "claude", "codex",
            "codex-and-antigravity", "devin-via-windsurf-id", "fx", "github-copilot", "goose", "gsd", "kimi",
            "minimax-global", "minimax-project", "mixed-1.17-and-2x", "openclaw", "qoder", "qoder-cn", "roocode",
            "rovodev", "scope-default-global", "scope-project", "several", "trae", "trae-cn", "user-skill-kept", "zed",
            "zed-dir-beside-codex");

    /** Init-written layouts the capture script gained after 2.3.0 was captured, by the release they arrive in. */
    private static final Map<String, String> CAPTURED_FROM = Map.of("zed-dir-beside-codex", "2.4.0");

    /** The init-written layouts a release's capture holds: exact, so a lost case fails. */
    private static Set<String> initWritten(String version) {
        Set<String> out = new TreeSet<>(INIT_WRITTEN);
        out.removeIf(c -> CAPTURED_FROM.containsKey(c) && FixtureVersions.compare(version, CAPTURED_FROM.get(c)) < 0);
        return out;
    }

    /**
     * Router files no tool of the release counts: an unclaimed shared {@code .agents} folder, or tool links the list
     * no longer names. The agent has no OpenSpec setup there to obey, and the plugin finds no handoff either.
     */
    private static final Set<String> UNCOUNTED = Set.of("agents-unmarked-codex-syntax", "agents-unmarked-generic",
            "codex-legacy-beside-unmarked-agents", "own-files-links-removed", "router-released-shared-unlisted",
            "router-skill-shared-only");

    @Test
    void everyRouterThatInitWroteStopsOn2_3AndCarriesOnOn2_2() throws IOException {
        var v22 = detectVerdicts("2.2.0");
        Set<String> written23 = null;
        // Every release from 2.3.0, whose router the stop rule follows.
        for (String v : FixtureVersions.atLeast(FixtureVersions.versionsWith("detect", List.of("2.3.0", "2.4.0", "2.4.1")), "2.3.0")) {
            var verdicts = detectVerdicts(v);
            Set<String> written = new TreeSet<>(verdicts.get(Verdict.STOP));
            written.removeAll(HAND_BUILT);
            assertEquals(initWritten(v), written, v + " init-written layouts that stop");
            assertEquals(Set.of(), verdicts.get(Verdict.CARRY_ON), "every router " + v + " counts is its own");
            assertEquals(UNCOUNTED, verdicts.get(Verdict.NO_ROUTER), v + " router files no tool counts");
            if (written23 == null) written23 = written;
        }

        // The same init-written cases under 2.2.0 carry on; only the hand-seeded routers, which lack every reference,
        // read as 2.3 there (the documented risk of a router edited or seeded without its references).
        Set<String> seeded = new TreeSet<>(HAND_BUILT);
        seeded.removeAll(UNCOUNTED);
        assertEquals(seeded, v22.get(Verdict.STOP), "2.2.0 layouts that stop");
        assertTrue(v22.get(Verdict.CARRY_ON).containsAll(written23), "every 2.3.0 init-written case carries on under 2.2.0");
        assertEquals(UNCOUNTED, v22.get(Verdict.NO_ROUTER), "2.2.0 router files no tool counts");
    }

    @Test
    void updatingFrom2_2To2_3TurnsCarryingOnIntoAStop() throws IOException {
        // Every release from 2.3.0 updating a 2.2.0 project.
        for (String v : FixtureVersions.versionsWith("update-migration/router-from-2.2.0", List.of("2.3.0", "2.4.0", "2.4.1"))) {
            Path dir = FixtureVersions.CLI.resolve(v).resolve("update-migration");
            JsonObject texts = json(dir.resolve("texts.json"));
            Path migration = dir.resolve("router-from-2.2.0");
            JsonObject before = json(migration.resolve("before.json"));
            JsonObject after = json(migration.resolve("after.json"));
            assertTrue(before.toString().contains("without-skills.md"), v + " capture precondition: 2.2's router");
            assertFalse(after.toString().contains("without-skills.md"), v + " capture precondition: the reference dropped");

            assertFalse(stops(v, before, texts), v + ": 2.2's router, before the update");
            assertTrue(stops(v, after, texts), v + ": the updated router, after it");
        }
    }

    @Test
    void aMachineWideRouterDecidesWhenTheProjectHasNone() throws IOException {
        // A machine-wide router exists from 2.2.0; from 2.3.0 the found workflow stops on it.
        for (String version : FixtureVersions.atLeast(FixtureVersions.versionsWith("skills-scope/machine-only",
                List.of("2.2.0", "2.3.0")), "2.2.0")) {
            Path file = FixtureVersions.CLI.resolve(version).resolve("skills-scope/machine-only/layout.json");
            JsonObject layout = json(file);
            assertFalse(layout.getAsJsonObject("home").keySet().isEmpty(), "capture precondition: a machine install");
            assertEquals(FixtureVersions.compare(version, "2.3.0") >= 0, stops(version, layout, null), version);
        }
    }

    @Test
    void machineSkillsNotReadYetNeverCauseAStop() throws IOException {
        Path project = tmp.resolve("unread");
        Path home = tmp.resolve("unread-home");
        FixtureLayout.materialize(json(FixtureVersions.CLI.resolve("2.3.0/skills-scope/machine-only/layout.json")),
                project, home, FixtureLayout.LinkMode.SYMLINK_OR_COPY);
        // The cache hasn't loaded: no machine skills are known, so no router is found and the prompt is kept.
        assertFalse(MissingWorkflow.stops(project, HomeSkills.NONE, "2.3.0", () -> false));
    }

    @Test
    void aProjectWithoutARouterCarriesOn() throws IOException {
        // 2.1.1 installs no router.
        assertFalse(stops("2.1.1", json(FixtureVersions.CLI.resolve("2.1.1/detect/claude/layout.json")), null));
        Path empty = Files.createDirectories(tmp.resolve("empty"));
        assertFalse(MissingWorkflow.stops(empty, HomeSkills.NONE, null, () -> false));
    }

    // --- The saved profile ---

    private Path config(String version, String testCase, String which) throws IOException {
        String text = Files.readString(FixtureVersions.CLI.resolve(version)
                .resolve("profile-migration").resolve(testCase).resolve("config-" + which + ".json"));
        Path file = tmp.resolve(version + "-" + testCase + "-" + which + ".json");
        if (!text.strip().equals("absent")) Files.writeString(file, text);
        return file;
    }

    @Test
    void aProfileIsSavedOnlyWhenTheConfigFileNamesOne() throws IOException {
        for (String version : FixtureVersions.atLeast(FixtureVersions.versionsWith("profile-migration/unsaved",
                List.of("2.0.0", "2.1.1", "2.2.0", "2.3.0")), "2.0.0")) {
            // The case the notice exists for: no profile saved, and update then saved one without apply.
            assertFalse(MissingWorkflow.profileSaved(config(version, "unsaved", "before")), version);
            String update = Files.readString(FixtureVersions.CLI.resolve(version)
                    .resolve("profile-migration/unsaved/update.stdout"));
            assertTrue(update.contains("Migrated: custom profile"), version + ": capture precondition");
            assertFalse(Files.readString(FixtureVersions.CLI.resolve(version)
                    .resolve("profile-migration/unsaved/skills-after.txt")).contains("openspec-apply-change"), version);
            assertTrue(MissingWorkflow.profileSaved(config(version, "unsaved", "after")), version);

            // Saved first: update restores the workflow.
            assertTrue(MissingWorkflow.profileSaved(config(version, "saved-core", "before")), version);
            assertTrue(Files.readString(FixtureVersions.CLI.resolve(version)
                    .resolve("profile-migration/saved-core/skills-after.txt")).contains("openspec-apply-change"), version);
        }
    }

    @Test
    void aConfigFileTheMigrationCantReadCountsAsSaved() throws IOException {
        // 2.3.0 computeProfileMigration (migration.js:472-489): a file that doesn't parse, or whose root isn't an
        // object, skips the migration; an object without a profile key migrates. Source rules, not captured runs.
        Path broken = Files.writeString(tmp.resolve("broken.json"), "{ not json");
        assertTrue(MissingWorkflow.profileSaved(broken));
        Path array = Files.writeString(tmp.resolve("array.json"), "[1, 2]");
        assertTrue(MissingWorkflow.profileSaved(array));
        Path noProfile = Files.writeString(tmp.resolve("flags.json"), "{\"featureFlags\":{}}");
        assertFalse(MissingWorkflow.profileSaved(noProfile));
    }

    @Test
    void machineWideSkillsAreRestoredByUpdateWithNoProfileSaved() throws IOException {
        // Why NO_PROFILE needs the project's own skills: the migration scans only the project's tools.
        for (String version : FixtureVersions.versionsWith("profile-migration/machine-unsaved", List.of("2.1.1", "2.2.0", "2.3.0"))) {
            Path dir = FixtureVersions.CLI.resolve(version).resolve("profile-migration/machine-unsaved");
            assertFalse(MissingWorkflow.profileSaved(config(version, "machine-unsaved", "before")), version);
            assertFalse(MissingWorkflow.profileSaved(config(version, "machine-unsaved", "after")), version + ": none saved");
            assertTrue(Files.readString(dir.resolve("skills-after.txt")).contains("openspec-apply-change"), version);
        }
    }

    @Test
    void on1_17ALeftoverCommandKeepsApplyThroughTheMigration() throws IOException {
        // 1.17.0 migrates too, but its /opsx:apply command still counts as installed, so apply is kept: the
        // migration's mechanism is the same, only what it finds differs.
        Path dir = FixtureVersions.CLI.resolve("1.17.0/profile-migration/unsaved");
        assertFalse(MissingWorkflow.profileSaved(config("1.17.0", "unsaved", "before")));
        assertTrue(Files.readString(dir.resolve("update.stdout")).contains("Migrated: custom profile"));
        assertTrue(Files.readString(dir.resolve("config-after.json")).contains("\"apply\""));
        assertTrue(Files.readString(dir.resolve("skills-after.txt")).contains("openspec-apply-change"));
    }
}
