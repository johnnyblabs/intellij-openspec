package com.johnnyblabs.openspec.actions;

import com.johnnyblabs.openspec.util.ApplyState;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ApplyGateTest {

    private static ApplyState state(ApplyState.State s, String... missing) {
        return new ApplyState(s, 2, s == ApplyState.State.ALL_DONE ? 2 : 1, List.of(missing));
    }

    @Test
    void everyTaskDoneHandsOffOnlyForCompletionActionsAndAWorkflow() {
        ApplyState done = state(ApplyState.State.ALL_DONE);
        assertEquals(ApplyGate.Decision.HANDOFF, ApplyGate.decide(done, true, true, true, true));
        assertEquals(ApplyGate.Decision.ALL_DONE_NOTICE, ApplyGate.decide(done, true, true, false, true));
        assertEquals(ApplyGate.Decision.ALL_DONE_NOTICE, ApplyGate.decide(done, false, true, true, true));
        assertEquals(ApplyGate.Decision.ALL_DONE_NOTICE, ApplyGate.decide(done, false, false, false, true));
    }

    @Test
    void readyUsesThePanelOnlyWithTasksMd() {
        ApplyState ready = state(ApplyState.State.READY);
        assertEquals(ApplyGate.Decision.DELIVER, ApplyGate.decide(ready, false, true, false, true));
        assertEquals(ApplyGate.Decision.DELIVER, ApplyGate.decide(ready, true, true, false, true));
        assertEquals(ApplyGate.Decision.HANDOFF, ApplyGate.decide(ready, true, false, false, true));
        assertEquals(ApplyGate.Decision.NEEDS_WORKFLOW, ApplyGate.decide(ready, false, false, false, true));
    }

    @Test
    void blockedStops() {
        assertEquals(ApplyGate.Decision.BLOCKED, ApplyGate.decide(state(ApplyState.State.BLOCKED), true, true, true, true));
    }

    /** No state from a detected CLI: the agent's apply workflow first (it asks the CLI), then tasks.md, else say so. */
    @Test
    void noAnswerPrefersTheApplyWorkflow() {
        assertEquals(ApplyGate.Decision.HANDOFF, ApplyGate.decide(null, true, true, false, true));
        assertEquals(ApplyGate.Decision.HANDOFF, ApplyGate.decide(null, true, false, false, true));
        assertEquals(ApplyGate.Decision.DELIVER, ApplyGate.decide(null, false, true, false, true));
        assertEquals(ApplyGate.Decision.NO_ANSWER, ApplyGate.decide(null, false, false, false, true));
    }

    /** With no CLI, a missing state is the plugin's reading of a change OpenSpec would refuse: nothing goes on. */
    @Test
    void withNoCliAMissingStateGoesNowhere() {
        assertEquals(ApplyGate.Decision.NO_ANSWER, ApplyGate.decide(null, true, true, false, false));
        assertEquals(ApplyGate.Decision.NO_ANSWER, ApplyGate.decide(null, false, true, false, false));
    }

    @Test
    void theRefusedMessageIsTheClisOwnEscaped() {
        assertEquals("OpenSpec stopped on \"a&lt;b\": Preset &quot;team&quot; not found. Fix it.",
                ApplyGate.refusedMessage("a<b", " Preset \"team\" not found. Fix it. "));
        assertEquals("OpenSpec stopped on \"demo\": Invalid metadata: [ Run openspec instructions apply --change demo --json"
                + " to see the rest.", ApplyGate.refusedMessage("demo", "Invalid metadata: [\n  {\n  }\n]"));
    }

    @Test
    void theNoAnswerMessageNamesTheCauseNotMissingTasks() {
        assertEquals("OpenSpec gave no apply state for \"demo\": Error: preset &quot;team&quot; not found"
                        + " Run openspec instructions apply --change demo --json to see why.",
                ApplyGate.noAnswerMessage("demo", "Error: preset \"team\" not found", true));
        assertEquals("OpenSpec gave no apply state for \"a&lt;b\". Run openspec instructions apply --change a&lt;b --json"
                + " to see why.", ApplyGate.noAnswerMessage("a<b", null, true));
        assertFalse(ApplyGate.noAnswerMessage("demo", "  ", true).contains("No tasks found"));
        String noCli = ApplyGate.noAnswerMessage("demo", null, false);
        assertFalse(noCli.contains("Run openspec"), "no CLI to run: " + noCli);
        assertTrue(noCli.startsWith("OpenSpec would give no apply state for \"demo\""), noCli);
    }

    @Test
    void theBlockedMessageUsesTheClisTerms() {
        assertEquals("Finish tasks for \"demo\" first.",
                ApplyGate.blockedMessage("demo", state(ApplyState.State.BLOCKED, "tasks")));
        ApplyState missingFile = new ApplyState(ApplyState.State.BLOCKED, 0, 0, List.of(),
                "The todo.md file is missing and must be created.\nMore.");
        assertEquals("\"demo\" can't be applied yet. The todo.md file is missing and must be created.",
                ApplyGate.blockedMessage("demo", missingFile));
        assertTrue(ApplyGate.blockedMessage("demo", state(ApplyState.State.BLOCKED)).startsWith("No tasks found"));
    }
}
