package com.johnnyblabs.openspec.services;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.services.AiToolDetectionService.ToolStatus;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Replays {@code init-records/<case>} (scripts/capture-skills-scope.py, CLI 2.4.0 and 2.4.1): when {@code init} records
 * {@code skillsScope: project} in the project's config and what it prints, and where a plain {@code init} installs
 * when the config already records it. Each case's project is rebuilt from its captured config and folders, and the
 * plugin's predictions are checked against what the CLI did.
 */
@CliFixtureSuite
class InitRecordsContractTest {

    private static final List<String> RELEASES = List.of("2.4.0", "2.4.1");
    private static final Set<String> CONFIGS = Set.of("config.yaml", "config.yml");

    record Case(String version, String name, Path dir, List<String> args, Map<String, String> env, List<String> setup,
                List<String> folders) {
        boolean choosesProject() {
            return args.contains("--scope") && args.get(args.indexOf("--scope") + 1).equals("project");
        }

        boolean setsUpTools() {
            return !args.get(args.indexOf("--tools") + 1).equals("none");
        }

        String read(String file) throws IOException {
            Path p = dir.resolve(file);
            return Files.isRegularFile(p) ? Files.readString(p) : null;
        }

        String stdout() throws IOException {
            return read("init.stdout");
        }

        /** Whether the run wrote the config: one changed, or one created that records the choice. */
        boolean recorded() throws IOException {
            for (String config : CONFIGS) {
                String after = read("after-" + config);
                if (after != null && !after.equals(read("before-" + config)) && after.contains("skillsScope")) return true;
            }
            return false;
        }

        /** The project as it was before the run: its configs, its folders, a read-only config. */
        Path rebuild(Path root) throws IOException {
            Path openspec = root.resolve("openspec");
            if (!setup.contains("under-pointer")) Files.createDirectories(openspec);
            for (String config : CONFIGS) {
                String before = read("before-" + config);
                if (before == null) continue;
                if (setup.contains("outside-link")) {
                    Path outside = Files.writeString(root.resolveSibling("outside.yaml"), before);
                    Files.createSymbolicLink(openspec.resolve(config), outside);
                } else {
                    Files.writeString(openspec.resolve(config), before);
                }
            }
            if (setup.contains("under-pointer")) {
                Files.createDirectories(root.resolveSibling("openspec"));
                Files.writeString(root.resolveSibling("openspec/config.yaml"), "schema: spec-driven\nstore: demo\n");
                if (setup.contains("around-specs")) Files.createDirectories(root.resolveSibling("openspec/specs"));
                Files.createDirectories(root);
            }
            for (String folder : folders) Files.createDirectories(openspec.resolve(folder));
            if (setup.contains("read-only")) {
                assertTrue(openspec.resolve("config.yaml").toFile().setWritable(false), "read-only config");
                // A superuser (some CI containers) can write it anyway, where the CLI would save.
                org.junit.jupiter.api.Assumptions.assumeFalse(Files.isWritable(openspec.resolve("config.yaml")),
                        "the config stays writable for this user");
            }
            return root;
        }

        /** Whether the init put OpenSpec skills into the project (else the machine), from its captured layout. */
        boolean installedIntoProject() throws IOException {
            Map<String, Map<String, Object>> layout = new Gson().fromJson(read("layout.json"),
                    new TypeToken<Map<String, Map<String, Object>>>() { }.getType());
            return layout.get("project").keySet().stream().anyMatch(k -> k.contains("skills/openspec-"));
        }
    }

    static List<Case> cases() throws IOException {
        List<Case> out = new ArrayList<>();
        Gson gson = new Gson();
        for (String v : FixtureVersions.versionsWith("init-records/cases.txt", RELEASES)) {
            Path root = FixtureVersions.CLI.resolve(v).resolve("init-records");
            for (String name : Files.readAllLines(root.resolve("cases.txt"))) {
                if (name.isBlank()) continue;
                Map<String, Object> args = gson.fromJson(Files.readString(root.resolve(name).resolve("args.json")),
                        new TypeToken<Map<String, Object>>() { }.getType());
                @SuppressWarnings("unchecked") List<String> argv = (List<String>) args.get("args");
                @SuppressWarnings("unchecked") Map<String, String> env = (Map<String, String>) args.get("env");
                @SuppressWarnings("unchecked") List<String> setup = (List<String>) args.get("setup");
                @SuppressWarnings("unchecked") List<String> folders = (List<String>) args.get("folders");
                out.add(new Case(v, name, root.resolve(name), argv, env, setup, folders));
            }
        }
        return out;
    }

    static Stream<Arguments> all() throws IOException {
        return cases().stream().map(c -> Arguments.of(c.version() + " " + c.name(), c));
    }

    /** The cases {@link #installPredictsTheSave} checks: Install's command, in a project the rebuild can recreate. */
    static boolean installCase(Case c) {
        return c.choosesProject() && c.setsUpTools() && !c.setup().contains("home") && !c.setup().contains("machine");
    }

    /** The cases {@link #onlyTheFlagRecords} checks: every run without {@code --scope project} and a tool. */
    static boolean unflaggedCase(Case c) {
        return !(c.choosesProject() && c.setsUpTools());
    }

    /** The cases {@link #aRecordedChoiceIsFollowedFrom241} checks: a plain init against a recorded choice. */
    static boolean followCase(Case c) {
        return c.name().startsWith("saved-") && !c.setup().contains("home");
    }

