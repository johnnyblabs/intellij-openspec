package com.johnnyblabs.openspec.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads {@code openspec lifecycle actions --json} (CLI 2.3+): the lifecycle actions configured in the root's
 * {@code openspec/config.yaml}, by hook. The CLI only reports them ({@code dist/core/lifecycle.js}: "It runs nothing");
 * an agent handles them. Hooks are listed in the order of their first trigger and actions in trigger order
 * ({@code dist/commands/lifecycle.js}), and this keeps that order. From 2.4.0, {@code presets} lists each linked
 * preset's own actions, or the error that stops them ({@code listPresetActions}): absent when no preset is linked, and
 * a preset with no actions is left out. Pure: no disk, no platform.
 */
public final class LifecycleActions {

    /** The first release with {@code lifecycle actions}. */
    public static final String CLI_FLOOR = "2.3.0";

    /** The error code of a {@code lifecycle:} block the CLI's strict reader refuses. */
    static final String INVALID_CODE = "invalid_lifecycle_config";

    private LifecycleActions() {
    }

    /** What a run says. */
    public sealed interface Result permits Listed, Invalid, Unavailable {
    }

    /**
     * The configured actions, for the root the CLI reports; {@code hooks} is empty when no trigger attaches one.
     * {@code presets} are the linked presets the CLI lists (2.4.0+), in link order; empty before 2.4.0 or with none.
     */
    public record Listed(CliOutputParser.ValidateRoot root, List<Hook> hooks, List<Preset> presets) implements Result {

        public Listed(CliOutputParser.ValidateRoot root, List<Hook> hooks) {
            this(root, hooks, List.of());
        }

        /** Whether there is anything to show: a hook of the project's, or a listed preset. */
        public boolean isEmpty() {
            return hooks.isEmpty() && presets.isEmpty();
        }
    }

    /** A linked preset the CLI lists: its hooks, or (with {@code hooks} empty) the error that keeps them out. */
    public record Preset(String name, List<Hook> hooks, @Nullable PresetError error) {
    }

    /** Why a preset's actions can't be used: the CLI's message, each problem, and its fix (null when none). */
    public record PresetError(String message, List<String> issues, @Nullable String fix) {
    }

    /**
     * The block was refused: one message per problem, in the CLI's order, and the CLI's own fix (the same on every
     * entry upstream; it names the config file the CLI read). {@code fix} is null when the CLI gave none.
     */
    public record Invalid(List<String> messages, @Nullable String fix) implements Result {
    }

    /** Any other answer: a root error, another envelope, output that can't be read. */
    public record Unavailable(String reason) implements Result {
    }

    public record Hook(String hook, List<Action> actions) {
    }

    /** One trigger's action. {@code mode} is the trigger's, as the CLI gives it; {@code title} falls back to the id upstream. */
    public record Action(String id, String mode, String title, @Nullable String description, String instructions) {
    }

    public static Result read(CliRunner.CliResult run) {
        return switch (CliJson.read(run)) {
            case CliJson.Failed failed when failed.kind() == CliJson.Kind.ENVELOPE -> invalidOrUnavailable(failed);
            case CliJson.Failed failed -> new Unavailable(failed.describe());
            case CliJson.Ok ok -> listed(ok.object());
        };
    }

    private static Result invalidOrUnavailable(CliJson.Failed failed) {
        JsonObject payload = failed.payload();
        JsonElement status = payload == null ? null : payload.get("status");
        if (status == null || !status.isJsonArray() || status.getAsJsonArray().isEmpty()) {
            return new Unavailable(failed.describe());
        }
        List<String> messages = new ArrayList<>();
        String fix = null;
        for (JsonElement entry : status.getAsJsonArray()) {
            if (!entry.isJsonObject() || !INVALID_CODE.equals(string(entry.getAsJsonObject(), "code"))) {
                return new Unavailable(failed.describe());
            }
            String message = string(entry.getAsJsonObject(), "message");
            messages.add(message == null ? "" : message);
            if (fix == null) fix = string(entry.getAsJsonObject(), "fix");
        }
        return new Invalid(List.copyOf(messages), fix);
    }

