package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.CliFixtureSuite;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.services.UpdateMigration.Kind;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.util.UpdatePlanParser;
import com.johnnyblabs.openspec.util.UpdatePlanParser.Change;
import com.johnnyblabs.openspec.util.UpdatePlanParser.Plan;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link UpdateMigration}'s reading of real plans: what 2.0.0, 2.1.0 and 2.1.1 planned for projects earlier releases
 * set up ({@code update-migration/}), and the dry-run captures that share part of the shape.
 */
@CliFixtureSuite
class UpdateMigrationTest {

    /**
     * Every captured 2.x release with an update-migration set, read from the fixtures so a new release can't be
     * skipped silently: {@link #theCapturedCasesAreExactlyTheMatrix} then fails until {@link #CASES} names its cases.
     */
    static final List<String> RELEASES_2X = FixtureVersions.atLeast(
            FixtureVersions.versionsWith("update-migration", List.of("2.0.0", "2.1.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1")), "2.0.0");

    /** The captured cases that move a 1.x layout to 2.x, and so show the banner on a 2.x CLI. */
    static final Set<String> MIGRATIONS = Set.of("unedited", "edited", "notes-beside-skill", "shared-folder",
            "nested-commands", "narrow-profile", "command-left-in-place", "shared-own-skill", "read-only-applied",
            "no-git", "no-network", "kilocode-1131", "kilocode-1131-edited", "qwen-160", "qwen-160-edited",
            "former-root-link", "former-root-link-edited");

    /** The cases captured on every release (the 1.17.0 setups); the rest are listed per release in {@link #CASES}. */
    private static final Set<String> COMMON = Set.of("command-left-in-place", "edited", "narrow-profile",
            "nested-commands", "notes-beside-skill", "profile-empty", "profile-shrink", "retired-tool-edited",
            "shared-folder", "unedited");
    /** The cases on 2.0.0, 2.1.1, 2.2.0 and 2.3.0, the offline releases: older 1.x setups and former-root links. */
    private static final Set<String> OFFLINE = Set.of("kilocode-1131", "kilocode-1131-edited", "qwen-160",
            "qwen-160-edited", "former-root-link", "former-root-link-edited", "shared-own-skill");

    /** The cases on every release after 2.0.0: shared skills a 2.x release wrote, updated by a later one. */
    private static final Set<String> LATER_2X = Set.of("shared-2x-edited", "shared-2x-edited-from-2.0.0",
            "shared-2x-unedited-from-2.0.0-custom");

    /** The cases from 2.3.0 on, beside the per-release ones: 2.2.0 projects updated by a later release. */
    private static final Set<String> AFTER_ROUTER_2X = Set.of("after-2.0.0-kept", "eve-edited", "router-copy-edited",
            "router-from-2.1.1", "router-reference-edited", "router-unedited", "router-skill-edited", "router-from-2.2.0",
            "router-dropped-reference-edited-from-2.2.0", "shared-2x-unedited-from-2.1.0");

    /** The cases from 2.4.0 on: 2.3.0 projects updated by a 2.4 release. */
    private static final Set<String> FROM_2_3 = Set.of("router-from-2.3.0", "router-from-2.3.0-scope-recorded", "router-reference-edited-from-2.3.0",
            "shared-2x-edited-from-2.3.0", "router-skill-edited-from-2.3.0");

    /** The cases from 2.4.1 on: 2.4.0 projects updated by a later release. */
    private static final Set<String> FROM_2_4 = Set.of("router-from-2.4.0", "shared-2x-edited-from-2.4.0");

