package com.johnnyblabs.openspec.util;

import org.jetbrains.annotations.Nullable;

/**
 * How a new change is created: what {@code openspec new change} and {@code instructions create} are told, as upstream's
 * {@code choosePresetForNewChange} reads it (CLI 2.4.0+, {@code dist/commands/workflow/shared.js}). The flags themselves
 * are {@link CliCommands}' ({@code newChange}, {@code createInstructions}).
 * <ul>
 *   <li>{@link Default}: neither flag. The CLI uses the first linked preset, or with none the project's schema.</li>
 *   <li>{@link Preset}: {@code --preset <name>}, a linked preset other than the default.</li>
 *   <li>{@link Schema}: {@code --schema <name>}, which on 2.4.0+ uses no preset.</li>
 * </ul>
 */
public sealed interface ChangeCreation {

    Default DEFAULT = new Default();

    /** {@code schema} as a creation: a blank or null schema is {@link #DEFAULT}. */
    static ChangeCreation ofSchema(@Nullable String schema) {
        return schema == null || schema.isBlank() ? DEFAULT : new Schema(schema.strip());
    }

    /**
     * What a create flow's handoff adds to its input so the agent's workflow doesn't pick again ({@code preset: other},
     * {@code schema: local-flow}), or null for the default.
     */
    default @Nullable String handoffNote() {
        return switch (this) {
            case Default d -> null;
            case Preset p -> "preset: " + p.name();
            case Schema s -> "schema: " + s.name();
        };
    }

    /** Why {@code preset} can't be used without OpenSpec, which alone reads a preset collection. */
    static String needsCli(Preset preset) {
        return "The preset '" + preset.name() + "' needs OpenSpec 2.4 or later, which isn't available now.";
    }

    record Default() implements ChangeCreation {
    }

    record Preset(String name) implements ChangeCreation {
    }

    record Schema(String name) implements ChangeCreation {
    }
}
