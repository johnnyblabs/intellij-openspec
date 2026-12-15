package com.johnnyblabs.openspec.dialogs;

import com.intellij.icons.AllIcons;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.progress.EmptyProgressIndicator;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.ui.Messages;
import com.intellij.ui.JBColor;
import com.intellij.ui.components.JBCheckBox;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.util.ui.JBUI;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.model.ChangeArtifactDag;
import com.johnnyblabs.openspec.model.ChangeMetadata;
import com.johnnyblabs.openspec.model.SpecSyncResult;
import com.johnnyblabs.openspec.services.ArtifactOrchestrationService;
import com.johnnyblabs.openspec.services.ArchiveDispatch;
import com.johnnyblabs.openspec.services.ArchiveRules;
import com.johnnyblabs.openspec.services.ChangeService;
import com.johnnyblabs.openspec.services.LifecycleGate;
import com.johnnyblabs.openspec.services.RetirementMarkers;
import com.johnnyblabs.openspec.services.SpecSyncService;
import com.johnnyblabs.openspec.util.ApplyPromptBuilder;
import com.johnnyblabs.openspec.util.OpenSpecNotifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.VisibleForTesting;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;

public class BulkArchiveDialog extends DialogWrapper {

    private final Project project;
    private final List<ChangeRow> rows = new ArrayList<>();
    private final ChangeTableModel tableModel = new ChangeTableModel();
    private final JBLabel conflictLabel = new JBLabel();
    /** Ticks or unticks every row, as the bulk-archive workflow's "All changes" option selects every change. */
    private final JBCheckBox selectAll = new JBCheckBox("Select all");
    /** Numbers each conflict check, so only the latest selection's result is shown when checks overlap. */
    private final AtomicInteger conflictRequest = new AtomicInteger();
    private final JPanel progressPanel = new JPanel();
    private JTable table;

    /**
     * The order Bulk Archive applies changes in: oldest first by {@code created}, as the bulk-archive workflow applies
     * conflicting changes in chronological order (its example dates each change by creation). Changes with no valid
     * date go last; ties go in name order, since the changes folder lists its children in no defined order.
     */
    @VisibleForTesting
    static final Comparator<Change> OLDEST_FIRST = Comparator
            .comparing(BulkArchiveDialog::createdDate, Comparator.nullsLast(Comparator.<String>naturalOrder()))
            .thenComparing(Change::getName);
    private boolean archiveStarted = false;
    /**
     * The dialog's modality, captured once after {@code init()}. Background results posted without it would be held by
     * the platform until this modal dialog closes; the dialog window exists after {@code init()}, and the platform
     * reuses this same modality entity when the dialog is shown.
     */
    private ModalityState dialogModality;

    public BulkArchiveDialog(Project project, List<Change> activeChanges) {
        super(project, true);
        this.project = project;
        setTitle("Bulk Archive");
        setOKButtonText("Archive Selected");
        setCancelButtonText("Cancel");

        for (Change c : activeChanges) {
            rows.add(new ChangeRow(c));
        }

        init();
        // Nothing is selected at first: the bulk-archive workflow says not to auto-select.
        if (!rows.isEmpty()) setOKActionEnabled(false);
        // The dialog window exists after init(), and the platform reuses its modality entity when the dialog is shown.
        // A headless peer has no content panel; fall back rather than fail (that path is never modal anyway).
        JComponent content = getContentPanel();
        dialogModality = content != null ? ModalityState.stateForComponent(content) : ModalityState.defaultModalityState();
        // The status pass reads tasks.md from disk, as the archive does: save open edits first.
        ArchiveDispatch.saveBeforeArchive();
        loadArtifactStatus();
    }

