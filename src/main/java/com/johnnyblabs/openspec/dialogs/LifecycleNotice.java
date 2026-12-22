package com.johnnyblabs.openspec.dialogs;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.johnnyblabs.openspec.ai.DeliveryMode;
import com.johnnyblabs.openspec.services.LifecycleGate;
import com.johnnyblabs.openspec.util.LifecycleBypass;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.VisibleForTesting;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * The notice a flow shows before it runs OpenSpec directly when the project configures lifecycle actions on the hooks it
 * bypasses, or the CLI reports an invalid lifecycle config. One wording for every flow; only the flow's names differ.
 * The plugin never runs an action: the notice offers the agent's workflow, which reads its own instructions.
 */
public final class LifecycleNotice {

    static final int MAX_TITLES = 3;

    private LifecycleNotice() {
    }

    /** Shows the notice over {@code parent} (or the project's frame) and returns the user's choice. Call on the EDT. */
    public static LifecycleGate.Choice show(@Nullable Project project, @Nullable Component parent,
                                            LifecycleGate.Prepared prepared) {
        String[] options = options(prepared).toArray(String[]::new);
        int answer = parent instanceof JComponent c && c.isShowing()
                ? Messages.showDialog(c, message(prepared), title(prepared), options, 0, Messages.getWarningIcon())
                : Messages.showDialog(project, message(prepared), title(prepared), options, 0, Messages.getWarningIcon());
        return choice(prepared, answer);
    }

    @VisibleForTesting
    static String title(LifecycleGate.Prepared prepared) {
        return prepared.notice() instanceof LifecycleBypass.InvalidConfig ? "Invalid Lifecycle Config"
                : "Lifecycle Actions Won't Run";
    }

    /** The plugin's own run first (the default), then the handoff when a tool has the workflow, then Cancel. */
    @VisibleForTesting
    public static List<String> options(LifecycleGate.Prepared prepared) {
        List<String> options = new ArrayList<>();
        options.add(prepared.flow().hereLabel());
        if (prepared.offersHandoff()) options.add(prepared.flow().handoffLabel(prepared.found().tool().name()));
        options.add("Cancel");
        return options;
    }

    @VisibleForTesting
    static LifecycleGate.Choice choice(LifecycleGate.Prepared prepared, int answer) {
        if (answer == 0) return LifecycleGate.Choice.CONTINUE;
        if (prepared.offersHandoff() && answer == 1) return LifecycleGate.Choice.HANDOFF;
        return LifecycleGate.Choice.CANCEL;
    }

    @VisibleForTesting
    static String message(LifecycleGate.Prepared prepared) {
        LifecycleGate.Flow flow = prepared.flow();
        return switch (prepared.notice()) {
            case LifecycleBypass.Skipped skipped -> skippedMessage(prepared, flow, skipped);
            case LifecycleBypass.InvalidConfig invalid -> invalidMessage(flow, invalid);
            case LifecycleBypass.None none -> "";
        };
    }

    private static String skippedMessage(LifecycleGate.Prepared prepared, LifecycleGate.Flow flow,
                                         LifecycleBypass.Skipped skipped) {
        // Short enough to read without scrolling: what's skipped, why, and what each button does.
        StringBuilder text = new StringBuilder("Lifecycle actions for ").append(flow.operation()).append(": ")
                .append(titles(skipped.titles())).append(".\n\n")
                .append(flow.doing()).append(" here runs OpenSpec directly, which doesn't run them. Your AI agent's ")
                .append(flow.workflowName()).append(" workflow does, with OpenSpec 2.3 skills or later.");
        if (prepared.offersHandoff()) {
            text.append("\n\n").append(flow.handoffLabel(prepared.found().tool().name()))
                    .append(prepared.mode() == DeliveryMode.DIRECT_API
                            ? " copies that workflow's command for you to paste." : " hands this to that workflow.")
                    .append(flow.takesInput() ? "" : " It asks you which changes to archive.");
        } else if (prepared.foundPredates()) {
            // The skill on disk is older than lifecycle actions: handing off would skip them too, without saying so.
            text.append("\n\n").append(prepared.found().tool().name()).append("'s ").append(flow.workflowName())
                    .append(" workflow predates lifecycle actions, so it would skip them too. Update OpenSpec\u2026")
                    .append(" rewrites your agent's OpenSpec skills, including any you've edited; then use it instead.");
        } else {
            text.append("\n\nTo run them, add the ").append(flow.workflowName())
                    .append(" workflow with Update OpenSpec\u2026 and use it instead.");
        }
        return text.toString();
    }

