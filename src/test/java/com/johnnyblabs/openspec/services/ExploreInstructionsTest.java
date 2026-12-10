package com.johnnyblabs.openspec.services;

import com.intellij.openapi.project.Project;
import com.johnnyblabs.openspec.services.AiToolRegistry.AiTool;
import com.johnnyblabs.openspec.services.ExplorePromptService.Delivery;
import com.johnnyblabs.openspec.services.ExplorePromptService.Instructions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Which generated explore file the prompt uses, how its body is read, and the Direct API preamble. The files are the
 * real ones {@code openspec init} generated ({@code fixtures/cli/<version>/explore/}).
 */
class ExploreInstructionsTest {

    /**
     * The 1.x release these captures come from. They cover 1.x delivery (skills, commands or both) and the /opsx command
     * files, which CLI 2.x retired, so they don't follow the plugin's target; 2.x lookups are covered by the skills
     * layout tests.
     */
    private static final String ONE_X = "1.17.0";


    private static final Path FIXTURES = AiToolRegistryContractTest.FIXTURES.resolve(ONE_X)
            .resolve("explore");

    @TempDir Path project;
    @TempDir Path home;
    private ExplorePromptService service;

    @BeforeEach
    void setUp() {
        Project p = mock(Project.class);
        when(p.getBasePath()).thenReturn(project.toString());
        service = new ExplorePromptService(p);
        service.setCliVersionForTest(() -> null);
    }

    private static AiTool tool(String id) {
        return requireNonNull(AiToolRegistry.byId(id), id);
    }

    private static <T> T requireNonNull(T value, String what) {
        assertNotNull(value, what);
        return value;
    }

    private void place(String relative, String fixture) throws IOException {
        Path target = project.resolve(relative);
        Files.createDirectories(target.getParent());
        Files.copy(FIXTURES.resolve(fixture), target);
    }

    private static String fixture(String name) throws IOException {
        return Files.readString(FIXTURES.resolve(name));
    }

    @Test
    void aToolsSkillWinsOverItsOwnCommand() throws IOException {
        place(".claude/skills/openspec-explore/SKILL.md", "claude-skill-both.md");
        place(".claude/commands/opsx/explore.md", "claude-command.md");
        service.setCandidateToolsForTest(() -> List.of(tool("claude")));

        Instructions instructions = service.loadInstructions();

        assertEquals(".claude/skills/openspec-explore/SKILL.md", instructions.sourcePath());
    }

    @Test
    void theLookupReportsTheToolAndWhichOfItsExploreFilesExist() throws IOException {
        place(".claude/skills/openspec-explore/SKILL.md", "claude-skill-both.md");
        place(".claude/commands/opsx/explore.md", "claude-command.md");
        service.setCandidateToolsForTest(() -> List.of(tool("claude")));

        Instructions instructions = service.loadInstructions();

        assertEquals(".claude/skills/openspec-explore/SKILL.md", instructions.sourcePath(), "the skill is the source");
        assertEquals("claude", instructions.tool().id());
        assertTrue(instructions.hasSkill());
        assertTrue(instructions.hasCommand(), "the command exists too, which decides upstream's invocation");
    }

    @Test
    void exploreHandsOffTheSkillOverALeftoverCommandOnTwoXAndTheCommandOnOneX() throws IOException {
        place(".claude/skills/openspec-explore/SKILL.md", "claude-skill-both.md");
        place(".claude/commands/opsx/explore.md", "claude-command.md");
        service.setCandidateToolsForTest(() -> List.of(tool("claude")));

        service.setCliVersionForTest(() -> "2.2.0");
        assertEquals("/openspec-explore why caching",
                service.build("why caching", ExplorePromptService.Delivery.AGENT).handoff(), "2.x names the skill");
        service.setCliVersionForTest(() -> "1.17.0");
        assertEquals("/opsx:explore why caching",
                service.build("why caching", ExplorePromptService.Delivery.AGENT).handoff(), "1.x: the command wins");
    }

    @Test
    void onTwoXALeftoverAmazonQExploreIsNotHandedOff() throws IOException {
        // 2.x has no Amazon Q, and removes its 1.x files on the next init or update.
        Path prompt = project.resolve(".amazonq/prompts/opsx-explore.md");
        Files.createDirectories(prompt.getParent());
        Files.writeString(prompt, "Run.\n");
        service.setCandidateToolsForTest(() -> List.of(tool("amazon-q")));

        service.setCliVersionForTest(() -> "2.2.0");
        assertNull(service.loadInstructions().tool(), "2.2.0: no Amazon Q");
        service.setCliVersionForTest(() -> "1.17.0");
        assertEquals("amazon-q", service.loadInstructions().tool().id(), "1.17.0 still has it");
    }