    /** Every captured case, by release: an exact guard, so a missing or extra capture fails instead of going unread. */
    static final Map<String, Set<String>> CASES = Map.of(
            "2.0.0", union(COMMON, OFFLINE, Set.of("shared-2x-edited")),
            "2.1.0", union(COMMON, LATER_2X, Set.of("after-2.0.0-kept", "no-git", "no-network", "read-only-applied")),
            "2.1.1", union(COMMON, OFFLINE, LATER_2X, Set.of("after-2.0.0-kept", "eve-edited", "eve-from-2.1.0",
                    "shared-2x-unedited-from-2.1.0")),
            "2.2.0", union(COMMON, OFFLINE, LATER_2X, Set.of("after-2.0.0-kept", "eve-edited", "router-copy-edited",
                    "router-from-2.1.1", "router-reference-edited", "router-unedited", "router-skill-edited",
                    "shared-2x-edited-from-2.1.1", "shared-2x-unedited-from-2.1.0")),
            "2.3.0", union(COMMON, OFFLINE, LATER_2X, Set.of("after-2.0.0-kept", "eve-edited", "router-copy-edited",
                    "router-from-2.1.1", "router-reference-edited", "router-unedited", "router-skill-edited",
                    "router-from-2.2.0", "router-dropped-reference-edited-from-2.2.0", "shared-2x-edited-from-2.2.0",
                    "shared-2x-unedited-from-2.1.0")),
            "2.4.0", union(COMMON, OFFLINE, LATER_2X, AFTER_ROUTER_2X, FROM_2_3),
            "2.4.1", union(COMMON, OFFLINE, LATER_2X, AFTER_ROUTER_2X, FROM_2_3, FROM_2_4));

    @SafeVarargs
    private static Set<String> union(Set<String>... sets) {
        Set<String> all = new java.util.TreeSet<>();
        for (Set<String> s : sets) all.addAll(s);
        return all;
    }
    /**
     * The captured cases that don't: a 2.x project changing its profile, Eve set up by 2.1, a project 2.0.0 already
     * migrated (no marker change), Amazon Q alone (retired, so no shared skills are written), and 2.x projects whose
     * shared skills a later release updates.
     */
    static final Set<String> NOT_MIGRATIONS = Set.of("profile-shrink", "profile-empty", "eve-edited", "eve-from-2.1.0",
            "after-2.0.0-kept", "retired-tool-edited",
            "router-from-2.1.1", "router-unedited", "router-reference-edited", "router-copy-edited",
            "router-skill-edited", "router-from-2.2.0", "router-dropped-reference-edited-from-2.2.0",
            "shared-2x-edited", "shared-2x-edited-from-2.0.0", "shared-2x-edited-from-2.1.1", "shared-2x-edited-from-2.2.0",
            "shared-2x-unedited-from-2.0.0-custom", "shared-2x-unedited-from-2.1.0",
            "router-from-2.3.0", "router-reference-edited-from-2.3.0", "shared-2x-edited-from-2.3.0",
            "router-skill-edited-from-2.3.0", "router-from-2.4.0", "shared-2x-edited-from-2.4.0",
            "router-from-2.3.0-scope-recorded");

    static Plan plan(Path json, Path exit) throws IOException {
        var run = new CliRunner.CliResult(Integer.parseInt(Files.readString(exit).strip()), Files.readString(json), "");
        return assertInstanceOf(Plan.class, UpdatePlanParser.parse(run), json.toString());
    }

    /** Every captured migration plan: "<version>/<case>" to its plan. */
    static Map<String, Plan> migrationPlans() throws IOException {
        Map<String, Plan> plans = new TreeMap<>();
        for (String v : RELEASES_2X) {
            Path dir = FixtureVersions.CLI.resolve(v).resolve("update-migration");
            try (Stream<Path> cases = Files.list(dir)) {
                for (Path c : cases.filter(Files::isDirectory).toList()) {
                    plans.put(v + "/" + c.getFileName(), plan(c.resolve("plan.json"), c.resolve("plan.exit")));
                }
            }
        }
        assertTrue(plans.size() > 70, "sanity: captured cases " + plans.size());
        return plans;
    }

    @Test
    void theCapturedCasesAreExactlyTheMatrix() throws IOException {
        for (String v : RELEASES_2X) {
            try (Stream<Path> dirs = Files.list(FixtureVersions.CLI.resolve(v).resolve("update-migration"))) {
                Set<String> found = new java.util.TreeSet<>(dirs.filter(Files::isDirectory)
                        .map(d -> d.getFileName().toString()).toList());
                assertEquals(CASES.get(v), found, v);
            }
        }
        assertEquals(CASES.keySet(), Set.copyOf(RELEASES_2X), "every captured 2.x release has a row, and every row a capture");
    }

    /** The command files the seeding 1.x release lists for {@code tool}, for every workflow id. */
    private static Set<String> listedCommandFiles(String seed, String tool) throws IOException {
        Set<String> files = new java.util.TreeSet<>();
        for (String line : Files.readAllLines(FixtureVersions.CLI.resolve(seed).resolve("explore/listing-commands.txt"))) {
            String[] f = line.trim().split(" ", 3);
            if (f.length < 3 || !f[0].equals(tool) || !f[1].equals("P")) continue;
            for (String id : Detector2x.COMMAND_IDS) files.add(f[2].replace("explore", id));
        }
        assertFalse(files.isEmpty(), "sanity: " + seed + " lists " + tool + "'s command files");
        return files;
    }

