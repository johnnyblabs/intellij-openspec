package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.CliFixtureSuite;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.util.FixtureLayout;
import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.util.UpdatePlanParser.Plan;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link UpdateMigration#atRiskFiles} against what the real CLIs did. Each capture records the project before and after
 * the applied update; the expected answer is worked out from those, not typed in: the files the case's seed made the
 * user's own that the update then removed or changed. On 2.0.0, which keeps them, that is nothing.
 */
@CliFixtureSuite
class UpdateMigrationAtRiskContractTest {

    /** What each case's seed made the user's own (see the capture script). */
    static final Map<String, Set<String>> SEEDED = Map.ofEntries(
            // kilocode-1131-edited and qwen-160-edited aren't here: their edited command files sit outside a skill
            // folder, and the plain plan holds them back (the consented cleanup handles them).
            Map.entry("former-root-link-edited", Set.of(".agents/skills/openspec-explore/SKILL.md")),
            Map.entry("edited", Set.of(".claude/skills/openspec-explore/SKILL.md", ".cursor/skills/openspec-explore/SKILL.md")),
            Map.entry("after-2.0.0-kept", Set.of(".claude/skills/openspec-explore/SKILL.md",
                    ".cursor/skills/openspec-explore/SKILL.md")),
            Map.entry("notes-beside-skill", Set.of(".claude/skills/openspec-explore/notes.md",
                    ".cursor/skills/openspec-explore/notes.md")),
            Map.entry("shared-folder", Set.of(".agents/skills/openspec-explore/SKILL.md")),
            Map.entry("eve-edited", Set.of("agent/skills/openspec-explore/SKILL.md")),
            Map.entry("shared-own-skill", Set.of(".agents/skills/openspec-explore/SKILL.md")),
            Map.entry("router-reference-edited", Set.of(".agents/skills/openspec/references/answers.md")),
            Map.entry("router-copy-edited", Set.of("agent/skills/openspec/references/answers.md")),
            Map.entry("router-skill-edited", Set.of(".agents/skills/openspec/SKILL.md")),
            Map.entry("shared-2x-edited", Set.of(".agents/skills/openspec-explore/SKILL.md")),
            Map.entry("shared-2x-edited-from-2.0.0", Set.of(".agents/skills/openspec-explore/SKILL.md")),
            Map.entry("shared-2x-edited-from-2.1.1", Set.of(".agents/skills/openspec-explore/SKILL.md")),
            Map.entry("shared-2x-edited-from-2.2.0", Set.of(".agents/skills/openspec-explore/SKILL.md")),
            Map.entry("router-dropped-reference-edited-from-2.2.0",
                    Set.of(".agents/skills/openspec/references/without-skills.md")),
            Map.entry("shared-2x-edited-from-2.3.0", Set.of(".agents/skills/openspec-explore/SKILL.md")),
            Map.entry("router-reference-edited-from-2.3.0", Set.of(".agents/skills/openspec/references/answers.md")),
            Map.entry("router-skill-edited-from-2.3.0", Set.of(".agents/skills/openspec/SKILL.md")),
            Map.entry("shared-2x-edited-from-2.4.0", Set.of(".agents/skills/openspec-explore/SKILL.md")));

    /**
     * The unedited 2.x cases, by release, and the shared skills each plan updates though nobody edited them: an older
     * release's text the release under test renders differently. They are the negatives of the 2.x set, so they must
     * plan something. 2.3.0 rewrites every skill, so every older release's text is planned there.
     */
    /** The cases with files at risk, by release: a row per captured 2.x release. */
    static final Map<String, Integer> WITH_RISK = Map.of("2.0.0", 3, "2.1.0", 7, "2.1.1", 10, "2.2.0", 14, "2.3.0", 15,
            "2.4.0", 17, "2.4.1", 18);

    /** The router reference files checked, by release from 2.2.0. */
    static final Map<String, Integer> ROUTER_REFERENCES = Map.of("2.2.0", 9, "2.3.0", 12, "2.4.0", 18, "2.4.1", 23);

