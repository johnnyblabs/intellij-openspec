package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.services.AiToolRegistry.AiTool;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Contract test: a project set up by 1.17.0 (commands and skills), then run through a 2.x {@code init} and
 * {@code update} ({@code fixtures/cli/<version>/leftover-commands/}, by {@code scripts/capture-init-hints.py}). 2.x
 * removes the generated command files, keeps an edited one, and names the skill, never the command. The plugin, handed
 * the project as 2.x left it, hands off the skill; on 1.17 the same files give the command.
 */
@CliFixtureSuite
class WorkflowInvocationLeftoverContractTest {

    private static final Path CLI = Path.of("src/test/resources/fixtures/cli");
    /** The releases that captured the leftover-commands setup (no 2.1.x capture exists). */
    static final List<String> RELEASES = FixtureVersions.versionsWith("leftover-commands", List.of("2.0.0", "2.2.0", "2.3.0", "2.4.0", "2.4.1"));

    @TempDir Path root;

    private static String read(String version, String file) throws IOException {
        return Files.readString(CLI.resolve(version).resolve("leftover-commands").resolve(file)).replace("\r\n", "\n");
    }

    /** The files a step left, from files.txt's section after that step. */
    private static List<String> after(String version, String step) throws IOException {
        String text = read(version, "files.txt");
        int start = text.indexOf("after " + step + ":\n");
        assertTrue(start >= 0, "no section for " + step);
        String section = text.substring(start).split("\n", 2)[1];
        int next = section.indexOf("\nafter ");
        return (next >= 0 ? section.substring(0, next) : section).lines().map(String::strip).filter(l -> !l.isEmpty()).toList();
    }

    @Test
    void twoXKeepsOnlyTheEditedCommandAndNamesTheSkill() throws IOException {
        for (String v : RELEASES) {
            List<String> left = after(v, v + " update");
            assertEquals(List.of(".claude/commands/opsx/explore.md"),
                    left.stream().filter(f -> f.contains("/commands/") || f.contains("/prompts/")).toList(),
                    v + ": generated commands removed, the edited one kept");
            assertTrue(read(v, "init.txt").contains("Move anything worth keeping into the skill"), v);
            assertTrue(read(v, "init.txt").contains("Start your first change: /openspec-propose"), v + ": the hint names the skill");
            assertFalse(read(v, "references.txt").contains("/opsx"), v + ": no regenerated skill refers to a command");
        }
    }

    /** The project as {@code version}'s update left it: its files, the shared folder's list as written. */
    private Path projectAsLeft(String version) throws IOException {
        Path project = Files.createDirectories(root.resolve(version));
        for (String f : after(version, version + " update")) {
            if (f.endsWith(".openspec-target")) continue;
            Path file = project.resolve(f.endsWith(".md") ? f : f + "/SKILL.md"); // a tool folder's link, as a copy
            Files.createDirectories(file.getParent());
            Files.writeString(file, "Run.\n");
        }
        Path list = SkillToolList.path(project);
        Files.createDirectories(list.getParent());
        Files.writeString(list, read(version, "openspec-target.txt"));
        return project;
    }

    @Test
    void onTwoXTheSkillWinsOverTheLeftoverCommand() throws IOException {
        AiTool claude = AiToolRegistry.byId("claude");
        for (String v : RELEASES) {
            Path project = projectAsLeft(v);
            WorkflowInvocation.Found found = WorkflowInvocation.find(project, v, List.of(claude),
                    WorkflowInvocation.EXPLORE, WorkflowInvocation.EXPLORE_SKILL);
            assertNotNull(found, v);
            assertEquals("/openspec-explore", found.invocation(), v + ": the leftover /opsx:explore loses to the skill");
        }
    }

    @Test
    void onOneXTheSameFilesGiveTheCommand() throws IOException {
        Path project = projectAsLeft("2.2.0");
        WorkflowInvocation.Found found = WorkflowInvocation.find(project, "1.17.0", List.of(AiToolRegistry.byId("claude")),
                WorkflowInvocation.EXPLORE, WorkflowInvocation.EXPLORE_SKILL);
        assertNotNull(found);
        assertEquals("/opsx:explore", found.invocation(), "1.x: the command wins, as 1.17's hint names it");
    }

    @Test
    void onTwoXALeftoverCommandWithNoSkillIsStillHandedOff() throws IOException {
        Path project = Files.createDirectories(root.resolve("commands-only"));
        Path command = project.resolve(".claude/commands/opsx/explore.md");
        Files.createDirectories(command.getParent());
        Files.writeString(command, "Run.\n");
        WorkflowInvocation.Found found = WorkflowInvocation.find(project, "2.2.0", List.of(AiToolRegistry.byId("claude")),
                WorkflowInvocation.EXPLORE, WorkflowInvocation.EXPLORE_SKILL);
        assertNotNull(found, "a 1.x commands-only project not yet updated: the command still runs");
        assertEquals("/opsx:explore", found.invocation());
    }

    @Test
    void onTwoXAmazonQsLeftoverPromptsGetNoHandoff() throws IOException {
        // 1.17 wrote .amazonq/prompts/opsx-*.md; 2.x drops Amazon Q and removes them on its next init or update.
        assertTrue(read("2.2.0", "init.txt").contains("Removed 12 OpenSpec files from .amazonq/"));
        Path project = Files.createDirectories(root.resolve("amazonq-before-update"));
        for (String f : after("2.2.0", "the 1.17.0 setup")) {
            if (!f.startsWith(".amazonq/")) continue;
            Path file = project.resolve(f);
            Files.createDirectories(file.getParent());
            Files.writeString(file, "Run.\n");
        }
        AiTool amazonQ = AiToolRegistry.byId("amazon-q");
        assertNull(WorkflowInvocation.find(project, "2.2.0", List.of(amazonQ), WorkflowInvocation.EXPLORE, WorkflowInvocation.EXPLORE_SKILL),
                "2.x has no Amazon Q");
        WorkflowInvocation.Found on117 = WorkflowInvocation.find(project, "1.17.0", List.of(amazonQ),
                WorkflowInvocation.EXPLORE, WorkflowInvocation.EXPLORE_SKILL);
        assertNotNull(on117);
        assertEquals("@opsx-explore", on117.invocation(), "1.17 still has it");
    }
}