    /**
     * A project an older 1.x release set up for Kilo Code (1.13.1) or Qwen (1.6.0): its command files, as the seed
     * release's own listing names them, are command files in every plan that deletes them. Unedited, the plain plan
     * deletes them and is a migration through them alone; with one edited, only the forced plan does.
     */
    @Test
    void anOlderReleasesCommandFilesAreCommandFiles() throws IOException {
        Map<String, String[]> seeds = Map.of("kilocode-1131", new String[]{"1.13.1", "kilocode"},
                "qwen-160", new String[]{"1.6.0", "qwen"});
        int deletes = 0;
        for (var s : seeds.entrySet()) {
            Set<String> commands = listedCommandFiles(s.getValue()[0], s.getValue()[1]);
            for (String v : FixtureVersions.versionsWith("update-migration/" + s.getKey(), List.of("2.0.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1"))) {
                for (String name : List.of(s.getKey(), s.getKey() + "-edited")) {
                    Path dir = FixtureVersions.CLI.resolve(v).resolve("update-migration").resolve(name);
                    Plan plain = plan(dir.resolve("plan.json"), dir.resolve("plan.exit"));
                    Plan forced = plan(dir.resolve("plan-force.json"), dir.resolve("plan.exit"));
                    String id = v + "/" + name;
                    List<Change> plainDeletes = plain.changes().stream()
                            .filter(c -> c.action().equals("delete") && commands.contains(c.path())).toList();
                    List<Change> forcedDeletes = forced.changes().stream()
                            .filter(c -> c.action().equals("delete") && commands.contains(c.path())).toList();
                    assertEquals(6, forcedDeletes.size(), "sanity: the forced plan removes them all, " + id);
                    assertEquals(name.endsWith("-edited") ? 0 : 6, plainDeletes.size(),
                            "one edited file holds the plain plan's cleanup back, " + id);
                    for (Change c : forcedDeletes) assertEquals(Kind.COMMAND_FILE, UpdateMigration.kind(c), id + " " + c.path());
                    for (Change c : plain.changes()) {
                        if (UpdateMigration.kind(c) == Kind.COMMAND_FILE) {
                            assertTrue(commands.contains(c.path()), "only the listed files are command files: " + id + " " + c.path());
                        }
                    }
                    if (!plainDeletes.isEmpty()) {
                        Plan commandsOnly = new Plan(plain.changes().stream()
                                .filter(c -> UpdateMigration.kind(c) != Kind.REPLACED_COPY).toList(), plain.notes(), plain.failures());
                        assertTrue(UpdateMigration.isMigration(commandsOnly, v), "the command files alone migrate, " + id);
                    }
                    deletes += plainDeletes.size();
                }
            }
        }
        assertEquals(2 * 6 * FixtureVersions.versionsWith("update-migration/kilocode-1131").size(), deletes, "sanity: 2 tools x 6 files per release");
    }

    /** Every command file a captured 1.x release lists (1.3.0 to 1.17.0), renamed for each workflow, is a command path. */
    @Test
    void everyCaptured1xReleasesCommandFileIsACommandPath() throws IOException {
        List<String> missing = new ArrayList<>();
        Set<String> seen = new java.util.TreeSet<>();
        int listings = 0;
        try (Stream<Path> versions = Files.list(FixtureVersions.CLI)) {
            for (Path v : versions.sorted().toList()) {
                Path listing = v.resolve("explore/listing-commands.txt");
                if (!v.getFileName().toString().startsWith("1.") || !Files.isRegularFile(listing)) continue;
                listings++;
                for (String line : Files.readAllLines(listing)) {
                    String[] f = line.trim().split(" ", 3);
                    if (f.length < 3 || !f[1].equals("P") || f[2].endsWith("SKILL.md")) continue;
                    for (String id : Detector2x.COMMAND_IDS) {
                        String path = f[2].replace("explore", id);
                        seen.add(path);
                        if (!UpdateMigration.isCommandPath(path)) missing.add(v.getFileName() + ": " + path);
                    }
                }
            }
        }
        assertTrue(listings >= 15, "sanity: 1.x listings " + listings);
        assertTrue(seen.contains(".kilocode/workflows/opsx-apply.md") && seen.contains(".qwen/commands/opsx-apply.toml"),
                "sanity: the older Kilo Code and Qwen files are among them");
        assertEquals(List.of(), missing);
    }

