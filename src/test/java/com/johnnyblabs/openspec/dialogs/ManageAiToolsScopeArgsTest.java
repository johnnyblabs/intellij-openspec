package com.johnnyblabs.openspec.dialogs;

import com.google.gson.JsonParser;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.testFramework.HeavyPlatformTestCase;
import com.johnnyblabs.openspec.services.HomeSkills;
import com.johnnyblabs.openspec.util.CliArgs;
import com.johnnyblabs.openspec.util.FixtureLayout;
import com.johnnyblabs.openspec.util.FixtureVersions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Manage AI Tools' Add and Configure on a real project directory recreated from what the CLI left: a project with its
 * own skills, or none yet, gets the project scope; a project using only the machine's skills gets no scope, so 2.1
 * keeps it on the machine. On 2.0.0 neither passes {@code --scope}.
 */
public class ManageAiToolsScopeArgsTest extends HeavyPlatformTestCase {

    private Path base;
    private Path home;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        base = Path.of(getProject().getBasePath());
        home = Files.createTempDirectory("scope-home");
        Files.createDirectories(base);
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            FileUtil.delete(home.toFile());
        } finally {
            super.tearDown();
        }
    }

    /** A command as the CLI receives it: its arguments, then the scope variable when one is set. */
    private static List<String> described(CliArgs args, String version) throws Exception {
        List<String> out = new java.util.ArrayList<>(args.resolve(version).argv());
        String scope = args.env().get("OPENSPEC_SKILLS_SCOPE");
        if (scope != null) out.add("OPENSPEC_SKILLS_SCOPE=" + scope);
        return out;
    }

    /** The project scope through the environment alone, so CLI 2.4.1 records nothing (init-records/env-project). */
    private static final List<String> PROJECT_SCOPE = List.of("init", "--tools", "claude", "OPENSPEC_SKILLS_SCOPE=project");
    private static final List<String> PLAIN = List.of("init", "--tools", "claude");

    // Which scope a layout reads as is upstream's verdict, replayed by ProjectSkillsScopeContractTest; here, each
    // scope's command.
    private static CliArgs argsFor(com.johnnyblabs.openspec.services.ProjectSkillsScope scope) {
        return ManageAiToolsDialog.addArgs(scope, false, false, null, "claude");
    }

    /**
     * In the home folder the plugin runs the plain init the CLI would, and the CLI refuses with its own message (captured
     * on 2.1.0–2.2.0, on stderr, which the failure notification shows); the plugin doesn't route around it.
     */
    public void testTheHomeFolderGetsThePlainInitTheCliRefuses() throws Exception {
        for (String v : FixtureVersions.versionsWith("machine-wide/project-is-home", List.of("2.1.0", "2.1.1", "2.2.0", "2.3.0"))) {
            Path mw = FixtureVersions.CLI.resolve(v).resolve("machine-wide");
            assertEquals(v, "1", Files.readString(mw.resolve("project-is-home/init.exit")).trim());
            String out = Files.readString(mw.resolve("project-is-home/init.out"));
            assertTrue(v, out.indexOf("--- stderr ---") < out.indexOf("This is your home folder"));
        }
        for (var scope : com.johnnyblabs.openspec.services.ProjectSkillsScope.values()) {
            assertEquals(scope.toString(), PLAIN,
                    described(ManageAiToolsDialog.addArgs(scope, true, false, null, "claude"), "2.2.0"));
        }
    }

    /** With nothing installed anywhere a saved {@code global} scope is the user's choice: no scope is passed over it. */
    public void testASavedGlobalScopeIsLeftToTheCli() throws Exception {
        var none = com.johnnyblabs.openspec.services.ProjectSkillsScope.NONE;
        assertEquals(PLAIN, described(ManageAiToolsDialog.addArgs(none, false, false, "global", "claude"), "2.2.0"));
        assertEquals(Map.of(), ManageAiToolsDialog.addArgs(none, false, false, " global ", "claude").env());
        assertEquals(PROJECT_SCOPE,
                described(ManageAiToolsDialog.addArgs(none, false, false, "project", "claude"), "2.2.0"));
        assertEquals("a project of its own keeps it", PROJECT_SCOPE,
                described(ManageAiToolsDialog.addArgs(com.johnnyblabs.openspec.services.ProjectSkillsScope.IN_PROJECT, false, false, "global", "claude"), "2.2.0"));
    }

    /** The project form reads the home folder, the scope and the saved scope from the services. */
    public void testTheProjectFormReadsTheServices() throws Exception {
        try {
            com.johnnyblabs.openspec.services.AiToolDetectionService.setSavedScopeForTest(() -> null);
            com.johnnyblabs.openspec.services.AiToolDetectionService.setHomeForTest(home);
            assertEquals("nothing anywhere", PROJECT_SCOPE,
                    described(ManageAiToolsDialog.addArgs(getProject(), "claude"), "2.2.0"));
            com.johnnyblabs.openspec.services.AiToolDetectionService.setSavedScopeForTest(() -> "global");
            assertEquals("saved global", PLAIN,
                    described(ManageAiToolsDialog.addArgs(getProject(), "claude"), "2.2.0"));
            com.johnnyblabs.openspec.services.AiToolDetectionService.setSavedScopeForTest(() -> null);
            com.johnnyblabs.openspec.services.AiToolDetectionService.setHomeForTest(base);
            assertEquals("the home folder", PLAIN,
                    described(ManageAiToolsDialog.addArgs(getProject(), "claude"), "2.2.0"));
        } finally {
            com.johnnyblabs.openspec.services.AiToolDetectionService.setSavedScopeForTest(null);
            com.johnnyblabs.openspec.services.AiToolDetectionService.setHomeForTest(null);
        }
    }

    /**
     * The services read a recorded {@code skillsScope: project} as CLI 2.4.1's init does, ahead of a saved global scope
     * (captured: init-records/saved-project+env-global): Add gets the project scope, and the detected Cursor row no
     * longer installs for the machine. On 2.4.0, whose init doesn't read it, both stay as before.
     */
    public void testTheServicesFollowARecordedProjectChoiceFrom241() throws Exception {
        Files.createDirectories(base.resolve("openspec"));
        Files.writeString(base.resolve("openspec/config.yaml"), "schema: spec-driven\nskillsScope: project\n");
        Files.createDirectories(base.resolve(".cursor"));
        var tools = getProject().getService(com.johnnyblabs.openspec.services.AiToolDetectionService.class);
        try {
            com.johnnyblabs.openspec.services.AiToolDetectionService.setSavedScopeForTest(() -> "global");
            com.johnnyblabs.openspec.services.AiToolDetectionService.setHomeForTest(home);
            tools.setCliVersionForTest(() -> "2.4.1");
            assertEquals(PROJECT_SCOPE, described(ManageAiToolsDialog.addArgs(getProject(), "claude"), "2.4.1"));
            assertFalse("the row follows the recorded choice", cursorInstallsForMachine(tools));

            tools.setCliVersionForTest(() -> "2.4.0");
            assertEquals(PLAIN, described(ManageAiToolsDialog.addArgs(getProject(), "claude"), "2.4.0"));
            assertTrue("2.4.0 installs for the machine", cursorInstallsForMachine(tools));
        } finally {
            tools.setCliVersionForTest(null);
            com.johnnyblabs.openspec.services.AiToolDetectionService.setSavedScopeForTest(null);
            com.johnnyblabs.openspec.services.AiToolDetectionService.setHomeForTest(null);
        }
    }

    private static boolean cursorInstallsForMachine(com.johnnyblabs.openspec.services.AiToolDetectionService tools)
            throws Exception {
        var rows = com.intellij.openapi.application.ApplicationManager.getApplication()
                .executeOnPooledThread(tools::getAllToolsWithStatus).get(30, java.util.concurrent.TimeUnit.SECONDS);
        var cursor = rows.stream().filter(t -> t.name().equals("Cursor")).findFirst()
                .orElseThrow(() -> new AssertionError("Cursor not listed"));
        assertEquals("sanity, Cursor is detected", com.johnnyblabs.openspec.services.AiToolDetectionService.ToolStatus.DETECTED,
                cursor.status());
        return cursor.installsForMachine();
    }

    public void testAProjectWithItsOwnSkillsGetsTheProjectScope() throws Exception {
        CliArgs args = argsFor(com.johnnyblabs.openspec.services.ProjectSkillsScope.IN_PROJECT);
        assertEquals(PROJECT_SCOPE, described(args, "2.1.1"));
        assertEquals(Map.of("OPENSPEC_SKILLS_SCOPE", "project"), args.env());
    }

    public void testAMachineScopedProjectGetsNoScope() throws Exception {
        CliArgs args = argsFor(com.johnnyblabs.openspec.services.ProjectSkillsScope.ON_MACHINE);
        assertEquals(PLAIN, described(args, "2.1.1"));
        assertEquals("no backstop either, or 2.1 would move the project", Map.of(), args.env());
    }

    public void testAnEmptyProjectGetsTheProjectScope() throws Exception {
        CliArgs args = argsFor(com.johnnyblabs.openspec.services.ProjectSkillsScope.NONE);
        assertEquals(PROJECT_SCOPE, described(args, "2.1.1"));
    }

    public void testOn200NeitherPassesTheFlag() throws Exception {
        assertEquals(PLAIN,
                described(argsFor(com.johnnyblabs.openspec.services.ProjectSkillsScope.ON_MACHINE), "2.0.0"));
        assertEquals("2.0 ignores the variable", PLAIN,
                argsFor(com.johnnyblabs.openspec.services.ProjectSkillsScope.NONE).resolve("2.0.0").argv());
    }

    /**
     * A config recording {@code skillsScope: project} sends a 2.4.1 init to the project ahead of the machine's skills
     * and a saved global scope (captured: init-records/saved-project+machine-skills, +env-global, +global-config),
     * through the environment only, so nothing more is recorded. In the home folder the plain init is left to the CLI.
     */
    public void testARecordedProjectChoiceKeepsTheProject() throws Exception {
        var machine = com.johnnyblabs.openspec.services.ProjectSkillsScope.ON_MACHINE;
        var none = com.johnnyblabs.openspec.services.ProjectSkillsScope.NONE;
        assertEquals(PROJECT_SCOPE, described(ManageAiToolsDialog.addArgs(machine, false, true, null, "claude"), "2.4.1"));
        assertEquals(PROJECT_SCOPE, described(ManageAiToolsDialog.addArgs(none, false, true, "global", "claude"), "2.4.1"));
        assertEquals(PLAIN, described(ManageAiToolsDialog.addArgs(machine, true, true, null, "claude"), "2.4.1"));
    }

    /** Both buttons build their command through the decision, on the background thread. */
    public void testAddAndConfigureUseTheDecision() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/johnnyblabs/openspec/dialogs/ManageAiToolsDialog.java"));
        // Add uses the decision directly; Configure through configureArgs, which uses it unless init goes to the machine.
        assertEquals(1, source.split("runCliAction\\(\\(\\) -> addArgs\\(project, tool\\.cliId\\(\\)\\),", -1).length - 1);
        assertEquals(1, source.split("runCliAction\\(\\(\\) -> configureArgs\\(project, tool\\),", -1).length - 1);
        assertTrue("configureArgs falls back to the decision", source.contains(": addArgs(project, tool.cliId());"));
        // initInTerminal is the guard's hand-off, which the user's own terminal runs: it isn't a background init.
        assertEquals("init is built only by addArgs (two scopes), configureArgs (plain init) and installArgs", 4,
                source.split("CliCommands\\.init(?!InTerminal)", -1).length - 1);
    }
}
