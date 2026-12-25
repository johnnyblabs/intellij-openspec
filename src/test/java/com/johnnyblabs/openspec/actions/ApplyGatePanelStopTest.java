package com.johnnyblabs.openspec.actions;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The workflow panel's stop without an apply answer follows the Apply action's: {@link ApplyGate#decide} and its notices. */
class ApplyGatePanelStopTest {

    private static final String C = "c";

    @Test
    void aRefusalStopsWithTheClisMessageWhateverElseHolds() {
        String expected = "OpenSpec stopped on \"c\": EISDIR: illegal operation on a directory, read";
        for (boolean workflow : new boolean[]{false, true}) {
            for (boolean tasksMd : new boolean[]{false, true}) {
                assertEquals(expected, ApplyGate.panelStop(C, "EISDIR: illegal operation on a directory, read", null,
                        true, true, workflow, tasksMd));
            }
        }
        assertEquals(ApplyGate.refusedMessage(C, "a\nb"), ApplyGate.panelStop(C, "a\nb", "ignored", true, true, false, true));
    }

    @Test
    void withNoCliAndNoAnswerItSaysOpenSpecWouldGiveNone() {
        String expected = "OpenSpec would give no apply state for \"c\": it refuses the change file or its schema, or "
                + "stops on a linked preset. Install OpenSpec to see why.";
        for (boolean workflow : new boolean[]{false, true}) {
            for (boolean tasksMd : new boolean[]{false, true}) {
                assertEquals(expected, ApplyGate.panelStop(C, null, null, true, false, workflow, tasksMd));
            }
        }
    }

    @Test
    void anUnreadableAnswerGoesOnOnlyToAWorkflowOrToTasksMd() {
        assertEquals(ApplyGate.noAnswerMessage(C, "boom", true), ApplyGate.panelStop(C, null, "boom", true, true, false, false));
        assertTrue(ApplyGate.panelStop(C, null, "boom", true, true, false, false)
                .startsWith("OpenSpec gave no apply state for \"c\": boom Run "));
        assertNull(ApplyGate.panelStop(C, null, "boom", true, true, true, false), "a workflow asks the CLI itself");
        assertNull(ApplyGate.panelStop(C, null, "boom", true, true, false, true), "the full prompt, as the action delivers it");
        assertNull(ApplyGate.panelStop(C, null, "boom", true, true, true, true));
    }

    @Test
    void anAnswerGoesOn() {
        for (boolean cli : new boolean[]{false, true}) {
            for (boolean workflow : new boolean[]{false, true}) {
                for (boolean tasksMd : new boolean[]{false, true}) {
                    assertNull(ApplyGate.panelStop(C, null, null, false, cli, workflow, tasksMd));
                }
            }
        }
    }

    /** The panel's stop is the action's: where decide gives no answer, the panel stops, and nowhere else. */
    @Test
    void itStopsExactlyWhereDecideSaysNoAnswer() {
        for (boolean cli : new boolean[]{false, true}) {
            for (boolean workflow : new boolean[]{false, true}) {
                for (boolean tasksMd : new boolean[]{false, true}) {
                    boolean decideStops = ApplyGate.decide(null, workflow, tasksMd, false, cli) == ApplyGate.Decision.NO_ANSWER;
                    assertEquals(decideStops, ApplyGate.panelStop(C, null, null, true, cli, workflow, tasksMd) != null,
                            "cli " + cli + " workflow " + workflow + " tasks.md " + tasksMd);
                }
            }
        }
    }
}