    private static Result listed(@Nullable JsonObject report) {
        if (report == null) return new Unavailable("not a JSON object");
        CliOutputParser.ValidateRoot root = root(report.get("root"));
        JsonElement hooks = report.get("hooks");
        if (root == null || hooks == null || !hooks.isJsonArray()) return new Unavailable("no root or hooks");
        List<Hook> read = hooks(hooks);
        if (read == null) return new Unavailable("a hook is incomplete");
        JsonElement presets = report.get("presets");
        if (presets == null) return new Listed(root, read, List.of());
        if (!presets.isJsonArray()) return new Unavailable("presets isn't a list");
        List<Preset> linked = new ArrayList<>();
        for (JsonElement p : presets.getAsJsonArray()) {
            Preset preset = p.isJsonObject() ? preset(p.getAsJsonObject()) : null;
            if (preset == null) return new Unavailable("a preset is incomplete");
            linked.add(preset);
        }
        return new Listed(root, read, List.copyOf(linked));
    }

    /** A preset entry: {@code {name, hooks}} or {@code {name, error}}; null when it's neither. */
    private static @Nullable Preset preset(JsonObject p) {
        String name = string(p, "name");
        if (name == null) return null;
        JsonElement error = p.get("error");
        if (error != null) {
            PresetError e = error.isJsonObject() ? presetError(error.getAsJsonObject()) : null;
            return e == null ? null : new Preset(name, List.of(), e);
        }
        JsonElement hooks = p.get("hooks");
        List<Hook> read = hooks == null || !hooks.isJsonArray() ? null : hooks(hooks);
        return read == null ? null : new Preset(name, read, null);
    }

    private static @Nullable PresetError presetError(JsonObject e) {
        String message = string(e, "message");
        JsonElement issues = e.get("issues");
        if (message == null || issues == null || !issues.isJsonArray()) return null;
        List<String> list = new ArrayList<>();
        for (JsonElement i : issues.getAsJsonArray()) {
            if (!i.isJsonPrimitive() || !i.getAsJsonPrimitive().isString()) return null;
            list.add(i.getAsString());
        }
        return new PresetError(message, List.copyOf(list), string(e, "fix"));
    }

    /** The hooks of a {@code hooks} array, in order; null when any hook or action is incomplete. */
    private static @Nullable List<Hook> hooks(JsonElement hooks) {
        List<Hook> read = new ArrayList<>();
        for (JsonElement h : hooks.getAsJsonArray()) {
            if (!h.isJsonObject()) return null;
            JsonObject hook = h.getAsJsonObject();
            String name = string(hook, "hook");
            JsonElement actions = hook.get("actions");
            if (name == null || actions == null || !actions.isJsonArray()) return null;
            List<Action> list = new ArrayList<>();
            for (JsonElement a : actions.getAsJsonArray()) {
                Action action = a.isJsonObject() ? action(a.getAsJsonObject()) : null;
                if (action == null) return null;
                list.add(action);
            }
            read.add(new Hook(name, List.copyOf(list)));
        }
        return List.copyOf(read);
    }

    /** One action of the CLI's shape; null when a required field is missing. Shared with {@link OperationLifecycle}. */
    static @Nullable Action action(JsonObject a) {
        String id = string(a, "id"), mode = string(a, "mode"), title = string(a, "title"),
                instructions = string(a, "instructions");
        if (id == null || mode == null || title == null || instructions == null) return null;
        return new Action(id, mode, title, string(a, "description"), instructions);
    }

    private static CliOutputParser.@Nullable ValidateRoot root(@Nullable JsonElement element) {
        if (element == null || !element.isJsonObject()) return null;
        JsonObject root = element.getAsJsonObject();
        String path = string(root, "path"), source = string(root, "source");
        return path == null || source == null ? null : new CliOutputParser.ValidateRoot(path, source, string(root, "store_id"));
    }

    private static @Nullable String string(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : null;
    }
}