    static Plan dryRun(String version, String name) throws IOException {
        Path dir = FixtureVersions.CLI.resolve(version).resolve("update-dry-run");
        return plan(dir.resolve(name + ".json"), dir.resolve(name + ".exit"));
    }

    @Test
    void everyCapturedCaseIsReadAsTheMigrationItIsOrIsNot() throws IOException {
        List<String> wrong = new ArrayList<>();
        for (var e : migrationPlans().entrySet()) {
            String version = e.getKey().substring(0, e.getKey().indexOf('/'));
            String name = e.getKey().substring(e.getKey().indexOf('/') + 1);
            assertTrue(MIGRATIONS.contains(name) || NOT_MIGRATIONS.contains(name), "unclassified case " + name);
            boolean expected = MIGRATIONS.contains(name);
            if (UpdateMigration.isMigration(e.getValue(), version) != expected) wrong.add(e.getKey());
            assertFalse(UpdateMigration.isMigration(e.getValue(), "1.17.0"), "a 1.x CLI never migrates: " + e.getKey());
            assertFalse(UpdateMigration.isMigration(e.getValue(), null), "an unknown CLI never migrates: " + e.getKey());
        }
        assertEquals(List.of(), wrong, "cases read the wrong way");
    }

    /** 1.6-era Antigravity moves to .agents on 2.x (a migration); on 1.17.0 the same shape is not the move to 2.x. */
    @Test
    void aFormerToolFolderMovesToTwoXOnlyOnATwoXCli() throws IOException {
        for (String v : RELEASES_2X) {
            assertTrue(UpdateMigration.isMigration(dryRun(v, "earlier-release"), v), v);
        }
        assertFalse(UpdateMigration.isMigration(dryRun("1.17.0", "earlier-release"), "1.17.0"));
    }

    /** A pre-skills project: the marker is added, but only 0.x `commands/openspec/*` files go, which are neither. */
    @Test
    void aPreSkillsProjectIsNotAMigration() throws IOException {
        for (String v : RELEASES_2X) {
            Plan p = dryRun(v, "legacy-unedited");
            assertTrue(p.changes().stream().anyMatch(c -> UpdateMigration.MARKER.equals(c.path())), "sanity " + v);
            assertFalse(UpdateMigration.isMigration(p, v), v);
        }
    }

    /** The replaced copies are every tool-folder skill delete, whatever tool value the release gave it. */
    @Test
    void cursorsCopiesAreReplacedCopiesUnderEitherToolTag() throws IOException {
        for (String v : RELEASES_2X) {
            Plan p = migrationPlans().get(v + "/unedited");
            List<Change> cursor = p.changes().stream()
                    .filter(c -> c.path().startsWith(".cursor/skills/") && c.action().equals("delete")).toList();
            assertEquals(6, cursor.size(), v);
            assertEquals(v.equals("2.0.0") ? Set.of("cursor") : Set.of("openspec"),
                    Set.copyOf(cursor.stream().map(Change::tool).toList()), "the capture's tags, " + v);
            cursor.forEach(c -> assertEquals(Kind.REPLACED_COPY, UpdateMigration.kind(c), v + " " + c.path()));
        }
    }

    @Test
    void nestedAndFlatCommandFoldersAreCommandFiles() throws IOException {
        for (String v : RELEASES_2X) {
            Plan p = migrationPlans().get(v + "/nested-commands");
            List<Change> commands = p.changes().stream().filter(c -> c.path().contains("/commands/")).toList();
            assertTrue(commands.stream().anyMatch(c -> c.path().equals(".gemini/commands/opsx/apply.toml")), v);
            assertTrue(commands.stream().anyMatch(c -> c.path().equals(".claude/commands/opsx/apply.md")), v);
            commands.forEach(c -> assertEquals(Kind.COMMAND_FILE, UpdateMigration.kind(c), v + " " + c.path()));
            Plan flat = migrationPlans().get(v + "/unedited");
            assertTrue(flat.changes().stream().filter(c -> c.path().startsWith(".cursor/commands/"))
                    .allMatch(c -> UpdateMigration.kind(c) == Kind.COMMAND_FILE), v);
        }
    }

