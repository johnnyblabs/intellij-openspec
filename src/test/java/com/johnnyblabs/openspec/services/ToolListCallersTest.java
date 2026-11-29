package com.johnnyblabs.openspec.services;

import com.intellij.openapi.util.io.FileUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.johnnyblabs.openspec.settings.OpenSpecSettings;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Each reader of the tool list takes the release from the detected CLI, through the real services: the same project
 * reads differently on 1.17 (the file is the shared folder's owner marker; two lines name no tool) and on 2.x.
 */
public class ToolListCallersTest extends BasePlatformTestCase {

    private Path base;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        base = Path.of(getProject().getBasePath());
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            service().setCliVersionForTest(null);
            for (File f : base.toFile().listFiles() == null ? new File[0] : base.toFile().listFiles()) FileUtil.delete(f);
        } finally {
            super.tearDown();
        }
    }

    private AiToolDetectionService service() {
        return getProject().getService(AiToolDetectionService.class);
    }

    private void layOut(String list, String... sharedSkills) throws Exception {
        Files.createDirectories(SkillToolList.path(base).getParent());
        Files.writeString(SkillToolList.path(base), list);
        for (String skill : sharedSkills) {
            Path f = base.resolve(".agents/skills").resolve(skill).resolve("SKILL.md");
            Files.createDirectories(f.getParent());
            Files.writeString(f, "Run.\n");
        }
    }

    private void cliAt(String version) {
        service().setCliVersionForTest(() -> version);
    }

    /**
     * Upstream's projectHasOwnSkills decides the machine step: a project with a skill of its own (Claude's propose) uses
     * no machine skill, even for a workflow it lacks (verify, explore) that the machine has in Claude's folder. Without
     * a skill of its own, the machine's is used.
     */
    public void testAProjectWithSkillsOfItsOwnUsesNoMachineSkill() throws Exception {
        Path home = Files.createTempDirectory("machine-home");
        GlobalSkillsCache cache = GlobalSkillsCache.getInstance(getProject());
        try {
            for (String skill : java.util.List.of(WorkflowInvocation.VERIFY_SKILL, WorkflowInvocation.EXPLORE_SKILL)) {
                Path f = home.resolve(".claude/skills").resolve(skill).resolve("SKILL.md");
                Files.createDirectories(f.getParent());
                Files.writeString(f, "---\nname: " + skill + "\n---\n\nRun the machine's " + skill + ".\n");
            }
            GlobalSkillsCacheTestSupport.setHome(cache, () -> home);
            AiToolDetectionService.setHomeForTest(home);
            OpenSpecSettings.getInstance(getProject()).setPreferredTool("Claude Code");
            cliAt("2.2.0");

            // No skill of its own: the machine's verify skill in Claude's folder is the handoff.
            assertNotNull(GlobalSkillsCacheTestSupport.offEdt(() ->
                    WorkflowInvocation.find(getProject(), WorkflowInvocation.VERIFY, WorkflowInvocation.VERIFY_SKILL)));

            Path own = base.resolve(".claude/skills/openspec-propose/SKILL.md");
            Files.createDirectories(own.getParent());
            Files.writeString(own, "Run.\n");
            cache.invalidate();
            WorkflowInvocation.Found withOwn = GlobalSkillsCacheTestSupport.offEdt(() ->
                    WorkflowInvocation.find(getProject(), WorkflowInvocation.VERIFY, WorkflowInvocation.VERIFY_SKILL));
            assertNull("the project has a skill of its own", withOwn);
            ExplorePromptService explore = getProject().getService(ExplorePromptService.class);
            String source = GlobalSkillsCacheTestSupport.offEdt(() -> explore.loadInstructions().sourcePath());
            assertNull("Explore takes no machine skill either", source);
        } finally {
            GlobalSkillsCacheTestSupport.setHome(cache, null);
            AiToolDetectionService.setHomeForTest(null);
            FileUtil.delete(home.toFile());
        }
    }

    /** A workflow's invocation, from the project: Claude, listed on 2.x, isn't on 1.17. */
    public void testAWorkflowInvocationFollowsTheDetectedRelease() throws Exception {
        layOut("claude\ncursor\n", WorkflowInvocation.APPLY_SKILL);
        OpenSpecSettings.getInstance(getProject()).setPreferredTool("Claude Code");
        cliAt("2.2.0");
        WorkflowInvocation.Found on22 = WorkflowInvocation.find(getProject(), WorkflowInvocation.APPLY, WorkflowInvocation.APPLY_SKILL);
        assertNotNull(on22);
        assertEquals("claude", on22.tool().id());
        cliAt("1.17.0");
        WorkflowInvocation.Found on117 = WorkflowInvocation.find(getProject(), WorkflowInvocation.APPLY, WorkflowInvocation.APPLY_SKILL);
        assertTrue(String.valueOf(on117), on117 == null || !"claude".equals(on117.tool().id()));
    }

    /** The explore prompt's instructions, through the service's own version: the shared skill only where Claude is listed. */
    public void testTheExplorePromptFollowsTheDetectedRelease() throws Exception {
        layOut("claude\ncursor\n", WorkflowInvocation.EXPLORE_SKILL);
        ExplorePromptService explore = new ExplorePromptService(getProject());
        explore.setCandidateToolsForTest(() -> List.of(AiToolRegistry.byId("claude")));
        cliAt("2.2.0");
        assertEquals(".agents/skills/openspec-explore/SKILL.md", explore.loadInstructions().sourcePath());
        cliAt("1.17.0");
        assertTrue(explore.loadInstructions().isBuiltInDefault());
    }

    /** The "via shared .agents skills" note: 2.0 resolves no aliases, so a windsurf line lists no Devin. */
    public void testTheSharedFolderNoteFollowsTheDetectedRelease() throws Exception {
        layOut("windsurf\n", WorkflowInvocation.EXPLORE_SKILL);
        AiToolRegistry.AiTool devin = AiToolRegistry.byId("devin");
        cliAt("2.1.0");
        assertTrue(service().viaSharedFolder(base, devin));
        cliAt("2.0.0");
        assertFalse(service().viaSharedFolder(base, devin));
    }

    /** The panel's apply handoff, from the project: its version decides whether Claude has the shared skill. */
    public void testTheApplyHandoffFollowsTheDetectedRelease() throws Exception {
        layOut("claude\ncursor\n", WorkflowInvocation.APPLY_SKILL);
        cliAt("2.2.0");
        assertNotNull(com.johnnyblabs.openspec.toolwindow.WorkflowActionPanelTestAccess.applyHandoff(getProject(), "Claude Code", "my-change"));
        cliAt("1.17.0");
        assertNull(com.johnnyblabs.openspec.toolwindow.WorkflowActionPanelTestAccess.applyHandoff(getProject(), "Claude Code", "my-change"));
    }
}