    @Test
    void directApiStillGetsTheExpandedPromptWhenTheToolHasExplore() throws IOException {
        place(".claude/commands/opsx/explore.md", "claude-command.md");
        service.setCandidateToolsForTest(() -> List.of(tool("claude")));

        ExplorePromptService.Prompt agent = service.build("why caching", ExplorePromptService.Delivery.AGENT);
        ExplorePromptService.Prompt direct = service.build("why caching", ExplorePromptService.Delivery.DIRECT_API);

        assertEquals("/opsx:explore why caching", agent.text(), "an agent with the command gets what to type");
        assertEquals("/opsx:explore why caching", agent.handoff());
        assertTrue(direct.text().startsWith(ExplorePromptService.DIRECT_API_PREAMBLE), "a model has no tools");
        assertNull(direct.handoff());
        assertTrue(direct.text().contains("why caching"));
    }

    @Test
    void theBuiltInDefaultReportsNoTool() {
        service.setCandidateToolsForTest(() -> List.of(tool("claude")));

        Instructions instructions = service.loadInstructions();

        assertTrue(instructions.isBuiltInDefault());
        assertNull(instructions.tool());
        assertFalse(instructions.hasCommand() || instructions.hasSkill());
    }

    @Test
    void theCommandIsUsedWhenTheToolHasNoSkill() throws IOException {
        place(".cursor/commands/opsx-explore.md", "cursor-command.md");
        service.setCandidateToolsForTest(() -> List.of(tool("cursor")));

        Instructions instructions = service.loadInstructions();

        assertEquals(".cursor/commands/opsx-explore.md", instructions.sourcePath());
        assertEquals(ExplorePromptService.extractBody(".md", fixture("cursor-command.md")), instructions.text());
    }

    @Test
    void theFirstCandidateToolWins() throws IOException {
        place(".claude/skills/openspec-explore/SKILL.md", "claude-skill-both.md");
        place(".cursor/commands/opsx-explore.md", "cursor-command.md");
        service.setCandidateToolsForTest(() -> List.of(tool("cursor"), tool("claude")));

        assertEquals(".cursor/commands/opsx-explore.md", service.loadInstructions().sourcePath());
    }

    /**
     * A shared copy with no marker is its inferred owner's. This copy names {@code $openspec-explore}, Codex's wording,
     * so 1.10.0 and 1.17.0's own getToolSkillStatus count it for Codex alone, not for Zed or the universal entry.
     */
    @Test
    void theSharedAgentsSkillIsItsInferredOwnersNotEveryToolThatSharesTheRoot() throws IOException {
        place(".agents/skills/openspec-explore/SKILL.md", "agents-skill.md");
        for (String other : List.of("zed", "agents")) {
            service.setCandidateToolsForTest(() -> List.of(tool(other)));
            assertNull(service.loadInstructions().sourcePath(), other + " doesn't own the root");
        }
        service.setCandidateToolsForTest(() -> List.of(tool("codex")));
        assertEquals(".agents/skills/openspec-explore/SKILL.md", service.loadInstructions().sourcePath());
    }

    @Test
    void withNoGeneratedFileTheBuiltInDefaultIsUsedAndSaysSo() {
        service.setCandidateToolsForTest(() -> List.of(tool("cursor")));

        Instructions instructions = service.loadInstructions();

        assertTrue(instructions.isBuiltInDefault());
        assertNull(instructions.sourcePath());
        assertEquals(ExplorePromptService.DEFAULT_EXPLORE_PROMPT, instructions.text());
    }

    @Test
    void aTomlCommandsPromptBodyIsTaken() throws IOException {
        String toml = fixture("gemini-command.toml");
        String body = ExplorePromptService.extractBody(".gemini/commands/opsx/explore.toml", toml);

        assertNotNull(body);
        assertTrue(body.startsWith("Enter explore mode. Think deeply."), body.substring(0, 60));
        assertTrue(body.endsWith("Including the user's and your own"), body.substring(body.length() - 60));
        assertFalse(body.contains("prompt = \"\"\""));
        assertFalse(body.contains("description ="));
    }

