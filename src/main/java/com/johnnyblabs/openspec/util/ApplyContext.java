package com.johnnyblabs.openspec.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * What the agent's apply workflow reads from {@code openspec instructions apply --json} besides the counts and the
 * project's inputs: the {@code state}, its {@code instruction}, the {@code contextFiles} to read and the files its
 * tasks come from. Kept as the CLI gives them.
 *
 * <ul>
 *   <li>{@code contextFiles}: every schema artifact whose output exists, in the schema's artifact order. From 1.3.1 a
 *   list of the files that existed (canonical paths from 2.x); 1.3.0 gives one path per artifact, the artifact's
 *   {@code generates} joined to the change, which can be a glob ({@code instructions.js:250}).</li>
 *   <li>{@code tasks[].sourcePath}: from 1.14.0, the file each task is in, where the workflow marks it.</li>
 * </ul>
 *
 * @param state              null when the answer has none the plugin knows
 * @param changeDir          the change folder the answer names, which a 1.3.0 pattern is relative to; null if absent
 * @param contextFiles       in the order given
 * @param taskSources        the distinct {@code sourcePath}s, in task order; empty before 1.14.0 or with no tasks
 * @param trackingConfigured {@code taskTrackingConfigured} (1.13.2+), null when the answer doesn't say
 * @param trackedFiles       the files the CLI tracks tasks in: {@code taskSources}, or, for an answer without them,
 *                           what the caller resolved from the schema's {@code apply.tracks}
 */
public record ApplyContext(ApplyState.@Nullable State state, @Nullable String instruction, @Nullable String changeDir,
                           @NotNull List<Entry> contextFiles, @NotNull List<String> taskSources,
                           @Nullable Boolean trackingConfigured, @NotNull List<String> trackedFiles) {

    /**
     * One artifact's context files: {@code paths} as listed, or {@code pattern} true for 1.3.0's single path, which
     * the reader expands.
     */
    public record Entry(String artifactId, List<String> paths, boolean pattern) {
        public Entry {
            paths = List.copyOf(paths);
        }
    }

    public ApplyContext {
        contextFiles = List.copyOf(contextFiles);
        taskSources = List.copyOf(taskSources);
        trackedFiles = List.copyOf(trackedFiles);
    }

    /** The same answer with the tracked files the caller resolved. */
    public ApplyContext withTrackedFiles(List<String> files) {
        return new ApplyContext(state, instruction, changeDir, contextFiles, taskSources, trackingConfigured, files);
    }

    /** The same answer, the schema read to configure no task tracking (an answer from before 1.13.2 doesn't say). */
    public ApplyContext withNoTracking() {
        return new ApplyContext(state, instruction, changeDir, contextFiles, taskSources, Boolean.FALSE, List.of());
    }

    /** The context in the answer of a run; null when it can't be read (a failed run, an error, another shape). */
    public static @Nullable ApplyContext read(CliRunner.CliResult run) {
        if (!(CliJson.read(run) instanceof CliJson.Ok ok) || !ok.payload().isJsonObject()) return null;
        return of(ok.payload().getAsJsonObject());
    }

    /** The context in an answer already read. A field of another shape is skipped, so it can't stop the prompt. */
    public static ApplyContext of(JsonObject answer) {
        ApplyState.State state = switch (string(answer, "state")) {
            case "blocked" -> ApplyState.State.BLOCKED;
            case "ready" -> ApplyState.State.READY;
            case "all_done" -> ApplyState.State.ALL_DONE;
            case null, default -> null;
        };
        List<Entry> entries = new ArrayList<>();
        if (answer.get("contextFiles") instanceof JsonObject files) {
            for (Map.Entry<String, JsonElement> e : files.entrySet()) {
                JsonElement value = e.getValue();
                if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
                    entries.add(new Entry(e.getKey(), List.of(value.getAsString()), true));
                } else if (value instanceof JsonArray list) {
                    List<String> paths = new ArrayList<>();
                    for (JsonElement p : list) {
                        if (p.isJsonPrimitive() && p.getAsJsonPrimitive().isString()) paths.add(p.getAsString());
                    }
                    if (!paths.isEmpty()) entries.add(new Entry(e.getKey(), paths, false));
                }
            }
        }
        LinkedHashSet<String> sources = new LinkedHashSet<>();
        if (answer.get("tasks") instanceof JsonArray tasks) {
            for (JsonElement t : tasks) {
                if (t instanceof JsonObject task && string(task, "sourcePath") instanceof String source) sources.add(source);
            }
        }
        Boolean tracking = answer.get("taskTrackingConfigured") instanceof JsonElement t && t.isJsonPrimitive()
                && t.getAsJsonPrimitive().isBoolean() ? t.getAsBoolean() : null;
        List<String> sourceList = List.copyOf(sources);
        return new ApplyContext(state, string(answer, "instruction"), string(answer, "changeDir"), entries, sourceList,
                tracking, sourceList);
    }

    private static @Nullable String string(JsonObject json, String key) {
        JsonElement e = json.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() ? e.getAsString() : null;
    }
}
