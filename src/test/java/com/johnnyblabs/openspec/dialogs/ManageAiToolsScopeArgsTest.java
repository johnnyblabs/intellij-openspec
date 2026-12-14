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

    // Which scope a layout reads as is upstream's verdict, replayed by ProjectSkillsScopeContractTest; here, each
    // scope's command.
    private static CliArgs argsFor(com.johnnyblabs.openspec.services.ProjectSkillsScope scope) {
        return ManageAiToolsDialog.addArgs(scope, false, null, "claude");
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
            assertEquals(scope.toString(), List.of("init", "--tools", "claude"),
                    ManageAiToolsDialog.addArgs(scope, true, null, "claude").resolve("2.2.0").argv());
        }
    }

    /** With nothing installed anywhere a saved {@code global} scope is the user's choice: no scope is passed over it. */
    public void testASavedGlobalScopeIsLeftToTheCli() throws Exception {
        var none = com.johnnyblabs.openspec.services.ProjectSkillsScope.NONE;
        assertEquals(List.of("init", "--tools", "claude"), ManageAiToolsDialog.addArgs(none, false, "global", "claude").resolve("2.2.0").argv());
        assertEquals(Map.of(), ManageAiToolsDialog.addArgs(none, false, " global ", "claude").env());
        assertEquals(List.of("init", "--tools", "claude", "--scope", "project"),
                ManageAiToolsDialog.addArgs(none, false, "project", "claude").resolve("2.2.0").argv());
        assertEquals("a project of its own keeps it", List.of("init", "--tools", "claude", "--scope", "project"),
                ManageAiToolsDialog.addArgs(com.johnnyblabs.openspec.services.ProjectSkillsScope.IN_PROJECT, false, "global", "claude")
                        .resolve("2.2.0").argv());
    }

    /** The project form reads the home folder, the scope and the saved scope from the services. */
    public void testTheProjectFormReadsTheServices() throws Exception {
        try {
            com.johnnyblabs.openspec.services.AiToolDetectionService.setSavedScopeForTest(() -> null);
            com.johnnyblabs.openspec.services.AiToolDetectionService.setHomeForTest(home);
            assertEquals("nothing anywhere", List.of("init", "--tools", "claude", "--scope", "project"),
                    ManageAiToolsDialog.addArgs(getProject(), "claude").resolve("2.2.0").argv());
            com.johnnyblabs.openspec.services.AiToolDetectionService.setSavedScopeForTest(() -> "global");
            assertEquals("saved global", List.of("init", "--tools", "claude"),
                    ManageAiToolsDialog.addArgs(getProject(), "claude").resolve("2.2.0").argv());
            com.johnnyblabs.openspec.services.AiToolDetectionService.setSavedScopeForTest(() -> null);
            com.johnnyblabs.openspec.services.AiToolDetectionService.setHomeForTest(base);
            assertEquals("the home folder", List.of("init", "--tools", "claude"),
                    ManageAiToolsDialog.addArgs(getProject(), "claude").resolve("2.2.0").argv());
        } finally {
            com.johnnyblabs.openspec.services.AiToolDetectionService.setSavedScopeForTest(null);
            com.johnnyblabs.openspec.services.AiToolDetectionService.setHomeForTest(null);
        }
    }

    public void testAProjectWithItsOwnSkillsGetsTheProjectScope() throws Exception {
        CliArgs args = argsFor(com.johnnyblabs.openspec.services.ProjectSkillsScope.IN_PROJECT);
        assertEquals(List.of("init", "--tools", "claude", "--scope", "project"), args.resolve("2.1.1").argv());
        assertEquals(Map.of("OPENSPEC_SKILLS_SCOPE", "project"), args.env());
    }

    public void testAMachineScopedProjectGetsNoScope() throws Exception {
        CliArgs args = argsFor(com.johnnyblabs.openspec.services.ProjectSkillsScope.ON_MACHINE);
        assertEquals(List.of("init", "--tools", "claude"), args.resolve("2.1.1").argv());
        assertEquals("no backstop either, or 2.1 would move the project", Map.of(), args.env());
    }

    public void testAnEmptyProjectGetsTheProjectScope() throws Exception {
        CliArgs args = argsFor(com.johnnyblabs.openspec.services.ProjectSkillsScope.NONE);
        assertEquals(List.of("init", "--tools", "claude", "--scope", "project"), args.resolve("2.1.1").argv());
    }

    public void testOn200NeitherPassesTheFlag() throws Exception {
        assertEquals(List.of("init", "--tools", "claude"),
                argsFor(com.johnnyblabs.openspec.services.ProjectSkillsScope.ON_MACHINE).resolve("2.0.0").argv());
        assertEquals(List.of("init", "--tools", "claude"),
                argsFor(com.johnnyblabs.openspec.services.ProjectSkillsScope.NONE).resolve("2.0.0").argv());
    }

    /** Both buttons build their command through the decision, on the background thread. */
    public void testAddAndConfigureUseTheDecision() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/johnnyblabs/openspec/dialogs/ManageAiToolsDialog.java"));
        // Add uses the decision directly; Configure through configureArgs, which uses it unless init goes to the machine.
        assertEquals(1, source.split("runCliAction\\(\\(\\) -> addArgs\\(project, tool\\.cliId\\(\\)\\),", -1).length - 1);
        assertEquals(1, source.split("runCliAction\\(\\(\\) -> configureArgs\\(project, tool\\),", -1).length - 1);
        assertTrue("configureArgs falls back to the decision", source.contains(": addArgs(project, tool.cliId());"));
        assertEquals("init is built only by addArgs (two scopes), configureArgs (plain init) and installArgs", 4,
                source.split("CliCommands\\.init", -1).length - 1);
    }
}
