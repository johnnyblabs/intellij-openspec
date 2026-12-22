package com.johnnyblabs.openspec.util;

import org.jetbrains.annotations.Nullable;

import java.util.regex.Pattern;

/**
 * The name check {@code openspec new change <name>} runs before it writes anything: upstream's {@code validateChangeName}
 * ({@code dist/utils/change-utils.js}), which has one body from 1.3.0 to 1.6.0 and another from 1.7.0 on. Contract-tested
 * against {@code fixtures/cli/<v>/new-change-names/cases.json}.
 */
public final class ChangeNames {

    /** The release whose check lets a name start with a digit and caps it at 200 characters. */
    public static final String KEBAB_ID_SINCE = "1.7.0";
    static final int MAX_LENGTH = 200;

    /** Before 1.7.0: kebab-case starting with a letter. */
    private static final Pattern KEBAB_BEFORE = Pattern.compile("^[a-z][a-z0-9]*(-[a-z0-9]+)*$");
    /** From 1.7.0: {@code KEBAB_ID_REGEX} ({@code dist/core/id.js}). */
    private static final Pattern KEBAB_ID = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");
    private static final Pattern UPPER = Pattern.compile("[A-Z]");
    /** JavaScript's {@code \s}: ASCII whitespace and the Unicode spaces, which Java's {@code \s} leaves out. */
    private static final Pattern JS_SPACE = Pattern.compile(
            "[\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]");
    private static final Pattern OTHER = Pattern.compile("[^a-z0-9-]");
    private static final Pattern READABLE = Pattern.compile("\\d+\\.\\d+");

    private ChangeNames() {
    }

    /**
     * Why {@code openspec new change} on {@code release} refuses {@code name}, in its words, or {@code null} when it
     * accepts it. The length is counted as JavaScript counts it, in UTF-16 units. A release that is {@code null} or
     * isn't a release number (a CLI whose version can't be read) gets only what both bodies refuse: a leading digit and
     * the length are left to the CLI, so the plugin is never stricter than the CLI it runs. A name starting with {@code -} gets the check's own reason; the CLI's argument parser
     * refuses it first, as an unknown option.
     */
    public static @Nullable String problem(String name, @Nullable String release) {
        if (name == null || name.isEmpty()) return "Change name cannot be empty";
        boolean unknown = release == null || !READABLE.matcher(release).lookingAt();
        boolean kebabId = unknown || !CliVersion.below(release, KEBAB_ID_SINCE);
        if (kebabId && !unknown && name.length() > MAX_LENGTH) return "Change name is too long (200 characters max)";
        if ((kebabId ? KEBAB_ID : KEBAB_BEFORE).matcher(name).matches()) return null;
        if (UPPER.matcher(name).find()) return "Change name must be lowercase (use kebab-case)";
        if (JS_SPACE.matcher(name).find()) return "Change name cannot contain spaces (use hyphens instead)";
        if (name.contains("_")) return "Change name cannot contain underscores (use hyphens instead)";
        if (name.startsWith("-")) return "Change name cannot start with a hyphen";
        if (name.endsWith("-")) return "Change name cannot end with a hyphen";
        if (name.contains("--")) return "Change name cannot contain consecutive hyphens";
        if (OTHER.matcher(name).find()) return "Change name can only contain lowercase letters, numbers, and hyphens";
        if (!kebabId && name.charAt(0) >= '0' && name.charAt(0) <= '9') return "Change name must start with a letter";
        return "Change name must follow kebab-case convention (e.g., add-auth, refactor-db)";
    }

    /**
     * {@link #problem}, said for where the name came from: as is for a name the user typed, and for one the plugin
     * derived from a description, with that name quoted and a prompt to type one instead.
     */
    public static @Nullable String problem(String name, boolean derived, @Nullable String release) {
        String problem = problem(name, release);
        if (problem == null || !derived) return problem;
        return "The name derived from your description, \"" + name + "\", isn't valid: " + problem + ". Type a name.";
    }
}
