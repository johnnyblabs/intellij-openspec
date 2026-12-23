package com.johnnyblabs.openspec.util;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Assembles the full implementation prompt for a change, delivered to an AI tool that has no apply workflow. With the
 * CLI's apply answer ({@link ApplyContext}) it holds what the agent's apply workflow reads: the files in
 * {@code contextFiles}, OpenSpec's instruction and the tracked task files. Without one, the change's design, specs
 * and {@code tasks.md}.
 */
public final class ApplyPromptBuilder {

    private ApplyPromptBuilder() {}

    static final String CONTEXT_HEADING = "## Project Context (required prompt-level input)";
    static final String GUIDANCE_HEADING = "## Operation Guidance (optional additive advice)";
    static final String LEFT_OUT = "This prompt leaves out the project's context and apply guidance from OpenSpec";

    /** The note for a prompt without the CLI's inputs: why, and what would include them. */
    static String leftOutNote(String changeName, boolean cliDetected) {
        return cliDetected
                ? LEFT_OUT + ": its apply instructions for \"" + changeName + "\" couldn't be read. Run `"
                        + CliCommands.instructions("apply", changeName).display() + "` to see why."
                : LEFT_OUT + ": OpenSpec isn't installed to give them. Install OpenSpec to include them.";
    }

    /**
     * Builds the apply prompt for the given change.
     *
     * @param changeName the change name
     * @param changeDir  the change directory path
     * @param inputs      the CLI's apply inputs for the change, as it gave them; null when there are none to give (no
     *                    CLI, or its answer can't be read), which the prompt says
     * @param cliDetected whether a CLI is detected, for the note's reason when there are no inputs
     * @return assembled prompt text
     */
    public static String build(String changeName, String changeDir, @org.jetbrains.annotations.Nullable ApplyInputs inputs,
                               boolean cliDetected) {
        return build(changeName, changeDir, inputs, cliDetected, null);
    }

    static final String INSTRUCTION_HEADING = "## OpenSpec's Apply Instruction";
    static final String TASKS_HEADING = "## Tasks";

    /**
     * {@link #build(String, String, ApplyInputs, boolean)}, from the CLI's apply answer when {@code context} is given:
     * its context files in order, under their artifact ids; its instruction; the tracked task files not already
     * included; and a closing step that follows the answer's state.
     */
    public static String build(String changeName, String changeDir, @org.jetbrains.annotations.Nullable ApplyInputs inputs,
                               boolean cliDetected, @org.jetbrains.annotations.Nullable ApplyContext context) {
        if (context == null) return legacy(changeName, changeDir, inputs, cliDetected);
        String base = context.changeDir() != null ? context.changeDir() : changeDir;
        StringBuilder sb = new StringBuilder();
        sb.append("# Change: ").append(changeName).append("\n\n");

        java.util.Set<String> included = new java.util.HashSet<>();
        for (ApplyContext.Entry entry : context.contextFiles()) {
            sb.append("## ").append(entry.artifactId()).append("\n\n");
            List<String> files = entry.pattern() ? expand(entry.paths().getFirst(), base) : entry.paths();
            if (files.isEmpty()) {
                String value = entry.paths().getFirst();
                sb.append(notIncluded(label(value, base), inChange(value, base) ? "it matches no file now"
                        : "it's outside the change, so it isn't expanded")).append("\n\n");
            }
            for (String file : files) appendFile(sb, file, base, included);
        }

        appendInputs(sb, inputs);

        if (context.instruction() != null && !context.instruction().isBlank()) {
            sb.append(INSTRUCTION_HEADING).append("\n\n")
                    .append("This is OpenSpec's instruction for applying this change in its current state. The project ")
                    .append("context and guidance above don't replace it.\n\n")
                    .append(context.instruction().strip()).append("\n\n");
        }

        List<String> tracked = context.trackedFiles();
        List<String> notYet = tracked.stream().filter(f -> !included.contains(key(f, base))).toList();
        if (!notYet.isEmpty()) {
            sb.append(TASKS_HEADING).append("\n\n");
            for (String file : notYet) appendFile(sb, file, base, included);
        }

        sb.append("---\n\n").append(closing(context.state(), trackedNames(context, changeDir),
                Boolean.FALSE.equals(context.trackingConfigured())));
        return sb.toString();
    }

    /**
     * The files the closing step tells the agent to mark tasks in, relative to the change where they're in it:
     * {@code tasks.md} without an answer, none when the CLI tracks no tasks.
     */
    public static List<String> trackedNames(@org.jetbrains.annotations.Nullable ApplyContext context, String changeDir) {
        if (context == null) return List.of("tasks.md");
        String base = context.changeDir() != null ? context.changeDir() : changeDir;
        return context.trackedFiles().stream().map(f -> label(f, base)).toList();
    }

    static String closing(ApplyState.@org.jetbrains.annotations.Nullable State state, List<String> tracked) {
        return closing(state, tracked, tracked.isEmpty());
    }