    @Test
    void aTomlFileWithoutAPromptFallsThroughToTheNextCandidate() throws IOException {
        Files.createDirectories(project.resolve(".gemini/commands/opsx"));
        Files.writeString(project.resolve(".gemini/commands/opsx/explore.toml"), "description = \"no prompt here\"\n");
        place(".claude/skills/openspec-explore/SKILL.md", "claude-skill-both.md");
        service.setCandidateToolsForTest(() -> List.of(tool("gemini"), tool("claude")));

        assertEquals(".claude/skills/openspec-explore/SKILL.md", service.loadInstructions().sourcePath());
    }

    @Test
    void aSkillsFrontmatterIsStripped() throws IOException {
        String skill = fixture("claude-skill-both.md");
        assertTrue(skill.startsWith("---"), "the captured skill has frontmatter");

        String body = ExplorePromptService.extractBody(".claude/skills/openspec-explore/SKILL.md", skill);

        assertTrue(body.startsWith("Enter explore mode."), body.substring(0, 40));
        assertFalse(body.contains("generatedBy"));
    }

    @Test
    void theGeneratedHandoffsReachThePromptUnchanged() throws IOException {
        place(".claude/skills/openspec-explore/SKILL.md", "claude-skill-explore-only.md");
        service.setCandidateToolsForTest(() -> List.of(tool("claude")));

        String text = service.loadInstructions().text();

        assertTrue(text.contains("I can capture this as a change"), "the explore-only profile's own handoff");
        assertFalse(text.contains("/opsx:propose"), "no handoff to a workflow the profile doesn't install");
    }

    @Test
    void onCli21TheSharedSkillsOwnHandoffReachesThePrompt() throws IOException {
        // CLI 2.x keeps the skill once in .agents/skills and links Claude's folder to it, so Claude reads it through
        // .claude/skills; its handoff wording changed from 1.17's.
        Path captured = AiToolRegistryContractTest.FIXTURES.resolve("2.1.1").resolve("explore/claude-skill-explore-only.md");
        Path target = project.resolve(".claude/skills/openspec-explore/SKILL.md");
        Files.createDirectories(target.getParent());
        Files.copy(captured, target);
        service.setCandidateToolsForTest(() -> List.of(tool("claude")));

        String text = service.loadInstructions().text();

        assertTrue(text.contains("Would you like me to capture this as a change?"), "2.1.1's own handoff");
        assertFalse(text.contains("/opsx:"), "2.x has no /opsx commands");
    }

    @Test
    void theFrontmatterStripKeepsTheWholeBodyDespiteItsHorizontalRules() throws IOException {
        List<String> lines = Files.readAllLines(FIXTURES.resolve("claude-skill-both.md"));
        assertEquals("---", lines.get(10), "the captured skill's frontmatter ends on line 11");
        assertTrue(lines.subList(11, lines.size()).contains("---"), "the body has its own horizontal rules");
        String expected = String.join("\n", lines.subList(11, lines.size())).strip();

        assertEquals(expected, ExplorePromptService.extractBody("SKILL.md", fixture("claude-skill-both.md")));
    }

    @Test
    void aTomlCommandsBodyEqualsTheSameCommandInMarkdown() throws IOException {
        // Two captured formats of the same generated command check each other; no expected text is written here.
        String fromToml = ExplorePromptService.extractBody("explore.toml", fixture("gemini-command.toml"));
        String fromMarkdown = ExplorePromptService.extractBody("explore.md", fixture("claude-command.md"));

        assertEquals(fromMarkdown, fromToml);
    }

    @Test
    void theCapturedSkillsDifferByDeliveryMode() throws IOException {
        assertNotEquals(fixture("claude-skill-both.md"), fixture("claude-skill-skills.md"),
                "delivery: skills rewrites the handoffs, so the two captures can't be the same file");
    }

    @Test
    void aCommandsOnlyToolThatDetectionMissesIsStillFound() throws IOException {
        // Under delivery: commands, Cline writes only .clinerules/, which isn't one of its detection paths.
        Path target = project.resolve(".clinerules/workflows/opsx-explore.md");
        Files.createDirectories(target.getParent());
        Files.copy(FIXTURES.resolve("cursor-command.md"), target);
        // The real candidate list: no Settings and no detection on this project, so it is the registry tail.
        service.setCandidateToolsForTest(null);

        assertEquals(".clinerules/workflows/opsx-explore.md", service.loadInstructions().sourcePath());
    }

