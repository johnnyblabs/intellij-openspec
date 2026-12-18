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
            ApplyState state = applyState(project, changeName, changeDir);
            boolean tasksMd = Files.exists(Path.of(changeDir, "tasks.md"));
            com.johnnyblabs.openspec.services.WorkflowInvocation.Found found =
                    state != null && state.state() != ApplyState.State.BLOCKED ? applyWorkflow.find(project) : null;
            // At all-done the agent's apply workflow runs change.apply.completed actions as it reports completion;
            // with an invalid lifecycle config (the CLI's lifecycleError) it reports that and stops, so no handoff.
            boolean configError = state != null && state.lifecycleError() != null;
            // The completed actions come from the same read: the change's own, its preset's included from 2.4.0.
            boolean completedActions = state != null && state.state() == ApplyState.State.ALL_DONE && found != null
                    && !configError && state.lifecycle() != null && !state.lifecycle().completed().isEmpty();
            switch (ApplyGate.decide(state, found != null, tasksMd, completedActions)) {
                case BLOCKED -> OpenSpecNotifier.warn(project, "Apply", ApplyGate.blockedMessage(changeName, state));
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
     * The apply state: the CLI's own ({@code instructions apply --change X --json}) when one is available, which follows
     * the schema's {@code apply.requires} and {@code apply.tracks}; else the plugin's target release's reading of the
     * files the schema tracks ({@link com.johnnyblabs.openspec.util.TaskFiles#applySide}).
     * Null when the CLI ran but its answer can't be read. Off the EDT.
     */
    static @org.jetbrains.annotations.Nullable ApplyState applyState(Project project, String changeName, String changeDir) {
        CliDetectionService detection = project.getService(CliDetectionService.class);
        if (detection != null && detection.isAvailable()) {
            try {
                ApplyState state = ApplyState.read(applyCli.run(project, CliCommands.instructions("apply", changeName)));
                if (state != null) return state;
            } catch (CliRunner.CliException e) {
                // fall through to the disk, as with no CLI
            }
        }
        // The plugin's target release's reading: the files its schema's apply.tracks matches.
        String openspec = com.johnnyblabs.openspec.util.OpenSpecFileUtil.openspecPath(project);
        if (openspec == null) return ApplyState.fromTasks(null);
        return diskState(Path.of(changeDir), Path.of(openspec), com.johnnyblabs.openspec.util.TaskFiles.Reading.target());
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