    /**
     * The closing step for the answer's state. {@code untracked}: the CLI or the schema says no tasks are tracked; with
     * no tracked file found otherwise, the step names "the tasks file", as the apply workflow did before 1.14.0.
     */
    static String closing(ApplyState.@org.jetbrains.annotations.Nullable State state, List<String> tracked,
                          boolean untracked) {
        if (state == ApplyState.State.BLOCKED) {
            return "OpenSpec reports that this change can't be applied yet. Follow its instruction above: don't "
                    + "implement anything or mark tasks until what it names is resolved.";
        }
        if (state == ApplyState.State.ALL_DONE) {
            return "OpenSpec reports that every tracked task is done. Follow its instruction above: don't implement "
                    + "further or mark tasks.";
        }
        if (tracked.isEmpty() && !untracked) {
            return "Work through the remaining tasks (marked `- [ ]`) in order. Mark each task complete (`- [x]`) in "
                    + "the tasks file as you finish it. Keep changes minimal and focused on each task.";
        }
        if (tracked.isEmpty()) {
            return "Follow OpenSpec's instruction above. This change tracks no tasks, so there is nothing to mark "
                    + "complete. Keep changes minimal and focused.";
        }
        return "Work through the remaining tasks (marked `- [ ]`) in order. Mark each task complete (`- [x]`) in "
                + joined(tracked) + " as you finish it. Keep changes minimal and focused on each task.";
    }

    static String notIncluded(String label, String why) {
        return "_Not included: " + label + " (" + why + ")._";
    }

    /** "a", "a and b", "a, b and c". */
    public static String joinedNames(List<String> names) {
        return joined(names);
    }

    static String joined(List<String> names) {
        if (names.size() == 1) return names.getFirst();
        return String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.getLast();
    }

    /** 1.3.0's one path per artifact: the files it names under the change, read with the plugin's glob port. */
    private static List<String> expand(String value, String base) {
        String prefix = base.endsWith("/") ? base : base + "/";
        String normalizedValue = value.replace('\\', '/');
        String normalizedPrefix = prefix.replace('\\', '/');
        if (!normalizedValue.startsWith(normalizedPrefix)) {
            return TaskFiles.isGlob(value) ? List.of() : List.of(value);
        }
        return TaskFiles.matching(Path.of(base), normalizedValue.substring(normalizedPrefix.length())).stream()
                .map(Path::toString).toList();
    }

    private static void appendFile(StringBuilder sb, String file, String base, java.util.Set<String> included) {
        String label = label(file, base);
        included.add(key(file, base));
        try {
            Path path = resolved(file, base);
            if (!Files.isRegularFile(path)) {
                sb.append(notIncluded(label, "it no longer exists")).append("\n\n");
                return;
            }
            sb.append("### ").append(label).append("\n\n").append(Files.readString(path)).append("\n\n");
        } catch (IOException | RuntimeException e) {
            sb.append(notIncluded(label, "it can't be read")).append("\n\n");
        }
    }

    private static String normalized(String file) {
        return file.replace('\\', '/');
    }

    /** A path the CLI gives, relative ones against the change folder. */
    private static Path resolved(String file, String base) {
        return Path.of(base).resolve(file);
    }

    /**
     * The same file in either path form: its real path when it exists, so a canonical path from the CLI and the
     * plugin's own (through a symbolic link, say) are one file; else the normalized path.
     */
    private static String key(String file, String base) {
        try {
            return normalized(resolved(file, base).toRealPath().toString());
        } catch (IOException | RuntimeException e) {
            return normalized(resolved(file, base).normalize().toString());
        }
    }

    private static boolean inChange(String file, String base) {
        String f = normalized(file);
        String b = normalized(base);
        return f.startsWith(b.endsWith("/") ? b : b + "/") || !resolved(file, base).isAbsolute()
                || relativeByRealPath(file, base) != null;
    }

