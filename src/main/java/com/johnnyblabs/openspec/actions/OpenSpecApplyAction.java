package com.johnnyblabs.openspec.actions;

import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.popup.JBPopupFactory;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowManager;
import com.intellij.ui.content.Content;
import com.johnnyblabs.openspec.services.MissingWorkflow;
import com.johnnyblabs.openspec.services.WorkflowInvocation;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.model.ChangeArtifactDag;
import com.johnnyblabs.openspec.services.ArtifactOrchestrationService;
import com.johnnyblabs.openspec.services.ChangeService;
import com.johnnyblabs.openspec.toolwindow.OpenSpecToolWindowPanel;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.util.ApplyState;
import com.johnnyblabs.openspec.util.CliCommands;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.OpenSpecNotifier;
import org.jetbrains.annotations.NotNull;

import java.awt.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Assembles a full-context implementation prompt from a change's design,
 * specs, and tasks, then delivers it via the workflow panel's tool selector.
 */
public class OpenSpecApplyAction extends OpenSpecBaseAction {

    @Override
    protected String getWorkflowId() { return "apply"; }

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null) return;

        ChangeService changeService = project.getService(ChangeService.class);
        List<Change> active = changeService.getActiveChanges();

        if (active.isEmpty()) {
            OpenSpecNotifier.warn(project, "Apply", "No active changes to apply");
            return;
        }

        // If multiple changes, let user pick via popup
        if (active.size() == 1) {
            applyChange(project, active.getFirst());
        } else {
            List<String> names = active.stream().map(Change::getName).toList();
            JBPopupFactory.getInstance()
                    .createPopupChooserBuilder(names)
                    .setTitle("Apply Change")
                    .setItemChosenCallback(name -> {
                        Change selected = active.stream()
                                .filter(c -> c.getName().equals(name))
                                .findFirst().orElse(null);
                        if (selected != null) {
                            applyChange(project, selected);
                        }
                    })
                    .createPopup()
                    .showInFocusCenter();
        }
    }

    private void applyChange(Project project, Change target) {
        String changeName = target.getName();
        String changeDir = target.getPath();

        // The CLI's apply state and the file checks run off the EDT; delivery continues on the EDT.
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            ArtifactOrchestrationService orchestration = project.getService(ArtifactOrchestrationService.class);
            ChangeArtifactDag dag = orchestration.getArtifactStatus(changeName);
            // The CLI's apply gate: the artifacts applyRequires names, not the whole change (as the panel's Apply does).
            if (dag != null && !dag.isApplyReady()) {
                OpenSpecNotifier.warn(project, "Apply",
                        "Not all artifacts are complete for \"" + changeName + "\". Generate artifacts first.");
                return;
            }
            Answer answer = answer(project, changeName, changeDir);
            // The CLI stopped with its own error (JSON from 1.5.0, its "✖ Error:" line before): a definite answer,
            // shown in its words. Its apply workflow runs the same command and waits on that error, so nothing goes on.
            if (answer.refusal() != null) {
                OpenSpecNotifier.warn(project, "Apply", ApplyGate.refusedMessage(changeName, answer.refusal()));
                return;
            }
            ApplyState state = answer.state();
            boolean tasksMd = Files.exists(Path.of(changeDir, "tasks.md"));
            // With no answer the agent's apply workflow asks the CLI itself, so it's looked up then too.
            com.johnnyblabs.openspec.services.WorkflowInvocation.Found found =
                    state == null || state.state() != ApplyState.State.BLOCKED ? applyWorkflow.find(project) : null;
            // At all-done the agent's apply workflow runs change.apply.completed actions as it reports completion;
            // with an invalid lifecycle config (the CLI's lifecycleError) it reports that and stops, so no handoff.
            boolean configError = state != null && state.lifecycleError() != null;
            // The completed actions come from the same read: the change's own, its preset's included from 2.4.0.
            boolean completedActions = state != null && state.state() == ApplyState.State.ALL_DONE && found != null
                    && !configError && state.lifecycle() != null && !state.lifecycle().completed().isEmpty();
            switch (ApplyGate.decide(state, found != null, tasksMd, completedActions, answer.cliDetected())) {
                case BLOCKED -> OpenSpecNotifier.warn(project, "Apply", ApplyGate.blockedMessage(changeName, state));
                case NO_ANSWER -> OpenSpecNotifier.warn(project, "Apply",
                        ApplyGate.noAnswerMessage(changeName, answer.error(), answer.cliDetected()));
                case ALL_DONE_NOTICE -> {
                    if (configError) OpenSpecNotifier.warn(project, "Apply", ApplyGate.allDoneMessage(changeName, state));
                    else OpenSpecNotifier.info(project, "Apply", ApplyGate.allDoneMessage(changeName, state));
                }
                case NEEDS_WORKFLOW -> {
                    // Any tool's workflow would do here, so the selected tool's setup is never the cause.
                    MissingWorkflow.Notice remedy = MissingWorkflow.message("Apply", WorkflowInvocation.APPLY,
                            MissingWorkflow.cause(project, WorkflowInvocation.APPLY, false), null);
                    MissingWorkflow.show(project, "Apply", ApplyGate.needsWorkflowMessage(changeName, remedy));
                }
                case HANDOFF -> ApplicationManager.getApplication().invokeLater(
                        () -> handoff.deliver(project, changeName, found), project.getDisposed());
                case DELIVER -> delivery.deliver(project, changeName);
            }
        });
    }


    /**
     * The apply state: the CLI's own ({@code instructions apply --change X --json}) when one is detected, which follows
     * the schema's {@code apply.requires} and {@code apply.tracks}; null when its run fails or its answer can't be read,
     * as the workflow panel and Verify have no count then either. Only with no CLI, the target release's reading of the
     * files the schema tracks ({@link com.johnnyblabs.openspec.util.TaskFiles#applySide}). Off the EDT.
     */
    static @org.jetbrains.annotations.Nullable ApplyState applyState(Project project, String changeName, String changeDir) {
        return answer(project, changeName, changeDir).state();
    }

    /**
     * The apply state, or why there is none. {@code refusal}: the CLI stopped with its own error (its JSON's message and fix
     * from 1.5.0, its {@code ✖ Error:} line before). {@code error}: with no usable answer, the CLI's error line on stderr, or why the run failed.
     * @param cliDetected whether the state, or its absence, is the CLI's rather than the plugin's own reading
     */
    record Answer(@org.jetbrains.annotations.Nullable ApplyState state, @org.jetbrains.annotations.Nullable String refusal,
                  @org.jetbrains.annotations.Nullable String error, boolean cliDetected) {}

    static Answer answer(Project project, String changeName, String changeDir) {
        CliDetectionService detection = project.getService(CliDetectionService.class);
        if (detection != null && detection.isAvailable()) {
            try {
                CliRunner.CliResult run = applyCli.run(project, CliCommands.instructions("apply", changeName));
                ApplyState state = ApplyState.read(run);
                if (state != null) return new Answer(state, null, null, true);
                if (com.johnnyblabs.openspec.util.CliJson.read(run) instanceof com.johnnyblabs.openspec.util.CliJson.Failed f
                        && f.kind() == com.johnnyblabs.openspec.util.CliJson.Kind.ENVELOPE) {
                    return new Answer(null, f.describe(), null, true);
                }
                // Before 1.5.0 the CLI's own errors are text on stderr, "✖ Error: <message>" (ora's fail), with a
                // non-zero exit: as definite as the envelope. A crash prints its own name ("TypeError: …") instead.
                String own = run.exitCode() != 0 ? ownError(run.stderr()) : null;
                if (own != null) return new Answer(null, own, null, true);
                return new Answer(null, null, errorLine(run.stderr()), true);
            } catch (CliRunner.CliException e) {
                return new Answer(null, null, e.getMessage() == null ? null : e.getMessage().lines()
                        .map(String::strip).filter(l -> !l.isEmpty()).findFirst().orElse(null), true);
            }
        }
        String openspec = com.johnnyblabs.openspec.util.OpenSpecFileUtil.openspecPath(project);
        if (openspec == null) return new Answer(ApplyState.fromTasks(null), null, null, false);
        return new Answer(diskState(Path.of(changeDir), Path.of(openspec),
                com.johnnyblabs.openspec.util.TaskFiles.Reading.target()), null, null, false);
    }

    /**
     * The CLI's own error before 1.5.0: its message from the {@code ✖ Error:} line on (ora's symbol; {@code × Error:}
     * where the terminal has no Unicode, as on Windows), every line after it included, without colour codes. Null
     * when stderr has no such line.
     */
    static @org.jetbrains.annotations.Nullable String ownError(@org.jetbrains.annotations.Nullable String stderr) {
        if (stderr == null) return null;
        java.util.List<String> lines = com.johnnyblabs.openspec.util.CliText.stripAnsi(stderr).lines().toList();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).strip();
            for (String symbol : java.util.List.of("✖ Error:", "× Error:")) {
                if (!line.startsWith(symbol)) continue;
                java.util.List<String> message = new java.util.ArrayList<>(lines.subList(i, lines.size()));
                message.set(0, line.substring(symbol.length()).strip());
                String text = String.join("\n", message).strip();
                return text.isEmpty() ? null : text;
            }
        }
        return null;
    }

    /**
     * An error line on stderr when the run gave no answer (a crash): the first line that carries {@code Error:},
     * without colour codes. Null when no line does (an update notice isn't one).
     */
    static @org.jetbrains.annotations.Nullable String errorLine(@org.jetbrains.annotations.Nullable String stderr) {
        if (stderr == null) return null;
        return com.johnnyblabs.openspec.util.CliText.stripAnsi(stderr).lines().map(String::strip)
                .filter(l -> l.contains("Error:"))
                .findFirst().orElse(null);
    }

    /**
     * The apply state as {@code reading} reads the change's files; null where the CLI would give no answer (it stops on
     * the root's preset links, or refuses the change), as with a CLI answer that can't be read.
     */
    static @org.jetbrains.annotations.Nullable ApplyState diskState(Path changeDir, Path openspec,
                                                                     com.johnnyblabs.openspec.util.TaskFiles.Reading reading) {
        com.johnnyblabs.openspec.util.TaskFiles.ApplySide side =
                com.johnnyblabs.openspec.util.TaskFiles.applySide(changeDir, openspec, reading);
        return side.answered() ? ApplyState.fromTrackedFiles(side.files()) : null;
    }

    /** Runs {@code instructions apply}; tests replace it. */
    interface ApplyCli {
        CliRunner.CliResult run(Project project, com.johnnyblabs.openspec.util.CliArgs args) throws CliRunner.CliException;
    }

    /** Finds the apply workflow; tests replace it. */
    interface ApplyWorkflow {
        com.johnnyblabs.openspec.services.WorkflowInvocation.@org.jetbrains.annotations.Nullable Found find(Project project);
    }

    /** Hands the change to the workflow panel's Apply; tests replace it. */
    interface Delivery {
        void deliver(Project project, String changeName);
    }

    /** Hands the change straight to the tool that has the apply workflow; tests replace it. On the EDT. */
    interface Handoff {
        void deliver(Project project, String changeName, com.johnnyblabs.openspec.services.WorkflowInvocation.Found found);
    }

    private static final Handoff REAL_HANDOFF = (project, changeName, found) -> {
        com.johnnyblabs.openspec.services.DeliveryMethodResolver resolver =
                project.getService(com.johnnyblabs.openspec.services.DeliveryMethodResolver.class);
        com.johnnyblabs.openspec.ai.DeliveryMode mode = resolver != null ? resolver.resolve().mode()
                : com.johnnyblabs.openspec.ai.DeliveryMode.CLIPBOARD;
        WorkflowHandoffDelivery.deliver(project, "Apply", "openspec-apply-change.md",
                "Apply runs in your AI agent, which asks before writing, so it was copied for you to paste.", found,
                com.johnnyblabs.openspec.services.WorkflowInvocation.handoff(found.invocation(),
                        com.johnnyblabs.openspec.services.WorkflowInvocation.APPLY_SKILL, changeName), mode);
    };
    private static volatile Handoff handoff = REAL_HANDOFF;

    @org.jetbrains.annotations.TestOnly
    static void setHandoffForTest(@org.jetbrains.annotations.Nullable Handoff testHandoff) {
        handoff = testHandoff == null ? REAL_HANDOFF : testHandoff;
    }

    private static final ApplyCli REAL_APPLY_CLI = CliRunner::run;
    private static final ApplyWorkflow REAL_APPLY_WORKFLOW = project -> com.johnnyblabs.openspec.services.WorkflowInvocation.find(
            project, com.johnnyblabs.openspec.services.WorkflowInvocation.APPLY,
            com.johnnyblabs.openspec.services.WorkflowInvocation.APPLY_SKILL);
    private static final Delivery REAL_DELIVERY = OpenSpecApplyAction::focusAndApply;
    private static volatile ApplyCli applyCli = REAL_APPLY_CLI;
    private static volatile ApplyWorkflow applyWorkflow = REAL_APPLY_WORKFLOW;
    private static volatile Delivery delivery = REAL_DELIVERY;

    @org.jetbrains.annotations.TestOnly
    static void setForTest(@org.jetbrains.annotations.Nullable ApplyCli cli,
                           @org.jetbrains.annotations.Nullable ApplyWorkflow workflow,
                           @org.jetbrains.annotations.Nullable Delivery deliver) {
        applyCli = cli == null ? REAL_APPLY_CLI : cli;
        applyWorkflow = workflow == null ? REAL_APPLY_WORKFLOW : workflow;
        delivery = deliver == null ? REAL_DELIVERY : deliver;
    }

    /** Runs the action's apply for {@code target}, as choosing it does. */
    @org.jetbrains.annotations.TestOnly
    void applyForTest(Project project, Change target) {
        applyChange(project, target);
    }

    private static void focusAndApply(Project project, String changeName) {
        ApplicationManager.getApplication().invokeLater(() -> {
            ToolWindow toolWindow = ToolWindowManager.getInstance(project).getToolWindow("OpenSpec");
            if (toolWindow == null) return;
            for (Content content : toolWindow.getContentManager().getContents()) {
                Component component = content.getComponent();
                if (component instanceof OpenSpecToolWindowPanel panel) {
                    panel.selectChangeAndApply(changeName);
                    return;
                }
            }
            // Fallback if panel not found — just notify
            OpenSpecNotifier.info(project, "Apply",
                    "Open the OpenSpec tool window to apply tasks for \"" + changeName + "\"");
        });
    }
}
