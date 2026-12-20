package com.johnnyblabs.openspec.dialogs;

import com.google.gson.JsonParser;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.testFramework.HeavyPlatformTestCase;
import com.intellij.testFramework.ServiceContainerUtil;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.HomeSkills;
import com.johnnyblabs.openspec.services.ProjectSkillsScope;
import com.johnnyblabs.openspec.util.FixtureLayout;
import com.johnnyblabs.openspec.util.FixtureVersions;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The scope line's text, when it shows, and when it offers "Install into this project", read from a real project
 * directory recreated from what the CLI left, with the CLI at each release that changes the answer.
 */
public class SkillsScopeLineTest extends HeavyPlatformTestCase {

    private Path base;
    private Path home;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        base = Path.of(getProject().getBasePath());
        Files.createDirectories(base);
        home = Files.createTempDirectory("scope-line-home");
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            FileUtil.delete(home.toFile());
        } finally {
            super.tearDown();
        }
    }

    private void cliAt(String version) {
        CliDetectionService cli = mock(CliDetectionService.class);
        when(cli.isAvailable()).thenReturn(version != null);
        when(cli.getDetectedVersion()).thenReturn(version);
        ServiceContainerUtil.replaceService(getProject(), CliDetectionService.class, cli, getTestRootDisposable());
    }

    private HomeSkills seed(String layout) throws Exception {
        FixtureLayout.materialize(JsonParser.parseString(Files.readString(
                        FixtureVersions.CLI.resolve(layout).resolve("layout.json"))).getAsJsonObject(),
                base, home, FixtureLayout.LinkMode.SYMLINK_OR_COPY);
        return HomeSkills.scan(home, com.johnnyblabs.openspec.services.MachineEnvForTest.at(home));
    }

    private SkillsScopeLine applied(SkillsScopeLine.State state, boolean withInstall) {
        SkillsScopeLine line = new SkillsScopeLine(getProject(), withInstall ? () -> { } : null);
        line.apply(state);
        return line;
    }

    /**
     * The recorded scope is read as the detected CLI reads the config: 2.3.0 reads past an alias with no anchor inside
     * the {@code lifecycle:} block, 2.2.0 refuses the file and so records nothing.
     */
    public void testTheRecordedScopeIsReadAsTheDetectedReleaseReadsTheConfig() throws Exception {
        Path config = base.resolve("openspec/config.yaml");
        Files.createDirectories(config.getParent());
        Files.writeString(config, "skillsScope: project\nlifecycle:\n  actions: *nope\n");

        assertTrue(SkillsScopeLine.recordsProjectScope(base, "2.3.0"));
        assertTrue("no CLI reads as the newest release", SkillsScopeLine.recordsProjectScope(base, null));
        assertFalse(SkillsScopeLine.recordsProjectScope(base, "2.2.0"));
    }

    /** The CLI reads {@code config.yml} when there's no {@code config.yaml} ({@code resolveConfigFilePath}). */
    public void testTheRecordedScopeIsReadFromConfigYml() throws Exception {
        Path yml = base.resolve("openspec/config.yml");
        Files.createDirectories(yml.getParent());
        Files.writeString(yml, "schema: spec-driven\nskillsScope: project\n");
        assertTrue(SkillsScopeLine.recordsProjectScope(base, "2.4.1"));
        assertEquals("Skills: in this project · recorded in openspec/config.yml",
                SkillsScopeLine.text(ProjectSkillsScope.IN_PROJECT, "openspec/config.yml"));
        Files.writeString(base.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        assertFalse("config.yaml wins", SkillsScopeLine.recordsProjectScope(base, "2.4.1"));
    }

    /** The line reads the recorded scope as the detected CLI reads the config. */
    public void testTheLineReadsTheRecordedScopeAsTheDetectedCli() throws Exception {
        Path config = base.resolve("openspec/config.yaml");
        Files.createDirectories(config.getParent());
        Files.writeString(config, "skillsScope: project\nlifecycle:\n  actions: *nope\n");
        HomeSkills skills = HomeSkills.scan(home, com.johnnyblabs.openspec.services.MachineEnvForTest.at(home));

        cliAt("2.3.0");
        assertTrue(SkillsScopeLine.read(getProject(), skills).recordedProject());
        cliAt("2.2.0");
        assertFalse(SkillsScopeLine.read(getProject(), skills).recordedProject());
    }

    /** A tool variable set in the CLI's environment moves the machine folder the line reads, through the cache. */
    public void testAMovedClaudeFolderIsReadWhereTheCliReadsIt() throws Exception {
        cliAt("2.1.1");
        java.nio.file.Path moved = home.resolveSibling("moved-claude");
        java.nio.file.Path skill = moved.resolve("skills/openspec-explore/SKILL.md");
        java.nio.file.Files.createDirectories(skill.getParent());
        java.nio.file.Files.writeString(skill, "---\nname: openspec-explore\n---\n");
        com.johnnyblabs.openspec.services.GlobalSkillsCache cache =
                com.johnnyblabs.openspec.services.GlobalSkillsCache.getInstance(getProject());
        try {
            com.johnnyblabs.openspec.services.GlobalSkillsCacheTestSupport.setHome(cache, () -> home);
            com.johnnyblabs.openspec.services.GlobalSkillsCacheTestSupport.setMachine(cache, () ->
                    new com.johnnyblabs.openspec.services.CliMachineEnvironment(
                            java.util.Map.of("CLAUDE_CONFIG_DIR", moved.toString()), false, home.toString(), base));
            assertEquals(ProjectSkillsScope.ON_MACHINE, com.johnnyblabs.openspec.services.GlobalSkillsCacheTestSupport
                    .offEdt(() -> SkillsScopeLine.read(getProject())).scope());

            // The variable set, the skill only at the default spot: the CLI no longer looks there.
            java.nio.file.Path atDefault = home.resolve(".claude/skills/openspec-explore/SKILL.md");
            java.nio.file.Files.createDirectories(atDefault.getParent());
            java.nio.file.Files.move(skill, atDefault);
            cache.invalidate();
            assertFalse(ProjectSkillsScope.ON_MACHINE == com.johnnyblabs.openspec.services.GlobalSkillsCacheTestSupport
                    .offEdt(() -> {
                        long end = System.currentTimeMillis() + 10_000;
                        while (!com.johnnyblabs.openspec.services.GlobalSkillsCacheTestSupport.isCached(cache)) {
                            if (System.currentTimeMillis() > end) throw new AssertionError("the cache never reread");
                            Thread.sleep(5);
                        }
                        return SkillsScopeLine.read(getProject());
                    }).scope());
        } finally {
            com.johnnyblabs.openspec.services.GlobalSkillsCacheTestSupport.setHome(cache, null);
            com.intellij.openapi.util.io.FileUtil.delete(moved.toFile());
        }
    }

    public void testAMachineScopedProjectOn211OffersTheInstall() throws Exception {
        cliAt("2.1.1");
        SkillsScopeLine.State state = SkillsScopeLine.read(getProject(), seed("2.1.1/skills-scope/machine-only"));
        assertEquals(ProjectSkillsScope.ON_MACHINE, state.scope());
        SkillsScopeLine line = applied(state, true);
        assertTrue(line.shownForTest());
        assertEquals("Skills: on this machine", line.textForTest());
        assertTrue(line.installShownForTest());
        assertFalse("Settings' line has no action", applied(state, false).installShownForTest());
    }

    public void testTheSameProjectOn200OffersNoAction() throws Exception {
        cliAt("2.0.0");
        SkillsScopeLine line = applied(SkillsScopeLine.read(getProject(), seed("2.1.1/skills-scope/machine-only")), true);
        assertTrue("machine skills make scope a concept", line.shownForTest());
        assertEquals("Skills: on this machine", line.textForTest());
        assertFalse(line.installShownForTest());
    }

    public void testAProjectScopedProjectWithARecordedChoice() throws Exception {
        cliAt("2.1.1");
        HomeSkills skills = seed("2.1.1/skills-scope/project-add-keep");
        Files.createDirectories(base.resolve("openspec"));
        Files.copy(FixtureVersions.CLI.resolve("2.1.1/skills-scope/remembered-config.yaml"), base.resolve("openspec/config.yaml"));
        SkillsScopeLine line = applied(SkillsScopeLine.read(getProject(), skills), true);
        assertEquals("Skills: in this project · recorded in openspec/config.yaml", line.textForTest());
        assertFalse(line.installShownForTest());
    }

    public void testAnInvalidRecordedValueIsNotMentioned() throws Exception {
        cliAt("2.1.1");
        HomeSkills skills = seed("2.1.1/skills-scope/project-add-keep");
        Files.createDirectories(base.resolve("openspec"));
        Files.copy(FixtureVersions.CLI.resolve("2.1.1/skills-scope/config-team.yaml"), base.resolve("openspec/config.yaml"));
        assertEquals("Skills: in this project",
                applied(SkillsScopeLine.read(getProject(), skills), true).textForTest());
    }

    public void testAPure1xProjectHidesTheLine() throws Exception {
        cliAt("1.17.0");
        Files.createDirectories(base.resolve(".claude/skills/openspec-explore"));
        Files.writeString(base.resolve(".claude/skills/openspec-explore/SKILL.md"), "x\n");
        SkillsScopeLine.State state = SkillsScopeLine.read(getProject(), HomeSkills.scan(home, com.johnnyblabs.openspec.services.MachineEnvForTest.at(home)));
        assertFalse(applied(state, true).shownForTest());
    }

    /**
     * Skills copied only into a tool's own machine folder ({@code ~/.claude/skills}, captured as 2.2.0's
     * {@code home-copies-only}): with no CLI the line shows them as on this machine, as 2.1+ reads them; on 2.0, which has
     * no machine scope, the plugin keeps reading only {@code ~/.agents/skills}, so there is nothing to show.
     */
    public void testCopiesInAToolsMachineFolder() throws Exception {
        HomeSkills skills = seed("2.2.0/machine-wide/home-copies-only");
        cliAt(null);
        SkillsScopeLine.State none = SkillsScopeLine.read(getProject(), skills);
        assertEquals(ProjectSkillsScope.ON_MACHINE, none.scope());
        assertTrue("machine skills make scope a concept", applied(none, true).shownForTest());
        cliAt("2.0.0");
        SkillsScopeLine.State old = SkillsScopeLine.read(getProject(), skills);
        assertEquals(ProjectSkillsScope.NONE, old.scope());
        assertFalse(applied(old, true).shownForTest());
    }

    /**
     * On 2.0, which has no machine scope, the plugin reads only {@code ~/.agents/skills}, and only under the skill names
     * 2.0.0 uses: the 2.2 router alone there is nothing, while a workflow skill makes the skills "on this machine".
     */
    public void testTheRouterAloneInTheSharedHomeFolderIsNothingOn200() throws Exception {
        cliAt("2.0.0");
        Files.createDirectories(home.resolve(".agents/skills/openspec"));
        Files.writeString(home.resolve(".agents/skills/openspec/SKILL.md"), "Run /openspec.\n");
        SkillsScopeLine.State router = SkillsScopeLine.read(getProject(),
                HomeSkills.scan(home, com.johnnyblabs.openspec.services.MachineEnvForTest.at(home)));
        assertEquals(ProjectSkillsScope.NONE, router.scope());
        assertFalse("2.0.0 doesn't know the router", applied(router, true).shownForTest());
        Files.createDirectories(home.resolve(".agents/skills/openspec-explore"));
        Files.writeString(home.resolve(".agents/skills/openspec-explore/SKILL.md"), "Run /openspec-explore.\n");
        SkillsScopeLine.State skill = SkillsScopeLine.read(getProject(),
                HomeSkills.scan(home, com.johnnyblabs.openspec.services.MachineEnvForTest.at(home)));
        assertEquals(ProjectSkillsScope.ON_MACHINE, skill.scope());
        assertEquals("Skills: on this machine", applied(skill, true).textForTest());
    }

    public void testNothingInstalledOn211() throws Exception {
        cliAt("2.1.1");
        SkillsScopeLine line = applied(SkillsScopeLine.read(getProject(), HomeSkills.scan(home, com.johnnyblabs.openspec.services.MachineEnvForTest.at(home))), true);
        assertTrue("CLI 2.1 makes scope a concept", line.shownForTest());
        assertEquals("Skills: not installed", line.textForTest());
        assertFalse(line.installShownForTest());
    }

    public void testTheRules() {
        assertTrue(SkillsScopeLine.canInstall(ProjectSkillsScope.ON_MACHINE, "2.1.0"));
        assertFalse(SkillsScopeLine.canInstall(ProjectSkillsScope.ON_MACHINE, "2.0.0"));
        assertFalse(SkillsScopeLine.canInstall(ProjectSkillsScope.ON_MACHINE, null));
        assertFalse(SkillsScopeLine.canInstall(ProjectSkillsScope.IN_PROJECT, "2.1.1"));
        assertFalse(SkillsScopeLine.canInstall(ProjectSkillsScope.NONE, "2.1.1"));
        assertTrue(SkillsScopeLine.visible("2.1.0", false, false));
        assertTrue(SkillsScopeLine.visible(null, true, false));
        assertTrue(SkillsScopeLine.visible("1.17.0", false, true));
        assertFalse(SkillsScopeLine.visible("2.0.0", false, false));
        assertFalse(SkillsScopeLine.visible(null, false, false));
    }
}
