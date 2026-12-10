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
    static List<String> options(LifecycleGate.Prepared prepared) {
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
        StringBuilder text = new StringBuilder("This project configures lifecycle actions for ")
                .append(flow.operation()).append(": ").append(titles(skipped.titles())).append(".\n\n")
                .append(flow.doing()).append(" here runs OpenSpec directly, which doesn't run them. Your AI agent's ")
                .append(flow.workflowName()).append(" workflow handles them, from its own OpenSpec instructions, once ")
                .append("its OpenSpec skills come from OpenSpec 2.3 or later (Update OpenSpec… refreshes them).");
        if (prepared.offersHandoff()) {
            text.append("\n\n").append(flow.handoffLabel(prepared.found().tool().name()))
                    .append(prepared.mode() == DeliveryMode.DIRECT_API
                            ? " copies that workflow's command for you to paste into the tool, instead of running here."
                            : " hands this to that workflow instead.")
                    .append(flow.takesInput() ? " It may do more than this action does."
                            : " It asks you which changes to archive.");
        } else {
            text.append("\n\nTo have them run, add the ").append(flow.workflowName())
                    .append(" workflow to your AI tool (Update OpenSpec…) and use it there.");
        }
        return text.toString();
    }

    private static String invalidMessage(LifecycleGate.Flow flow, LifecycleBypass.InvalidConfig invalid) {
        StringBuilder text = new StringBuilder("The OpenSpec CLI reports an invalid lifecycle config:\n");
        for (String message : invalid.messages()) text.append("\n• ").append(message);
        if (invalid.fix() != null && !invalid.fix().isBlank()) text.append("\n\nFix: ").append(invalid.fix());
        return text.append("\n\nYour AI agent's OpenSpec workflows stop until it is fixed. ").append(flow.doing())
                .append(" here goes ahead, as the openspec command does.").toString();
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
            case LifecycleBypass.Skipped skipped -> "This prompt doesn't carry the project's lifecycle actions for applying ("
                    + titles(skipped.titles()) + "). Your AI tool's apply workflow does: add it with Update OpenSpec…";
            case LifecycleBypass.InvalidConfig invalid ->
                    "OpenSpec reports an invalid lifecycle config: your AI tool's apply workflow stops until it's fixed.";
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
