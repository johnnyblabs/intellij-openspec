package com.johnnyblabs.openspec.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The state {@code openspec instructions apply --change X --json} reports for a change, on every release from 1.3.0
 * ({@code dist/commands/workflow/instructions.js}): {@code blocked} when an artifact apply requires is missing or no
 * task can be read from the files the schema's {@code apply.tracks} names, {@code all_done} with at least one task and
 * every one ticked, else {@code ready}. Pure: no disk, no platform.
 */
public record ApplyState(State state, int total, int complete, List<String> missingArtifacts, @Nullable String instruction,
                         @Nullable LifecycleError lifecycleError) {

    public enum State { BLOCKED, READY, ALL_DONE }

    /**
     * The invalid lifecycle config the CLI (2.3.0+) reports beside the state, in every state ({@code lifecycle.js}
     * {@code toLifecycleError}): the field the apply workflow reads, reporting it and stopping. Older CLIs omit it.
     */
    public record LifecycleError(String message, List<String> issues, @Nullable String fix) {
        public LifecycleError {
            issues = List.copyOf(issues);
        }
    }

    public ApplyState {
        missingArtifacts = List.copyOf(missingArtifacts);
    }

    public ApplyState(State state, int total, int complete, List<String> missingArtifacts, @Nullable String instruction) {
        this(state, total, complete, missingArtifacts, instruction, null);
    }

    public ApplyState(State state, int total, int complete, List<String> missingArtifacts) {
        this(state, total, complete, missingArtifacts, null, null);
    }

    /** The state the run reports, or null when it can't be read (a failed run, an envelope, another shape). */
    public static @Nullable ApplyState read(CliRunner.CliResult run) {
        if (!(CliJson.read(run) instanceof CliJson.Ok ok) || !ok.payload().isJsonObject()) return null;
        JsonObject json = ok.payload().getAsJsonObject();
        State state = switch (string(json, "state")) {
            case "blocked" -> State.BLOCKED;
            case "ready" -> State.READY;
            case "all_done" -> State.ALL_DONE;
            case null, default -> null;
        };
        if (state == null) return null;
        JsonElement progress = json.get("progress");
        int total = 0, complete = 0;
        if (progress != null && progress.isJsonObject()) {
            total = number(progress.getAsJsonObject(), "total");
            complete = number(progress.getAsJsonObject(), "complete");
        }
        List<String> missing = new ArrayList<>();
        JsonElement m = json.get("missingArtifacts");
        if (m != null && m.isJsonArray()) {
            for (JsonElement e : (JsonArray) m) if (e.isJsonPrimitive()) missing.add(e.getAsString());
        }
        return new ApplyState(state, total, complete, missing, string(json, "instruction"), lifecycleError(json));
    }

    private static @Nullable LifecycleError lifecycleError(JsonObject json) {
        JsonElement e = json.get("lifecycleError");
        if (e == null || !e.isJsonObject()) return null;
        JsonObject o = e.getAsJsonObject();
        List<String> issues = new ArrayList<>();
        JsonElement i = o.get("issues");
        if (i != null && i.isJsonArray()) {
            for (JsonElement issue : (JsonArray) i) {
                if (issue.isJsonPrimitive() && issue.getAsJsonPrimitive().isString()) issues.add(issue.getAsString());
            }
        }
        String message = string(o, "message");
        return new LifecycleError(message == null ? "Invalid lifecycle config." : message, issues, string(o, "fix"));
    }

    /**
     * With no CLI, the same state for a spec-driven change from its {@code tasks.md} (null when the file is missing),
     * which is the tracked file of the only schema the plugin scaffolds without a CLI.
     */
    public static ApplyState fromTasks(@Nullable String tasksContent) {
        if (tasksContent == null) return new ApplyState(State.BLOCKED, 0, 0, List.of("tasks"));
        int[] counts = ApplyPromptBuilder.countTasks(tasksContent);
        int complete = counts[0], total = counts[1];
        if (total == 0) return new ApplyState(State.BLOCKED, 0, 0, List.of());
        return new ApplyState(complete == total ? State.ALL_DONE : State.READY, total, complete, List.of());
    }

    private static @Nullable String string(JsonObject o, String key) {
        JsonElement v = o.get(key);
        return v != null && v.isJsonPrimitive() && v.getAsJsonPrimitive().isString() ? v.getAsString() : null;
    }

    private static int number(JsonObject o, String key) {
        JsonElement v = o.get(key);
        return v != null && v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber() ? v.getAsInt() : 0;
    }
}
