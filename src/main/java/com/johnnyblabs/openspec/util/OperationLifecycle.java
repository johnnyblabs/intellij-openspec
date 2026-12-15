package com.johnnyblabs.openspec.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The lifecycle actions an operation's own read reports: {@code instructions create|apply|archive --json} (2.3.0+)
 * carry {@code lifecycle} ({@code before}, {@code completed}) or {@code lifecycleError}, for the operation and, from
 * 2.4.0, the one preset it uses ({@code dist/core/lifecycle.js} {@code loadOperationLifecycle}), which {@code preset}
 * names. This is the read upstream's workflows take their actions from. Pure: no disk, no platform.
 */
public final class OperationLifecycle {

    /** The first release with presets, whose actions only the per-operation read names for a flow. */
    public static final String PRESET_FLOOR = "2.4.0";

    private OperationLifecycle() {
    }

    public sealed interface Result permits Read, Unavailable {
    }

    /**
     * What the read reports. {@code preset} is the preset the operation uses (2.4.0+), null with none; the action lists
     * are empty when nothing is configured for that checkpoint; {@code error} is set instead when the config is invalid.
     */
    public record Read(@Nullable String preset, List<LifecycleActions.Action> before,
                       List<LifecycleActions.Action> completed, ApplyState.@Nullable LifecycleError error)
            implements Result {

        public Read {
            before = List.copyOf(before);
            completed = List.copyOf(completed);
        }

        /** Whether any action is configured for the operation. */
        public boolean hasActions() {
            return !before.isEmpty() || !completed.isEmpty();
        }
    }

    /** A failed run, an envelope (such as {@code preset_collection_missing}), or output that can't be read. */
    public record Unavailable(String reason) implements Result {
    }

    public static Result read(CliRunner.CliResult run) {
        return switch (CliJson.read(run)) {
            case CliJson.Failed failed -> new Unavailable(failed.describe());
            case CliJson.Ok ok -> {
                Read read = ok.payload().isJsonObject() ? fromJson(ok.payload().getAsJsonObject()) : null;
                yield read == null ? new Unavailable("not a readable answer") : read;
            }
        };
    }

    /** The lifecycle fields of an answer; null when {@code lifecycle} is there but incomplete. */
    public static @Nullable Read fromJson(JsonObject json) {
        String preset = string(json, "preset");
        ApplyState.LifecycleError error = error(json.get("lifecycleError"));
        JsonElement lifecycle = json.get("lifecycle");
        if (lifecycle == null) return new Read(preset, List.of(), List.of(), error);
        if (!lifecycle.isJsonObject()) return null;
        List<LifecycleActions.Action> before = actions(lifecycle.getAsJsonObject().get("before"));
        List<LifecycleActions.Action> completed = actions(lifecycle.getAsJsonObject().get("completed"));
        return before == null || completed == null ? null : new Read(preset, before, completed, error);
    }

    /** A checkpoint's actions; empty when absent, null when malformed. */
    private static @Nullable List<LifecycleActions.Action> actions(@Nullable JsonElement element) {
        if (element == null) return List.of();
        if (!element.isJsonArray()) return null;
        List<LifecycleActions.Action> list = new ArrayList<>();
        for (JsonElement a : (JsonArray) element) {
            LifecycleActions.Action action = a.isJsonObject() ? LifecycleActions.action(a.getAsJsonObject()) : null;
            if (action == null) return null;
            list.add(action);
        }
        return list;
    }

    /** {@code lifecycleError}: message, issues and fix ({@code toLifecycleError}); null when absent. */
    static ApplyState.@Nullable LifecycleError error(@Nullable JsonElement e) {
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
        return new ApplyState.LifecycleError(message == null ? "Invalid lifecycle config." : message, issues,
                string(o, "fix"));
    }

    private static @Nullable String string(JsonObject o, String key) {
        JsonElement v = o.get(key);
        return v != null && v.isJsonPrimitive() && v.getAsJsonPrimitive().isString() ? v.getAsString() : null;
    }
}