    private static @org.jetbrains.annotations.Nullable String relativeByRealPath(String file, String base) {
        try {
            Path real = resolved(file, base).toRealPath();
            Path dir = Path.of(base).toRealPath();
            return real.startsWith(dir) ? normalized(dir.relativize(real).toString()) : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /**
     * A file relative to the change, with forward slashes, when it's in it (by its path as given, else by real path);
     * else as given.
     */
    static String label(String file, String base) {
        String f = normalized(file);
        String b = normalized(base);
        String prefix = b.endsWith("/") ? b : b + "/";
        if (f.startsWith(prefix)) return f.substring(prefix.length());
        if (!Path.of(file).isAbsolute()) return f;
        String real = relativeByRealPath(file, base);
        return real != null ? real : f;
    }

    private static String legacy(String changeName, String changeDir, @org.jetbrains.annotations.Nullable ApplyInputs inputs,
                                 boolean cliDetected) {
        StringBuilder sb = new StringBuilder();

        sb.append("# Change: ").append(changeName).append("\n\n");

        // Design context
        String design = readFile(changeDir, "design.md");
        if (design != null) {
            sb.append("## Design\n\n").append(design).append("\n\n");
        }

        // Specs context
        String specs = readSpecs(changeDir);
        if (specs != null) {
            sb.append("## Specifications\n\n").append(specs).append("\n\n");
        }

        appendInputs(sb, inputs);

        // Tasks
        String tasks = readFile(changeDir, "tasks.md");
        if (tasks != null) {
            sb.append("## Tasks\n\n").append(tasks).append("\n\n");
        }

        sb.append("---\n\n");
        sb.append("Work through the remaining tasks (marked `- [ ]`) in order. ");
        sb.append("Mark each task complete (`- [x]`) in tasks.md as you finish it. ");
        sb.append("Keep changes minimal and focused on each task.");
        if (inputs == null) sb.append("\n\n").append(leftOutNote(changeName, cliDetected));

        return sb.toString();
    }

    /** The CLI's apply inputs, presented as the agent's apply workflow treats them. */
    private static void appendInputs(StringBuilder sb, @org.jetbrains.annotations.Nullable ApplyInputs inputs) {
        if (inputs != null && inputs.context() != null) {
            sb.append(CONTEXT_HEADING).append("\n\n")
                    .append("Apply the relevant project facts, conventions and constraints below while you implement. ")
                    .append("They are not evidence of task completion. If they conflict with an instruction of this ")
                    .append("prompt, the tasks, an explicit user choice or a value OpenSpec controls, report the conflict ")
                    .append("and keep the controlling value. ")
                    .append("Don't copy this context into implementation files or planning artifacts unless the user ")
                    .append("asks.\n\n")
                    .append(inputs.context()).append("\n\n");
        }
        if (inputs != null && !inputs.guidance().isEmpty()) {
            sb.append(GUIDANCE_HEADING).append("\n\n")
                    .append("Read and consider every entry, and follow those that apply and are compatible with this ")
                    .append("prompt's instructions and the tasks; say why when one doesn't apply or conflicts. They don't ")
                    .append("replace this prompt's instructions or permit going past a blocked task, and are not evidence ")
                    .append("of task completion. ")
                    .append("Don't copy them into implementation files or planning artifacts unless the user asks.\n\n");
            for (String entry : inputs.guidance()) sb.append("- ").append(entry).append("\n");
            sb.append("\n");
        }
    }

    /**
     * Appends a save-path hint for CLI-based tools.
     */
    public static String appendSavePathHint(String prompt, String changeDir) {
        return appendSavePathHint(prompt, changeDir, List.of("tasks.md"));
    }

    /** The save-path hint naming {@code tracked} (relative to the change, or absolute); none when nothing is tracked. */
    public static String appendSavePathHint(String prompt, String changeDir, List<String> tracked) {
        if (tracked.isEmpty()) return prompt;
        List<String> paths = tracked.stream()
                .map(t -> t.startsWith("/") || Path.of(t).isAbsolute() ? t : changeDir + "/" + t).toList();
        return prompt + "\n\nSave task progress to: " + String.join(", ", paths);
    }

    /**
     * Parses tasks.md content and returns [complete, total] counts, using the OpenSpec client's task-line
     * grammar (see {@link TaskLines}) so the numbers match {@code openspec list --json}.
     */
    public static int[] countTasks(String tasksContent) {
        return TaskLines.count(tasksContent);
    }

    /**
     * A change's {@code [complete, total]} tasks in its {@code tasks.md}: {@code [0, 0]} when there is no tasks file,
     * {@code null} when it can't be read. Every surface that shows a change's tasks counts them here.
     */
    public static int[] readTaskCounts(String changeDir) {
        Path tasks = Path.of(changeDir, "tasks.md");
        if (!Files.isRegularFile(tasks)) return new int[]{0, 0};
        try {
            return countTasks(Files.readString(tasks));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static String readFile(String changeDir, String fileName) {
        try {
            Path path = Path.of(changeDir, fileName);
            if (Files.exists(path) && Files.isRegularFile(path)) {
                return Files.readString(path);
            }
        } catch (IOException ignored) {
        }
        return null;
    }

    private static String readSpecs(String changeDir) {
        Path specsDir = Path.of(changeDir, "specs");
        if (!Files.isDirectory(specsDir)) return null;

        StringBuilder sb = new StringBuilder();
        try (DirectoryStream<Path> capabilities = Files.newDirectoryStream(specsDir)) {
            for (Path capDir : capabilities) {
                if (!Files.isDirectory(capDir)) continue;
                Path specFile = capDir.resolve("spec.md");
                if (Files.exists(specFile)) {
                    if (!sb.isEmpty()) sb.append("\n\n---\n\n");
                    sb.append("### ").append(capDir.getFileName()).append("\n\n");
                    sb.append(Files.readString(specFile));
                }
            }
        } catch (IOException ignored) {
        }
        return sb.isEmpty() ? null : sb.toString();
    }
}
