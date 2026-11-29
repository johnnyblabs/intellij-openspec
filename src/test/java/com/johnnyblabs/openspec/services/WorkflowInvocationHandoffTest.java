package com.johnnyblabs.openspec.services;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The handoff text and how a notice shows it: upstream's wording for plain words, and an escaped, quoted first line. */
class WorkflowInvocationHandoffTest {

    private static final String SKILL = WorkflowInvocation.EXPLORE_SKILL;
    private static final String WORDS = WorkflowInvocation.plainWords(SKILL);

    @Test
    void plainWordsWithAndWithoutText() {
        assertEquals("Use the openspec-explore skill with \"why caching\"", WorkflowInvocation.handoff(WORDS, SKILL, " why caching "));
        assertEquals("Use the openspec-explore skill.", WorkflowInvocation.handoff(WORDS, SKILL, ""));
        assertEquals("Use the openspec-explore skill.", WorkflowInvocation.handoff(WORDS, SKILL, null));
    }

    @Test
    void aQuoteInTheTextIsLeftAsTyped() {
        assertEquals("Use the openspec-explore skill with \"fix the \"foo\" bug\"", WorkflowInvocation.handoff(WORDS, SKILL, "fix the \"foo\" bug"));
    }

    @Test
    void aSlashInvocationTakesTheTextAsIs() {
        assertEquals("/opsx:explore why caching", WorkflowInvocation.handoff("/opsx:explore", SKILL, "why caching"));
    }

    @Test
    void theNoticeQuotesEscapesAndShowsTheFirstLine() {
        assertEquals("“/opsx:explore a &lt;b&gt; &amp; c”", WorkflowInvocation.quotedForNotice("/opsx:explore a <b> & c"));
        assertEquals("“/opsx:explore first …”", WorkflowInvocation.quotedForNotice("/opsx:explore first\nsecond line"));
    }

    @Test
    void noCliFollowsTheTargetReleaseWhereASkillWins() {
        assertEquals("/openspec-explore", WorkflowInvocation.of("claude", "explore", SKILL, ".claude/commands/opsx/explore.md",
                true, true, null));
        assertEquals("/opsx:explore", WorkflowInvocation.of("claude", "explore", SKILL, ".claude/commands/opsx/explore.md",
                true, true, "1.17.0"));
        assertEquals("/opsx:explore", WorkflowInvocation.of("claude", "explore", SKILL, ".claude/commands/opsx/explore.md",
                true, false, null), "no skill: the command is the fallback");
    }

    @TempDir Path root;

    private static Path write(Path project, String relative) throws IOException {
        Path file = project.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "Run.\n");
        return file;
    }

    @Test
    void before17TheFileBasedFormIsKeptOnPurpose() {
        // 1.3-1.6 print one fixed /opsx:propose for every tool; the plugin applies 1.7's rules (docs/cli-parity.md).
        assertEquals("/opsx:explore", WorkflowInvocation.of("claude", "explore", SKILL, ".claude/commands/opsx/explore.md",
                true, true, "1.6.0"), "a command and a skill: the command, as from 1.7");
        assertEquals("@opsx-explore", WorkflowInvocation.of("amazon-q", "explore", SKILL, ".amazonq/prompts/opsx-explore.md",
                true, false, "1.6.0"));
    }

    @Test
    void withNoCliA1xLayoutFollows1x() throws IOException {
        Path project = Files.createDirectories(root.resolve("one-x"));
        write(project, ".claude/commands/opsx/explore.md");
        write(project, ".claude/skills/openspec-explore/SKILL.md");
        assertEquals(WorkflowInvocation.LAST_1X, WorkflowInvocation.rulesRelease(project, null));
        assertEquals(WorkflowInvocation.LAST_1X, WorkflowInvocation.rulesRelease(project, " "), "blank is unknown too");
        WorkflowInvocation.Found found = WorkflowInvocation.find(project, null,
                List.of(AiToolRegistry.byId("claude")), WorkflowInvocation.EXPLORE, SKILL);
        assertEquals("/opsx:explore", found.invocation(), "the command wins on 1.x, detection pending or not");
    }

    @Test
    void withNoCliAmazonQKeepsItsOwnForm() throws IOException {
        Path project = Files.createDirectories(root.resolve("amazon-q"));
        write(project, ".amazonq/prompts/opsx-explore.md");
        write(project, ".amazonq/skills/openspec-explore/SKILL.md");
        WorkflowInvocation.Found found = WorkflowInvocation.find(project, null,
                List.of(AiToolRegistry.byId("amazon-q")), WorkflowInvocation.EXPLORE, SKILL);
        assertEquals("@opsx-explore", found.invocation(), "every release with Amazon Q says @opsx-explore");
    }

    @Test
    void withNoCliA2xLayoutFollowsTheTargetRelease() throws IOException {
        Path project = Files.createDirectories(root.resolve("two-x"));
        Files.createDirectories(project.resolve(".agents/skills"));
        Files.writeString(project.resolve(".agents/skills/.openspec-target"), "claude own-files\ncursor\n");
        assertNull(WorkflowInvocation.rulesRelease(project, null), "a 2.x list: the target release");
        assertEquals("2.2.0", WorkflowInvocation.rulesRelease(project, "2.2.0"), "a detected release always wins");
    }
}