    private static String invalidMessage(LifecycleGate.Flow flow, LifecycleBypass.InvalidConfig invalid) {
        // The consequence first: the CLI's fix can be long (it names the config file's full path).
        // A preset's error stops only the changes that use that preset (2.4.0+); the project's own stops every one.
        // Upstream's bulk-archive applies the one change it reads to the whole batch, so a preset's error stops it all.
        StringBuilder text = new StringBuilder(invalid.preset() == null
                ? "OpenSpec reports an invalid lifecycle config. Your AI agent's OpenSpec workflows stop until it's fixed. "
                : flow == LifecycleGate.Flow.BULK_ARCHIVE
                ? "OpenSpec reports that the lifecycle actions of the preset " + invalid.preset() + " can't be used. Your AI"
                        + " agent's bulk-archive workflow reads one selected change's actions for the whole batch, so it"
                        + " stops the batch until it's fixed. "
                : "OpenSpec reports that the lifecycle actions of the preset " + invalid.preset() + " can't be used. Your AI"
                        + " agent's OpenSpec workflows stop on it for changes that use that preset, until it's fixed. ")
                .append(flow.doing()).append(" here goes ahead, as the openspec command does.\n");
        for (String message : invalid.messages()) text.append("\n\u2022 ").append(message);
        if (invalid.fix() != null && !invalid.fix().isBlank()) text.append("\n\nFix: ").append(invalid.fix());
        return text.toString();
    }

    /**
     * The guidance line for an apply delivery: only the plugin's own full prompt (no handoff, not Direct API) leaves
     * the actions out, so only it reads the notice and may add a line. Off the EDT when {@code notice} runs the CLI.
     */
    public static @Nullable String applyGuidanceLine(boolean fullPrompt, java.util.function.Supplier<LifecycleBypass.Notice> notice) {
        return fullPrompt ? fullApplyPromptLine(notice.get()) : null;
    }

    /**
     * The line the panel's full apply prompt adds to its guidance when the project configures apply lifecycle actions,
     * or reports an invalid lifecycle config: the plugin's prompt doesn't carry them, the agent's apply workflow does.
     * Plain text; null when there is nothing to say.
     */
    public static @Nullable String fullApplyPromptLine(LifecycleBypass.Notice notice) {
        return switch (notice) {
            case LifecycleBypass.Skipped skipped -> "This prompt doesn't carry the lifecycle actions for applying ("
                    + titles(skipped.titles()) + "). Your AI tool's apply workflow does: add it with Update OpenSpec…";
            case LifecycleBypass.InvalidConfig invalid -> invalid.preset() == null
                    ? "OpenSpec reports an invalid lifecycle config: your AI tool's apply workflow stops until it's fixed."
                    : "OpenSpec reports that the lifecycle actions of the preset " + invalid.preset() + " can't be used:"
                            + " your AI tool's apply workflow stops on this change until it's fixed.";
            case LifecycleBypass.None none -> null;
        };
    }

    /** Up to three titles, then how many more. */
    @VisibleForTesting
    static String titles(List<String> titles) {
        if (titles.size() <= MAX_TITLES) return String.join(", ", titles);
        return String.join(", ", titles.subList(0, MAX_TITLES)) + " and " + (titles.size() - MAX_TITLES) + " more";
    }
}
