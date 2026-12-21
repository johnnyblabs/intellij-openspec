package com.johnnyblabs.openspec.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The prompt inputs {@code openspec instructions apply --json} gives the agent's apply workflow (from 1.7.0): the
 * project's {@code context} and the apply {@code operationGuidance}, from 2.4.0 merged with the change's preset's. Kept
 * as the CLI gives them: it already applied its limits and filters and the preset merge, so the plugin neither trims,
 * drops nor dedupes anything.
 *
 * @param context  null when the answer has none
 * @param guidance empty when the answer has none
 */
public record ApplyInputs(@Nullable String context, @NotNull List<String> guidance) {

    /** The inputs in the answer of a run; null when it can't be read (a failed run, an error, another shape). */
    public static @Nullable ApplyInputs read(CliRunner.CliResult run) {
        if (!(CliJson.read(run) instanceof CliJson.Ok ok) || !ok.payload().isJsonObject()) return null;
        return of(ok.payload().getAsJsonObject());
    }

    /**
     * The inputs in an answer already read. The CLI gives a string context and a list of strings (its config schema
     * and {@code loadOperationInputs}, 2.4.1 {@code dist/core/project-config.js:84}); anything else is skipped rather
     * than read, so another shape can't stop the prompt.
     */
    public static ApplyInputs of(JsonObject answer) {
        JsonElement context = answer.get("context");
        String text = context != null && context.isJsonPrimitive() && context.getAsJsonPrimitive().isString()
                ? context.getAsString() : null;
        List<String> guidance = new ArrayList<>();
        if (answer.get("operationGuidance") instanceof JsonArray entries) {
            for (JsonElement entry : entries) {
                if (entry.isJsonPrimitive() && entry.getAsJsonPrimitive().isString()) guidance.add(entry.getAsString());
            }
        }
        return new ApplyInputs(text, List.copyOf(guidance));
    }
}
