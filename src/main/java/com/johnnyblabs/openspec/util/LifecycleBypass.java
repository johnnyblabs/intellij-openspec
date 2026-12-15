package com.johnnyblabs.openspec.util;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Which configured lifecycle actions a plugin flow bypasses when it runs OpenSpec directly. The CLI's direct commands
 * ({@code openspec new change}, {@code openspec archive}) run no actions ({@code dist/core/lifecycle.js}: OpenSpec
 * "runs nothing"); the agent's workflows handle them at the built-in hooks {@code change.<op>.before|completed}. A
 * flow that bypasses an operation's hooks asks {@link #select} what to tell the user. Pure: no disk, no platform.
 */
public final class LifecycleBypass {

    /** The hook prefix each bypassed operation's built-in hooks share. */
    public static final String CREATE = "change.create.";
    public static final String APPLY = "change.apply.";
    public static final String ARCHIVE = "change.archive.";

    private LifecycleBypass() {
    }

    /** What a flow tells the user before it runs. */
    public sealed interface Notice permits None, Skipped, InvalidConfig {
    }

    /** Nothing to say: no action on the bypassed hooks, or no answer to go by. */
    public record None() implements Notice {
    }

    /** The actions on the bypassed hooks, in the CLI's hook and trigger order. */
    public record Skipped(List<Entry> entries) implements Notice {

        /** Whether any action sits on {@code hook} itself (for example {@code change.apply.completed}). */
        public boolean on(String hook) {
            return entries.stream().anyMatch(e -> e.hook().equals(hook));
        }

        /**
         * Each action's title once, in order (an action can sit on both of an operation's hooks), a linked preset's
         * marked with its name, since the user's own config doesn't hold it: {@code team-notes (preset team)}.
         */
        public List<String> titles() {
            Set<String> titles = new LinkedHashSet<>();
            for (Entry e : entries) {
                titles.add(e.preset() == null ? e.action().title() : e.action().title() + " (preset " + e.preset() + ")");
            }
            return List.copyOf(titles);
        }
    }

    /**
     * The CLI reported an invalid lifecycle config. {@code preset} names the linked preset whose lifecycle can't be
     * used, when that is the cause (2.4.0+): then only changes that use it stop; null for the project's own config,
     * which stops every workflow, or when the cause can't be told.
     */
    public record InvalidConfig(List<String> messages, @Nullable String fix, @Nullable String preset) implements Notice {
        public InvalidConfig(List<String> messages, @Nullable String fix) {
            this(messages, fix, null);
        }
    }

    /** One action on a bypassed hook; {@code preset} names the linked preset it comes from, null for the project's. */
    public record Entry(String hook, LifecycleActions.Action action, @Nullable String preset) {
        public Entry(String hook, LifecycleActions.Action action) {
            this(hook, action, null);
        }
    }

    private static final None NONE = new None();

    /**
     * The notice for a flow that bypasses the hooks starting with {@code prefix}. An invalid config is reported
     * whichever hooks its problems concern, as upstream returns {@code lifecycleError} for any invalid block
     * ({@code loadOperationLifecycle}). Any answer that can't be read is no notice: the flow runs as before.
     */
    public static Notice select(@Nullable LifecycleActions.Result result, String prefix) {
        return switch (result) {
            case null -> NONE;
            case LifecycleActions.Invalid invalid -> new InvalidConfig(invalid.messages(), invalid.fix());
            case LifecycleActions.Unavailable unavailable -> NONE;
            case LifecycleActions.Listed listed -> skipped(listed, prefix);
        };
    }

    /**
     * The notice from an operation's own read ({@code instructions create|apply|archive --json}, 2.4.0+ for a flow's
     * preset): its {@code before} and {@code completed} actions on {@code prefix}'s hooks, or its
     * {@code lifecycleError}. {@code presets} is {@code lifecycle actions}' answer, or null: it marks the actions that
     * come from the preset the read names, and tells that preset's error from the project's. A read that failed is no
     * notice, as upstream's workflows go on without actions when the lookup fails.
     */
    public static Notice select(@Nullable OperationLifecycle.Result result, String prefix,
                                LifecycleActions.@Nullable Result presets) {
        if (!(result instanceof OperationLifecycle.Read read)) return NONE;
        LifecycleActions.Preset preset = preset(presets, read.preset());
        if (read.error() != null) {
            List<String> messages = read.error().issues().isEmpty() ? List.of(read.error().message()) : read.error().issues();
            return new InvalidConfig(messages, read.error().fix(),
                    preset != null && preset.error() != null ? preset.name() : null);
        }
        List<Entry> entries = new ArrayList<>();
        addEntries(entries, prefix + "before", read.before(), preset);
        addEntries(entries, prefix + "completed", read.completed(), preset);
        return entries.isEmpty() ? NONE : new Skipped(List.copyOf(entries));
    }

    private static void addEntries(List<Entry> entries, String hook, List<LifecycleActions.Action> actions,
                                   LifecycleActions.@Nullable Preset preset) {
        Set<String> fromPreset = new java.util.HashSet<>();
        if (preset != null) {
            for (LifecycleActions.Hook h : preset.hooks()) {
                if (!h.hook().equals(hook)) continue;
                for (LifecycleActions.Action a : h.actions()) fromPreset.add(a.id());
            }
        }
        // Ids are unique across a preset and the project (a shared id is an error), so the match is exact.
        for (LifecycleActions.Action action : actions) {
            entries.add(new Entry(hook, action, fromPreset.contains(action.id()) ? preset.name() : null));
        }
    }

    /** The preset {@code name} as {@code lifecycle actions} lists it, or null. */
    private static LifecycleActions.@Nullable Preset preset(LifecycleActions.@Nullable Result presets, @Nullable String name) {
        if (name == null || !(presets instanceof LifecycleActions.Listed listed)) return null;
        for (LifecycleActions.Preset p : listed.presets()) if (p.name().equals(name)) return p;
        return null;
    }

    private static Notice skipped(LifecycleActions.Listed listed, String prefix) {
        List<Entry> entries = new ArrayList<>();
        for (LifecycleActions.Hook hook : listed.hooks()) {
            if (!hook.hook().startsWith(prefix)) continue;
            for (LifecycleActions.Action action : hook.actions()) entries.add(new Entry(hook.hook(), action));
        }
        return entries.isEmpty() ? NONE : new Skipped(List.copyOf(entries));
    }
}
