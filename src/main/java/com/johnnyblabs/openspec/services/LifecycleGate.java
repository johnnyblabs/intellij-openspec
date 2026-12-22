package com.johnnyblabs.openspec.services;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.project.Project;
import com.johnnyblabs.openspec.actions.WorkflowHandoffDelivery;
import com.johnnyblabs.openspec.ai.DeliveryMode;
import com.johnnyblabs.openspec.dialogs.LifecycleNotice;
import com.johnnyblabs.openspec.util.ChangeCreation;
import com.johnnyblabs.openspec.util.CliArgs;
import com.johnnyblabs.openspec.util.CliCommands;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.CliVersion;
import com.johnnyblabs.openspec.util.LifecycleActions;
import com.johnnyblabs.openspec.util.LifecycleBypass;
import com.johnnyblabs.openspec.util.OperationLifecycle;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.TestOnly;

import java.awt.*;
import java.util.List;

/**
 * The check a plugin flow makes before it runs OpenSpec directly and so bypasses lifecycle actions: New Change,
 * Propose and Fast-Forward with Direct API, Archive (every button) and Bulk Archive. When the hooks the flow bypasses
 * have actions or the config is invalid, it asks the user to continue, hand off to the agent's workflow, or cancel. It
 * never runs, orders or enforces an action.
 * <p>
 * What it reads follows the release. On 2.4.0+ a linked preset can add actions to the changes that use it, so it reads
 * the operation's own input for the command the flow runs ({@code instructions create [--schema]} or
 * {@code instructions archive --change}), which names that preset and merges its actions, as upstream's workflows do;
 * when a preset is named, {@code lifecycle actions} then says which actions are the preset's. On 2.3.x, which has no
 * presets, it reads {@code lifecycle actions --json}.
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
                           DeliveryMode mode, boolean cancelled, boolean foundPredatesLifecycle) {

        public Prepared(Flow flow, LifecycleBypass.Notice notice, WorkflowInvocation.@Nullable Found found,
                        DeliveryMode mode, boolean cancelled) {
            this(flow, notice, found, mode, cancelled, false);
        }

        public Prepared(Flow flow, LifecycleBypass.Notice notice, WorkflowInvocation.@Nullable Found found,
                        DeliveryMode mode) {
            this(flow, notice, found, mode, false, false);
        }

        /** Whether the flow asks the user at all. */
        public boolean asks() {
            return !cancelled && !(notice instanceof LifecycleBypass.None);
        }

        /**
         * A handoff is offered for configured actions when a tool has a workflow that runs them; an invalid config stops
         * it too. A workflow that predates lifecycle actions would skip them as the flow here does.
         */
        public boolean offersHandoff() {
            return found != null && !foundPredatesLifecycle && notice instanceof LifecycleBypass.Skipped;
        }

        /** A tool has the workflow, but it predates lifecycle actions. */
        public boolean foundPredates() {
            return found != null && foundPredatesLifecycle;
        }
    }

    /** Runs one CLI command for the gate's reads. Off the EDT. */
    @FunctionalInterface
    public interface Runner {
        CliRunner.CliResult run(Project project, CliArgs args) throws CliRunner.CliException;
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

    private static final Runner REAL_RUNNER = CliRunner::run;
    private static final Chooser REAL_CHOOSER = LifecycleNotice::show;
    private static final Handoff REAL_HANDOFF = LifecycleGate::deliver;
    private static volatile Runner runner = REAL_RUNNER;
    private static volatile Chooser chooser = REAL_CHOOSER;
    private static volatile Handoff handoff = REAL_HANDOFF;

    @TestOnly
    public static void setRunnerForTest(@Nullable Runner testRunner) {
        runner = testRunner == null ? REAL_RUNNER : testRunner;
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
     * Reads what {@code flow} must tell the user. {@code input} is what the flow's own command takes: a create's schema
     * (null for the project's default) or the change an archive runs on (for Bulk Archive, the first selected). Runs the
     * CLI and reads the disk: call off the EDT. The tool is looked up only when there is something to say.
     */
    public static Prepared prepare(@NotNull Project project, @NotNull Flow flow, @Nullable String input) {
        return prepare(project, flow, input, ChangeCreation.ofSchema(LifecycleBypass.CREATE.equals(flow.prefix()) ? input : null));
    }

    /** {@link #prepare} for a flow that creates a change as {@code creation} says ({@code new change}'s flags). */
    public static Prepared prepareCreate(@NotNull Project project, @NotNull Flow flow, @NotNull ChangeCreation creation) {
        return prepare(project, flow, null, creation);
    }

    private static Prepared prepare(Project project, Flow flow, @Nullable String input, ChangeCreation creation) {
        if (!hasLifecycleActions(project)) return new Prepared(flow, new LifecycleBypass.None(), null, DeliveryMode.CLIPBOARD);
        LifecycleBypass.Notice notice;
        try {
            notice = read(project, flow, input, creation);
        } catch (com.intellij.openapi.progress.ProcessCanceledException e) {
            throw e;
        } catch (RuntimeException e) {
            LOG.debug("lifecycle read failed", e);
            notice = new LifecycleBypass.None();
        }
        if (notice instanceof LifecycleBypass.None) return new Prepared(flow, notice, null, DeliveryMode.CLIPBOARD);
        DeliveryMethodResolver resolver = project.getService(DeliveryMethodResolver.class);
        DeliveryMode mode = resolver != null ? resolver.resolve().mode() : DeliveryMode.CLIPBOARD;
        WorkflowInvocation.Found found = finder.find(project, flow);
        return new Prepared(flow, notice, found, mode, false, predatesLifecycle(found));
    }

    /** What every workflow template from OpenSpec 2.3 reads and no earlier one mentions: the lifecycle block. */
    static final String LIFECYCLE_TEXT = "lifecycle";

    /** Whether a workflow's text predates lifecycle actions: it never mentions the lifecycle block. */
    static boolean predatesLifecycle(String workflowText) {
        return !workflowText.contains(LIFECYCLE_TEXT);
    }

    /**
     * Whether the workflow the handoff would run predates lifecycle actions. OpenSpec records no release in the files
     * it writes (2.1 dropped {@code generatedBy:}) and the CLI doesn't warn, so the file decides: a skill that never
     * mentions {@code lifecycle}, as none before 2.3 does, or a command file, which only 1.x writes. A skill it can't
     * find or read doesn't count, so the plugin is never stricter than what it can see. Reads the disk: off the EDT.
     */
    static boolean predatesLifecycle(WorkflowInvocation.@Nullable Found found) {
        if (found == null) return false;
        if (found.command()) return true;
        if (found.file() == null) return false;
        try {
            return predatesLifecycle(java.nio.file.Files.readString(found.file()));
        } catch (java.io.IOException e) {
            return false;
        }
    }

    /**
     * The notice for applying {@code change}, for a flow that only tells the user (the panel's full apply prompt): the
     * change's own {@code instructions apply} read, its preset's actions included from 2.4.0, as the apply workflow
     * reads it. None without a CLI that has lifecycle actions. Runs the CLI: call off the EDT.
     */
    public static LifecycleBypass.Notice applyNotice(@NotNull Project project, @NotNull String change) {
        if (!hasLifecycleActions(project)) return new LifecycleBypass.None();
        try {
            return operationNotice(project, CliCommands.instructions("apply", change), LifecycleBypass.APPLY);
        } catch (com.intellij.openapi.progress.ProcessCanceledException e) {
            throw e;
        } catch (RuntimeException e) {
            LOG.debug("apply lifecycle read failed", e);
            return new LifecycleBypass.None();
        }
    }

    /** What {@code flow} reads for {@code input}, by release (see the class comment). */
    private static LifecycleBypass.Notice read(Project project, Flow flow, @Nullable String input, ChangeCreation creation) {
        boolean create = LifecycleBypass.CREATE.equals(flow.prefix());
        if (CliVersion.atLeast(detectedVersion(project), OperationLifecycle.PRESET_FLOOR) && (create || input != null)) {
            CliArgs args = create ? CliCommands.createInstructions(creation) : CliCommands.instructions("archive", input);
            return operationNotice(project, args, flow.prefix());
        }
        return LifecycleBypass.select(readActions(project), flow.prefix());
    }

    /** An operation's own read, with {@code lifecycle actions} for its preset when it names one that matters. */
    private static LifecycleBypass.Notice operationNotice(Project project, CliArgs args, String prefix) {
        OperationLifecycle.Result result;
        try {
            result = OperationLifecycle.read(runner.run(project, args));
        } catch (CliRunner.CliException e) {
            LOG.debug("lifecycle read failed: " + args.display(), e);
            return new LifecycleBypass.None();
        }
        LifecycleActions.Result presets = null;
        if (result instanceof OperationLifecycle.Read read && read.preset() != null
                && (read.hasActions() || read.error() != null)) {
            presets = readActions(project);
        }
        return LifecycleBypass.select(result, prefix, presets);
    }

    /** {@link #prepare} from the EDT, under a modal progress, as the panel reads what a sync would retire. */
    public static Prepared prepareWithProgress(@NotNull Project project, @NotNull Flow flow, @Nullable String input) {
        return withProgress(project, flow, () -> prepare(project, flow, input));
    }

    /** {@link #prepareCreate} from the EDT, under a modal progress. */
    public static Prepared prepareCreateWithProgress(@NotNull Project project, @NotNull Flow flow,
                                                     @NotNull ChangeCreation creation) {
        return withProgress(project, flow, () -> prepareCreate(project, flow, creation));
    }

    private static Prepared withProgress(Project project, Flow flow, java.util.function.Supplier<Prepared> prepare) {
        if (!ApplicationManager.getApplication().isDispatchThread() || !hasLifecycleActions(project)) {
            return prepare.get();
        }
        try {
            // Cancellable, so a CLI that stalls can't hold the IDE; cancelling stops the flow, as Cancel does.
            return ProgressManager.getInstance().runProcessWithProgressSynchronously(
                    prepare::get, "Reading lifecycle actions", true, project);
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

    private static @Nullable String detectedVersion(Project project) {
        CliDetectionService detection = project.getService(CliDetectionService.class);
        return detection == null ? null : detection.getDetectedVersion();
    }

    private static @Nullable LifecycleActions.Result readActions(Project project) {
        try {
            return LifecycleActions.read(runner.run(project, CliCommands.lifecycleActions()));
        } catch (CliRunner.CliException e) {
            LOG.debug("lifecycle actions failed", e);
            return null;
        }
    }

    /**
     * A create flow's handoff input: what the user typed, then the change name and the preset or schema they chose
     * ({@link ChangeCreation#handoffNote}), so the agent's workflow isn't left to pick them again. {@code name} may be
     * null; the default creation adds nothing.
     */
    public static String createInput(String text, @Nullable String name, ChangeCreation creation) {
        StringBuilder input = new StringBuilder(text.strip());
        List<String> extras = new java.util.ArrayList<>();
        if (name != null && !name.isBlank() && !name.equals(text.strip())) extras.add("change name: " + name.strip());
        if (creation.handoffNote() != null) extras.add(creation.handoffNote());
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