    @Override
    protected @Nullable JComponent createCenterPanel() {
        JPanel mainPanel = new JPanel(new BorderLayout(0, JBUI.scale(8)));
        mainPanel.setPreferredSize(JBUI.size(650, 380));

        if (rows.isEmpty()) {
            mainPanel.add(new JBLabel("No active changes to archive."), BorderLayout.CENTER);
            setOKButtonText("OK");
            return mainPanel;
        }

        // Select all
        selectAll.setMnemonic('a');
        selectAll.getAccessibleContext().setAccessibleName("Select all changes");
        selectAll.addActionListener(e -> setAllSelected(selectAll.isSelected()));
        mainPanel.add(selectAll, BorderLayout.NORTH);

        // Table
        table = new JTable(tableModel);
        table.setRowHeight(JBUI.scale(26));
        table.getColumnModel().getColumn(0).setMaxWidth(JBUI.scale(30));  // checkbox
        table.getColumnModel().getColumn(0).setMinWidth(JBUI.scale(30));
        table.getColumnModel().getColumn(2).setMaxWidth(JBUI.scale(80));  // artifacts
        table.getColumnModel().getColumn(3).setMaxWidth(JBUI.scale(100)); // tasks
        table.getColumnModel().getColumn(5).setMaxWidth(JBUI.scale(60));  // conflicts
        table.getColumnModel().getColumn(3).setCellRenderer(new TasksRenderer());

        // Conflict column renderer
        table.getColumnModel().getColumn(5).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object val, boolean sel, boolean focus, int r, int c) {
                super.getTableCellRendererComponent(t, val, sel, focus, r, c);
                if ("conflict".equals(val)) {
                    setIcon(AllIcons.General.Warning);
                    setText("");
                    setToolTipText("This change shares spec domains with other selected changes");
                } else {
                    setIcon(null);
                    setText("");
                    setToolTipText(null);
                }
                return this;
            }
        });

        table.getColumnModel().getColumn(4).setCellRenderer(new ResultRenderer());

        JBScrollPane scrollPane = new JBScrollPane(table);
        mainPanel.add(scrollPane, BorderLayout.CENTER);

        // Conflict warning panel
        conflictLabel.setForeground(JBColor.ORANGE);
        conflictLabel.setVisible(false);
        conflictLabel.setBorder(JBUI.Borders.emptyTop(4));
        mainPanel.add(conflictLabel, BorderLayout.SOUTH);

        return mainPanel;
    }

    /** The Result cell, coloured by the result's leading word only; the full result is in the tooltip. */
    @VisibleForTesting
    static class ResultRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object val, boolean sel, boolean focus, int r, int c) {
            super.getTableCellRendererComponent(t, val, sel, focus, r, c);
            String status = String.valueOf(val);
            setToolTipText(status.isEmpty() ? null : status);
            if (status.startsWith("Blocked") || status.startsWith("Skipped")) {
                setForeground(JBColor.ORANGE);
            } else if (status.equals("Done")) {
                setForeground(JBColor.GREEN.darker());
            } else if (status.startsWith("Failed")) {
                setForeground(JBColor.RED);
            } else if (status.startsWith("Archiving")) {
                setForeground(JBColor.BLUE);
            } else {
                setForeground(t.getForeground());
            }
            return this;
        }
    }

    /** The Tasks cell: the count, and a warning icon on a change that isn't ready, saying what is incomplete. */
    @VisibleForTesting
    class TasksRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object val, boolean sel, boolean focus, int r, int c) {
            super.getTableCellRendererComponent(t, val, sel, focus, r, c);
            ChangeRow row = rows.get(t.convertRowIndexToModel(r));
            if (row.loaded && !BulkArchiveReadiness.ready(row)) {
                String what = "Incomplete: " + BulkArchiveReadiness.incompleteText(row);
                setIcon(AllIcons.General.Warning);
                setToolTipText(what);
                getAccessibleContext().setAccessibleName(val + ". " + what);
            } else {
                setIcon(null);
                setToolTipText(null);
                getAccessibleContext().setAccessibleName(String.valueOf(val));
            }
            return this;
        }
    }

    /** Ticks or unticks every row (Select all). */
    private void setAllSelected(boolean selected) {
        if (archiveStarted) return;
        if (table != null && table.isEditing()) table.getCellEditor().stopCellEditing();
        for (ChangeRow row : rows) row.selected = selected;
        tableModel.fireTableDataChanged();
        selectionChanged();
    }

    /** After the selection changes: Select all follows the rows, Archive Selected follows any tick, conflicts refresh. */
    private void selectionChanged() {
        selectAll.setSelected(!rows.isEmpty() && rows.stream().allMatch(r -> r.selected));
        updateOkEnabled();
        updateConflicts();
    }

    /** Archive Selected: while a row is ticked, once every row's status has loaded, until the run starts. */
    private void updateOkEnabled() {
        if (archiveStarted) return;
        boolean any = rows.stream().anyMatch(r -> r.selected);
        setOKActionEnabled(any && rows.stream().allMatch(r -> r.loaded));
    }

    @VisibleForTesting
    JBCheckBox selectAllForTest() {
        return selectAll;
    }

    @VisibleForTesting
    ChangeTableModel tableModelForTest() {
        return tableModel;
    }

    @VisibleForTesting
    List<ChangeRow> rowsForTest() {
        return rows;
    }

    private void loadArtifactStatus() {
        ArtifactOrchestrationService orchestration = project.getService(ArtifactOrchestrationService.class);
        // One count for every row, as `list --json` gives it (the bulk-archive template reads it): read once, lazily, off the EDT.
        Function<Change, int[]> tasksOf = oneShot(() -> com.johnnyblabs.openspec.services.TaskProgress.listCounts(project,
                rows.stream().map(r -> r.change).toList()));
        loadStatuses(rows, orchestration::getArtifactStatus, tasksOf, dialogModality,
                ignored -> isDisposed(), () -> {
            tableModel.fireTableDataChanged();
            updateOkEnabled();
            updateConflicts();
        });
    }


    /**
     * Each row's tasks from one load of every change's counts, made on the first row asked for and reused for the rest;
     * a load that fails counts nothing for any row, and isn't retried.
     */
    static Function<Change, int[]> oneShot(java.util.function.Supplier<java.util.Map<String, int[]>> load) {
        java.util.concurrent.atomic.AtomicReference<java.util.Map<String, int[]>> listed = new java.util.concurrent.atomic.AtomicReference<>();
        return change -> {
            if (listed.get() == null) {
                java.util.Map<String, int[]> counts;
                try {
                    counts = load.get();
                } catch (com.intellij.openapi.progress.ProcessCanceledException e) {
                    throw e;
                } catch (RuntimeException e) {
                    counts = java.util.Map.of(); // no counts, and no second run per row
                }
                listed.compareAndSet(null, counts);
            }
            return listed.get().get(change.getName());
        };
    }

    /** Records a row's artifact status ({@code null}: unreadable) and {@code [done, total]} tasks ({@code null}: unreadable). */
    @VisibleForTesting
    static void applyStatus(ChangeRow row, @Nullable ChangeArtifactDag dag, int[] tasks) {
        if (dag != null) {
            row.artifactsDone = (int) dag.getArtifacts().stream()
                    .filter(a -> a.status() == com.johnnyblabs.openspec.model.ArtifactStatus.DONE)
                    .count();
            row.artifactsTotal = dag.getArtifacts().size();
            row.allComplete = dag.isComplete();
        }
        if (tasks != null) {
            row.tasksDone = tasks[0];
            row.tasksTotal = tasks[1];
        }
        row.loaded = true;
    }

    /**
     * Computes each row's artifact status and task counts on a pooled thread, then posts {@code onLoaded} with
     * {@code modality} (dropped if {@code expired} holds by then, e.g. the dialog has closed).
     */
    @VisibleForTesting
    static void loadStatuses(List<ChangeRow> rows, Function<String, ChangeArtifactDag> statusOf,
                             Function<Change, int[]> tasksOf, ModalityState modality,
                             com.intellij.openapi.util.Condition<?> expired, Runnable onLoaded) {
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            for (ChangeRow row : rows) {
                ChangeArtifactDag dag;
                try {
                    dag = statusOf.apply(row.change.getName());
                } catch (RuntimeException e) {
                    dag = null; // one change's status failing must not leave every row on "loading..."
                }
                int[] tasks;
                try {
                    tasks = tasksOf.apply(row.change);
                } catch (RuntimeException e) {
                    tasks = null;
                }
                applyStatus(row, dag, tasks);
            }
            ApplicationManager.getApplication().invokeLater(onLoaded, modality, expired);
        });
    }

    /**
     * Shows which capabilities the selected changes share. The spec files are read on a pooled thread (see
     * {@link #loadConflicts}); the result is applied on the EDT only if it is still the latest request.
     */
    private void updateConflicts() {
        List<String> selectedNames = getSelectedChangeNames();
        int request = conflictRequest.incrementAndGet();
        if (selectedNames.size() < 2) {
            showConflicts(Map.of());
            return;
        }

        SpecSyncService syncService = project.getService(SpecSyncService.class);
        loadConflicts(selectedNames, syncService::detectConflicts, dialogModality, ignored -> isDisposed(),
                conflicts -> {
                    if (request == conflictRequest.get()) {
                        showConflicts(conflicts);
                    }
                });
    }

    /**
     * The change's {@code created} date when it has the {@code YYYY-MM-DD} format upstream's schema requires, else
     * {@code null}: any other value counts as no date.
     */
    private static @Nullable String createdDate(Change change) {
        ChangeMetadata metadata = change.getMetadata();
        String created = metadata != null ? metadata.getCreated() : null;
        return RetirementMarkers.isCreatedDate(created) ? created : null;
    }

    /**
     * The conflict warning: the shared capabilities, then the order the conflicting changes will be applied in, from
     * {@link #OLDEST_FIRST} as the run uses it. Made before the run's checks, so a change found blocked is left out
     * then.
     */
    @VisibleForTesting
    static String conflictText(Map<String, List<String>> conflicts, List<Change> changes) {
        Set<String> conflicting = new HashSet<>();
        List<String> shared = new ArrayList<>();
        conflicts.forEach((cap, names) -> {
            conflicting.addAll(names);
            shared.add(StringUtil.escapeXmlEntities(cap + " (" + String.join(", ", names) + ")"));
        });
        List<String> order = changes.stream()
                .filter(c -> conflicting.contains(c.getName()))
                .sorted(OLDEST_FIRST)
                .map(c -> StringUtil.escapeXmlEntities(c.getName()))
                .toList();
        return "<html>Conflicts: " + String.join("; ", shared)
                + "<br>Will apply " + String.join(", then ", order) + " (oldest first).</html>";
    }

    @VisibleForTesting
    JBLabel conflictLabelForTest() {
        return conflictLabel;
    }

    @VisibleForTesting
    void showConflicts(Map<String, List<String>> conflicts) {
        Set<String> conflictingChanges = new HashSet<>();
        for (List<String> names : conflicts.values()) {
            conflictingChanges.addAll(names);
        }

        for (ChangeRow row : rows) {
            row.hasConflict = conflictingChanges.contains(row.change.getName());
        }

        if (conflicts.isEmpty()) {
            conflictLabel.setVisible(false);
        } else {
            String text = conflictText(conflicts, rows.stream().map(r -> r.change).toList());
            conflictLabel.setText(text);
            // The label breaks only at its <br>: a long line is cut off at the dialog's edge, so the tooltip has it all.
            conflictLabel.setToolTipText(text);
            conflictLabel.setVisible(true);
        }

        tableModel.fireTableDataChanged();
    }

    /**
     * Runs {@code detect} on a pooled thread, then posts {@code onLoaded} with {@code modality} (dropped if
     * {@code expired} holds by then). Keeps the spec-file reads off the EDT, as {@link #loadStatuses} does for statuses.
     */
    @VisibleForTesting
    static void loadConflicts(List<String> changeNames,
                              Function<List<String>, Map<String, List<String>>> detect,
                              ModalityState modality, com.intellij.openapi.util.Condition<?> expired,
                              Consumer<Map<String, List<String>>> onLoaded) {
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            Map<String, List<String>> conflicts = detect.apply(changeNames);
            ApplicationManager.getApplication().invokeLater(() -> onLoaded.accept(conflicts), modality, expired);
        });
    }

    public List<String> getSelectedChangeNames() {
        return rows.stream()
                .filter(r -> r.selected)
                .map(r -> r.change.getName())
                .toList();
    }

    /**
     * Archive Selected: when the selection holds an incomplete change, first asks the bulk-archive workflow's question
     * (archive all, only the ready ones, or cancel), then runs. The question is the user's consent for what
     * {@code openspec archive --yes} passes: the CLI's own stop for open tasks.
     */
    @VisibleForTesting
    void archiveSelected(Archiver archiver) {
        archiveSelected(archiver, this::ask);
    }

    /** Asks the question; returns the button index, or -1 when it is closed. */
    @VisibleForTesting
    interface Question {
        int ask(String title, String message, String[] options, int defaultOption);
    }

    private int ask(String title, String message, String[] options, int defaultOption) {
        // Over this dialog, so it isn't hidden behind it; a headless peer has no content panel.
        JComponent parent = getContentPanel();
        return parent != null
                ? Messages.showDialog(parent, message, title, options, defaultOption, Messages.getWarningIcon())
                : Messages.showDialog(project, message, title, options, defaultOption, Messages.getWarningIcon());
    }

    @VisibleForTesting
    void archiveSelected(Archiver archiver, Question question) {
        List<ChangeRow> selected = rows.stream().filter(r -> r.selected).toList();
        if (selected.isEmpty()) return;
        // First, before the incomplete-changes question changes any row: archiving here runs OpenSpec directly, which
        // runs no lifecycle actions. Read once for the batch, as the agent's bulk-archive workflow does: from 2.4.0 for
        // one selected change (the first), whose read it applies to every change.
        LifecycleGate.Prepared lifecycle = LifecycleGate.prepareWithProgress(project, LifecycleGate.Flow.BULK_ARCHIVE,
                selected.get(0).change.getName());
        String names = String.join(" ", selected.stream().map(r -> r.change.getName()).toList());
        LifecycleGate.Choice gate = LifecycleGate.ask(project, lifecycle, names, getContentPanel());
        if (gate == LifecycleGate.Choice.HANDOFF) {
            close(CANCEL_EXIT_CODE); // the agent archives the batch; this dialog archived nothing
            return;
        }
        if (gate == LifecycleGate.Choice.CANCEL) return;
        List<ChangeRow> incomplete = selected.stream().filter(r -> !BulkArchiveReadiness.ready(r)).toList();
        if (!incomplete.isEmpty()) {
            int ready = selected.size() - incomplete.size();
            String[] options = BulkArchiveReadiness.options(selected.size(), ready);
            // Cancel, the last option, is the default, so Enter never archives incomplete changes.
            int answer = question.ask(BulkArchiveReadiness.title(selected.size()),
                    BulkArchiveReadiness.message(incomplete, selected.size()), options, options.length - 1);
            BulkArchiveReadiness.Choice choice = BulkArchiveReadiness.choice(answer, ready);
            if (choice == BulkArchiveReadiness.Choice.CANCEL) return;
            if (choice == BulkArchiveReadiness.Choice.READY_ONLY) {
                for (ChangeRow row : incomplete) {
                    row.selected = false;
                    row.archiveStatus = BulkArchiveReadiness.SKIPPED;
                }
                tableModel.fireTableDataChanged();
                selectionChanged(); // the conflict line, for the changes that will run
            }
        }
        runBulkArchive(archiver);
    }

    @VisibleForTesting
    void runBulkArchive(Archiver archiver) {
        archiveStarted = true;
        selectAll.setEnabled(false);
        setOKButtonText("Close");
        getOKAction().setEnabled(false);
        getCancelAction().setEnabled(false);

        List<ChangeRow> selected = rows.stream().filter(r -> r.selected).toList();
        ArchiveDispatch.saveBeforeArchive(); // the CLI archives what's on disk

        ProgressManager.getInstance().run(new Task.Backgroundable(project, "Bulk Archive", false) {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                archiveAll(selected, dialogModality, archiver, tableModel::fireTableDataChanged,
                        (i, name) -> {
                            indicator.setFraction((double) i / selected.size());
                            indicator.setText("Archiving: " + name);
                        });
            }

            @Override
            public void onFinished() {
                // Runs on the EDT whether run() returned or threw, so the dialog can always be closed.
                onArchiveFinished(selected);
            }
        });
    }

    /** What the archive loop does per change; the dialog's implementation delegates to the spec-sync and change services. */
    @VisibleForTesting
    interface Archiver {
        /**
         * The problems that would make the change's spec sync skip part of it (a missing MODIFIED/REMOVED target, an
         * unpaired or unknown RENAMED entry); empty when it can sync cleanly or has no delta specs. Writes nothing.
         * Called off the EDT.
         */
        List<String> check(String changeName) throws Exception;

        /**
         * {@link #check} for every selected change at once, so problems between changes (two resolving to the same
         * archive folder) can be found too. Keys follow the order of {@code changeNames}. Called off the EDT.
         */
        default java.util.Map<String, List<String>> checkSelection(List<String> changeNames) throws Exception {
            java.util.Map<String, List<String>> problems = new java.util.LinkedHashMap<>();
            for (String name : changeNames) problems.put(name, new ArrayList<>(check(name)));
            sharedTargets(changeNames).forEach((name, reason) -> problems.get(name).add(0, reason));
            return problems;
        }

        /**
         * The changes that resolve to another selected change's archive folder, with the reason to block each, where
         * the release blocks them; empty by default. Found apart from {@link #check}, so a check that fails for one
         * change can't hide a shared folder. Called off the EDT.
         */
        default java.util.Map<String, String> sharedTargets(List<String> changeNames) {
            return java.util.Map.of();
        }

        /**
         * Last check before archiving the change. Throws if its archive folder appeared since {@link #check}, where the
         * release checks the folder before writing; the row then shows it as Failed. Called off the EDT.
         */
        void sync(String changeName) throws Exception;

        /**
         * Syncs the change's delta specs and moves it to the archive in one step: {@code openspec archive} on CLI 1.5+,
         * otherwise the plugin's own sync and move. Called off the EDT (it may run a CLI process).
         */
        void archive(Change change) throws Exception;

        /** The production archiver: spec sync through {@link SpecSyncService}, the move through {@link ChangeService}. */
        static Archiver forProject(Project project) {
            return new Archiver() {
                @Override
                public List<String> check(String changeName) {
                    // From 1.8 (and with no CLI) the archive refuses an existing folder before any spec is written, so
                    // the collision is checked here first; before 1.8 the CLI writes the specs first, and decides.
                    List<String> problems = new ArrayList<>();
                    String exists = existingTarget(changeName);
                    if (exists != null) problems.add(exists);
                    problems.addAll(blockers(project.getService(SpecSyncService.class).computeSync(changeName)));
                    return problems;
                }

                @Override
                public java.util.Map<String, String> sharedTargets(List<String> changeNames) {
                    ChangeService changes = project.getService(ChangeService.class);
                    java.util.Map<String, String> reasons = new java.util.LinkedHashMap<>();
                    if (!changes.archiveRules().blocksSharedTarget()) return reasons;
                    // From 1.13.1 the bulk-archive workflow blocks every change that resolves to another's folder.
                    java.util.Map<String, List<String>> byTarget = new java.util.LinkedHashMap<>();
                    for (String name : changeNames) {
                        byTarget.computeIfAbsent(changes.archiveTargetName(name), k -> new ArrayList<>()).add(name);
                    }
                    for (java.util.Map.Entry<String, List<String>> e : byTarget.entrySet()) {
                        if (e.getValue().size() < 2) continue;
                        for (String name : e.getValue()) {
                            String others = String.join(", ", e.getValue().stream().filter(n -> !n.equals(name)).toList());
                            reasons.put(name, ArchiveRules.sharedTargetReason(e.getKey(), others));
                        }
                    }
                    return reasons;
                }

                @Override
                public void sync(String changeName) throws Exception {
                    String exists = existingTarget(changeName);
                    if (exists != null) throw new java.io.IOException(exists);
                }

                /** The early-block reason for an existing archive folder, where the release checks it first. */
                private @org.jetbrains.annotations.Nullable String existingTarget(String changeName) {
                    ChangeService changes = project.getService(ChangeService.class);
                    ArchiveRules rules = changes.archiveRules();
                    if (!rules.checksTargetFirst()) return null;
                    String target = changes.existingArchiveTarget(changeName, rules);
                    return target == null ? null : rules.bulkExistsReason(target);
                }

                @Override
                public void archive(Change change) throws Exception {
                    project.getService(ChangeService.class).archiveChange(change, true);
                }
            };
        }
    }

    /** Every refusal a sync result carries: OpenSpec's archive would refuse the change. Warnings don't block. */
    @VisibleForTesting
    static List<String> blockers(List<SpecSyncResult> results) {
        List<String> problems = new ArrayList<>();
        for (SpecSyncResult result : results) {
            for (String refusal : result.refusals()) problems.add(problemText(refusal));
        }
        return problems;
    }

    /** A row's refusal; one that asks for the retirement marker points to Sync Specs, where it can be added. */
    @VisibleForTesting
    static String problemText(String refusal) {
        return com.johnnyblabs.openspec.services.RetireMarkerFix.asksForMarker(refusal)
                ? refusal + " Use Sync Specs on this change to add the marker." : refusal;
    }

    /** A change whose spec sync reports a blocking problem; it is neither synced nor archived. */
    @VisibleForTesting
    static final class Blocked extends Exception {
        Blocked(String reason) {
            super(reason);
        }
    }

    @VisibleForTesting
    interface Progress {
        void step(int index, String changeName);
    }

    /**
     * Checks every change first (any with a blocking sync result is shown as blocked and left alone), then archives the
     * rest oldest first ({@link #OLDEST_FIRST}), so a newer change is applied after an older one it conflicts with:
     * spec sync off the EDT, then the archive itself on the EDT via {@code invokeAndWait} with {@code modality} (inline when already on the EDT). Row status updates are posted with
     * {@code modality} so they appear in the open dialog. A failure marks that row and processing continues.
     */
    @VisibleForTesting
    static void archiveAll(List<ChangeRow> selected, ModalityState modality, Archiver archiver,
                           Runnable onRowChanged, Progress progress) {
        // Phase 1: check every change before writing anything (upstream archive refuses the same cases).
        List<ChangeRow> clear = new ArrayList<>();
        java.util.Map<String, List<String>> checked = null;
        try {
            checked = archiver.checkSelection(selected.stream().map(r -> r.change.getName()).toList());
        } catch (Exception selectionFailed) {
            // Check each change on its own instead, so one change's failure fails only that change.
            com.intellij.openapi.diagnostic.Logger.getInstance(BulkArchiveDialog.class)
                    .warn("Bulk Archive's selection check failed; checking each change on its own", selectionFailed);
        }
        java.util.Map<String, String> shared = java.util.Map.of();
        if (checked == null) {
            try {
                shared = archiver.sharedTargets(selected.stream().map(r -> r.change.getName()).toList());
            } catch (RuntimeException sharedFailed) {
                com.intellij.openapi.diagnostic.Logger.getInstance(BulkArchiveDialog.class)
                        .warn("Bulk Archive could not compare the changes' archive folders", sharedFailed);
            }
        }
        for (ChangeRow row : selected) {
            try {
                String sharedReason = shared.get(row.change.getName());
                List<String> problems = checked != null
                        ? checked.getOrDefault(row.change.getName(), List.of())
                        : sharedReason != null ? List.of(sharedReason) : archiver.check(row.change.getName());
                if (problems.isEmpty()) {
                    clear.add(row);
                } else {
                    row.archiveStatus = "Blocked: " + problems.get(0);
                }
            } catch (com.intellij.openapi.progress.ProcessCanceledException ex) {
                throw ex;
            } catch (Exception ex) {
                row.archiveStatus = "Failed: " + ex.getMessage();
            }
        }
        ApplicationManager.getApplication().invokeLater(onRowChanged, modality);

        // Phase 2: sync and archive the rest, oldest first.
        clear.sort(Comparator.comparing(row -> row.change, OLDEST_FIRST));
        for (int i = 0; i < clear.size(); i++) {
            ChangeRow row = clear.get(i);
            progress.step(i, row.change.getName());
            row.archiveStatus = "Archiving...";
            ApplicationManager.getApplication().invokeLater(onRowChanged, modality);
            try {
                archiver.sync(row.change.getName());
                // On this background thread: the archive may run the CLI. Under an indicator carrying the dialog's
                // modality, so the plugin's own move (a write action hopped to the UI thread with the default modality,
                // like the spec sync) runs while the dialog is open instead of waiting for it to close.
                Exception[] archiveError = {null};
                ProgressManager.getInstance().runProcess(() -> {
                    try {
                        archiver.archive(row.change);
                    } catch (Exception ex) {
                        archiveError[0] = ex;
                    }
                }, new EmptyProgressIndicator(modality));
                if (archiveError[0] != null) throw archiveError[0];
                row.archiveStatus = "Done";
            } catch (Blocked ex) {
                row.archiveStatus = "Blocked: " + ex.getMessage();
            } catch (com.intellij.openapi.progress.ProcessCanceledException ex) {
                throw ex;
            } catch (Exception ex) {
                row.archiveStatus = "Failed: " + ArchiveDispatch.reason(ex);
            }
            ApplicationManager.getApplication().invokeLater(onRowChanged, modality);
        }
    }

    /** End of a run: re-enable OK so the dialog can be closed, and report how many changes were archived. */
    @VisibleForTesting
    void onArchiveFinished(List<ChangeRow> selected) {
        getOKAction().setEnabled(true);
        tableModel.fireTableDataChanged();
        OpenSpecNotifier.info(project, "Bulk Archive", finishedText(selected, rows));
    }

    /** "2/5 changes archived, 3 skipped (incomplete)": the skipped changes count as chosen but not archived. */
    @VisibleForTesting
    static String finishedText(List<ChangeRow> run, List<ChangeRow> rows) {
        long done = run.stream().filter(r -> "Done".equals(r.archiveStatus)).count();
        long skipped = rows.stream().filter(r -> BulkArchiveReadiness.SKIPPED.equals(r.archiveStatus)).count();
        return done + "/" + (run.size() + skipped) + " changes archived"
                + (skipped > 0 ? ", " + skipped + " skipped (incomplete)" : "");
    }

    @Override
    protected void doOKAction() {
        if (archiveStarted) {
            super.doOKAction();
            return;
        }
        archiveSelected(Archiver.forProject(project));
    }

    // --- Table model ---

    static class ChangeRow {
        // Written by background work, read by the table on the EDT.
        final Change change;
        volatile boolean selected = false;
        /** The status pass has run for this row. */
        volatile boolean loaded = false;
        /** Done and total artifacts; total stays -1 when the status couldn't be read. */
        volatile int artifactsDone = 0;
        volatile int artifactsTotal = -1;
        volatile boolean allComplete = false;
        /** Done and total tasks; total 0 is no tasks, -1 when the tasks file couldn't be read. */
        volatile int tasksDone = 0;
        volatile int tasksTotal = -1;
        volatile boolean hasConflict = false;
        volatile String archiveStatus = "";

        ChangeRow(Change change) {
            this.change = change;
        }
    }

    class ChangeTableModel extends AbstractTableModel {
        private final String[] columns = {"", "Change", "Artifacts", "Tasks", "Result", "Conflict"};

        @Override
        public int getRowCount() { return rows.size(); }

        @Override
        public int getColumnCount() { return columns.length; }

        @Override
        public String getColumnName(int col) { return columns[col]; }

        @Override
        public Class<?> getColumnClass(int col) {
            return col == 0 ? Boolean.class : String.class;
        }

        @Override
        public boolean isCellEditable(int row, int col) {
            return col == 0 && !archiveStarted;
        }

        @Override
        public Object getValueAt(int row, int col) {
            ChangeRow r = rows.get(row);
            return switch (col) {
                case 0 -> r.selected;
                case 1 -> r.change.getName();
                case 2 -> BulkArchiveReadiness.artifactsCell(r);
                case 3 -> BulkArchiveReadiness.tasksCell(r);
                case 4 -> r.archiveStatus;
                case 5 -> r.hasConflict ? "conflict" : "";
                default -> "";
            };
        }

        @Override
        public void setValueAt(Object val, int row, int col) {
            if (col == 0) {
                rows.get(row).selected = (Boolean) val;
                fireTableCellUpdated(row, col);
                selectionChanged();
            }
        }
    }
}
