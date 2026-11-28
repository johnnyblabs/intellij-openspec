package com.johnnyblabs.openspec.services;

import com.intellij.openapi.util.io.FileUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * A workflow handoff and the explore prompt find a tool's command file where the detected release wrote it: the path is
 * read from that release's captured {@code init} listing, so a project an older 1.x CLI set up is found on that CLI.
 */
public class PathsByReleaseCallersTest extends BasePlatformTestCase {

    private Path base;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        base = Path.of(getProject().getBasePath());
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            getProject().getService(AiToolDetectionService.class).setCliVersionForTest(null);
            for (File f : base.toFile().listFiles() == null ? new File[0] : base.toFile().listFiles()) FileUtil.delete(f);
        } finally {
            super.tearDown();
        }
    }

    /** The explore command {@code release}'s init wrote for {@code id}, from its captured listing. */
    private static String capturedCommand(String release, String id) throws IOException {
        for (String line : Files.readAllLines(com.johnnyblabs.openspec.util.FixtureVersions.CLI.resolve(release)
                .resolve("explore/listing-commands.txt"))) {
            if (line.startsWith(id + " P ") && !line.endsWith("SKILL.md")) return line.substring((id + " P ").length());
        }
        throw new AssertionError("no " + id + " command in " + release + "'s capture");
    }

    /** The explore skill {@code release}'s init wrote for {@code id}, from its captured listing. */
    private static String capturedSkill(String release, String id) throws IOException {
        for (String line : Files.readAllLines(com.johnnyblabs.openspec.util.FixtureVersions.CLI.resolve(release)
                .resolve("explore/listing-skills.txt"))) {
            if (line.startsWith(id + " P ") && line.endsWith("SKILL.md")) return line.substring((id + " P ").length());
        }
        throw new AssertionError("no " + id + " skill in " + release + "'s capture");
    }

    /**
     * Kimi (no command file) and Devin (Windsurf on 1.6) wrote their skills in folders 1.17 doesn't use: the handoff
     * finds the skill there on 1.6.
     */
    public void testAWorkflowHandoffFindsTheReleasesSkillFolder() throws Exception {
        for (String[] c : new String[][] {{"kimi", "kimi"}, {"devin", "windsurf"}}) {
            String skill = capturedSkill("1.6.0", c[1]).replace(WorkflowInvocation.EXPLORE_SKILL, WorkflowInvocation.APPLY_SKILL);
            write(skill, "Run.\n");
            List<AiToolRegistry.AiTool> tool = List.of(AiToolRegistry.byId(c[0]));
            assertNotNull(c[0] + " on 1.6.0 (" + skill + ")", WorkflowInvocation.find(base, "1.6.0", tool,
                    WorkflowInvocation.APPLY, WorkflowInvocation.APPLY_SKILL));
            assertNull(c[0] + " on 1.17 looks where 1.17 writes", WorkflowInvocation.find(base, "1.17.0", tool,
                    WorkflowInvocation.APPLY, WorkflowInvocation.APPLY_SKILL));
            for (File f : base.toFile().listFiles() == null ? new File[0] : base.toFile().listFiles()) FileUtil.delete(f);
        }
    }

    private void write(String relative, String text) throws IOException {
        Path f = base.resolve(relative);
        Files.createDirectories(f.getParent());
        Files.writeString(f, text);
    }

    /** Antigravity on 1.10 and Kilo Code on 1.13.1: the handoff finds the command there, not where 1.17 puts it. */
    public void testAWorkflowHandoffFindsTheReleasesCommandFile() throws Exception {
        for (String[] c : new String[][] {{"antigravity", "1.10.0"}, {"kilocode", "1.13.1"}}) {
            String apply = capturedCommand(c[1], c[0]).replace(WorkflowInvocation.EXPLORE, WorkflowInvocation.APPLY);
            write(apply, "Run.\n");
            List<AiToolRegistry.AiTool> tool = List.of(AiToolRegistry.byId(c[0]));
            WorkflowInvocation.Found found = WorkflowInvocation.find(base, c[1], tool, WorkflowInvocation.APPLY,
                    WorkflowInvocation.APPLY_SKILL);
            assertNotNull(c[0] + " on " + c[1], found);
            assertNull(c[0] + " on 1.17 looks where 1.17 writes", WorkflowInvocation.find(base, "1.17.0", tool,
                    WorkflowInvocation.APPLY, WorkflowInvocation.APPLY_SKILL));
            for (File f : base.toFile().listFiles() == null ? new File[0] : base.toFile().listFiles()) FileUtil.delete(f);
        }
    }

    /** Qwen on 1.6 wrote its explore command as TOML: the explore prompt takes its instructions from that file. */
    public void testTheExplorePromptReadsTheReleasesCommandFile() throws Exception {
        String toml = capturedCommand("1.6.0", "qwen");
        assertTrue("sanity: 1.6 wrote TOML", toml.endsWith(".toml"));
        write(toml, "description = \"Explore\"\nprompt = \"\"\"Think it through.\"\"\"\n");
        ExplorePromptService explore = new ExplorePromptService(getProject());
        explore.setCandidateToolsForTest(() -> List.of(AiToolRegistry.byId("qwen")));
        getProject().getService(AiToolDetectionService.class).setCliVersionForTest(() -> "1.6.0");
        assertEquals(toml, explore.loadInstructions().sourcePath());
        getProject().getService(AiToolDetectionService.class).setCliVersionForTest(() -> "1.17.0");
        assertTrue("on 1.17 Qwen's command is Markdown", explore.loadInstructions().isBuiltInDefault());
    }
}
