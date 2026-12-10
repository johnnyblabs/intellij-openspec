package com.johnnyblabs.openspec.actions;

import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.popup.JBPopupFactory;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowManager;
import com.intellij.ui.content.Content;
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
            // At all-done the agent's apply workflow reports completion and handles change.apply.completed actions.
            boolean workflowFound = state != null && state.state() == ApplyState.State.ALL_DONE
                    && applyWorkflow.find(project) != null;
            switch (ApplyGate.decide(state, workflowFound)) {
                case BLOCKED -> OpenSpecNotifier.warn(project, "Apply", ApplyGate.blockedMessage(changeName, state));
                case ALL_DONE_NOTICE -> OpenSpecNotifier.info(project, "Apply",
                        "All tasks complete for \"" + changeName + "\". Consider archiving.");
                case DELIVER -> delivery.deliver(project, changeName);
            }
        });
    }

    /**
     * The apply state: the CLI's own ({@code instructions apply --change X --json}) when one is available, which follows
     * the schema's {@code apply.requires} and {@code apply.tracks}; else the spec-driven reading of {@code tasks.md}.
     * Null when the CLI ran but its answer can't be read. Off the EDT.
     */
    static @org.jetbrains.annotations.Nullable ApplyState applyState(Project project, String changeName, String changeDir) {
        CliDetectionService detection = project.getService(CliDetectionService.class);
        if (detection != null && detection.isAvailable()) {
            try {
                return ApplyState.read(applyCli.run(project, CliCommands.instructions("apply", changeName)));
            } catch (CliRunner.CliException e) {
                return null;
            }
        }
        String tasks = null;
        try {
            Path tasksPath = Path.of(changeDir, "tasks.md");
            if (Files.exists(tasksPath)) tasks = Files.readString(tasksPath);
        } catch (IOException ignored) {
        }
        return ApplyState.fromTasks(tasks, true);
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
