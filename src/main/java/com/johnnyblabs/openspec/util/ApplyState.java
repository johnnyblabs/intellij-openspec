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
                         @Nullable LifecycleError lifecycleError, @Nullable Boolean taskTrackingConfigured,
                         List<String> unavailableTrackingFiles, OperationLifecycle.@Nullable Read lifecycle) {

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
        unavailableTrackingFiles = List.copyOf(unavailableTrackingFiles);
    }

    public ApplyState(State state, int total, int complete, List<String> missingArtifacts, @Nullable String instruction,
                      @Nullable LifecycleError lifecycleError, @Nullable Boolean taskTrackingConfigured,
                      List<String> unavailableTrackingFiles) {
        this(state, total, complete, missingArtifacts, instruction, lifecycleError, taskTrackingConfigured,
                unavailableTrackingFiles, null);
    }

    public ApplyState(State state, int total, int complete, List<String> missingArtifacts, @Nullable String instruction,
                      @Nullable LifecycleError lifecycleError) {
        this(state, total, complete, missingArtifacts, instruction, lifecycleError, null, List.of());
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
        // From 1.13.2: whether the schema tracks tasks at all, and the tracked files the CLI couldn't read (path: reason).
        Boolean tracking = json.get("taskTrackingConfigured") instanceof JsonElement t && t.isJsonPrimitive()
                && t.getAsJsonPrimitive().isBoolean() ? t.getAsBoolean() : null;
        List<String> unavailable = new ArrayList<>();
        if (json.get("unavailableTrackingFiles") instanceof JsonElement u && u.isJsonArray()) {
            for (JsonElement f : (JsonArray) u) {
                if (f.isJsonPrimitive()) unavailable.add(f.getAsString());
                else if (f.isJsonObject() && f.getAsJsonObject().get("path") instanceof JsonElement p && p.isJsonPrimitive()) {
                    JsonElement reason = f.getAsJsonObject().get("reason");
                    unavailable.add(p.getAsString() + (reason != null && reason.isJsonPrimitive() ? ": " + reason.getAsString() : ""));
                }
            }
        }
        // The change's own lifecycle (2.3.0+), its preset's included from 2.4.0: what the apply workflow acts on.
        OperationLifecycle.Read lifecycle = OperationLifecycle.fromJson(json);
        return new ApplyState(state, total, complete, missing, string(json, "instruction"),
                OperationLifecycle.error(json.get("lifecycleError")), tracking, unavailable, lifecycle);
    }

    /**
     * With no CLI, the state the plugin's target release reports from the files its {@code apply.tracks} matches
     * ({@link TaskFiles#applySide}): ready with no tasks when the schema tracks none, blocked when no tracked file exists
     * or none holds a task, all done when every task is.
     */
    public static ApplyState fromTrackedFiles(@Nullable List<java.nio.file.Path> files) {
        if (files == null) return new ApplyState(State.READY, 0, 0, List.of(), null, null, false, List.of());
        if (files.isEmpty()) return new ApplyState(State.BLOCKED, 0, 0, List.of("tasks"));
        int[] counts = TaskFiles.count(files);
        if (counts == null || counts[1] == 0) return new ApplyState(State.BLOCKED, 0, 0, List.of());
        return new ApplyState(counts[0] == counts[1] ? State.ALL_DONE : State.READY, counts[1], counts[0], List.of());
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