    @Test
    void toolFolderLinksPointAtTheirSharedSkill() throws IOException {
        for (String v : RELEASES_2X) {
            List<Change> links = migrationPlans().get(v + "/unedited").changes().stream()
                    .filter(c -> UpdateMigration.kind(c) == Kind.LINK).toList();
            // 2.2 adds the router's link beside the six core workflow skills'.
            assertEquals(com.johnnyblabs.openspec.util.CliVersion.atLeast(v, "2.2.0") ? 7 : 6, links.size(), v);
            for (Change link : links) {
                assertTrue(link.path().startsWith(".claude/skills/openspec"), link.path());
                String skill = link.path().substring(".claude/skills/".length());
                assertEquals(".agents/skills/" + skill, UpdateMigration.linkTarget(link));
                assertEquals(link.path() + " → .agents/skills/" + skill, UpdatePreviewModel.linkRow(link));
            }
        }
    }

    /** CLI 2.2's router: its tool-folder link, added to a 2.1.1 project, is a link to the shared router. */
    @Test
    void theRouterLinkIsALinkToTheSharedRouter() throws IOException {
        List<Change> router = migrationPlans().get("2.2.0/router-from-2.1.1").changes().stream()
                .filter(c -> c.path().equals(".claude/skills/openspec")).toList();
        assertEquals(1, router.size(), "sanity: 2.2.0 adds the router's link");
        assertEquals(Kind.LINK, UpdateMigration.kind(router.get(0)));
        assertEquals(".agents/skills/openspec", UpdateMigration.linkTarget(router.get(0)));
        assertTrue(UpdateMigration.inSkillFolder(".agents/skills/openspec/references/answers.md"));
        assertFalse(UpdateMigration.inSkillFolder(".claude/skills/openspec.md"), "a file named like the router is not in it");
        assertFalse(UpdateMigration.inSkillFolder(".claude/skills/openspecx/SKILL.md"));
    }

    @Test
    void theSharedFolderAndTheHomeFolderAreNotToolChanges() throws IOException {
        for (Change c : migrationPlans().get("2.1.1/unedited").changes()) {
            if (c.outsideProject()) {
                assertEquals(Kind.OTHER, UpdateMigration.kind(c), c.path());
            } else if (c.path().startsWith(".agents/skills/")) {
                assertEquals(Kind.SHARED, UpdateMigration.kind(c), c.path());
            }
        }
    }

    /** Every 1.x command file in the captured 1.17.0 detection layouts is one of the derived command paths. */
    @Test
    void everyCapturedCommandFileIsADerivedCommandPath() throws IOException {
        Pattern opsx = Pattern.compile("(^|/)opsx[-/]");
        List<String> missing = new ArrayList<>();
        int seen = 0;
        try (Stream<Path> cases = Files.list(FixtureVersions.CLI.resolve("1.17.0").resolve("detect"))) {
            for (Path c : cases.filter(Files::isDirectory).toList()) {
                Path layout = c.resolve("layout.json");
                if (!Files.exists(layout)) continue;
                JsonObject project = JsonParser.parseString(Files.readString(layout)).getAsJsonObject()
                        .getAsJsonObject("project");
                for (String path : project.keySet()) {
                    if (!opsx.matcher(path).find()) continue;
                    seen++;
                    if (!UpdateMigration.isCommandPath(path)) missing.add(c.getFileName() + ": " + path);
                }
            }
        }
        assertTrue(seen > 30, "sanity: command files seen " + seen);
        assertEquals(List.of(), missing);
    }

    /** A plan whose only 1.x leftovers are command files (the copies already gone) still moves to 2.x. */
    @Test
    void commandFilesAloneMakeAMigration() throws IOException {
        Plan full = migrationPlans().get("2.1.1/unedited");
        Plan commandsOnly = new Plan(full.changes().stream()
                .filter(c -> UpdateMigration.kind(c) != Kind.REPLACED_COPY).toList(), full.notes(), full.failures());
        assertTrue(commandsOnly.changes().stream().anyMatch(c -> UpdateMigration.kind(c) == Kind.COMMAND_FILE), "sanity");
        assertTrue(UpdateMigration.isMigration(commandsOnly, "2.1.1"));
        Plan neither = new Plan(commandsOnly.changes().stream()
                .filter(c -> UpdateMigration.kind(c) != Kind.COMMAND_FILE).toList(), full.notes(), full.failures());
        assertFalse(UpdateMigration.isMigration(neither, "2.1.1"), "the marker alone is not a migration");
    }