    /**
     * Each check covers exactly the cases it names, on each release, so a re-capture that changes a case's arguments
     * can't drop it from a check that would then pass on nothing.
     */
    @org.junit.jupiter.api.Test
    void eachCheckCoversItsCases() throws IOException {
        for (String v : RELEASES) {
            List<Case> mine = cases().stream().filter(c -> c.version().equals(v)).toList();
            assertEquals(Set.of("scope-project", "tools-all", "comments", "already", "alias-project", "anchored-project",
                            "anchor-global", "value-global", "value-team", "config-yml", "both-yaml-yml", "read-only",
                            "list-root", "nested-key", "value-capitalised", "value-quoted", "anchored-list",
                            "duplicate-key", "bom", "outside-link", "under-pointer", "under-pointer+specs", "store-pointer", "store-pointer+specs"),
                    names(mine, InitRecordsContractTest::installCase), v);
            assertEquals(Set.of("tools-none", "no-scope", "env-project", "env-project+machine-skills",
                            "saved-project+machine-skills", "saved-project+env-global", "saved-project+global-config",
                            "saved-yml+machine-skills", "saved-project+home"),
                    names(mine, InitRecordsContractTest::unflaggedCase), v);
            assertEquals(Set.of("saved-project+machine-skills", "saved-project+env-global", "saved-project+global-config",
                    "saved-yml+machine-skills"), names(mine, InitRecordsContractTest::followCase), v);
        }
    }

    private static Set<String> names(List<Case> cases, java.util.function.Predicate<Case> check) {
        return cases.stream().filter(check).map(Case::name).collect(java.util.stream.Collectors.toSet());
    }

    /** Guards the set: every case on each release, so a capture that loses one fails here. */
    @org.junit.jupiter.api.Test
    void everyCaseIsCapturedOnEachRelease() throws IOException {
        Map<String, List<String>> byRelease = new java.util.TreeMap<>();
        for (Case c : cases()) byRelease.computeIfAbsent(c.version(), k -> new ArrayList<>()).add(c.name());
        assertEquals(RELEASES, List.copyOf(byRelease.keySet()));
        assertEquals(byRelease.get("2.4.0"), byRelease.get("2.4.1"));
        assertTrue(byRelease.get("2.4.1").size() >= 20, byRelease.toString());
    }

    /**
     * Install's prediction ({@link RecordedSkillsScope#installSaves}) is the CLI's: for a run that chooses the project
     * scope with a tool, it names a file exactly when the CLI saved, and the file the CLI told the user to commit.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("all")
    void installPredictsTheSave(String label, Case c, @TempDir Path tmp) throws IOException {
        if (!installCase(c)) return;
        Path base = c.rebuild(tmp.resolve("project"));
        try {
            String predicted = RecordedSkillsScope.installSaves(base, c.version());
            var report = InitScopeReport.from(c.stdout());
            assertEquals(c.recorded(), predicted != null, label + ": predicted " + predicted);
            if (predicted != null) {
                assertNotNull(report, label);
                assertTrue(report.saved(), label);
                assertEquals(report.file(), predicted, label);
            }
        } finally {
            base.resolve("openspec/config.yaml").toFile().setWritable(true);
        }
    }

    /**
     * The line the plugin shows is the line the CLI printed: a save on 2.4.1, a refusal or a skip as a warning, and
     * nothing on 2.4.0 or for a run that records nothing.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("all")
    void theReportIsTheCliLine(String label, Case c) throws IOException {
        var report = InitScopeReport.from(c.stdout());
        String out = c.stdout();
        boolean printed = out.contains("skillsScope") || out.contains("Skipped saving the skills choice");
        assertEquals(printed, report != null, label);
        if (report == null) return;
        assertEquals("2.4.1", c.version(), label);
        assertTrue(out.contains(report.text().split(" Update may ask again\\.")[0]), label);
        assertEquals(c.recorded(), report.saved(), label);
        if (c.name().equals("anchor-global") || c.name().equals("read-only")) {
            assertTrue(report.text().endsWith("set \"skillsScope: project\" by hand."), label + ": " + report.text());
        }
    }

    /** A run without {@code --scope} never records the choice: the environment value alone doesn't. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("all")
    void onlyTheFlagRecords(String label, Case c) throws IOException {
        if (!unflaggedCase(c)) return;
        assertFalse(c.recorded(), label);
        if (c.env().containsKey("OPENSPEC_SKILLS_SCOPE") && "project".equals(c.env().get("OPENSPEC_SKILLS_SCOPE"))) {
            assertTrue(c.installedIntoProject(), label + ": the environment value alone installs into the project");
        }
    }

    /**
     * A plain init against a recorded {@code skillsScope: project}: 2.4.1 installs into the project ahead of the
     * machine's skills and a saved global scope, 2.4.0 doesn't read it. The row's machine prediction and
     * {@link RecordedSkillsScope#keepsProject} follow the release.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("all")
    void aRecordedChoiceIsFollowedFrom241(String label, Case c, @TempDir Path tmp) throws IOException {
        if (!followCase(c)) return;
        Path base = c.rebuild(tmp.resolve("project"));
        boolean keeps = RecordedSkillsScope.keepsProject(base, c.version());
        assertEquals(c.installedIntoProject(), keeps, label);
        String saved = c.env().getOrDefault("OPENSPEC_SKILLS_SCOPE", c.setup().contains("global-config") ? "global" : null);
        boolean machine = AiToolDetectionService.installsForMachine(c.version(), false, keeps, saved,
                ToolStatus.DETECTED, AiToolRegistry.byId("claude"), false);
        assertEquals(!c.installedIntoProject(), machine, label);
    }
}
