package com.johnnyblabs.openspec.actions;

import com.johnnyblabs.openspec.util.ApplyState;
import org.jetbrains.annotations.Nullable;

/**
 * What the Apply action does with a change, from the apply state the CLI reports (or the no-CLI fallback): stop with
 * what to finish first when it's blocked; hand off when every task is done and the apply workflow is available, so the
 * agent reports completion and handles {@code change.apply.completed}; otherwise say the change can be archived; and
 * deliver when it's ready. Pure.
 */
public final class ApplyGate {

    private ApplyGate() {
    }

    public enum Decision { BLOCKED, DELIVER, ALL_DONE_NOTICE }

    public static Decision decide(@Nullable ApplyState state, boolean applyWorkflowFound) {
        if (state == null) return Decision.DELIVER; // the CLI couldn't say: the panel's own checks decide, as before
        return switch (state.state()) {
            case BLOCKED -> Decision.BLOCKED;
            case READY -> Decision.DELIVER;
            case ALL_DONE -> applyWorkflowFound ? Decision.DELIVER : Decision.ALL_DONE_NOTICE;
        };
    }

    /** The blocked notice: the missing artifacts the CLI names, else the tracked tasks it couldn't read. */
    public static String blockedMessage(String changeName, ApplyState state) {
        if (!state.missingArtifacts().isEmpty()) {
            return "Finish " + String.join(", ", state.missingArtifacts()) + " for \"" + changeName + "\" first.";
        }
        return "No tasks found for \"" + changeName + "\". Add tasks to its tracked task file first.";
    }
}