    @org.junit.jupiter.api.io.TempDir
    Path tmp;

    /** The text a captured case's {@code before.json} holds at {@code path}. */
    private static String capturedText(String version, String name, String path) throws IOException {
        Path dir = FixtureVersions.CLI.resolve(version).resolve("update-migration");
        JsonObject before = JsonParser.parseString(Files.readString(dir.resolve(name).resolve("before.json")))
                .getAsJsonObject().getAsJsonObject("project");
        assertTrue(before.has(path), version + "/" + name + " has " + path);
        JsonObject texts = JsonParser.parseString(Files.readString(dir.resolve("texts.json"))).getAsJsonObject();
        return texts.get(before.get(path).getAsString().substring(1)).getAsString();
    }

    /** Whether a plan updating the shared {@code SKILL.md} at {@code path}, holding {@code text}, puts it at risk. */
    private boolean sharedAtRisk(String path, String text) throws IOException {
        Path project = Files.createTempDirectory(tmp, "p");
        Path file = project.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
        Plan plan = new Plan(List.of(new Change(path, "update", "openspec")), List.of(), List.of());
        return !UpdateMigration.atRiskFiles(project, plan).isEmpty();
    }

    private static final String EXPLORE = ".agents/skills/openspec-explore/SKILL.md";

    @Test
    void aSharedSkillUpstreamReleasedIsNotAtRisk() throws IOException {
        String text = capturedText("2.2.0", "shared-folder", ".agents/skills/openspec-propose/SKILL.md");
        assertTrue(ReleasedSkillFingerprints.isReleased(text), "sanity: 1.17.0's unedited copy");
        assertFalse(sharedAtRisk(".agents/skills/openspec-propose/SKILL.md", text));
    }

    @Test
    void aSharedSkillA2xReleaseWroteIsNotAtRisk() throws IOException {
        String path = ".agents/skills/openspec-archive-change/SKILL.md";
        String text = capturedText("2.2.0", "shared-2x-unedited-from-2.1.0", path);
        assertFalse(ReleasedSkillFingerprints.isReleased(text), "sanity: upstream's set doesn't hold 2.1.0's text");
        assertFalse(sharedAtRisk(path, text));
    }

    @Test
    void anEdited2xSharedSkillIsAtRisk() throws IOException {
        assertTrue(sharedAtRisk(EXPLORE, capturedText("2.2.0", "shared-2x-edited-from-2.1.1", EXPLORE)));
        assertTrue(sharedAtRisk(EXPLORE, capturedText("2.2.0", "shared-2x-edited-from-2.0.0", EXPLORE)));
    }

    @Test
    void aSharedSkillOfTheUsersOwnIsAtRisk() throws IOException {
        assertTrue(sharedAtRisk(EXPLORE, capturedText("2.2.0", "shared-own-skill", EXPLORE)));
    }

    @Test
    void anEdited1xSharedSkillIsAtRisk() throws IOException {
        assertTrue(sharedAtRisk(EXPLORE, capturedText("2.2.0", "shared-folder", EXPLORE)));
    }

    @Test
    void theRoutersSkillIsAtRiskOnlyWhenEdited() throws IOException {
        String router = ".agents/skills/openspec/SKILL.md";
        assertFalse(sharedAtRisk(router, capturedText("2.2.0", "router-unedited", router)));
        assertTrue(sharedAtRisk(router, capturedText("2.2.0", "router-skill-edited", router)));
    }

    /**
     * Front matter is compared as the CLI's parser reads it (YAML 1.2): {@code on} is text, so a skill whose front
     * matter says {@code on} differs from one that says {@code true}, which YAML 1.1 would read as the same.
     */
    @Test
    void frontMatterBooleanWordsAreText() {
        assertFalse(UpdateMigration.sameSkill("---\nname: x\nflag: on\n---\nBody.\n", "---\nname: x\nflag: true\n---\nBody.\n"));
        assertTrue(UpdateMigration.sameSkill("---\nname: x\nflag: on\n---\nBody.\n", "---\nflag: on\nname: x\n---\nBody.\n"));
    }
}
