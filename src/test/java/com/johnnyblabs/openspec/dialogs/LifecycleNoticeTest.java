package com.johnnyblabs.openspec.dialogs;

import com.johnnyblabs.openspec.ai.DeliveryMode;
import com.johnnyblabs.openspec.services.AiToolRegistry;
import com.johnnyblabs.openspec.services.LifecycleGate;
import com.johnnyblabs.openspec.services.WorkflowInvocation;
import com.johnnyblabs.openspec.util.LifecycleActions;
import com.johnnyblabs.openspec.util.LifecycleBypass;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** {@link LifecycleNotice}'s wording, buttons and answers. */
class LifecycleNoticeTest {

    private static LifecycleBypass.Skipped skipped(String... titles) {
        return new LifecycleBypass.Skipped(java.util.Arrays.stream(titles).map(t -> new LifecycleBypass.Entry(
                "change.archive.before", new LifecycleActions.Action(t, "auto", t, null, "Do it."))).toList());
    }

    private static LifecycleGate.Prepared prepared(LifecycleBypass.Notice notice, boolean tool) {
        WorkflowInvocation.Found found = tool ? new WorkflowInvocation.Found(AiToolRegistry.byName("Claude Code"),
                "/openspec-archive-change") : null;
        return new LifecycleGate.Prepared(LifecycleGate.Flow.ARCHIVE, notice, found, DeliveryMode.CLIPBOARD);
    }

    @Test
    void atMostThreeTitlesAreNamed() {
        assertEquals("A, B, C", LifecycleNotice.titles(List.of("A", "B", "C")));
        assertEquals("A, B, C and 2 more", LifecycleNotice.titles(List.of("A", "B", "C", "D", "E")));
    }

    @Test
    void configuredActionsAreNamedAndTheAgentReadsItsOwnInstructions() {
        String text = LifecycleNotice.message(prepared(skipped("Validate strictly", "Draft release notes"), true));
        assertTrue(text.contains("for archiving: Validate strictly, Draft release notes."), text);
        assertTrue(text.contains("Archiving this change here runs OpenSpec directly, which doesn't run them."), text);
        assertTrue(text.contains("from its own OpenSpec instructions"), text);
        assertTrue(text.contains("Archive with Claude Code… hands this to that workflow instead. It may do more"), text);
        assertEquals("Lifecycle Actions Won't Run", LifecycleNotice.title(prepared(skipped("A"), true)));
    }

    @Test
    void withNoToolTheNoticeSaysHowToGetTheWorkflow() {
        LifecycleGate.Prepared prepared = prepared(skipped("A"), false);
        assertTrue(LifecycleNotice.message(prepared).contains("add the archive workflow to your AI tool (Update OpenSpec…)"));
        assertEquals(List.of("Continue", "Cancel"), LifecycleNotice.options(prepared));
        assertEquals(LifecycleGate.Choice.CONTINUE, LifecycleNotice.choice(prepared, 0));
        assertEquals(LifecycleGate.Choice.CANCEL, LifecycleNotice.choice(prepared, 1));
    }

    @Test
    void theButtonsAreContinueTheHandoffAndCancel() {
        LifecycleGate.Prepared prepared = prepared(skipped("A"), true);
        assertEquals(List.of("Continue", "Archive with Claude Code…", "Cancel"), LifecycleNotice.options(prepared));
        assertEquals(LifecycleGate.Choice.CONTINUE, LifecycleNotice.choice(prepared, 0));
        assertEquals(LifecycleGate.Choice.HANDOFF, LifecycleNotice.choice(prepared, 1));
        assertEquals(LifecycleGate.Choice.CANCEL, LifecycleNotice.choice(prepared, 2));
        assertEquals(LifecycleGate.Choice.CANCEL, LifecycleNotice.choice(prepared, -1), "closing the dialog cancels");
    }

    @Test
    void anInvalidConfigListsTheProblemsAndTheFix() {
        LifecycleGate.Prepared prepared = prepared(new LifecycleBypass.InvalidConfig(
                List.of("one problem", "another"), "Fix openspec/config.yaml."), true);
        String text = LifecycleNotice.message(prepared);
        assertTrue(text.contains("invalid lifecycle config:\n\n• one problem\n• another"), text);
        assertTrue(text.contains("Fix: Fix openspec/config.yaml."), text);
        assertTrue(text.contains("workflows stop until it is fixed. Archiving this change here goes ahead"), text);
        assertEquals("Invalid Lifecycle Config", LifecycleNotice.title(prepared));
        assertEquals(List.of("Continue", "Cancel"), LifecycleNotice.options(prepared));
    }

    @Test
    void theFullApplyPromptSaysWhatItLeavesOut() {
        assertEquals("This prompt doesn't carry the project's lifecycle actions for applying (Run the PR review). "
                + "Your AI tool's apply workflow does: add it with Update OpenSpec…",
                LifecycleNotice.fullApplyPromptLine(skipped("Run the PR review")));
        assertTrue(LifecycleNotice.fullApplyPromptLine(new LifecycleBypass.InvalidConfig(List.of("x"), null))
                .contains("invalid lifecycle config: your AI tool's apply workflow stops until it's fixed"));
        assertNull(LifecycleNotice.fullApplyPromptLine(new LifecycleBypass.None()));
    }

    @Test
    void onlyTheFullPromptReadsTheActionsAndAddsALine() {
        java.util.concurrent.atomic.AtomicInteger reads = new java.util.concurrent.atomic.AtomicInteger();
        assertNull(LifecycleNotice.applyGuidanceLine(false, () -> {
            reads.incrementAndGet();
            return skipped("A");
        }));
        assertEquals(0, reads.get(), "a handoff or Direct API never runs the CLI for this");
        assertTrue(LifecycleNotice.applyGuidanceLine(true, () -> skipped("A")).contains("(A)"));
    }
}