    static final Map<String, Set<String>> UNEDITED_2X_PLANNED;
    static {
        Set<String> custom = skills("openspec-explore", "openspec-propose");
        Set<String> core = skills("openspec-apply-change", "openspec-archive-change", "openspec-explore",
                "openspec-propose", "openspec-sync-specs", "openspec-update-change");
        Set<String> coreAndRouter = new TreeSet<>(core);
        coreAndRouter.add(".agents/skills/openspec/SKILL.md");
        Map<String, Set<String>> planned = new java.util.TreeMap<>(Map.ofEntries(
                Map.entry("2.1.0/shared-2x-unedited-from-2.0.0-custom", custom),
                Map.entry("2.1.1/shared-2x-unedited-from-2.0.0-custom", custom),
                Map.entry("2.2.0/shared-2x-unedited-from-2.0.0-custom", custom),
                Map.entry("2.1.1/shared-2x-unedited-from-2.1.0", skills("openspec-archive-change")),
                Map.entry("2.2.0/shared-2x-unedited-from-2.1.0", skills("openspec-archive-change"))));
        // From 2.3.0, whose lifecycle checkpoints rewrote every core text, each release plans the same updates.
        for (String v : FixtureVersions.atLeast(UpdateMigrationTest.RELEASES_2X, "2.3.0")) {
            planned.put(v + "/shared-2x-unedited-from-2.0.0-custom", custom);
            planned.put(v + "/shared-2x-unedited-from-2.1.0", core);
            planned.put(v + "/router-from-2.2.0", coreAndRouter);
        }
        // From 2.4.0 a 2.3.0 project's texts are rewritten too: every core skill and the router.
        for (String v : FixtureVersions.atLeast(UpdateMigrationTest.RELEASES_2X, "2.4.0")) {
            planned.put(v + "/router-from-2.3.0", coreAndRouter);
            planned.put(v + "/router-from-2.3.0-scope-recorded", coreAndRouter);
        }
        // From 2.4.1 a 2.4.0 project's explore skill and router are rewritten.
        for (String v : FixtureVersions.atLeast(UpdateMigrationTest.RELEASES_2X, "2.4.1")) {
            planned.put(v + "/router-from-2.4.0", skillsAndRouter("openspec-explore"));
        }
        UNEDITED_2X_PLANNED = java.util.Collections.unmodifiableMap(planned);
    }

    private static Set<String> skillsAndRouter(String... names) {
        Set<String> all = new TreeSet<>(skills(names));
        all.add(".agents/skills/openspec/SKILL.md");
        return all;
    }

    private static Set<String> skills(String... names) {
        Set<String> out = new TreeSet<>();
        for (String n : names) out.add(".agents/skills/" + n + "/SKILL.md");
        return out;
    }

    /**
     * The known false warning (design Risks): 1.17 writes a narrow profile's skills in text the released-file set
     * doesn't hold, so OpenSpec can't confirm them. Only the skills that refer to other workflows differ. This entry
     * pins the plugin's current answer, not the user's intent: the files are unedited.
     */
    static final Set<String> NARROW_PROFILE_UNCONFIRMED = Set.of(".claude/skills/openspec-apply-change/SKILL.md");

    @TempDir
    Path tmp;

    record Case(String version, String name, Path dir) {
        String id() {
            return version + "/" + name;
        }
    }

    static List<Case> cases() throws IOException {
        List<Case> all = new java.util.ArrayList<>();
        for (String v : UpdateMigrationTest.RELEASES_2X) {
            try (Stream<Path> dirs = Files.list(FixtureVersions.CLI.resolve(v).resolve("update-migration"))) {
                dirs.filter(Files::isDirectory).sorted().forEach(d -> all.add(new Case(v, d.getFileName().toString(), d)));
            }
        }
        return all;
    }

    static JsonObject json(Path p) throws IOException {
        return JsonParser.parseString(Files.readString(p)).getAsJsonObject();
    }

