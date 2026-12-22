package com.johnnyblabs.openspec.actions;

import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.Project;
import com.johnnyblabs.openspec.dialogs.VerifyDialog;
import com.johnnyblabs.openspec.model.ArchiveReadinessResult;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.services.ArchiveReadinessService;
import com.johnnyblabs.openspec.dialogs.ArchiveSyncPrompt;
import com.johnnyblabs.openspec.services.ArchiveDispatch;
import com.johnnyblabs.openspec.services.LifecycleGate;
import com.johnnyblabs.openspec.services.SpecSyncService;
import com.johnnyblabs.openspec.services.ChangeService;
import com.johnnyblabs.openspec.util.OpenSpecNotifier;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * The Verify menu action — the same pre-archive readiness check as the tool-window Verify button and
 * the Archive pre-flight, so "Verify" means one thing everywhere. Shows the three-state
 * {@link VerifyDialog} as a report: its OK closes, as upstream's verify workflow never archives. When the profile
 * includes {@code archive}, its separate Archive… button hands off to the archive step. Outside Direct API, its
 * "Verify with <tool>…" button hands the change to the agent's verify skill ({@link VerifyHandoff}).
 */
public class OpenSpecVerifyAction extends OpenSpecBaseAction {

    @Override
    protected String getWorkflowId() { return "verify"; }

    /** What the panel's Verify still does without the workflow: the plugin's own readiness check. */
    static final String PANEL_STILL_RUNS = "The workflow panel's Verify still runs the plugin's readiness check.";

    @Override
    protected String profileDisabledDescription(boolean onCustomProfile) {
        return super.profileDisabledDescription(onCustomProfile) + " " + PANEL_STILL_RUNS;
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null) return;

        String launched = e.getData(OpenSpecDataKeys.CHANGE_NAME);
        if (launched != null && ChangeService.isHidden(launched)) {
            OpenSpecNotifier.warn(project, "Verify", ChangeService.hiddenChangeRefused(launched));
            return;
        }
        ChangeService changeService = project.getService(ChangeService.class);
        List<Change> activeChanges = changeService.getWorkflowChanges();
        if (activeChanges.isEmpty()) {
            OpenSpecNotifier.warn(project, "No active changes",
                    ChangeService.noWorkflowChange(changeService.getActiveChanges(), "Create a change first to verify."));
            return;
        }

        ChangePicker.pick(activeChanges.stream().map(Change::getName).toList(), e.getDataContext(), "Verify",
                name -> verify(project, changeService, activeChanges.stream()
                        .filter(c -> c.getName().equals(name)).findFirst().orElseThrow()));
    }

    private void verify(Project project, ChangeService changeService, Change target) {
        String changeName = target.getName();

        ProgressManager.getInstance().run(new Task.Backgroundable(project, "Verifying: " + changeName, true) {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                indicator.setText("Checking readiness...");
                indicator.setFraction(0.0);

                ArchiveReadinessService readinessService = project.getService(ArchiveReadinessService.class);
                ArchiveReadinessResult result = readinessService.verify(changeName);
                boolean hasDeltaSpecs = project.getService(SpecSyncService.class).hasDeltaSpecs(changeName);
                // Where the deltas stand (needs sync, blocked, already synced), read now: never a stale value.
                com.johnnyblabs.openspec.services.SyncAssessment syncState = hasDeltaSpecs
                        ? project.getService(SpecSyncService.class).assess(changeName)
                        : com.johnnyblabs.openspec.services.SyncAssessment.NONE;
                boolean archiveOffered = VerifyDialog.archiveOffered(project);
                VerifyHandoff.Target agent = VerifyHandoff.resolve(project);
                LifecycleGate.Prepared lifecycle = LifecycleGate.prepare(project, LifecycleGate.Flow.ARCHIVE, changeName);

                ApplicationManager.getApplication().invokeLater(() -> {
                    VerifyDialog dialog = VerifyDialog.report(project, result, archiveOffered, agent.label());
                    dialog.show();
                    if (VerifyDialog.archiveRequested(dialog.getExitCode())) {
                        archiveChange(project, changeService, target, hasDeltaSpecs, syncState, lifecycle);
                    } else if (VerifyDialog.handoffRequested(dialog.getExitCode())) {
                        VerifyHandoff.deliver(project, changeName, agent);
                    }
                });
            }
        });
    }

    void archiveChange(Project project, ChangeService changeService, Change target, boolean hasDeltaSpecs,
                               com.johnnyblabs.openspec.services.SyncAssessment syncState, LifecycleGate.Prepared lifecycle) {
        String changeName = target.getName();
        // Archiving here runs OpenSpec directly, which runs no lifecycle actions: say so first when some are configured.
        if (!LifecycleGate.proceed(project, lifecycle, changeName, null)) return;
        Boolean sync = ArchiveSyncPrompt.choose(project, changeName, hasDeltaSpecs, syncState);
        if (sync == null) {
            return;
        }
        // In the background (it may run the OpenSpec CLI); merges the change's delta specs when the user asked to sync.
        ArchiveDispatch.start(project, target, sync,
                outcome -> {
                    OpenSpecNotifier.info(project, "Archive", ArchiveDispatch.summary(changeName, outcome));
                    refreshToolWindow(project);
                },
                error -> ArchiveDispatch.notifyFailure(project, "Archive", "Failed to archive change: ", error));
    }
}
