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
        assertTrue(text.startsWith("Lifecycle actions for archiving: Validate strictly, Draft release notes."), text);
        assertTrue(text.contains("Archiving this change here runs OpenSpec directly, which doesn't run them."), text);
                assertTrue(text.contains("Your AI agent's Archive workflow does, with OpenSpec 2.3 skills or later."), text);
        assertTrue(text.endsWith("Archive with Claude Code… hands this to that workflow."), text);
        assertEquals("Lifecycle Actions Won't Run", LifecycleNotice.title(prepared(skipped("A"), true)));
    }

    @Test
    void withNoToolTheNoticeSaysHowToGetTheWorkflow() {
        LifecycleGate.Prepared prepared = prepared(skipped("A"), false);
        assertTrue(LifecycleNotice.message(prepared).contains("add the Archive workflow with Update OpenSpec… and use it instead"));
        assertEquals(List.of("Archive Here", "Cancel"), LifecycleNotice.options(prepared));
        assertEquals(LifecycleGate.Choice.CONTINUE, LifecycleNotice.choice(prepared, 0));
        assertEquals(LifecycleGate.Choice.CANCEL, LifecycleNotice.choice(prepared, 1));
    }

    /** A tool has the workflow, but its skill predates lifecycle actions. */
    private static LifecycleGate.Prepared predating(LifecycleGate.Flow flow) {
        return new LifecycleGate.Prepared(flow, skipped("A"), new WorkflowInvocation.Found(
                AiToolRegistry.byName("Claude Code"), "/" + flow.skill()), DeliveryMode.CLIPBOARD, false, true);
    }

    @Test
    void aWorkflowThatPredatesLifecycleActionsIsNotOffered() {
        LifecycleGate.Prepared prepared = predating(LifecycleGate.Flow.ARCHIVE);
        assertEquals(List.of("Archive Here", "Cancel"), LifecycleNotice.options(prepared));
        assertEquals(LifecycleGate.Choice.CONTINUE, LifecycleNotice.choice(prepared, 0));
        assertEquals(LifecycleGate.Choice.CANCEL, LifecycleNotice.choice(prepared, 1));
        String text = LifecycleNotice.message(prepared);
        assertTrue(text.endsWith("\n\nClaude Code's Archive workflow predates lifecycle actions, so it would skip them too."
                + " Update OpenSpec\u2026 rewrites your agent's OpenSpec skills, including any you've edited;"
                + " then use it instead."), text);
        assertFalse(text.contains("Archive with"), text);
    }

    @Test
    void everyCreateAndArchiveFlowDropsAPredatingWorkflow() {
        for (LifecycleGate.Flow flow : LifecycleGate.Flow.values()) {
            LifecycleGate.Prepared prepared = predating(flow);
            assertEquals(List.of(flow.hereLabel(), "Cancel"), LifecycleNotice.options(prepared), flow.name());
            assertTrue(LifecycleNotice.message(prepared).contains(flow.workflowName() + " workflow predates"), flow.name());
        }
    }

    @Test
    void theButtonsAreContinueTheHandoffAndCancel() {
        LifecycleGate.Prepared prepared = prepared(skipped("A"), true);
        assertEquals(List.of("Archive Here", "Archive with Claude Code…", "Cancel"), LifecycleNotice.options(prepared));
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
        assertTrue(text.startsWith("OpenSpec reports an invalid lifecycle config. Your AI agent's OpenSpec workflows stop until it's fixed. Archiving this change here goes ahead"), text);
        assertTrue(text.contains("\n\n• one problem\n• another"), text);
        assertTrue(text.contains("Fix: Fix openspec/config.yaml."), text);
                assertEquals("Invalid Lifecycle Config", LifecycleNotice.title(prepared));
        assertEquals(List.of("Archive Here", "Cancel"), LifecycleNotice.options(prepared));
    }

    @Test
    void aPresetsActionIsMarkedWithItsPreset() {
        LifecycleBypass.Skipped notice = new LifecycleBypass.Skipped(List.of(
                new LifecycleBypass.Entry("change.archive.before", new LifecycleActions.Action("team-notes", "auto",
                        "team-notes", null, "Post."), "team"),
                new LifecycleBypass.Entry("change.archive.completed", new LifecycleActions.Action("release-notes",
                        "suggest", "Draft release notes", null, "Offer."))));
        assertTrue(LifecycleNotice.message(prepared(notice, true))
                .startsWith("Lifecycle actions for archiving: team-notes (preset team), Draft release notes."));
    }

    @Test
    void aPresetsErrorStopsOnlyTheChangesThatUseIt() {
        String text = LifecycleNotice.message(prepared(new LifecycleBypass.InvalidConfig(List.of("one problem"),
                "Fix it in the preset.", "team"), true));
        assertTrue(text.startsWith("OpenSpec reports that the lifecycle actions of the preset team can't be used. Your AI"
                + " agent's OpenSpec workflows stop on it for changes that use that preset, until it's fixed. Archiving"
                + " this change here goes ahead"), text);
        assertTrue(text.contains("\n\n• one problem"), text);
        assertTrue(LifecycleNotice.fullApplyPromptLine(new LifecycleBypass.InvalidConfig(List.of("x"), null, "team"))
                .contains("the preset team can't be used: your AI tool's apply workflow stops on this change"));
    }

    @Test
    void forBulkArchiveAPresetsErrorStopsTheWholeBatch() {
        LifecycleGate.Prepared bulk = new LifecycleGate.Prepared(LifecycleGate.Flow.BULK_ARCHIVE,
                new LifecycleBypass.InvalidConfig(List.of("one problem"), null, "team"), null, DeliveryMode.CLIPBOARD);
        String text = LifecycleNotice.message(bulk);
        assertTrue(text.contains("bulk-archive workflow reads one selected change's actions for the whole batch, so it"
                + " stops the batch until it's fixed."), text);
        assertFalse(text.contains("for changes that use that preset"), text);
    }

    @Test
    void theFullApplyPromptSaysWhatItLeavesOut() {
        assertEquals("This prompt doesn't carry the lifecycle actions for applying (Run the PR review). "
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

    @Test
    void withDirectApiTheHandoffSaysItIsCopied() {
        LifecycleGate.Prepared prepared = new LifecycleGate.Prepared(LifecycleGate.Flow.ARCHIVE, skipped("A"),
                new WorkflowInvocation.Found(AiToolRegistry.byName("Claude Code"), "/openspec-archive-change"),
                DeliveryMode.DIRECT_API);
        assertTrue(LifecycleNotice.message(prepared).contains("copies that workflow's command for you to paste"));
    }

    @Test
    void bulkArchiveSaysTheAgentAsksForTheChanges() {
        LifecycleGate.Prepared prepared = new LifecycleGate.Prepared(LifecycleGate.Flow.BULK_ARCHIVE, skipped("A"),
                new WorkflowInvocation.Found(AiToolRegistry.byName("Claude Code"), "/openspec-bulk-archive-change"),
                DeliveryMode.CLIPBOARD);
        String text = LifecycleNotice.message(prepared);
        assertTrue(text.contains("Your AI agent's Bulk Archive workflow does"), text);
        assertTrue(text.contains("It asks you which changes to archive."), text);
        assertEquals("Archive Here", LifecycleNotice.options(prepared).getFirst());
        assertEquals("Create Here", LifecycleNotice.options(new LifecycleGate.Prepared(LifecycleGate.Flow.NEW_CHANGE,
                skipped("A"), null, DeliveryMode.CLIPBOARD)).getFirst());
    }
}
