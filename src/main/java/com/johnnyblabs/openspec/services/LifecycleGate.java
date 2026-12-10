package com.johnnyblabs.openspec.services;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.project.Project;
import com.johnnyblabs.openspec.actions.WorkflowHandoffDelivery;
import com.johnnyblabs.openspec.ai.DeliveryMode;
import com.johnnyblabs.openspec.dialogs.LifecycleNotice;
import com.johnnyblabs.openspec.util.CliCommands;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.CliVersion;
import com.johnnyblabs.openspec.util.LifecycleActions;
import com.johnnyblabs.openspec.util.LifecycleBypass;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.TestOnly;

import java.awt.*;
import java.util.List;

/**
 * The check a plugin flow makes before it runs OpenSpec directly and so bypasses lifecycle actions: New Change,
 * Propose and Fast-Forward with Direct API, Archive (every button) and Bulk Archive. With CLI 2.3+, it reads
 * {@code lifecycle actions --json} and, when the hooks the flow bypasses have actions or the config is invalid, asks
 * the user to continue, hand off to the agent's workflow, or cancel. It never runs, orders or enforces an action.
 */
public final class LifecycleGate {

    private static final Logger LOG = Logger.getInstance(LifecycleGate.class);

    private LifecycleGate() {
    }

    /** What the user chose. */
    public enum Choice { CONTINUE, HANDOFF, CANCEL }

    /** A flow that bypasses an operation's hooks: its names, the hooks, and the agent workflow it can hand off to. */
    public enum Flow {
        ARCHIVE("archiving", "Archiving this change", "Archive", LifecycleBypass.ARCHIVE,
                WorkflowInvocation.ARCHIVE, WorkflowInvocation.ARCHIVE_SKILL, "Archive with %s…", "Archive Here", true),
        // Upstream's bulk-archive workflow takes no input: it asks which changes to archive ("Do NOT auto-select").
        BULK_ARCHIVE("archiving", "Archiving these changes", "Bulk Archive", LifecycleBypass.ARCHIVE,
                WorkflowInvocation.BULK_ARCHIVE, WorkflowInvocation.BULK_ARCHIVE_SKILL, "Archive with %s…", "Archive Here",
                false),
        NEW_CHANGE("creating a change", "Creating the change", "New Change", LifecycleBypass.CREATE,
                WorkflowInvocation.NEW, WorkflowInvocation.NEW_SKILL, "Create with %s…", "Create Here", true),
        PROPOSE("creating a change", "Creating the change", "Propose", LifecycleBypass.CREATE,
                WorkflowInvocation.PROPOSE, WorkflowInvocation.PROPOSE_SKILL, "Propose with %s…", "Create Here", true),
        FAST_FORWARD("creating a change", "Creating the change", "Fast-Forward", LifecycleBypass.CREATE,
                WorkflowInvocation.FF, WorkflowInvocation.FF_SKILL, "Fast-forward with %s…", "Create Here", true);

        private final String operation, doing, workflowName, prefix, workflowId, skill, handoffLabel, hereLabel;
        private final boolean takesInput;

        Flow(String operation, String doing, String workflowName, String prefix, String workflowId, String skill,
             String handoffLabel, String hereLabel, boolean takesInput) {
            this.operation = operation;
            this.doing = doing;
            this.workflowName = workflowName;
            this.prefix = prefix;
            this.workflowId = workflowId;
            this.skill = skill;
            this.handoffLabel = handoffLabel;
            this.hereLabel = hereLabel;
            this.takesInput = takesInput;
        }

        /** The default button: go ahead with the plugin's own run ("Archive Here", "Create Here"). */
        public String hereLabel() { return hereLabel; }

        /** Whether the agent's workflow takes the flow's input; bulk-archive asks for its own selection. */
        public boolean takesInput() { return takesInput; }

        /** "archiving", "creating a change": what the configured actions are for. */
        public String operation() { return operation; }

        /** "Archiving this change": what the flow does here, as a sentence's subject. */
        public String doing() { return doing; }

        /** The workflow's name as the plugin's menus name it. */
        public String workflowName() { return workflowName; }

        public String prefix() { return prefix; }

        public String workflowId() { return workflowId; }

        public String skill() { return skill; }

        public String handoffLabel(String tool) { return String.format(handoffLabel, tool); }
    }

