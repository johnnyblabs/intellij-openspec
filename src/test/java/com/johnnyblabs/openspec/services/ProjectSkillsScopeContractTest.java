package com.johnnyblabs.openspec.services;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.johnnyblabs.openspec.util.FixtureLayout;
import com.johnnyblabs.openspec.util.FixtureVersions;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The scope line's verdict is upstream's: for every captured layout ({@code skills-scope/*}, {@code detect/scope-*},
 * {@code machine-wide/*}), recreated with its home folder, the plugin's {@code projectHasOwnSkills} and machine read
 * equal what the same release's {@code projectHasOwnSkills} and {@code readGlobalSkills} returned for it
 * ({@code scope-verdict.json}, from {@code scripts/capture-scope-verdicts.py}).
 */
public class ProjectSkillsScopeContractTest extends BasePlatformTestCase {

    static final List<String> RELEASES = FixtureVersions.versionsWith("skills-scope", List.of("2.0.0", "2.1.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1"));
    /** The releases that captured the machine-wide cases (2.1.0 on, when init gained a scope). */
    static final List<String> MACHINE_WIDE = FixtureVersions.versionsWith("machine-wide", List.of("2.1.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1"));
    /** The captured layouts whose project is the home folder itself. */
    static final Set<String> AT_HOME = Set.of("skills-scope/home-project", "machine-wide/project-is-home",
            "machine-wide/project-is-home-scoped");

    private Path home;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        home = Files.createTempDirectory("scope-home");
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            AiToolDetectionService.setHomeForTest(null);
            service().setCliVersionForTest(null);
            FileUtil.delete(home.toFile());
            // The light project is shared by later tests: leave its folder as it was found, empty.
            Path base = Path.of(getProject().getBasePath());
            for (File f : base.toFile().listFiles() == null ? new File[0] : base.toFile().listFiles()) FileUtil.delete(f);
        } finally {
            super.tearDown();
        }
    }

    private AiToolDetectionService service() {
        return getProject().getService(AiToolDetectionService.class);
    }

    private static List<Path> cases(String release) throws Exception {
        List<Path> out = new ArrayList<>();
        for (String group : List.of("skills-scope", "detect", "machine-wide")) {
            Path dir = FixtureVersions.CLI.resolve(release).resolve(group);
            if (!Files.isDirectory(dir)) continue;
            try (Stream<Path> s = Files.list(dir)) {
                s.filter(c -> Files.isRegularFile(c.resolve("scope-verdict.json"))).sorted().forEach(out::add);
            }
        }
        return out;
    }

    /** Recreates the case and reads both verdicts; {@code null} when they equal upstream's, else the difference. */
    private String check(String release, Path caseDir) throws Exception {
        String rel = FixtureVersions.CLI.resolve(release).relativize(caseDir).toString().replace('\\', '/');
        Path base = Path.of(getProject().getBasePath());
        for (File f : base.toFile().listFiles() == null ? new File[0] : base.toFile().listFiles()) FileUtil.delete(f);
        FileUtil.delete(home.toFile());
        Files.createDirectories(home);
        Path caseHome = AT_HOME.contains(rel) ? base : home;
        FixtureLayout.materialize(JsonParser.parseString(Files.readString(caseDir.resolve("layout.json"))).getAsJsonObject(),
                base, caseHome, FixtureLayout.LinkMode.SYMLINK_OR_COPY);
        AiToolDetectionService.setHomeForTest(caseHome);
        service().setCliVersionForTest(() -> release);
        JsonObject upstream = JsonParser.parseString(Files.readString(caseDir.resolve("scope-verdict.json"))).getAsJsonObject();
        boolean own = upstream.get("own").getAsBoolean();
        boolean global = !upstream.getAsJsonArray("globalSkills").isEmpty();
        HomeSkills skills = HomeSkills.scan(caseHome, MachineEnvForTest.at(caseHome));
        boolean pluginOwn = service().projectHasOwnSkills();
        boolean pluginGlobal = skills.holdsAnyOnMachine(AiToolRegistry.skillNames(release));
        ProjectSkillsScope expected = own ? ProjectSkillsScope.IN_PROJECT
                : global ? ProjectSkillsScope.ON_MACHINE : ProjectSkillsScope.NONE;
        ProjectSkillsScope actual = service().skillsScope(skills);
        if (own == pluginOwn && global == pluginGlobal && expected == actual) return null;
        return release + " " + rel + ": upstream own=" + own + " global=" + global + ", plugin own=" + pluginOwn
                + " global=" + pluginGlobal + " (" + actual + ")";
    }

    public void testEveryCapturedLayoutReadsAsUpstreamDecides() throws Exception {
        List<String> wrong = new ArrayList<>();
        int cases = 0, own = 0, machine = 0, atHome = 0;
        for (String release : RELEASES) {
            for (Path c : cases(release)) {
                String diff = check(release, c);
                if (diff != null) wrong.add(diff);
                JsonObject v = JsonParser.parseString(Files.readString(c.resolve("scope-verdict.json"))).getAsJsonObject();
                if (v.get("own").getAsBoolean()) own++;
                else if (!v.getAsJsonArray("globalSkills").isEmpty()) machine++;
                if (AT_HOME.contains(c.getParent().getFileName() + "/" + c.getFileName())) atHome++;
                cases++;
            }
        }
        assertEquals(String.join("\n", wrong), List.of(), wrong);
        assertTrue("sanity: " + cases + " cases, " + own + " own, " + machine + " machine, " + atHome + " at home",
                cases >= 45 && own >= 15 && machine >= 15 && atHome >= 6);
    }

    /** The cases behind the fix, on every 2.1+ release: each reads as upstream decides. */
    public void testTheHomeFolderCopiesAndCommandsReadAsUpstreamDecides() throws Exception {
        for (String release : MACHINE_WIDE) {
            Path mw = FixtureVersions.CLI.resolve(release).resolve("machine-wide");
            for (String c : List.of("project-is-home", "home-copies-only", "project-commands-only", "links-only")) {
                assertNull(check(release, mw.resolve(c)));
            }
            assertNull(check(release, FixtureVersions.CLI.resolve(release).resolve("skills-scope/home-project")));
        }
    }

    /**
     * In the home folder no row says it installs for the machine: upstream's plain init refuses there (captured; 2.2.0
     * {@code dist/core/init.js:271}), which Configure then shows. Claude is set up there (as upstream's {@code configured}
     * says); Cursor, whose folder is added to the captured layout, is only detected: without the rule its row would say
     * it installs for the machine. The refusal doesn't depend on the tool (upstream checks for the home folder first).
     */
    public void testInTheHomeFolderNoToolInstallsForTheMachine() throws Exception {
        for (String release : MACHINE_WIDE) {
            Path mw = FixtureVersions.CLI.resolve(release).resolve("machine-wide");
            assertEquals(release, "1", Files.readString(mw.resolve("project-is-home/init.exit")).trim());
            assertNull(check(release, mw.resolve("project-is-home")));
            Path base = Path.of(getProject().getBasePath());
            Files.createDirectories(base.resolve(".cursor"));
            GlobalSkillsCache.getInstance(getProject()).setHomeForTest(() -> base);
            try {
                service().detect();
                List<AiToolDetectionService.ToolInfo> tools = com.intellij.openapi.application.ApplicationManager.getApplication()
                        .executeOnPooledThread(() -> service().getAllToolsWithStatus()).get(30, java.util.concurrent.TimeUnit.SECONDS);
                AiToolDetectionService.ToolInfo cursor = tools.stream()
                        .filter(i -> "cursor".equals(AiToolRegistry.byName(i.name()).id())).findFirst().orElseThrow();
                assertEquals(release + ": sanity, Cursor is detected", AiToolDetectionService.ToolStatus.DETECTED, cursor.status());
                assertTrue(release, tools.stream().noneMatch(AiToolDetectionService.ToolInfo::installsForMachine));
            } finally {
                GlobalSkillsCache.getInstance(getProject()).setHomeForTest(null);
            }
        }
    }

    /**
     * Below 2.1 the CLI has no machine scope and no home-folder rule (2.0.0 has no {@code global-skills.js}), so these are
     * the plugin's deliberate rules, recorded in docs/cli-parity.md: the machine side is {@code ~/.agents/skills} only (a
     * copy in {@code ~/.claude/skills} doesn't count), and a tool set up in the home folder counts as the project's own.
     */
    public void testBelow21ThePluginKeepsItsEarlierRules() throws Exception {
        Path mw = FixtureVersions.CLI.resolve("2.2.0").resolve("machine-wide");
        for (String release : List.of("2.0.0", "1.17.0")) {
            assertEquals(release, ProjectSkillsScope.NONE, scopeOf(release, mw.resolve("home-copies-only"), false));
            assertEquals(release, ProjectSkillsScope.ON_MACHINE, scopeOf(release, mw.resolve("agents-global"), false));
            assertEquals(release, ProjectSkillsScope.IN_PROJECT, scopeOf(release, mw.resolve("project-is-home"), true));
        }
        assertEquals("sanity, 2.1+ reads the copy", ProjectSkillsScope.ON_MACHINE, scopeOf("2.2.0", mw.resolve("home-copies-only"), false));
        assertEquals("sanity, 2.1+ never counts home", ProjectSkillsScope.ON_MACHINE, scopeOf("2.2.0", mw.resolve("project-is-home"), true));
    }

    private ProjectSkillsScope scopeOf(String release, Path caseDir, boolean atHome) throws Exception {
        Path base = Path.of(getProject().getBasePath());
        for (File f : base.toFile().listFiles() == null ? new File[0] : base.toFile().listFiles()) FileUtil.delete(f);
        FileUtil.delete(home.toFile());
        Files.createDirectories(home);
        Path caseHome = atHome ? base : home;
        FixtureLayout.materialize(JsonParser.parseString(Files.readString(caseDir.resolve("layout.json"))).getAsJsonObject(),
                base, caseHome, FixtureLayout.LinkMode.SYMLINK_OR_COPY);
        AiToolDetectionService.setHomeForTest(caseHome);
        service().setCliVersionForTest(() -> release);
        return service().skillsScope(HomeSkills.scan(caseHome, MachineEnvForTest.at(caseHome)));
    }

    /**
     * A config-home folder ({@code configHome\tgoose/skills} in the captured list) is read under the config home, not
     * under {@code ~/.config} when {@code $XDG_CONFIG_HOME} points elsewhere.
     */
    public void testAConfigHomeFolderIsReadUnderTheConfigHome() throws Exception {
        Path cfg = Files.createTempDirectory("scope-xdg");
        try {
            Files.createDirectories(cfg.resolve("goose/skills/openspec-explore"));
            Files.writeString(cfg.resolve("goose/skills/openspec-explore/SKILL.md"), "x\n");
            assertTrue(HomeSkills.scan(home, MachineEnvForTest.at(home, cfg)).holdsAnyOnMachine(List.of("openspec-explore")));
            assertFalse("not under ~/.config then", HomeSkills.scan(cfg.getParent().resolve("elsewhere"), MachineEnvForTest.at(cfg.getParent().resolve("elsewhere"), home))
                    .holdsAnyOnMachine(List.of("openspec-explore")));
            Files.createDirectories(home.resolve(".config/goose/skills/openspec-explore"));
            Files.writeString(home.resolve(".config/goose/skills/openspec-explore/SKILL.md"), "x\n");
            assertFalse("~/.config is ignored when the config home is elsewhere",
                    HomeSkills.scan(home, MachineEnvForTest.at(home, cfg.resolve("empty"))).holdsAnyOnMachine(List.of("openspec-explore")));
        } finally {
            FileUtil.delete(cfg.toFile());
        }
    }

    /** The shipped folder list is each 2.1+ release's own {@code globalDirectories()}. */
    public void testTheMachineFoldersAreTheClis() throws Exception {
        // Each shipped folder at its default: no tool variable set, the config home moved off the home folder (as the
        // capture moves it), so the two bases are told apart.
        Path h = Path.of("/H").toAbsolutePath(), x = Path.of("/X").toAbsolutePath();
        CliMachineEnvironment defaults = MachineEnvForTest.at(h, x);
        List<String> shipped = new ArrayList<>();
        for (MachineSkillFolders.Folder f : MachineSkillFolders.all()) {
            Path p = f.resolve(defaults);
            shipped.add(p.startsWith(x) ? "configHome\t" + x.relativize(p).toString().replace('\\', '/')
                    : "home\t" + h.relativize(p).toString().replace('\\', '/'));
        }
        java.util.Collections.sort(shipped);
        for (String release : MACHINE_WIDE) {
            JsonObject captured = JsonParser.parseString(Files.readString(
                    FixtureVersions.CLI.resolve(release).resolve("machine-wide/global-directories.json"))).getAsJsonObject();
            List<String> cli = new ArrayList<>();
            captured.getAsJsonArray("folders").forEach(e -> cli.add(e.getAsString()));
            assertEquals(release, cli, shipped);
        }
        assertTrue("sanity", shipped.size() > 50 && shipped.contains("home\t.claude/skills") && shipped.contains("home\t.agents/skills"));
    }
}