    @Test
    void aDirectApiPromptStartsWithThePreambleThenInstructionsContextAndTopic() throws IOException {
        place(".claude/skills/openspec-explore/SKILL.md", "claude-skill-both.md");
        service.setCandidateToolsForTest(() -> List.of(tool("claude")));

        String text = service.build("caching", Delivery.DIRECT_API).text();

        assertTrue(text.startsWith(ExplorePromptService.DIRECT_API_PREAMBLE), text.substring(0, 80));
        int instructions = text.indexOf("Enter explore mode.");
        int topic = text.indexOf("**Topic:** caching");
        assertTrue(instructions > 0 && topic > instructions, "preamble, then instructions, then the topic");
    }

    @Test
    void anAgentPromptHasNoPreamble() throws IOException {
        place(".claude/skills/openspec-explore/SKILL.md", "claude-skill-both.md");
        service.setCandidateToolsForTest(() -> List.of(tool("claude")));

        assertFalse(service.buildPrompt("caching").contains("Note from the OpenSpec IDE plugin"));
        assertFalse(service.build("caching", Delivery.AGENT).text().contains("Note from the OpenSpec IDE plugin"));
    }

    @Test
    void thePreambleSaysWhatTheModelCantDoAndWhereCaptureLives() {
        String preamble = ExplorePromptService.DIRECT_API_PREAMBLE;

        assertTrue(preamble.contains("cannot run commands"));
        assertTrue(preamble.contains("write anything"));
        assertTrue(preamble.contains("never claim to have run or changed anything"));
        assertTrue(preamble.contains("**Propose** action"));
    }
    // --- No explore workflow: the router the agent has decides whether the default may be handed over ---

    /** The project as {@code version}'s init left it for Claude Code, without the explore skill. */
    private void initWithoutExplore(String version) throws IOException {
        com.johnnyblabs.openspec.util.FixtureLayout.materialize(com.google.gson.JsonParser.parseString(Files.readString(
                        AiToolRegistryContractTest.FIXTURES.resolve(version).resolve("detect/claude/layout.json")))
                        .getAsJsonObject(), project, home,
                com.johnnyblabs.openspec.util.FixtureLayout.LinkMode.SYMLINK_OR_COPY);
        Path explore = project.resolve(".agents/skills/openspec-explore");
        assertTrue(Files.isRegularFile(explore.resolve("SKILL.md")), "capture precondition: init installed explore");
        try (var paths = Files.walk(explore)) {
            for (Path p : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p);
        }
        service.setCliVersionForTest(() -> version);
        service.setCandidateToolsForTest(() -> List.of(tool("claude")));
    }

    @Test
    void underA2_3RouterAnAgentGetsNothingAndANoticeNamingTheExploreWorkflow() throws IOException {
        initWithoutExplore("2.3.0");

        ExplorePromptService.Prompt prompt = service.build("why caching", Delivery.AGENT);

        assertTrue(prompt.stopped());
        assertEquals("", prompt.text());
        // The mocked project has no CLI service, so the cause is the missing CLI.
        assertEquals("Explore needs your AI tool's explore workflow, which this project doesn't have. Adding it needs "
                + "the OpenSpec CLI.", prompt.stop().text());
    }

    @Test
    void underA2_2RouterTheBuiltInDefaultIsKept() throws IOException {
        initWithoutExplore("2.2.0");

        ExplorePromptService.Prompt prompt = service.build("why caching", Delivery.AGENT);

        assertFalse(prompt.stopped());
        assertTrue(prompt.instructions().isBuiltInDefault());
        assertTrue(prompt.text().startsWith(ExplorePromptService.DEFAULT_EXPLORE_PROMPT.strip().lines().findFirst().orElseThrow()));
    }

    @Test
    void directApiKeepsTheBuiltInDefaultUnderA2_3Router() throws IOException {
        initWithoutExplore("2.3.0");

        ExplorePromptService.Prompt prompt = service.build("why caching", Delivery.DIRECT_API);

        assertFalse(prompt.stopped(), "Direct API is the plugin's own conversation, not a handoff");
        assertTrue(prompt.text().startsWith(ExplorePromptService.DIRECT_API_PREAMBLE));
    }

    @Test
    void withNoRouterTheBuiltInDefaultIsKept() {
        service.setCliVersionForTest(() -> "2.3.0");
        service.setCandidateToolsForTest(() -> List.of(tool("claude")));

        ExplorePromptService.Prompt prompt = service.build("why caching", Delivery.AGENT);

        assertFalse(prompt.stopped());
        assertTrue(prompt.instructions().isBuiltInDefault());
    }
}
