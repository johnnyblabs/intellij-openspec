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
    void everyTaskDoneHandsOffOnlyWhenTheWorkflowIsThere() {
        assertEquals(ApplyGate.Decision.DELIVER, ApplyGate.decide(state(ApplyState.State.ALL_DONE), true));
        assertEquals(ApplyGate.Decision.ALL_DONE_NOTICE, ApplyGate.decide(state(ApplyState.State.ALL_DONE), false));
    }

    @Test
    void readyDeliversAndBlockedStops() {
        assertEquals(ApplyGate.Decision.DELIVER, ApplyGate.decide(state(ApplyState.State.READY), false));
        assertEquals(ApplyGate.Decision.BLOCKED, ApplyGate.decide(state(ApplyState.State.BLOCKED), true));
        assertEquals(ApplyGate.Decision.DELIVER, ApplyGate.decide(null, false), "an unreadable answer leaves it to the panel");
    }

    @Test
    void theBlockedMessageNamesWhatToFinish() {
        assertEquals("Finish tasks for \"demo\" first.",
                ApplyGate.blockedMessage("demo", state(ApplyState.State.BLOCKED, "tasks")));
        assertTrue(ApplyGate.blockedMessage("demo", state(ApplyState.State.BLOCKED)).startsWith("No tasks found"));
    }
}
