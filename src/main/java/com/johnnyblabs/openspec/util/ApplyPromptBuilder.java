package com.johnnyblabs.openspec.util;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Assembles a full-context implementation prompt from a change's
 * design, specs, and tasks for delivery to an AI tool.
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

        // The CLI's apply inputs, presented as the agent's apply workflow treats them.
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

    /**
     * Appends a save-path hint for CLI-based tools.
     */
    public static String appendSavePathHint(String prompt, String changeDir) {
        return prompt + "\n\nSave task progress to: " + changeDir + "/tasks.md";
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