    /** The files of {@code before} that are gone from, or changed in, {@code after} (by their stored text key). */
    static Set<String> removedOrChanged(JsonObject before, JsonObject after) {
        JsonObject b = before.getAsJsonObject("project");
        JsonObject a = after.getAsJsonObject("project");
        return b.keySet().stream().filter(k -> !a.has(k) || !a.get(k).equals(b.get(k)))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    Set<String> atRisk(Case c) throws IOException {
        Path project = tmp.resolve(c.id().replace('/', '_')).resolve("project");
        Path home = project.resolveSibling("home");
        JsonObject texts = json(c.dir().getParent().resolve("texts.json"));
        FixtureLayout.materialize(json(c.dir().resolve("before.json")), project, home,
                FixtureLayout.LinkMode.SYMLINK_OR_COPY, texts);
        Plan plan = UpdateMigrationTest.plan(c.dir().resolve("plan.json"), c.dir().resolve("plan.exit"));
        return UpdateMigration.atRiskFiles(project, plan).stream().map(UpdateMigration.AtRisk::path)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    @Test
    void theFilesAtRiskAreTheUsersOwnFilesTheUpdateRemovedOrChanged() throws IOException {
        List<String> wrong = new java.util.ArrayList<>();
        Map<String, Integer> withRisk = new java.util.TreeMap<>();
        for (Case c : cases()) {
            Set<String> lost = removedOrChanged(json(c.dir().resolve("before.json")), json(c.dir().resolve("after.json")));
            Set<String> expected = new TreeSet<>(SEEDED.getOrDefault(c.name(), Set.of()));
            if (c.name().equals("narrow-profile")) expected.addAll(NARROW_PROFILE_UNCONFIRMED);
            expected.retainAll(lost);
            Set<String> actual = atRisk(c);
            if (!actual.equals(expected)) wrong.add(c.id() + ": expected " + expected + ", got " + actual);
            if (!expected.isEmpty()) withRisk.merge(c.id().substring(0, c.id().indexOf('/')), 1, Integer::sum);
        }
        assertEquals(WITH_RISK, withRisk, "sanity: cases with files at risk per release, exact so a lost case fails");
        assertEquals(List.of(), wrong, String.join("\n", wrong));
    }

    /** The unedited 2.x negatives can't pass empty: each plan updates the shared skills an older release wrote. */
    @Test
    void theUnedited2xCasesPlanTheOlderReleasesSkills() throws IOException {
        int checked = 0;
        for (Case c : cases()) {
            Set<String> planned = UNEDITED_2X_PLANNED.get(c.id());
            if (planned == null) continue;
            Plan plan = UpdateMigrationTest.plan(c.dir().resolve("plan.json"), c.dir().resolve("plan.exit"));
            Set<String> updated = plan.changes().stream().filter(ch -> ch.action().equals("update"))
                    .map(com.johnnyblabs.openspec.util.UpdatePlanParser.Change::path)
                    .filter(p -> p.startsWith(".agents/skills/") && p.endsWith("/SKILL.md"))
                    .collect(Collectors.toCollection(TreeSet::new));
            assertEquals(planned, updated, c.id());
            assertEquals(Set.of(), atRisk(c), c.id() + ": unedited, so nothing at risk");
            checked++;
        }
        assertEquals(UNEDITED_2X_PLANNED.size(), checked, "every listed negative was captured and checked");
        Set<String> captured = cases().stream().map(Case::id).filter(id -> id.endsWith("/shared-2x-unedited-from-2.0.0-custom")
                || id.endsWith("/shared-2x-unedited-from-2.1.0") || id.endsWith("/router-from-2.2.0")
                || id.endsWith("/router-from-2.3.0") || id.endsWith("/router-from-2.3.0-scope-recorded")
                || id.endsWith("/router-from-2.4.0")).collect(Collectors.toSet());
        assertEquals(new TreeSet<>(captured), new TreeSet<>(UNEDITED_2X_PLANNED.keySet()), "add a row for each captured negative");
    }

    /**
     * A 2.3.0 project whose interactive update saved {@code skillsScope: project} keeps its skills in the project under 2.4:
     * a terminal run wouldn't ask, and 2.4.1 plans no machine-wide skills. The same project without the saved choice is
     * asked, and on 2.4.1 has a machine-wide group. Either way nothing of the project's is at risk.
     */
    @Test
    void aSavedProjectScopeFromAnOlderReleaseIsNotAskedAgain() throws IOException {
        int checked = 0;
        for (String v : FixtureVersions.atLeast(UpdateMigrationTest.RELEASES_2X, "2.4.0")) {
            Case saved = byId(v + "/router-from-2.3.0-scope-recorded");
            Case asked = byId(v + "/router-from-2.3.0");
            Plan savedPlan = UpdateMigrationTest.plan(saved.dir().resolve("plan.json"), saved.dir().resolve("plan.exit"));
            Plan askedPlan = UpdateMigrationTest.plan(asked.dir().resolve("plan.json"), asked.dir().resolve("plan.exit"));
            assertFalse(savedPlan.asks(), saved.id());
            assertNull(savedPlan.globalSkills(), saved.id());
            assertTrue(askedPlan.asks(), asked.id());
            assertEquals(com.johnnyblabs.openspec.util.CliVersion.atLeast(v, "2.4.1"), askedPlan.globalSkills() != null, asked.id());
            assertEquals(Set.of(), atRisk(saved), saved.id());
            checked++;
        }
        assertEquals(FixtureVersions.atLeast(UpdateMigrationTest.RELEASES_2X, "2.4.0").size(), checked, "sanity: releases checked");
        assertTrue(checked >= 2, "2.4.0 and 2.4.1 at least");
    }

    /** 2.0.0 keeps edited copies and leaves them out of its plan: nothing to warn about, though the files are edited. */
    @Test
    void twoZeroZeroKeepsTheEditedCopiesSoNothingIsAtRisk() throws IOException {
        Case edited = cases().stream().filter(c -> c.id().equals("2.0.0/edited")).findFirst().orElseThrow();
        assertEquals(Set.of(), atRisk(edited));
        assertEquals(Set.of(), SEEDED.get("edited").stream()
                .filter(removedOrChanged(json(edited.dir().resolve("before.json")),
                        json(edited.dir().resolve("after.json")))::contains)
                .collect(Collectors.toSet()), "sanity: 2.0.0 kept both copies");
    }

    /** The precondition the released check rests on: every copy an untouched 1.17.0 init wrote is a released file. */
    @Test
    void everyUneditedSeedSkillIsReleased() throws IOException {
        int checked = 0;
        for (Case c : cases()) {
            if (!c.name().equals("unedited")) continue;
            JsonObject before = json(c.dir().resolve("before.json")).getAsJsonObject("project");
            JsonObject texts = json(c.dir().getParent().resolve("texts.json"));
            for (String path : before.keySet()) {
                if (!path.endsWith("/SKILL.md")) continue;
                String text = texts.get(before.get(path).getAsString().substring(1)).getAsString();
                assertTrue(ReleasedSkillFingerprints.isReleased(text), c.id() + " " + path);
                checked++;
            }
        }
        assertTrue(checked >= 36, "sanity: skills checked " + checked);
    }

    /** Eve's unedited copies, refreshed in place by 2.1.1, differ from the shared copy only by upstream's rewrite. */
    @Test
    void anUneditedEveCopyIsNotAtRiskThoughItIsRewritten() throws IOException {
        Case eve = cases().stream().filter(c -> c.id().equals("2.1.1/eve-from-2.1.0")).findFirst().orElseThrow();
        Plan plan = UpdateMigrationTest.plan(eve.dir().resolve("plan.json"), eve.dir().resolve("plan.exit"));
        assertTrue(plan.changes().stream().anyMatch(ch -> ch.tool().equals("eve") && ch.action().equals("update")),
                "sanity: the plan rewrites an Eve copy");
        assertEquals(Set.of(), atRisk(eve));
    }

    /** CLI 2.2's router: an edited reference, in the shared folder or a tool's own copy, is overwritten and named. */
    @Test
    void anEditedRouterReferenceIsAtRisk() throws IOException {
        for (String name : List.of("router-reference-edited", "router-copy-edited")) {
            Case c = cases().stream().filter(x -> x.id().equals("2.2.0/" + name)).findFirst().orElseThrow();
            assertEquals(SEEDED.get(name), atRisk(c), c.id());
        }
    }

    /** The router as a release wrote it, or added to an older project, is never at risk. */
    @Test
    void anUneditedOrNewRouterIsNotAtRisk() throws IOException {
        // Every release from 2.2.0 (the router's): unedited, added to a 2.1.1 project, (2.3.0 on) a 2.2.0 one, (2.4.0 on) a 2.3.0 one, (2.4.1 on) a 2.4.0 one.
        int checked = 0;
        for (Case c : routerCases(Set.of("router-unedited", "router-from-2.1.1", "router-from-2.2.0", "router-from-2.3.0",
                "router-from-2.3.0-scope-recorded", "router-from-2.4.0"))) {
            assertEquals(Set.of(), atRisk(c), c.id());
            checked++;
        }
        assertEquals(2 * routerReleases("2.2.0").size() + routerReleases("2.3.0").size() + 2 * routerReleases("2.4.0").size()
                + routerReleases("2.4.1").size(),
                checked, "sanity: cases checked");
    }

    /**
     * From 2.3.0 the router has no {@code references/without-skills.md}, so updating a 2.2.0 project deletes it,
     * edited or not, with no note. The file as 2.2.0 wrote it is not at risk; an edited one is, as a delete.
     */
    @Test
    void theDroppedRouterReferenceIsAtRiskOnlyWhenEdited() throws IOException {
        String dropped = ".agents/skills/openspec/references/without-skills.md";
        // Every release from 2.3.0, the first without the file, updating a 2.2.0 project.
        for (String v : routerReleases("2.3.0")) {
            for (String name : List.of("router-from-2.2.0", "router-dropped-reference-edited-from-2.2.0")) {
                Case c = byId(v + "/" + name);
                Plan plan = UpdateMigrationTest.plan(c.dir().resolve("plan.json"), c.dir().resolve("plan.exit"));
                assertTrue(plan.changes().stream().anyMatch(ch -> ch.path().equals(dropped) && ch.action().equals("delete")),
                        "sanity: " + c.id() + " deletes the dropped reference");
            }
            Case unedited = byId(v + "/router-from-2.2.0");
            Case edited = byId(v + "/router-dropped-reference-edited-from-2.2.0");
            assertEquals(List.of(), riskOf(unedited), unedited.id());
            assertEquals(List.of(new UpdateMigration.AtRisk(dropped, "delete")), riskOf(edited), edited.id());
        }
    }

    /** The captured releases from {@code floor}, the release a router case arrived in. */
    private static List<String> routerReleases(String floor) {
        return FixtureVersions.atLeast(UpdateMigrationTest.RELEASES_2X, floor);
    }

    /** The captured cases named in {@code names} on every release from 2.2.0. */
    private static List<Case> routerCases(Set<String> names) throws IOException {
        Set<String> from = new java.util.HashSet<>(routerReleases("2.2.0"));
        return cases().stream().filter(c -> from.contains(c.id().substring(0, c.id().indexOf('/')))
                && names.contains(c.id().substring(c.id().indexOf('/') + 1))).toList();
    }

    private static Case byId(String id) throws IOException {
        return cases().stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow(() -> new AssertionError("no case " + id));
    }

    private List<UpdateMigration.AtRisk> riskOf(Case c) throws IOException {
        Path project = tmp.resolve("risk_" + c.id().replace('/', '_')).resolve("project");
        Path home = project.resolveSibling("home");
        FixtureLayout.materialize(json(c.dir().resolve("before.json")), project, home,
                FixtureLayout.LinkMode.SYMLINK_OR_COPY, json(c.dir().getParent().resolve("texts.json")));
        Plan plan = UpdateMigrationTest.plan(c.dir().resolve("plan.json"), c.dir().resolve("plan.exit"));
        return UpdateMigration.atRiskFiles(project, plan);
    }

    /**
     * The shipped router-reference fingerprints hold every reference file each release from 2.2.0 wrote, in the shared folder
     * and in an Eve copy, and not an edited one. Without them an emptied profile, whose update deletes the router, would warn
     * about its untouched references.
     */
    @Test
    void everyRouterReferenceAReleaseWroteIsKnownAndAnEditedOneIsNot() throws IOException {
        Map<String, Integer> checked = new java.util.TreeMap<>();
        for (Case c : routerCases(Set.of("router-unedited", "router-copy-edited", "router-from-2.2.0",
                "router-dropped-reference-edited-from-2.2.0", "router-from-2.3.0", "router-reference-edited-from-2.3.0",
                "router-skill-edited-from-2.3.0", "router-from-2.4.0"))) {
            String name = c.id().substring(c.id().indexOf('/') + 1);
            JsonObject before = json(c.dir().resolve("before.json")).getAsJsonObject("project");
            JsonObject texts = json(c.dir().getParent().resolve("texts.json"));
            for (String path : before.keySet()) {
                if (!path.contains("/skills/openspec/references/")) continue;
                String text = texts.get(before.get(path).getAsString().substring(1)).getAsString();
                boolean edited = SEEDED.getOrDefault(name, Set.of()).contains(path);
                assertEquals(!edited, ReleasedSkillFingerprints.isReleasedRouterReference(text), c.id() + " " + path);
                checked.merge(c.id().substring(0, c.id().indexOf('/')), 1, Integer::sum);
            }
        }
        assertEquals(ROUTER_REFERENCES, checked, "sanity: router references checked per release, exact so a lost case fails");
    }

    @Test
    void anUnreadableFileIsAtRisk() throws IOException {
        Path project = tmp.resolve("unreadable");
        Path skill = project.resolve(".claude/skills/openspec-explore/SKILL.md");
        Files.createDirectories(skill);  // a folder where the file should be: reading it fails
        var plan = new Plan(List.of(new com.johnnyblabs.openspec.util.UpdatePlanParser.Change(
                ".claude/skills/openspec-explore/SKILL.md", "delete", "claude")), List.of(), List.of());
        assertEquals(List.of(new UpdateMigration.AtRisk(".claude/skills/openspec-explore/SKILL.md", "delete")),
                UpdateMigration.atRiskFiles(project, plan));
    }
}
