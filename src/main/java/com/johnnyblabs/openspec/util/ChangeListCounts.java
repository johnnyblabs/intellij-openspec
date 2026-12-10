package com.johnnyblabs.openspec.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Each change's task counts as {@code openspec list --json} reports them, on every release from 1.3.0
 * ({@code dist/core/list.js}): {@code changes[].completedTasks}/{@code totalTasks}, the counter {@code list}, {@code view}
 * and archive's incomplete-task warning share (2.x adds a {@code root} beside {@code changes}). Pure.
 */
public final class ChangeListCounts {

    private ChangeListCounts() {
    }

    /** Change name to {@code [completed, total]}, or {@code null} when the run's answer can't be read. */
    public static @Nullable Map<String, int[]> read(CliRunner.CliResult run) {
        if (!(CliJson.read(run) instanceof CliJson.Ok ok) || !ok.payload().isJsonObject()) return null;
        JsonElement changes = ok.payload().getAsJsonObject().get("changes");
        if (changes == null || !changes.isJsonArray()) return null;
        Map<String, int[]> counts = new LinkedHashMap<>();
        for (JsonElement e : (JsonArray) changes) {
            if (!e.isJsonObject()) continue;
            JsonObject c = e.getAsJsonObject();
            if (!(c.get("name") instanceof JsonElement n) || !n.isJsonPrimitive()) continue;
            Integer done = number(c, "completedTasks");
            Integer total = number(c, "totalTasks");
            if (done != null && total != null) counts.put(n.getAsString(), new int[]{done, total});
        }
        return counts;
    }

    private static @Nullable Integer number(JsonObject o, String key) {
        JsonElement v = o.get(key);
        return v != null && v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber() ? v.getAsInt() : null;
    }
}