    /**
     * What a flow read before it asks: the notice, and the tool with the workflow (null when none has it).
     * {@code cancelled} when the user cancelled the read itself, which stops the flow.
     */
    public record Prepared(Flow flow, LifecycleBypass.Notice notice, WorkflowInvocation.@Nullable Found found,
                           DeliveryMode mode, boolean cancelled) {

        public Prepared(Flow flow, LifecycleBypass.Notice notice, WorkflowInvocation.@Nullable Found found,
                        DeliveryMode mode) {
            this(flow, notice, found, mode, false);
        }

        /** Whether the flow asks the user at all. */
        public boolean asks() {
            return !cancelled && !(notice instanceof LifecycleBypass.None);
        }

        /** A handoff is offered for configured actions when a tool has the workflow; an invalid config stops it too. */
        public boolean offersHandoff() {
            return found != null && notice instanceof LifecycleBypass.Skipped;
        }
    }

    /** Reads the lifecycle actions from a CLI that has {@code lifecycle actions}; null when it can't. Off the EDT. */
    @FunctionalInterface
    public interface Reader {
        @Nullable LifecycleActions.Result read(Project project);
    }

    /** Asks the user. On the EDT. */
    @FunctionalInterface
    public interface Chooser {
        Choice choose(Project project, @Nullable Component parent, Prepared prepared);
    }

    /** Hands the work to the agent's workflow. On the EDT. */
    @FunctionalInterface
    public interface Handoff {
        void deliver(Project project, Prepared prepared, String args);
    }

    /** Finds the tool with the flow's workflow. Off the EDT. */
    @FunctionalInterface
    public interface Finder {
        WorkflowInvocation.@Nullable Found find(Project project, Flow flow);
    }

    private static final Finder REAL_FINDER = (project, flow) -> WorkflowInvocation.find(project, flow.workflowId(), flow.skill());
    private static volatile Finder finder = REAL_FINDER;

    @TestOnly
    public static void setFinderForTest(@Nullable Finder testFinder) {
        finder = testFinder == null ? REAL_FINDER : testFinder;
    }

    private static final Reader REAL_READER = LifecycleGate::readFromCli;
    private static final Chooser REAL_CHOOSER = LifecycleNotice::show;
    private static final Handoff REAL_HANDOFF = LifecycleGate::deliver;
    private static volatile Reader reader = REAL_READER;
    private static volatile Chooser chooser = REAL_CHOOSER;
    private static volatile Handoff handoff = REAL_HANDOFF;

    @TestOnly
    public static void setReaderForTest(@Nullable Reader testReader) {
        reader = testReader == null ? REAL_READER : testReader;
    }

    @TestOnly
    public static void setChooserForTest(@Nullable Chooser testChooser) {
        chooser = testChooser == null ? REAL_CHOOSER : testChooser;
    }

    @TestOnly
    public static void setHandoffForTest(@Nullable Handoff testHandoff) {
        handoff = testHandoff == null ? REAL_HANDOFF : testHandoff;
    }

    /**
     * Reads what {@code flow} must tell the user. Runs the CLI and reads the disk: call off the EDT. The tool is looked
     * up only when there is something to say.
     */
    public static Prepared prepare(@NotNull Project project, @NotNull Flow flow) {
        if (!hasLifecycleActions(project)) return new Prepared(flow, new LifecycleBypass.None(), null, DeliveryMode.CLIPBOARD);
        LifecycleActions.Result result;
        try {
            result = reader.read(project);
        } catch (com.intellij.openapi.progress.ProcessCanceledException e) {
            throw e;
        } catch (RuntimeException e) {
            LOG.debug("lifecycle actions read failed", e);
            result = null;
        }
        LifecycleBypass.Notice notice = LifecycleBypass.select(result, flow.prefix());
        if (notice instanceof LifecycleBypass.None) return new Prepared(flow, notice, null, DeliveryMode.CLIPBOARD);
        DeliveryMethodResolver resolver = project.getService(DeliveryMethodResolver.class);
        DeliveryMode mode = resolver != null ? resolver.resolve().mode() : DeliveryMode.CLIPBOARD;
        return new Prepared(flow, notice, finder.find(project, flow), mode);
    }

    /**
     * The notice for the hooks starting with {@code prefix}, for a flow that only tells the user (the panel's full
     * apply prompt): None without a CLI that has {@code lifecycle actions}. Runs the CLI: call off the EDT.
     */
    public static LifecycleBypass.Notice notice(@NotNull Project project, @NotNull String prefix) {
        if (!hasLifecycleActions(project)) return new LifecycleBypass.None();
        try {
            return LifecycleBypass.select(reader.read(project), prefix);
        } catch (com.intellij.openapi.progress.ProcessCanceledException e) {
            throw e;
        } catch (RuntimeException e) {
            LOG.debug("lifecycle actions read failed", e);
            return new LifecycleBypass.None();
        }
    }

