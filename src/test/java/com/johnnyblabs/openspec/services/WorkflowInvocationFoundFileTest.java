package com.johnnyblabs.openspec.services;



import com.johnnyblabs.openspec.CliFixtureSuite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link WorkflowInvocation#find} says which file its handoff runs, and whether that's a command file. The machine-wide
 * case installs a skill text 2.4.1 wrote, so the class replays a capture.
 */
@CliFixtureSuite
class WorkflowInvocationFoundFileTest {

    private static final AiToolRegistry.AiTool CLAUDE = AiToolRegistry.byName("Claude Code");

    @Test
    void aSkillHandoffCarriesItsSkillFile(@TempDir Path base) throws Exception {
        Path skill = base.resolve(".claude/skills").resolve(WorkflowInvocation.ARCHIVE_SKILL).resolve("SKILL.md");
        Files.createDirectories(skill.getParent());
        Files.writeString(skill, "x");

        WorkflowInvocation.Found found = WorkflowInvocation.find(base, "2.4.1", List.of(CLAUDE),
                WorkflowInvocation.ARCHIVE, WorkflowInvocation.ARCHIVE_SKILL);

        assertNotNull(found);
        assertFalse(found.command());
        assertEquals(skill, found.file());
    }

    @Test
    void aCommandHandoffCarriesItsCommandFile(@TempDir Path base) throws Exception {
        String release = "1.17.0";
        String relative = AiToolRegistry.commandPath(CLAUDE, WorkflowInvocation.ARCHIVE, release);
        assertNotNull("1.x writes Claude Code's commands", relative);
        Path command = base.resolve(relative);
        Files.createDirectories(command.getParent());
        Files.writeString(command, "x");

        WorkflowInvocation.Found found = WorkflowInvocation.find(base, release, List.of(CLAUDE),
                WorkflowInvocation.ARCHIVE, WorkflowInvocation.ARCHIVE_SKILL);

        assertNotNull(found);
        assertTrue(found.command(), found.invocation());
        assertEquals(command, found.file());
    }

    @Test
    void anAmazonQPromptFileIsACommand(@TempDir Path base) throws Exception {
        AiToolRegistry.AiTool amazonQ = AiToolRegistry.byId("amazon-q");
        String release = "1.17.0";
        String relative = AiToolRegistry.commandPath(amazonQ, WorkflowInvocation.ARCHIVE, release);
        assertNotNull(relative, "1.x writes Amazon Q's prompt files");
        Path command = base.resolve(relative);
        Files.createDirectories(command.getParent());
        Files.writeString(command, "x");

        WorkflowInvocation.Found found = WorkflowInvocation.find(base, release, List.of(amazonQ),
                WorkflowInvocation.ARCHIVE, WorkflowInvocation.ARCHIVE_SKILL);

        assertNotNull(found);
        assertTrue(found.invocation().startsWith("@"), found.invocation());
        assertTrue(found.command());
        assertEquals(command, found.file());
    }

    @Test
    void aMachineSkillHandoffCarriesItsSkillFile(@TempDir Path root) throws Exception {
        Path base = Files.createDirectories(root.resolve("project"));
        Path home = root.resolve("home");
        Path skill = home.resolve(".claude/skills").resolve(WorkflowInvocation.ARCHIVE_SKILL).resolve("SKILL.md");
        Files.createDirectories(skill.getParent());
        Files.writeString(skill, com.google.gson.JsonParser.parseString(Files.readString(
                        com.johnnyblabs.openspec.util.FixtureVersions.CLI.resolve("2.4.1/skill-2x/init-texts.json")))
                .getAsJsonObject().getAsJsonObject("cases").getAsJsonObject("all")
                .getAsJsonObject(WorkflowInvocation.ARCHIVE_SKILL).get("text").getAsString());
        HomeSkills skills = HomeSkills.scan(home, MachineEnvForTest.at(home));

        WorkflowInvocation.Found found = WorkflowInvocation.find(base, "2.4.1", List.of(CLAUDE),
                WorkflowInvocation.ARCHIVE, WorkflowInvocation.ARCHIVE_SKILL, skills, CLAUDE, () -> false);

        assertNotNull(found, "the machine-wide skill is found");
        assertFalse(found.command());
        assertEquals(skill, found.file());
    }
}
