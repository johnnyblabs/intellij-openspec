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

        /** Each action's title once, in order (an action can sit on both of an operation's hooks). */
        public List<String> titles() {
            Set<String> titles = new LinkedHashSet<>();
            for (Entry e : entries) titles.add(e.action().title());
            return List.copyOf(titles);
        }
    }

    /** The CLI reported an invalid lifecycle config: the agent's workflows stop until it is fixed. */
    public record InvalidConfig(List<String> messages, @Nullable String fix) implements Notice {
    }

    public record Entry(String hook, LifecycleActions.Action action) {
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

    private static Notice skipped(LifecycleActions.Listed listed, String prefix) {
        List<Entry> entries = new ArrayList<>();
        for (LifecycleActions.Hook hook : listed.hooks()) {
            if (!hook.hook().startsWith(prefix)) continue;
            for (LifecycleActions.Action action : hook.actions()) entries.add(new Entry(hook.hook(), action));
        }
        return entries.isEmpty() ? NONE : new Skipped(List.copyOf(entries));
    }
}