    /** {@link #prepare} from the EDT, under a modal progress, as the panel reads what a sync would retire. */
    public static Prepared prepareWithProgress(@NotNull Project project, @NotNull Flow flow) {
        if (!ApplicationManager.getApplication().isDispatchThread() || !hasLifecycleActions(project)) {
            return prepare(project, flow);
        }
        try {
            // Cancellable, so a CLI that stalls can't hold the IDE; cancelling stops the flow, as Cancel does.
            return ProgressManager.getInstance().runProcessWithProgressSynchronously(
                    () -> prepare(project, flow), "Reading lifecycle actions", true, project);
        } catch (com.intellij.openapi.progress.ProcessCanceledException e) {
            return new Prepared(flow, new LifecycleBypass.None(), null, DeliveryMode.CLIPBOARD, true);
        }
    }

    /**
     * Asks, when there is something to say, and acts on the answer: true to go on with the flow (Continue, or nothing
     * to say), false to stop it (Cancel, or the work was handed off). {@code handoffArgs} follow the workflow's
     * invocation. Call on the EDT.
     */
    public static boolean proceed(@NotNull Project project, @NotNull Prepared prepared, @NotNull String handoffArgs,
                                  @Nullable Component parent) {
        return ask(project, prepared, handoffArgs, parent) == Choice.CONTINUE;
    }

    /**
     * {@link #proceed}, saying what happened: CONTINUE (also when there was nothing to say), HANDOFF once the work was
     * handed to the agent's workflow, or CANCEL. Call on the EDT.
     */
    public static Choice ask(@NotNull Project project, @NotNull Prepared prepared, @NotNull String handoffArgs,
                             @Nullable Component parent) {
        if (prepared.cancelled()) return Choice.CANCEL;
        if (!prepared.asks()) return Choice.CONTINUE;
        Choice choice = chooser.choose(project, parent, prepared);
        if (choice == Choice.HANDOFF && prepared.offersHandoff()) {
            handoff.deliver(project, prepared, handoffArgs);
            return Choice.HANDOFF;
        }
        return choice == Choice.CONTINUE ? Choice.CONTINUE : Choice.CANCEL;
    }

    /** Whether the detected CLI has {@code lifecycle actions} (2.3.0+). */
    static boolean hasLifecycleActions(Project project) {
        CliDetectionService detection = project.getService(CliDetectionService.class);
        return detection != null && detection.isAvailable()
                && CliVersion.atLeast(detection.getDetectedVersion(), LifecycleActions.CLI_FLOOR);
    }

    private static @Nullable LifecycleActions.Result readFromCli(Project project) {
        try {
            return LifecycleActions.read(CliRunner.run(project, CliCommands.lifecycleActions()));
        } catch (CliRunner.CliException e) {
            LOG.debug("lifecycle actions failed", e);
            return null;
        }
    }

    /**
     * A create flow's handoff input: what the user typed, then the change name and schema they chose, so the agent's
     * workflow isn't left to pick them again. {@code name} or {@code schema} may be null.
     */
    public static String createInput(String text, @Nullable String name, @Nullable String schema) {
        StringBuilder input = new StringBuilder(text.strip());
        List<String> extras = new java.util.ArrayList<>();
        if (name != null && !name.isBlank() && !name.equals(text.strip())) extras.add("change name: " + name.strip());
        if (schema != null && !schema.isBlank()) extras.add("schema: " + schema.strip());
        if (!extras.isEmpty()) input.append(" (").append(String.join(", ", extras)).append(")");
        return input.toString();
    }

    /** The real handoff: the workflow's invocation, with the flow's input when the workflow takes it. */
    static void deliver(Project project, Prepared prepared, String args) {
        WorkflowInvocation.Found found = prepared.found();
        if (found == null) return;
        Flow flow = prepared.flow();
        String invocation = WorkflowInvocation.handoff(found.invocation(), flow.skill(), flow.takesInput() ? args : null);
        WorkflowHandoffDelivery.deliver(project, flow.handoffLabel(found.tool().name()).replace("…", ""),
                "openspec-" + flow.workflowId() + ".md",
                "The " + flow.workflowName() + " workflow runs in your AI agent, so it was copied for you to paste.",
                found, invocation, prepared.mode());
    }
}
