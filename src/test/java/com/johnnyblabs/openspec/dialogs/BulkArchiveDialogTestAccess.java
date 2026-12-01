package com.johnnyblabs.openspec.dialogs;

import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.project.Project;
import com.johnnyblabs.openspec.model.Change;

import java.util.List;

/** Test-only bridge to {@link BulkArchiveDialog}'s package-private archiving seams, for tests in other packages. */
public final class BulkArchiveDialogTestAccess {

    private BulkArchiveDialogTestAccess() {
    }

    public static List<String> productionCheck(Project project, String changeName) throws Exception {
        return BulkArchiveDialog.Archiver.forProject(project).check(changeName);
    }

    /**
     * Runs the real archive loop with the production archiver over {@code changes} (which it archives oldest first);
     * returns each row's final status, in {@code changes}' order. {@code beforeEachRecheck} runs just before each change's last check (after the whole selection was
     * checked), with the change's name, so a test can make a folder appear mid-run.
     */
    public static List<String> archiveAllWithProductionArchiver(Project project, List<Change> changes, ModalityState modality,
                                                               java.util.function.Consumer<String> beforeEachRecheck) {
        BulkArchiveDialog.Archiver real = BulkArchiveDialog.Archiver.forProject(project);
        BulkArchiveDialog.Archiver archiver = new BulkArchiveDialog.Archiver() {
            @Override
            public List<String> check(String changeName) throws Exception {
                return real.check(changeName);
            }

            @Override
            public java.util.Map<String, List<String>> checkSelection(List<String> changeNames) throws Exception {
                return real.checkSelection(changeNames);
            }

            @Override
            public void sync(String changeName) throws Exception {
                beforeEachRecheck.accept(changeName);
                real.sync(changeName);
            }

            @Override
            public void archive(Change change) throws Exception {
                real.archive(change);
            }
        };
        List<BulkArchiveDialog.ChangeRow> rows = changes.stream().map(BulkArchiveDialog.ChangeRow::new).toList();
        BulkArchiveDialog.archiveAll(rows, modality, archiver, () -> { }, (i, name) -> { });
        return rows.stream().map(r -> r.archiveStatus).toList();
    }

    /** The conflict warning's text while it is shown, else {@code null}. */
    public static String conflictWarning(BulkArchiveDialog dialog) {
        return dialog.conflictLabelForTest().isVisible() ? dialog.conflictLabelForTest().getText() : null;
    }

    public static String conflictTooltip(BulkArchiveDialog dialog) {
        return dialog.conflictLabelForTest().getToolTipText();
    }

    /** Runs the real archive loop with the production archiver for one change; returns that row's final status. */
    public static String archiveWithProductionArchiver(Project project, Change change, ModalityState modality) {
        BulkArchiveDialog.ChangeRow row = new BulkArchiveDialog.ChangeRow(change);
        BulkArchiveDialog.archiveAll(List.of(row), modality, BulkArchiveDialog.Archiver.forProject(project),
                () -> { }, (i, name) -> { });
        return row.archiveStatus;
    }
}
