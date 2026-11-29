package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.services.AiToolRegistry.AiTool;
import com.johnnyblabs.openspec.util.SymlinkProbe;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link SkillLocator} finds a tool's skill in each place a release leaves it, in the project and in the home
 * directory, and never hands a tool a shared skill that isn't its. The shapes Windows hosts have (copies, link text)
 * run everywhere; real links run where the host can make them.
 */
class SkillLocatorTest {

    static final String SKILL = WorkflowInvocation.EXPLORE_SKILL;

    @TempDir
    Path tmp;

    private Path project() throws IOException {
        return Files.createDirectories(tmp.resolve("project"));
    }

    private Path home() throws IOException {
        return Files.createDirectories(tmp.resolve("home"));
    }

    private static AiTool tool(String id) {
        return AiToolRegistry.byId(id);
    }

    private static Path shared(Path root) throws IOException {
        Path file = root.resolve(".agents/skills").resolve(SKILL).resolve("SKILL.md");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "shared\n");
        return file;
    }

    private static void list(Path project, String content) throws IOException {
        Files.createDirectories(SkillToolList.path(project).getParent());
        Files.writeString(SkillToolList.path(project), content);
    }

    private static Path find(Path project, HomeSkills home, String tool) {
        return SkillLocator.find(project, home, tool(tool), SKILL, "2.2.0", () -> false);
    }

    @Test
    void aListedSkillsOnlyToolReadsTheSharedCopy() throws IOException {
        Path p = project();
        Path file = shared(p);
        list(p, "cursor\ngithub-copilot\n");
        assertEquals(file, find(p, HomeSkills.NONE, "cursor"));
        assertEquals(file, find(p, HomeSkills.NONE, "github-copilot"));
    }

    /** Every 2.x tool's skills sit in .agents/skills, so the folder alone names no tool. */
    @Test
    void anUnlistedToolWithNoFilesOfItsOwnGetsNothing() throws IOException {
        Path p = project();
        shared(p);
        list(p, "cursor\n");
        assertNull(find(p, HomeSkills.NONE, "github-copilot"));
        assertNull(find(p, HomeSkills.NONE, "claude"));
    }

    /** Amp's, Codex's and Zed's own folder is .agents: a list naming another tool makes the shared copy not theirs. */
    @Test
    void aSharedFolderToolTheListLeavesOutGetsNothing() throws IOException {
        Path p = project();
        shared(p);
        list(p, "cursor\n");
        assertNull(find(p, HomeSkills.NONE, "amp"));
        assertNull(find(p, HomeSkills.NONE, "codex"));
        list(p, "codex\n");
        assertNotNull(find(p, HomeSkills.NONE, "codex"), "a 1.x marker names its owner");
    }

    @Test
    void aCopyInTheLinkFolderIsFoundWithoutAList() throws IOException {
        Path p = project();
        shared(p);
        Path copy = p.resolve(".claude/skills").resolve(SKILL).resolve("SKILL.md");
        Files.createDirectories(copy.getParent());
        Files.writeString(copy, "copy\n");
        assertEquals(copy, find(p, HomeSkills.NONE, "claude"));
    }

    /**
     * Link text is no file, so it counts only through the shared folder, which counts only for a listed tool
     * (2.2.0 skill-lookup: claude, link text: none and other false, listed and own-files true).
     */
    @Test
    void linkTextCountsOnlyThroughTheSharedFolderOfAListedTool() throws IOException {
        Path p = project();
        Path file = shared(p);
        Files.createDirectories(p.resolve(".claude/skills"));
        Files.writeString(p.resolve(".claude/skills").resolve(SKILL), "../../.agents/skills/" + SKILL);
        assertNull(find(p, HomeSkills.NONE, "claude"), "unlisted: no file at the link text");
        list(p, "claude\n");
        assertEquals(file, find(p, HomeSkills.NONE, "claude"));
    }

    @Test
    void linkTextWithNoSharedCopyFindsNothing() throws IOException {
        Path p = project();
        Files.createDirectories(p.resolve(".claude/skills"));
        Files.writeString(p.resolve(".claude/skills").resolve(SKILL), "../../.agents/skills/" + SKILL);
        assertNull(find(p, HomeSkills.NONE, "claude"));
    }

    /** A project set up by 2.0 keeps EasyCode's link folder, which 2.1 no longer uses. */
    @Test
    void a20LinkFolderIsStillRead() throws IOException {
        Path p = project();
        Path copy = p.resolve(".easycode/skills").resolve(SKILL).resolve("SKILL.md");
        Files.createDirectories(copy.getParent());
        Files.writeString(copy, "copy\n");
        assertEquals(copy, find(p, HomeSkills.NONE, "easycode"));
    }

    @Test
    void a1xCopyInTheToolsOwnFolderIsFound() throws IOException {
        Path p = project();
        Path copy = p.resolve(".cursor/skills").resolve(SKILL).resolve("SKILL.md");
        Files.createDirectories(copy.getParent());
        Files.writeString(copy, "1.x copy\n");
        assertEquals(copy, find(p, HomeSkills.NONE, "cursor"));
    }

    /** On 2.x the shared copy is a tool's only when the list names it (2.2.0 skill-lookup: codex, .agents/skills). */
    @Test
    void theSharedCopyIsASharedFolderToolsOnlyWhenListed() throws IOException {
        Path p = project();
        Path file = shared(p);
        assertNull(find(p, HomeSkills.NONE, "codex"));
        list(p, "codex\n");
        assertEquals(file, find(p, HomeSkills.NONE, "codex"));
    }

    @Test
    void aLegacyFolderIsFound() throws IOException {
        Path p = project();
        Path legacy = p.resolve(".codex/skills").resolve(SKILL).resolve("SKILL.md");
        Files.createDirectories(legacy.getParent());
        Files.writeString(legacy, "legacy\n");
        assertEquals(legacy, find(p, HomeSkills.NONE, "codex"));
    }

    @Nested
    class HomeDirectory {
        @Test
        void aHomeLinkFolderCopyIsFound() throws IOException {
            Path h = home();
            Path copy = h.resolve(".claude/skills").resolve(SKILL).resolve("SKILL.md");
            Files.createDirectories(copy.getParent());
            Files.writeString(copy, "home copy\n");
            assertEquals(copy, find(project(), HomeSkills.scan(h, MachineEnvForTest.at(h)), "claude"));
        }

        /**
         * Upstream installs a tool's machine skills in its installer agent's folder, else the shared one
         * ({@code installGlobalSkills}): Codex and Cursor are universal agents, so theirs are in ~/.agents/skills,
         * preferred or not; Claude's are in ~/.claude/skills.
         */
        /** Only 2.1+ installs skills for the machine: a 2.0 or 1.x CLI gets no machine step; with no CLI it stays. */
        @Test
        void theMachineStepIsFor21AndLaterOrNoCli() throws IOException {
            Path h = home();
            Path file = shared(h);
            HomeSkills home = HomeSkills.scan(h, MachineEnvForTest.at(h));
            Path p = project();
            AiToolRegistry.AiTool agents = tool("agents");
            assertNull(SkillLocator.find(p, home, agents, SKILL, "2.0.0", () -> false));
            assertNull(SkillLocator.find(p, home, agents, SKILL, "1.17.0", () -> false));
            assertEquals(file, SkillLocator.find(p, home, agents, SKILL, "2.1.0", () -> false));
            assertEquals(file, SkillLocator.find(p, home, agents, SKILL, null, () -> false), "no CLI: a machine skill says 2.1+");
        }

        /**
         * Upstream installs a tool's machine skills in its installer agent's folder, else the shared one
         * ({@code installGlobalSkills}). The shared folder is readGlobalSkills' {@code universal} agent, no particular
         * tool's: it goes to upstream's universal entry or the preferred tool, not to Cursor unasked. Claude's are in
         * ~/.claude/skills.
         */
        @Test
        void aToolsMachineSkillIsInTheFolderUpstreamInstallsItTo() throws IOException {
            Path h = home();
            Path file = shared(h);
            Path claudes = h.resolve(".claude/skills").resolve(SKILL).resolve("SKILL.md");
            Files.createDirectories(claudes.getParent());
            Files.writeString(claudes, "claude machine\n");
            HomeSkills home = HomeSkills.scan(h, MachineEnvForTest.at(h));
            SkillLocator.Lookup lookup = new SkillLocator.Lookup(project(), home, "2.2.0", () -> false);
            assertEquals(file, lookup.machine(tool("agents"), SKILL, false));
            assertNull(lookup.machine(tool("cursor"), SKILL, false), "the shared folder isn't Cursor's unasked");
            assertEquals(file, lookup.machine(tool("cursor"), SKILL, true), "the preferred tool reads it");
            assertEquals(claudes, lookup.machine(tool("claude"), SKILL, false));
        }

        /** With no skill in the project, the shared machine skill goes to the preferred tool, in candidate order. */
        @Test
        void theHandoffGivesTheSharedMachineSkillToThePreferredTool() throws IOException {
            Path h = home();
            shared(h);
            HomeSkills home = HomeSkills.scan(h, MachineEnvForTest.at(h));
            Path p = project();
            java.util.List<AiToolRegistry.AiTool> candidates = new java.util.ArrayList<>(java.util.List.of(tool("cursor")));
            candidates.addAll(AiToolRegistry.all());
            WorkflowInvocation.Found found = WorkflowInvocation.find(p, "2.2.0", candidates, WorkflowInvocation.EXPLORE,
                    SKILL, home, tool("cursor"), () -> false);
            assertNotNull(found);
            assertEquals("cursor", found.tool().id());
            WorkflowInvocation.Found unasked = WorkflowInvocation.find(p, "2.2.0", AiToolRegistry.all(),
                    WorkflowInvocation.EXPLORE, SKILL, home, null, () -> false);
            assertNotNull(unasked);
            assertEquals("agents", unasked.tool().id(), "with no preferred tool, upstream's universal entry");
        }

        /** Only a project with no skill of its own uses the machine's (upstream's projectHasOwnSkills). */
        @Test
        void aProjectWithItsOwnSkillNeverUsesTheMachines() throws IOException {
            Path h = home();
            shared(h);
            HomeSkills home = HomeSkills.scan(h, MachineEnvForTest.at(h));
            Path p = project();
            Path own = p.resolve(".claude/skills").resolve(SKILL).resolve("SKILL.md");
            Files.createDirectories(own.getParent());
            Files.writeString(own, "project\n");
            SkillLocator.Lookup lookup = new SkillLocator.Lookup(p, home, "2.2.0", () -> true);
            assertNull(lookup.machine(tool("agents"), SKILL, true), "a project with skills of its own");
            // The handoff takes Claude's project skill before any machine step: the verdict is never even asked.
            WorkflowInvocation.Found found = WorkflowInvocation.find(p, "2.2.0", AiToolRegistry.all(),
                    WorkflowInvocation.EXPLORE, SKILL, home, null, () -> { throw new AssertionError("the machine step ran"); });
            assertNotNull(found);
            assertEquals("claude", found.tool().id());
        }

        @Test
        void a1xHomeToolFolderIsFound() throws IOException {
            Path h = home();
            Path file = h.resolve(".minimax/skills").resolve(SKILL).resolve("SKILL.md");
            Files.createDirectories(file.getParent());
            Files.writeString(file, "minimax\n");
            assertEquals(file, find(project(), HomeSkills.scan(h, MachineEnvForTest.at(h)), "minimax-code"));
        }

        @Test
        void theProjectWinsOverHome() throws IOException {
            Path p = project();
            Path projectFile = shared(p);
            list(p, "cursor\n");
            shared(home());
            assertEquals(projectFile, find(p, HomeSkills.scan(tmp.resolve("home"), MachineEnvForTest.at(tmp.resolve("home"))), "cursor"));
        }

        @Test
        void theSnapshotIsReadOnce() throws IOException {
            Path h = home();
            HomeSkills home = HomeSkills.scan(h, MachineEnvForTest.at(h));
            shared(h); // written after the scan
            assertNull(find(project(), home, "codex"), "a snapshot never reads the disk again");
            assertTrue(home.isEmpty());
        }
    }

    @Nested
    class Links {
        @Test
        void aLinkIsFollowed() throws IOException {
            SymlinkProbe.requireLinks(tmp);
            Path p = project();
            shared(p);
            Files.createDirectories(p.resolve(".claude/skills"));
            Files.createSymbolicLink(p.resolve(".claude/skills").resolve(SKILL), Path.of("../../.agents/skills/" + SKILL));
            Path found = find(p, HomeSkills.NONE, "claude");
            assertNotNull(found);
            assertEquals("shared\n", Files.readString(found));
        }

        @Test
        void aBrokenLinkFindsNothing() throws IOException {
            SymlinkProbe.requireLinks(tmp);
            Path p = project();
            Files.createDirectories(p.resolve(".claude/skills"));
            Files.createSymbolicLink(p.resolve(".claude/skills").resolve(SKILL), Path.of("../../.agents/skills/" + SKILL));
            assertNull(find(p, HomeSkills.NONE, "claude"));
        }

        @Test
        void aMachineWideLinkIsFollowed() throws IOException {
            SymlinkProbe.requireLinks(tmp);
            Path h = home();
            shared(h);
            Files.createDirectories(h.resolve(".claude/skills"));
            Files.createSymbolicLink(h.resolve(".claude/skills").resolve(SKILL), Path.of("../../.agents/skills/" + SKILL));
            assertNotNull(find(project(), HomeSkills.scan(h, MachineEnvForTest.at(h)), "claude"));
        }
    }
}
