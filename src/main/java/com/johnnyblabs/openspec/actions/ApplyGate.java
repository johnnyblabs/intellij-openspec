package com.johnnyblabs.openspec.actions;

import com.johnnyblabs.openspec.util.ApplyState;
import org.jetbrains.annotations.Nullable;

/**
 * What the Apply action does with a change, from the apply state the CLI reports (or the no-CLI fallback). Pure.
 * <ul>
 *   <li>blocked: say what to finish first;</li>
 *   <li>every task done: hand off to the apply workflow when the project attaches actions to
 *       {@code change.apply.completed} (2.3+), which the agent runs as it reports completion; otherwise say the change can
 *       be archived, as before, since the agent would only report it;</li>
 *   <li>ready: the workflow panel's Apply, which needs {@code tasks.md} for its own prompt; a schema that tracks its
 *       tasks elsewhere, or none, goes to the apply workflow, or is told it needs one.</li>
 * </ul>
 */
public final class ApplyGate {

    private ApplyGate() {
    }

    public enum Decision { BLOCKED, DELIVER, HANDOFF, ALL_DONE_NOTICE, NEEDS_WORKFLOW }

    public static Decision decide(@Nullable ApplyState state, boolean applyWorkflowFound, boolean tasksMdPresent,
                                  boolean completedActions) {
        if (state == null) return tasksMdPresent ? Decision.DELIVER : Decision.BLOCKED;
        return switch (state.state()) {
            case BLOCKED -> Decision.BLOCKED;
            case ALL_DONE -> applyWorkflowFound && completedActions ? Decision.HANDOFF : Decision.ALL_DONE_NOTICE;
            case READY -> tasksMdPresent ? Decision.DELIVER
                    : applyWorkflowFound ? Decision.HANDOFF : Decision.NEEDS_WORKFLOW;
        };
    }

    /** The blocked notice: the missing artifacts the CLI names, else its own instruction's first line. */
    public static String blockedMessage(String changeName, @Nullable ApplyState state) {
        if (state != null && !state.missingArtifacts().isEmpty()) {
            return "Finish " + String.join(", ", state.missingArtifacts()) + " for \"" + changeName + "\" first.";
        }
        String instruction = state == null || state.instruction() == null ? "" : state.instruction().strip();
        if (!instruction.isEmpty()) {
            return "\"" + changeName + "\" can't be applied yet. " + instruction.lines().findFirst().orElse("");
        }
        return "No tasks found for \"" + changeName + "\". Add tasks to its tracked task file first.";
    }

    /**
     * The notice when the change's tasks live outside {@code tasks.md} and no tool has the apply workflow: why the
     * workflow is needed, then {@code remedy}, the missing-workflow notice for its cause, whose button it keeps.
     */
    public static com.johnnyblabs.openspec.services.MissingWorkflow.Notice needsWorkflowMessage(
            String changeName, com.johnnyblabs.openspec.services.MissingWorkflow.Notice remedy) {
        return new com.johnnyblabs.openspec.services.MissingWorkflow.Notice("\"" + changeName + "\" uses a schema "
                + "that keeps its tasks outside tasks.md, so only your AI tool's apply workflow can apply it. "
                + remedy.text(), remedy.actionText(), remedy.actionId());
    }
}
