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
        assertEquals(ApplyGate.Decision.HANDOFF, ApplyGate.decide(done, true, true, true));
        assertEquals(ApplyGate.Decision.ALL_DONE_NOTICE, ApplyGate.decide(done, true, true, false));
        assertEquals(ApplyGate.Decision.ALL_DONE_NOTICE, ApplyGate.decide(done, false, true, true));
        assertEquals(ApplyGate.Decision.ALL_DONE_NOTICE, ApplyGate.decide(done, false, false, false));
    }

    @Test
    void readyUsesThePanelOnlyWithTasksMd() {
        ApplyState ready = state(ApplyState.State.READY);
        assertEquals(ApplyGate.Decision.DELIVER, ApplyGate.decide(ready, false, true, false));
        assertEquals(ApplyGate.Decision.DELIVER, ApplyGate.decide(ready, true, true, false));
        assertEquals(ApplyGate.Decision.HANDOFF, ApplyGate.decide(ready, true, false, false));
        assertEquals(ApplyGate.Decision.NEEDS_WORKFLOW, ApplyGate.decide(ready, false, false, false));
    }

    @Test
    void blockedStops() {
        assertEquals(ApplyGate.Decision.BLOCKED, ApplyGate.decide(state(ApplyState.State.BLOCKED), true, true, true));
        assertEquals(ApplyGate.Decision.BLOCKED, ApplyGate.decide(null, true, false, false));
        assertEquals(ApplyGate.Decision.DELIVER, ApplyGate.decide(null, false, true, false));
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
