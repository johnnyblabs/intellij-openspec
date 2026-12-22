package com.johnnyblabs.openspec.actions;

import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.johnnyblabs.openspec.dialogs.NewChangeDialog;
import com.johnnyblabs.openspec.util.CreationOptions;
import com.johnnyblabs.openspec.scaffolding.ScaffoldingService;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.toolwindow.OpenSpecToolWindowPanel;
import com.johnnyblabs.openspec.util.ChangeCreation;
import com.johnnyblabs.openspec.util.CliCommands;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.OpenSpecNotifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.TestOnly;


/**
 * Does what OpenSpec's {@code new} workflow does: creates a change without any artifact. The user then creates the
 * artifacts one at a time, the schema's first (the proposal, for spec-driven) first, from the workflow panel or with
 * Continue. Gated on {@code new}, which is not in the core profile.
 */
public class OpenSpecNewChangeAction extends OpenSpecBaseAction implements DumbAware {

    static final String TITLE = "New Change";

    @Override
    protected String getWorkflowId() { return "new"; }

    private static final java.util.function.BiFunction<Project, CreationOptions.Built, NewChangeDialog> REAL_DIALOG =
            NewChangeDialog::new;
    private static volatile java.util.function.BiFunction<Project, CreationOptions.Built, NewChangeDialog> dialogFactory =
            REAL_DIALOG;

    @TestOnly
    static void setDialogFactoryForTest(@Nullable java.util.function.BiFunction<Project, CreationOptions.Built, NewChangeDialog> factory) {
        dialogFactory = factory == null ? REAL_DIALOG : factory;
    }

    /** Runs the CLI's {@code new change}; tests replace it, on any thread. */
    interface Cli {
        CliRunner.CliResult run(Project project, com.johnnyblabs.openspec.util.CliArgs args) throws CliRunner.CliException;
    }

    private static final Cli REAL_CLI = CliRunner::run;
    private static volatile Cli cli = REAL_CLI;

    @TestOnly
    static void setCliForTest(@Nullable Cli testCli) {
        cli = testCli == null ? REAL_CLI : testCli;
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null) return;
        // Off the EDT: the schema list may run `openspec schemas`. Cancelling the progress doesn't open the dialog.
        CreationOptions.Built schemas = com.johnnyblabs.openspec.dialogs.SchemaChoice.gatherWithProgress(project);
        if (schemas == null) return;
        NewChangeDialog dialog = dialogFactory.apply(project, schemas);
        if (!dialog.showAndGet()) return;
        create(project, dialog.getChangeName(), dialog.getCreation());
    }

    /**
     * Creates {@code changeName} as {@code openspec new change} does: through the CLI, off the EDT, when it is
     * available (never with {@code --description}, which writes a README), else with the same scaffold in a write
     * action, which can't apply a preset and so writes the chosen schema, or the project's. Then shows it in the tool
     * window. Call on the EDT.
     */
    static void create(Project project, String changeName, ChangeCreation creation) {
        CliDetectionService detection = project.getService(CliDetectionService.class);
        if (detection == null || !detection.isAvailable()) {
            if (creation instanceof ChangeCreation.Preset preset) {
                // Only OpenSpec applies a preset; the scaffold would drop it without a word.
                OpenSpecNotifier.error(project, TITLE, "Couldn't create change '" + changeName + "'. "
                        + ChangeCreation.needsCli(preset));
                return;
            }
            try {
                project.getService(ScaffoldingService.class).createEmptyChange(changeName,
                        creation instanceof ChangeCreation.Schema chosen ? chosen.name() : null);
            } catch (java.io.IOException ex) {
                OpenSpecNotifier.error(project, TITLE, "Couldn't create change '" + changeName + "'. " + ex.getMessage());
                return;
            }
            created(project, changeName);
            return;
        }
        ProgressManager.getInstance().run(new Task.Backgroundable(project, "Creating change: " + changeName, false) {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                String error;
                try {
                    CliRunner.CliResult result = cli.run(project, CliCommands.newChange(changeName, creation));
                    error = result.isSuccess() ? null : result.stderr();
                    if (error == null) {
                        // The CLI wrote outside the VFS: refresh the folder so the tree and panel find the change.
                        java.nio.file.Path openspec = com.johnnyblabs.openspec.util.OpenSpecFileUtil.openspecNioPath(project);
                        if (openspec != null) {
                            com.intellij.openapi.vfs.LocalFileSystem.getInstance().refreshAndFindFileByNioFile(
                                    openspec.resolve("changes").resolve(changeName));
                        }
                    }
                } catch (CliRunner.CliException ex) {
                    error = ex.getMessage();
                }
                String failure = error;
                ApplicationManager.getApplication().invokeLater(() -> {
                    if (failure != null) {
                        OpenSpecNotifier.error(project, TITLE, "Couldn't create change '" + changeName + "'. " + failure);
                    } else {
                        created(project, changeName);
                    }
                }, com.intellij.openapi.application.ModalityState.defaultModalityState(), project.getDisposed());
            }
        });
    }

    private static void created(Project project, String changeName) {
        OpenSpecNotifier.info(project, TITLE, "Created change " + changeName
                + ". Create its artifacts from the workflow panel, or with Continue.");
        OpenSpecToolWindowPanel.withPanel(project, panel -> {
            panel.refresh();
            panel.selectChange(changeName);
        });
    }
}
