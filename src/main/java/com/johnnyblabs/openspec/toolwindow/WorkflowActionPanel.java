package com.johnnyblabs.openspec.toolwindow;

import com.intellij.openapi.actionSystem.ActionManager;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.fileEditor.OpenFileDescriptor;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import org.jetbrains.annotations.NotNull;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.ui.popup.JBPopup;
import com.intellij.openapi.ui.popup.JBPopupFactory;
import com.johnnyblabs.openspec.dialogs.ArchiveSyncPrompt;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.Nullable;
import com.intellij.icons.AllIcons;
import com.intellij.ui.JBColor;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTextArea;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.ui.JBUI;
import com.johnnyblabs.openspec.ai.AiApiException;
import com.johnnyblabs.openspec.ai.AiCredentialStore;
import com.johnnyblabs.openspec.ai.AiModelOptions;
import com.johnnyblabs.openspec.ai.AiProvider;
import com.johnnyblabs.openspec.ai.DeliveryMode;
import com.johnnyblabs.openspec.ai.DirectApiService;
import com.johnnyblabs.openspec.validation.BuiltInValidator;
import com.johnnyblabs.openspec.validation.ValidationIssue;
import com.johnnyblabs.openspec.validation.ValidationResult;
import com.johnnyblabs.openspec.model.ArtifactInfo;
import com.johnnyblabs.openspec.model.ArtifactInstruction;
import com.johnnyblabs.openspec.model.ArtifactStatus;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.model.ChangeArtifactDag;
import com.johnnyblabs.openspec.actions.WorkflowHandoffDelivery;
import com.johnnyblabs.openspec.services.MissingWorkflow;
import com.johnnyblabs.openspec.services.WorkflowInvocation;
import com.johnnyblabs.openspec.services.AiToolDetectionService;
import com.johnnyblabs.openspec.services.AiToolRegistry;
import com.johnnyblabs.openspec.services.AiToolRegistry.AiTool;
import com.johnnyblabs.openspec.services.ArtifactLocalHistory;
import com.johnnyblabs.openspec.services.ArtifactOrchestrationService;
import com.johnnyblabs.openspec.services.WorkflowSchemaContextService;
import com.johnnyblabs.openspec.model.WorkflowSchemaContext;
import com.johnnyblabs.openspec.services.ChangeService;
import com.johnnyblabs.openspec.services.GenerateAllListener;
import com.johnnyblabs.openspec.settings.OpenSpecSettings;
import com.johnnyblabs.openspec.util.ArtifactFileWatcher;
import com.johnnyblabs.openspec.util.OpenSpecNotifier;

import com.johnnyblabs.openspec.util.ApplyPromptBuilder;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.Map;

/**
 * Workflow action panel displayed below the tree in the tool window.
 * Shows a change selector, interactive artifact pipeline chips, a compact icon bar,
 * and a single-line status strip. Pipeline chips are the primary action surface.
 */
public class WorkflowActionPanel extends JPanel {

    // --- Color constants (light, dark) ---
    private static final JBColor COLOR_DONE = new JBColor(new Color(0, 128, 0), new Color(100, 210, 100));
    private static final JBColor COLOR_READY = JBColor.BLUE;
    private static final JBColor COLOR_GENERATING = new JBColor(new Color(60, 130, 230), new Color(80, 150, 250));
    private static final JBColor COLOR_ERROR = JBColor.RED;
    private static final JBColor COLOR_BLOCKED = new JBColor(new Color(128, 128, 128), new Color(140, 140, 140));
    private static final JBColor COLOR_CHIP_BG_TRANSPARENT = new JBColor(new Color(0, 0, 0, 0), new Color(0, 0, 0, 0));
    private static final JBColor COLOR_READY_BG = new JBColor(new Color(220, 235, 255), new Color(35, 50, 75));
    private static final JBColor COLOR_ERROR_BG = new JBColor(new Color(255, 230, 230), new Color(90, 25, 25));
    private static final JBColor COLOR_GENERATING_BORDER_BRIGHT = new JBColor(new Color(60, 130, 230), new Color(80, 150, 250));
    private static final JBColor COLOR_GENERATING_BORDER_DIM = new JBColor(new Color(140, 180, 240), new Color(50, 90, 160));
    private static final JBColor COLOR_SUCCESS = new JBColor(new Color(0, 128, 0), new Color(100, 210, 100));
    private static final JBColor COLOR_FLASH_GREEN = new JBColor(new Color(0, 180, 0), new Color(80, 220, 80));

    private static final Map<String, String> ARTIFACT_DESCRIPTIONS = Map.of(
            "proposal", "Why this change is needed",
            "design", "How to implement it",
            "specs", "What to build (requirements)",
            "tasks", "Implementation checklist"
    );

    private static final String SEPARATOR_ITEM = "───────────────";

    // CardLayout card names
    private static final String CARD_NO_CHANGES = "noChanges";
    private static final String CARD_FF_INPUT = "ffInput";
    private static final String CARD_PIPELINE = "pipeline";
    private static final String CARD_STATUS_ERROR = "statusError";

    private final Project project;

    // Change selector
    private final JPanel changeSelectorPanel;
    private final JBLabel singleChangeLabel;
    private final JComboBox<String> changeCombo;

    // Pipeline visualization
    private final JPanel pipelinePanel;

    // Tool selector
    private final JComboBox<String> toolSelector;
    private final JBLabel noToolsLabel;
    // Model selector (Direct-API-only; mirrors the tool/delivery selector)
    private final JComboBox<String> modelSelector;

    // Icon action bar
    private final JButton reviseIconButton;
    private final JButton continueIconButton;
    /** Whether the profile includes {@code continue}; read on the refresh's pooled thread, shown on the EDT. */
    private volatile boolean continueOffered;
    /** The custom profile's workflows beyond core, for the "No changes yet" hint; read off the EDT. */
    private volatile Set<String> workflowsBeyondCore = Set.of();
    /** The installed "No changes yet" card's hint line, for custom profiles with more workflows. */
    private final JBLabel moreWorkflowsLabel = moreWorkflowsHintLabel();
    private final JButton applyIconButton;
    private final JButton verifyIconButton;
    private final JButton syncSpecsIconButton;
    private final JButton archiveIconButton;
    private final JButton cancelGenerationButton;
    private final JPanel iconBar;
    private final JBLabel iconBarChangeLabel;

    // Status strip
    private final JPanel statusStrip;
    private final JBLabel verifyStatusLabel;
    private final JBLabel taskProgressStatusLabel;
    private final JBLabel deliveryModeStatusLabel;
    private final JBLabel schemaModeStatusLabel;

    // Animation state
    private javax.swing.Timer pulseTimer;
    private javax.swing.Timer spinnerTimer;
    private javax.swing.Timer elapsedTimer;
    private String generatingArtifactId;
    private String errorArtifactId;
    private int spinnerStep;

    // Generate All state
    private long generateAllStartNanos;
    private volatile boolean generateAllInProgress;

    // CardLayout for content area
    private final CardLayout contentCardLayout;
    private final JPanel contentCards;

    // FF input form
    private final JBTextArea ffDescriptionField;
    private final JBTextField ffNameOverrideField;
    /** The FF form's preset or schema selector and notice ({@link com.johnnyblabs.openspec.dialogs.SchemaChoice}), rebuilt when the form opens. */
    private com.johnnyblabs.openspec.dialogs.SchemaChoice ffChoice = com.johnnyblabs.openspec.dialogs.SchemaChoice.NONE;
    private final JPanel ffChoiceSlot = new JPanel();
    /** Counts the FF form's refreshes, so only the latest one's result is shown. */
    private int ffChoiceGeneration;
    private final JButton ffGoButton;
    private final JButton ffCancelButton;
    private final JBLabel ffStatusLabel;
    private boolean ffInputActive = false;

    private volatile String activeChangeName;
    private volatile String nextArtifactId;
    private volatile String lastPrompt;
    private volatile String lastOutputPath;
    private Runnable onRefreshRequested;
    private boolean updatingCombo;
    private boolean updatingToolSelector;
    private boolean updatingModelSelector;
    // Last-seen "is a Direct API provider configured" state, so a mid-session transition (a key added
    // or removed in Settings / the Setup Wizard after this panel was built) can re-run the
    // constructor-only populateToolSelector() to add or withdraw the "Direct API" delivery item.
    private boolean lastHasApi;
    // Providers whose live model list we've already tried to fetch this session (EDT-only). Dedups the
    // fetch to once-per-provider even when it fails or returns empty (which don't warm the shared cache),
    // so a blocked/erroring models endpoint doesn't re-hit the network on every DAG refresh.
    private final java.util.Set<AiProvider> modelFetchTriggered = java.util.EnumSet.noneOf(AiProvider.class);
    private ArtifactFileWatcher activeWatcher;
    private Component lastClickedChip;
    private JBPopup activeGuidancePopup;
    private volatile boolean hasDeltaSpecs;
    private boolean allArtifactsComplete;
    /** Apply is ready when the artifacts the CLI requires for it are done, which can precede a complete change. */
    private boolean applyReady;
    private boolean hasTasksRemaining;

    public WorkflowActionPanel(Project project) {
        this.project = project;
        setLayout(new BorderLayout(4, 2));
        setBorder(JBUI.Borders.compound(
                JBUI.Borders.customLine(JBColor.border(), 1, 0, 0, 0),
                JBUI.Borders.empty(JBUI.scale(4), JBUI.scale(6))
        ));
        setOpaque(false);

        // --- Change selector ---
        changeSelectorPanel = new JPanel(new CardLayout());
        changeSelectorPanel.setOpaque(false);

        singleChangeLabel = new JBLabel("No active change");
        singleChangeLabel.setFont(singleChangeLabel.getFont().deriveFont(Font.BOLD, 13f));

        changeCombo = new JComboBox<>();
        changeCombo.setFont(changeCombo.getFont().deriveFont(Font.BOLD, 13f));
        changeCombo.addActionListener(e -> {
            if (updatingCombo) return;
            if (ffInputActive) onFfCancel();
            String selected = (String) changeCombo.getSelectedItem();
            if (selected != null && !selected.equals(activeChangeName)) {
                activeChangeName = selected;
                resetVerifyStatus();
                disposeWatcher();
                refreshForChange(selected);
            }
        });

        changeSelectorPanel.add(singleChangeLabel, "label");
        changeSelectorPanel.add(changeCombo, "combo");

        // Pipeline chips
        pipelinePanel = new JPanel(new FlowLayout(FlowLayout.LEFT, JBUI.scale(6), 0));
        pipelinePanel.setOpaque(false);

        // --- Icon action bar ---
        iconBar = new JPanel(new BorderLayout(JBUI.scale(4), 0));
        iconBar.setOpaque(false);
        iconBar.setAlignmentX(Component.LEFT_ALIGNMENT);

        iconBarChangeLabel = new JBLabel();
        iconBarChangeLabel.setFont(iconBarChangeLabel.getFont().deriveFont(Font.PLAIN, 11f));
        iconBarChangeLabel.setForeground(JBColor.GRAY);

        reviseIconButton = new ChangeDataButton(AllIcons.Actions.Edit);
        configureIconButton(reviseIconButton, REVISE_TOOLTIP, this::onReviseChange);
        reviseIconButton.setEnabled(false);
        continueIconButton = new ChangeDataButton(AllIcons.Actions.Resume);
        configureIconButton(continueIconButton, "Continue", this::onContinue);
        continueIconButton.setEnabled(false);
        continueIconButton.setVisible(false);
        applyIconButton = createIconButton(AllIcons.Actions.Execute, "Apply", this::onApplyTasks);
        verifyIconButton = createIconButton(AllIcons.Actions.ProjectWideAnalysisOn, "Verify", this::onVerify);
        syncSpecsIconButton = createIconButton(AllIcons.Actions.Download, "Sync Specs", this::onSyncSpecs);
        archiveIconButton = createIconButton(AllIcons.Actions.Checked, "Archive", this::onArchive);
        cancelGenerationButton = createIconButton(AllIcons.Actions.Suspend, "Cancel Generation", this::onCancelGenerateAll);
        cancelGenerationButton.setVisible(false);

        applyIconButton.setEnabled(false);
        verifyIconButton.setEnabled(false);
        syncSpecsIconButton.setEnabled(false);
        archiveIconButton.setEnabled(false);

        JPanel iconButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, JBUI.scale(2), 0));
        iconButtons.setOpaque(false);
        iconButtons.add(reviseIconButton);
        iconButtons.add(continueIconButton);
        iconButtons.add(applyIconButton);
        iconButtons.add(verifyIconButton);
        iconButtons.add(syncSpecsIconButton);
        iconButtons.add(archiveIconButton);
        iconButtons.add(cancelGenerationButton);

        iconBar.add(iconBarChangeLabel, BorderLayout.WEST);
        iconBar.add(iconButtons, BorderLayout.EAST);

        // --- Status strip ---
        statusStrip = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        statusStrip.setOpaque(false);
        statusStrip.setAlignmentX(Component.LEFT_ALIGNMENT);

        verifyStatusLabel = new JBLabel("Not verified");
        verifyStatusLabel.setFont(verifyStatusLabel.getFont().deriveFont(Font.PLAIN, 11f));
        verifyStatusLabel.setForeground(COLOR_BLOCKED);
        verifyStatusLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        verifyStatusLabel.setToolTipText("Click to verify readiness");
        verifyStatusLabel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                onVerify();
            }
        });

        taskProgressStatusLabel = new JBLabel();
        taskProgressStatusLabel.setFont(taskProgressStatusLabel.getFont().deriveFont(Font.PLAIN, 11f));
        taskProgressStatusLabel.setForeground(JBColor.GRAY);
        taskProgressStatusLabel.setVisible(false);

        deliveryModeStatusLabel = new JBLabel();
        deliveryModeStatusLabel.setFont(deliveryModeStatusLabel.getFont().deriveFont(Font.PLAIN, 11f));
        deliveryModeStatusLabel.setForeground(JBColor.GRAY);

        schemaModeStatusLabel = new JBLabel();
        schemaModeStatusLabel.setFont(schemaModeStatusLabel.getFont().deriveFont(Font.PLAIN, 11f));
        schemaModeStatusLabel.setForeground(JBColor.GRAY);
        schemaModeStatusLabel.setVisible(false);

        statusStrip.add(verifyStatusLabel);
        statusStrip.add(taskProgressStatusLabel);
        statusStrip.add(deliveryModeStatusLabel);
        statusStrip.add(schemaModeStatusLabel);

        // Tool selector
        toolSelector = new JComboBox<>();
        toolSelector.addActionListener(e -> onToolSelectionChanged());
        modelSelector = new JComboBox<>();
        modelSelector.setEditable(true);
        modelSelector.addActionListener(e -> onModelSelectionChanged());
        // Combos are invisible to screen readers and hard to locate in headful (Driver SDK) tests
        // without a stable accessible name — same rationale as the icon buttons below.
        toolSelector.getAccessibleContext().setAccessibleName("OpenSpec delivery selector");
        modelSelector.getAccessibleContext().setAccessibleName("OpenSpec model selector");

        noToolsLabel = new JBLabel(
                "<html><small>Configure an AI tool or API key to get started.</small></html>");
        noToolsLabel.setForeground(JBColor.GRAY);
        noToolsLabel.setVisible(false);

        // FF input form
        ffDescriptionField = new JBTextArea(4, 50);
        ffDescriptionField.setLineWrap(true);
        ffDescriptionField.setWrapStyleWord(true);
        ffDescriptionField.getEmptyText().setText("Describe what you want to build or fix...");
        ffDescriptionField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { updateFfGoEnabled(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { updateFfGoEnabled(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { updateFfGoEnabled(); }
        });

        ffNameOverrideField = new JBTextField();
        ffNameOverrideField.getEmptyText().setText("(optional) e.g., add-user-auth");

        // Preset or schema selector for FF: filled off the EDT each time the form opens (reading the schemas can run the
        // CLI); until then the form creates with no flag, as the agent's ff workflow does.
        ffChoiceSlot.setLayout(new BoxLayout(ffChoiceSlot, BoxLayout.Y_AXIS));
        ffChoiceSlot.setOpaque(false);

        ffGoButton = new JButton("Go");
        ffGoButton.setIcon(AllIcons.Actions.Execute);
        ffGoButton.setFont(ffGoButton.getFont().deriveFont(Font.BOLD));
        ffGoButton.setEnabled(false);
        ffGoButton.addActionListener(e -> onFfGo());

        ffCancelButton = new JButton("Cancel");
        ffCancelButton.addActionListener(e -> onFfCancel());

        ffStatusLabel = new JBLabel("");
        ffStatusLabel.setForeground(JBColor.GRAY);

        // --- Layout ---

        // Header row: change selector (left) + tool dropdown (right)
        JPanel headerRow = new JPanel(new BorderLayout(JBUI.scale(4), 0));
        headerRow.setOpaque(false);
        headerRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        changeSelectorPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        headerRow.add(changeSelectorPanel, BorderLayout.CENTER);

        toolSelector.setMaximumRowCount(10);
        toolSelector.setPrototypeDisplayValue("Direct API  [API]xx");
        modelSelector.setMaximumRowCount(12);
        modelSelector.setPrototypeDisplayValue("gemini-3.5-flash-lite-xx");

        JPanel toolRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, JBUI.scale(4), 0));
        toolRow.setOpaque(false);
        toolRow.add(noToolsLabel);
        toolRow.add(modelSelector);
        toolRow.add(toolSelector);
        headerRow.add(toolRow, BorderLayout.EAST);

        // Pipeline row — no separator, just minimal vertical padding
        pipelinePanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        pipelinePanel.setBorder(JBUI.Borders.empty(JBUI.scale(2), 0, 0, 0));

        // --- CardLayout for main content area ---
        contentCardLayout = new CardLayout();
        contentCards = new JPanel(contentCardLayout);
        contentCards.setOpaque(false);

        // Card 1: No changes
        JPanel noChangesCard = buildNoChangesCard(moreWorkflowsLabel);
        contentCards.add(noChangesCard, CARD_NO_CHANGES);

        // The selected change exists, but the CLI rejected it (shows the CLI's reason, never "No changes yet")
        contentCards.add(buildStatusErrorCard(), CARD_STATUS_ERROR);

        // Card 2: FF input
        JPanel ffInputCard = buildFfInputCard();
        contentCards.add(ffInputCard, CARD_FF_INPUT);

        // Card 3: Pipeline (chips → icon bar → status strip)
        // Use GridBagLayout so each row fills the full width
        JPanel pipelineCard = new JPanel(new GridBagLayout());
        pipelineCard.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.gridy = 0;
        pipelineCard.add(pipelinePanel, gbc);
        gbc.gridy = 1;
        pipelineCard.add(iconBar, gbc);
        gbc.gridy = 2;
        pipelineCard.add(statusStrip, gbc);
        contentCards.add(pipelineCard, CARD_PIPELINE);

        // Use BorderLayout for contentPanel so it fills the parent width
        JPanel contentPanel = new JPanel(new BorderLayout(0, 0));
        contentPanel.setOpaque(false);
        contentPanel.add(headerRow, BorderLayout.NORTH);
        contentPanel.add(contentCards, BorderLayout.CENTER);

        add(contentPanel, BorderLayout.CENTER);

        // Populate tool selector
        populateToolSelector();
        // Seed the transition baseline so the first refresh only rebuilds the tool selector if the
        // configured state actually changed since construction (avoids a redundant detect()/rebuild).
        DirectApiService apiAtInit = project.getService(DirectApiService.class);
        lastHasApi = apiAtInit != null && apiAtInit.isConfigured();
        populateModelSelector();
        updateModelSelectorVisibility();
        updateDeliveryModeLabel();
    }

    static final String REVISE_TOOLTIP =
            "Revise Change... \u2014 have your AI agent revise this change's planning artifacts and check they still agree";

    /** An icon button whose data context names the panel's change, so the action it launches knows which one. */
    private final class ChangeDataButton extends JButton implements com.intellij.openapi.actionSystem.DataProvider {
        ChangeDataButton(Icon icon) {
            super(icon);
        }

        @Override
        public @Nullable Object getData(@NotNull String dataId) {
            return com.johnnyblabs.openspec.actions.OpenSpecDataKeys.CHANGE_NAME.is(dataId) ? activeChangeName : null;
        }
    }

    /**
     * Launches an action from a component; replaced in tests, whose data manager ignores components' own providers,
     * so they can check which component the Revise button launches from.
     */
    private java.util.function.BiConsumer<AnAction, Component> launcher =
            (action, source) -> com.johnnyblabs.openspec.actions.ActionLauncher.launch(action, source, "WorkflowPanel");

    /**
     * Runs Revise Change... for the panel's change through the action pipeline, so its gating applies. It launches from
     * the button itself, whose data context names the change.
     */
    private void onReviseChange() {
        AnAction action = ActionManager.getInstance().getAction("OpenSpec.ReviseChange");
        if (action != null && activeChangeName != null) {
            launcher.accept(action, reviseIconButton);
        }
    }

    /**
     * Whether the panel's change is hidden, said with the reason: OpenSpec's {@code status} and {@code instructions},
     * which the Apply and Verify workflows run, refuse its name. Continue and Revise get the same check from their actions.
     */
    private boolean refusedAsHidden(String title) {
        if (!ChangeService.isHidden(activeChangeName)) return false;
        OpenSpecNotifier.warn(project, title, ChangeService.hiddenChangeRefused(activeChangeName));
        return true;
    }

    /** Runs Continue for the panel's change through the action, launched from the button whose context names it. */
    private void onContinue() {
        AnAction action = ActionManager.getInstance().getAction("OpenSpec.Continue");
        if (action != null && activeChangeName != null) {
            launcher.accept(action, continueIconButton);
        }
    }

    /** Background work this panel started and hasn't finished, so tests can wait for exactly that instead of a fixed time. */
    private final java.util.concurrent.atomic.AtomicInteger pooledInFlight = new java.util.concurrent.atomic.AtomicInteger();

    /** Runs {@code work} on a pooled thread, counted in {@link #pooledInFlight}. */
    private void onPool(Runnable work) {
        pooledInFlight.incrementAndGet();
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            try {
                work.run();
            } finally {
                pooledInFlight.decrementAndGet();
            }
        });
    }

    /** Clicks Apply, for tests. */
    @org.jetbrains.annotations.TestOnly
    void applyForTest() {
        onApplyTasks();
    }

    /** Clicks Verify, for tests. */
    @org.jetbrains.annotations.TestOnly
    void verifyForTest() {
        onVerify();
    }

    /** Whether no background work this panel started is still running; for tests. */
    @org.jetbrains.annotations.TestOnly
    boolean idleForTest() {
        return pooledInFlight.get() == 0;
    }

    /** The Continue icon button; package-private for tests. */
    JButton continueIconButtonForTest() {
        return continueIconButton;
    }

    /** The Verify icon button; package-private for tests. */
    JButton verifyIconButtonForTest() {
        return verifyIconButton;
    }

    /** The Revise header button; package-private for tests. */
    JButton reviseIconButtonForTest() {
        return reviseIconButton;
    }

    @org.jetbrains.annotations.TestOnly
    void setLauncherForTest(java.util.function.BiConsumer<AnAction, Component> testLauncher) {
        launcher = testLauncher;
    }

    private JButton createIconButton(Icon icon, String tooltip, Runnable action) {
        JButton btn = new JButton(icon);
        configureIconButton(btn, tooltip, action);
        return btn;
    }

    private static void configureIconButton(JButton btn, String tooltip, Runnable action) {
        btn.setToolTipText(tooltip);
        // Icon-only buttons are invisible to screen readers and fragile to locate in headful tests;
        // give each a stable accessible name (the tooltip is a good default label).
        btn.getAccessibleContext().setAccessibleName(tooltip);
        btn.putClientProperty("JButton.buttonType", "borderless");
        btn.setPreferredSize(new Dimension(JBUI.scale(24), JBUI.scale(24)));
        btn.setMaximumSize(new Dimension(JBUI.scale(24), JBUI.scale(24)));
        btn.addActionListener(e -> action.run());
    }

    public void setOnRefreshRequested(Runnable callback) {
        this.onRefreshRequested = callback;
    }

    public void refresh() {
        onPool(() -> {
            ChangeService changeService = project.getService(ChangeService.class);
            List<Change> active = changeService.getActiveChanges();
            String[] names = active.stream().map(Change::getName).toArray(String[]::new);

            if (active.isEmpty()) {
                // The "No changes yet" card shows now, so its hint needs the profile too.
                readProfileState();
                updateChangeSelector(names);
                updatePipelineAndButton(null, null, Set.of(), null, null);
                return;
            }

            String currentSelection = activeChangeName;
            String selected;
            if (currentSelection != null && active.stream().anyMatch(c -> c.getName().equals(currentSelection))) {
                selected = currentSelection;
            } else {
                selected = names[0];
            }

            updateChangeSelector(names);
            refreshForChangeOnPool(selected);
        });
    }

    /**
     * Selects the given change and triggers generation.
     */
    public void selectChangeAndGenerate(String changeName) {
        activeChangeName = changeName;
        refresh();
        ApplicationManager.getApplication().invokeLater(this::onGenerate);
    }

    /**
     * Selects the given change without triggering generation.
     * Used by ProposeAction to auto-focus a newly created change.
     */
    public void selectChange(String changeName) {
        activeChangeName = changeName;
        refresh();
    }

    /**
     * Sets the active change from external sources (e.g., tree selection).
     * Updates the combo box if visible, refreshes the pipeline display.
     */
    public void setActiveChange(String changeName) {
        if (changeName == null || changeName.equals(activeChangeName)) return;
        activeChangeName = changeName;
        if (changeCombo != null && changeCombo.isVisible()) {
            changeCombo.setSelectedItem(changeName);
        }
        refreshForChange(changeName);
    }

    // --- Tool selector ---

    private void populateToolSelector() {
        updatingToolSelector = true;
        toolSelector.removeAllItems();

        AiToolDetectionService detection = project.getService(AiToolDetectionService.class);
        if (detection != null) {
            detection.detect();
            List<String> tools = detection.getDetectedTools();
            for (String tool : tools) {
                AiToolDetectionService.ToolType type = AiToolDetectionService.getToolType(tool);
                String badge = type.badge();
                String label = badge == null ? tool : tool + "  [" + badge + "]";
                toolSelector.addItem(label);
            }
        }

        DirectApiService apiService = project.getService(DirectApiService.class);
        boolean hasApi = apiService != null && apiService.isConfigured();

        if (hasApi) {
            if (toolSelector.getItemCount() > 0) {
                toolSelector.addItem(SEPARATOR_ITEM);
            }
            toolSelector.addItem("Direct API  [API]");
        }

        if (toolSelector.getItemCount() > 0) {
            toolSelector.addItem(SEPARATOR_ITEM);
        }
        toolSelector.addItem("Editor Tab");
        toolSelector.addItem("Clipboard");

        // Show/hide based on whether any real tools are available
        boolean hasTools = (detection != null && detection.hasDetectedTools()) || hasApi;
        noToolsLabel.setVisible(!hasTools && (detection == null || !detection.hasDetectedTools()));

        // Restore saved selection
        restoreToolSelection();
        updatingToolSelector = false;
    }

    private void restoreToolSelection() {
        OpenSpecSettings settings = OpenSpecSettings.getInstance(project);
        String savedTool = settings.getPreferredTool();
        String savedMethod = settings.getPreferredDeliveryMethod();

        // Try to match saved tool name in the selector items
        if (savedTool != null && !savedTool.isBlank()) {
            for (int i = 0; i < toolSelector.getItemCount(); i++) {
                String item = toolSelector.getItemAt(i);
                if (item.startsWith(savedTool)) {
                    toolSelector.setSelectedIndex(i);
                    return;
                }
            }
        }

        // Try to match by delivery method
        if (savedMethod != null && !savedMethod.isBlank()) {
            String match = switch (savedMethod) {
                case "DIRECT_API" -> "Direct API";
                case "EDITOR_TAB" -> "Editor Tab";
                case "CLIPBOARD" -> "Clipboard";
                default -> null;
            };
            if (match != null) {
                for (int i = 0; i < toolSelector.getItemCount(); i++) {
                    String item = toolSelector.getItemAt(i);
                    if (item.startsWith(match)) {
                        toolSelector.setSelectedIndex(i);
                        return;
                    }
                }
            }
        }

        // Default: first non-separator item
        if (toolSelector.getItemCount() > 0) {
            toolSelector.setSelectedIndex(0);
        }
    }

    private void onToolSelectionChanged() {
        if (updatingToolSelector) return;
        String selected = (String) toolSelector.getSelectedItem();
        if (selected == null || selected.equals(SEPARATOR_ITEM)) return;

        // Save preference
        OpenSpecSettings settings = OpenSpecSettings.getInstance(project);
        ToolSelection ts = parseToolSelection(selected);
        settings.setPreferredTool(ts.toolName);
        settings.setPreferredDeliveryMethod(ts.mode.name());

        // The model selector is Direct-API-only, so its visibility follows the delivery mode.
        updateModelSelectorVisibility();
        // Update status strip delivery mode
        updateDeliveryModeLabel();
    }

    private record ToolSelection(String toolName, DeliveryMode mode) {}

    private ToolSelection parseToolSelection(String selectorItem) {
        if (selectorItem == null || selectorItem.equals(SEPARATOR_ITEM)) {
            return new ToolSelection("", DeliveryMode.CLIPBOARD);
        }
        if (selectorItem.startsWith("Direct API")) {
            return new ToolSelection("", DeliveryMode.DIRECT_API);
        }
        if (selectorItem.equals("Editor Tab")) {
            return new ToolSelection("", DeliveryMode.EDITOR_TAB);
        }
        if (selectorItem.equals("Clipboard")) {
            return new ToolSelection("", DeliveryMode.CLIPBOARD);
        }
        // Tool with type label, e.g. "Claude Code  [CLI]"
        String toolName = selectorItem.replaceAll("\\s+\\[(?:CLI|IDE)]$", "").trim();
        return new ToolSelection(toolName, DeliveryMode.CLIPBOARD);
    }

    /** Overrides the selected delivery mode in tests, whose tool selector has no Direct API item. */
    private @Nullable DeliveryMode deliveryModeForTest;

    void setDeliveryModeForTest(@Nullable DeliveryMode mode) {
        this.deliveryModeForTest = mode;
    }

    /** The last editor-tab prompt, for tests. */
    private volatile @Nullable com.intellij.testFramework.LightVirtualFile lastEditorTabPrompt;

    @Nullable com.intellij.testFramework.LightVirtualFile lastEditorTabPromptForTest() {
        return lastEditorTabPrompt;
    }

    @Nullable String lastPromptForTest() {
        return lastPrompt;
    }

    /** Clicks Generate for the next ready artifact, for tests. */
    void generateNextForTest() {
        onGenerate();
    }

    private DeliveryMode getSelectedDeliveryMode() {
        if (deliveryModeForTest != null) return deliveryModeForTest;
        String selected = (String) toolSelector.getSelectedItem();
        return parseToolSelection(selected).mode;
    }

    /** Overrides the selected tool in tests, whose selector lists only the tools detected in the test project. */
    private @Nullable String toolNameForTest;

    @org.jetbrains.annotations.TestOnly
    void setToolNameForTest(@Nullable String toolName) {
        this.toolNameForTest = toolName;
    }

    private String getSelectedToolName() {
        if (toolNameForTest != null) return toolNameForTest;
        String selected = (String) toolSelector.getSelectedItem();
        return parseToolSelection(selected).toolName;
    }

    /**
     * The status-strip fragment for the current delivery mode, including the model when Direct API is
     * active (e.g. {@code " \u00B7 gemini-3.5-flash \u00B7 Direct API"}). Pure + static so it is unit-testable as
     * production code \u2014 not a test-local reimplementation.
     */
    static String deliveryModeStatusText(DeliveryMode mode, String toolName, String model) {
        String label = switch (mode) {
            case DIRECT_API -> "Direct API";
            case EDITOR_TAB -> "Editor Tab";
            case CLIPBOARD -> (toolName == null || toolName.isBlank()) ? "Clipboard" : "Clipboard: " + toolName;
        };
        // Model is meaningful only for Direct API; show it before the mode when present.
        if (mode == DeliveryMode.DIRECT_API && model != null && !model.isBlank()) {
            return " \u00B7 " + model + " \u00B7 " + label;
        }
        return " \u00B7 " + label;
    }

    private void updateDeliveryModeLabel() {
        deliveryModeStatusLabel.setText(
                deliveryModeStatusText(getSelectedDeliveryMode(), getSelectedToolName(), getSelectedModel()));
    }

    // --- Model selector (Direct-API-only; mirrors the tool/delivery selector) ---

    private String getSelectedModel() {
        Object selected = modelSelector.getSelectedItem();
        return selected != null ? selected.toString().trim() : "";
    }

    private void onModelSelectionChanged() {
        if (updatingModelSelector) return;
        // The model persists to the same setting operations resolve through (DirectApiService.getModel),
        // so no operation signature changes \u2014 the selection here is what generate/FF/Continue/Explore use.
        OpenSpecSettings.getInstance(project).setAiModel(getSelectedModel());
        updateDeliveryModeLabel();
    }

    private void updateModelSelectorVisibility() {
        DirectApiService apiService = project.getService(DirectApiService.class);
        boolean directApi = getSelectedDeliveryMode() == DeliveryMode.DIRECT_API
                && apiService != null && apiService.isConfigured();
        modelSelector.setVisible(directApi);
        modelSelector.setEnabled(directApi);
    }

    /**
     * Re-evaluates the delivery options + model selector after a runtime AI-config change (Settings
     * applied / Setup Wizard finished), delivered via {@link com.johnnyblabs.openspec.ai.AiConfigListener}.
     * Rebuilds the delivery selector so a newly configured Direct API provider is offered immediately
     * (or a removed one withdrawn); {@link #restoreToolSelection()} preserves the user's persisted
     * delivery/tool choice, so this never hijacks their current selection. EDT-only (mutates combos) —
     * the message-bus subscriber routes it through invokeLater.
     */
    public void refreshDeliveryOptions() {
        populateToolSelector();
        DirectApiService apiService = project.getService(DirectApiService.class);
        lastHasApi = apiService != null && apiService.isConfigured();
        populateModelSelector();
        updateModelSelectorVisibility();
        updateDeliveryModeLabel();
    }

    /**
     * Fills the model selector: an immediate, no-network fill from the per-session discovered cache
     * (warm) or the static default list (cold), always preserving the current selection via
     * {@link AiModelOptions#resolve}; then, when Direct API is configured and the cache is cold, a single
     * off-EDT list-models fetch that repopulates on the EDT.
     */
    private void populateModelSelector() {
        OpenSpecSettings settings = OpenSpecSettings.getInstance(project);
        AiProvider provider = AiProvider.fromString(settings.getAiProvider());
        String current = settings.getAiModel();

        DirectApiService apiService = project.getService(DirectApiService.class);
        boolean configured = apiService != null && apiService.isConfigured();

        // Immediate fill from the session cache (warm) or the static fallback (cold). No network.
        List<String> cached = apiService != null ? apiService.getDiscoveredModels(provider) : null;
        boolean warm = cached != null && !cached.isEmpty();
        applyModelSelectorOptions(AiModelOptions.resolve(cached, warm, provider.getModels(), current));

        // Cold + Direct API configured + not already attempted this session: fetch the live list off the
        // EDT, then repopulate on the EDT. modelFetchTriggered.add(...) returns true only the first time,
        // so a failed/empty fetch (which never warms the cache) is not retried on every refresh.
        if (configured && !warm && provider != AiProvider.NONE && modelFetchTriggered.add(provider)) {
            com.intellij.openapi.application.ModalityState modality =
                    com.intellij.openapi.application.ModalityState.stateForComponent(this);
            onPool(() -> {
                String key = AiCredentialStore.getApiKey(provider);
                com.johnnyblabs.openspec.ai.ProviderRequestSettings requestSettings =
                        com.johnnyblabs.openspec.ai.ProviderRequestSettings.from(settings);
                List<String> fetched = null;
                boolean ok = false;
                try {
                    fetched = apiService.listModels(provider, key, requestSettings);
                    ok = true;
                } catch (Exception ignored) {
                    // Fetch failed \u2014 keep the static fill already shown.
                }
                List<String> result = fetched;
                boolean fetchOk = ok;
                ApplicationManager.getApplication().invokeLater(() -> {
                    OpenSpecSettings s = OpenSpecSettings.getInstance(project);
                    // Guard against a provider switch while the fetch was in flight.
                    if (AiProvider.fromString(s.getAiProvider()) == provider) {
                        applyModelSelectorOptions(
                                AiModelOptions.resolve(result, fetchOk, provider.getModels(), s.getAiModel()));
                    }
                }, modality);
            });
        }
    }

    private void applyModelSelectorOptions(AiModelOptions.Resolution resolution) {
        updatingModelSelector = true;
        try {
            modelSelector.removeAllItems();
            for (String model : resolution.options()) {
                modelSelector.addItem(model);
            }
            modelSelector.setSelectedItem(resolution.selection());
        } finally {
            updatingModelSelector = false;
        }
    }

    // --- Change selector ---

    private void updateChangeSelector(String[] names) {
        ApplicationManager.getApplication().invokeLater(() -> {
            if (names.length == 0) {
                singleChangeLabel.setText("No active change");
                ((CardLayout) changeSelectorPanel.getLayout()).show(changeSelectorPanel, "label");
                return;
            }

            if (names.length == 1) {
                singleChangeLabel.setText(names[0]);
                singleChangeLabel.setFont(singleChangeLabel.getFont().deriveFont(Font.BOLD));
                ((CardLayout) changeSelectorPanel.getLayout()).show(changeSelectorPanel, "label");
                activeChangeName = names[0];
            } else {
                updatingCombo = true;
                changeCombo.removeAllItems();
                for (String name : names) {
                    changeCombo.addItem(name);
                }
                if (activeChangeName != null) {
                    changeCombo.setSelectedItem(activeChangeName);
                }
                updatingCombo = false;
                ((CardLayout) changeSelectorPanel.getLayout()).show(changeSelectorPanel, "combo");
            }
        });
    }

    // --- Pipeline ---

    private void refreshForChange(String changeName) {
        onPool(() -> refreshForChangeOnPool(changeName));
    }

    private void refreshForChangeOnPool(String changeName) {
        ArtifactOrchestrationService orchestration = project.getService(ArtifactOrchestrationService.class);
        ChangeArtifactDag dag = orchestration.getArtifactStatus(changeName);
        // Resolve the schema/version context off-EDT so workflow surfaces adapt to the
        // active mode (actionContext.mode) instead of assuming a spec-driven layout.
        // Snapshot it (like dag) and pass it through, so overlapping refreshes can't
        // desync the rendered pipeline from the mode label.
        WorkflowSchemaContextService contextService = project.getService(WorkflowSchemaContextService.class);
        WorkflowSchemaContext ctx = contextService != null ? contextService.getContext(changeName) : null;
        // Done files that still look like templates: a hint on their chips only (the CLI's status stands).
        Set<String> hints = orchestration.templateLookingArtifacts(changeName, dag);
        String statusError = dag == null ? orchestration.statusError(changeName) : null;
        readProfileState();
        updatePipelineAndButton(dag, ctx, hints, changeName, statusError);
    }

    /**
     * Reads what the profile offers: Continue, and the workflows beyond core for the empty card's hint. The profile
     * service may run the CLI on first use, so call it off the EDT; the EDT applies the values after its invokeLater.
     */
    private void readProfileState() {
        com.johnnyblabs.openspec.services.WorkflowProfileService profile =
                project.getService(com.johnnyblabs.openspec.services.WorkflowProfileService.class);
        continueOffered = profile != null && profile.isWorkflowEnabled("continue");
        workflowsBeyondCore = profile != null ? profile.workflowsBeyondCore() : Set.of();
    }

    /**
     * Reflects a non-default workflow mode (e.g. {@code workspace-planning}) in the status
     * strip. For the default spec-driven repo-local case the label stays hidden, so existing
     * behavior is unchanged. Reads the snapshotted context, not the on-disk layout.
     */
    private void updateSchemaModeLabel(WorkflowSchemaContext ctx) {
        if (ctx != null && ctx.isNonDefaultMode()) {
            schemaModeStatusLabel.setText(" · mode: " + ctx.mode());
            schemaModeStatusLabel.setToolTipText("OpenSpec mode: " + ctx.mode()
                    + " (schema: " + ctx.schemaName() + ")");
            schemaModeStatusLabel.setVisible(true);
        } else {
            schemaModeStatusLabel.setVisible(false);
        }
    }

    private void updatePipelineAndButton(ChangeArtifactDag dag, WorkflowSchemaContext ctx, Set<String> hints,
                                         @Nullable String changeName, @Nullable String statusError) {
        ApplicationManager.getApplication().invokeLater(() -> {
            templateHintIds = hints;
            pipelinePanel.removeAll();
            applyMoreWorkflowsHint(moreWorkflowsLabel, workflowsBeyondCore);

            // Mid-session API-config transition: populateToolSelector() runs only in the constructor,
            // so a key added (or removed) in Settings / the Setup Wizard after this panel was built
            // never adds (or withdraws) the "Direct API" delivery item — and thus its model selector —
            // until the panel is reconstructed. Re-run it here only on an actual transition, so the
            // one-time detect()/rebuild cost is not paid on every DAG refresh. Runs on the EDT (this
            // invokeLater body) and isConfigured() is an EDT-safe cached read.
            DirectApiService apiForSelector = project.getService(DirectApiService.class);
            boolean hasApiNow = apiForSelector != null && apiForSelector.isConfigured();
            if (hasApiNow != lastHasApi) {
                populateToolSelector();
                lastHasApi = hasApiNow;
            }

            if (dag == null) {
                // A change the CLI rejected stays selected, so the next refresh asks about it again instead of
                // moving to the first change; with no status at all there is no selection to keep.
                activeChangeName = statusError != null ? changeName : null;
                allArtifactsComplete = false;
                applyReady = false;
                nextArtifactId = null;
                hasTasksRemaining = false;
                hasDeltaSpecs = false;
                updateIconBarState();
                schemaModeStatusLabel.setVisible(false);
                if (changeName != null && statusError != null) {
                    showStatusError(changeName, statusError);
                } else {
                    contentCardLayout.show(contentCards, CARD_NO_CHANGES);
                }
                return;
            }

            activeChangeName = dag.getChangeName();
            contentCardLayout.show(contentCards, CARD_PIPELINE);

            // Build interactive pipeline chips
            List<ArtifactInfo> artifacts = dag.getArtifacts();
            for (int i = 0; i < artifacts.size(); i++) {
                ArtifactInfo a = artifacts.get(i);
                pipelinePanel.add(createPipelineChip(a));
                if (i < artifacts.size() - 1) {
                    JBLabel arrow = new JBLabel("\u2192");
                    arrow.setForeground(JBColor.GRAY);
                    pipelinePanel.add(arrow);
                }
            }
            pipelinePanel.revalidate();
            pipelinePanel.repaint();

            // Determine next artifact
            List<ArtifactInfo> ready = dag.getReadyArtifacts();
            nextArtifactId = ready.isEmpty() ? null : ready.getFirst().id();

            allArtifactsComplete = dag.isComplete();
            applyReady = dag.isApplyReady();

            if (allArtifactsComplete) {
                showApplyState(dag);
            } else {
                hasTasksRemaining = false;
                taskProgressStatusLabel.setVisible(false);
            }

            // Update icon bar and status strip
            updateIconBarState();
            checkDeltaSpecs();
            populateModelSelector();
            updateModelSelectorVisibility();
            updateDeliveryModeLabel();
            updateSchemaModeLabel(ctx);

            if (allArtifactsComplete) {
                runChangeValidation();
            }
        });
    }

    private void updateIconBarState() {
        // Revise works on any active change: with no request, the agent reviews whatever artifacts exist.
        reviseIconButton.setEnabled(activeChangeName != null);
        continueIconButton.setVisible(continueOffered);
        continueIconButton.setEnabled(continueEnabled(activeChangeName, nextArtifactId));
        applyIconButton.setEnabled(applyReady);
        verifyIconButton.setEnabled(allArtifactsComplete);
        syncSpecsIconButton.setEnabled(hasDeltaSpecs);
        archiveIconButton.setEnabled(archiveEnabled(allArtifactsComplete));

        // Update change-name badge
        iconBarChangeLabel.setText(activeChangeName != null ? activeChangeName : "");

        // Contextual tooltips with change name and disabled reasons
        if (activeChangeName != null) {
            continueIconButton.setToolTipText(continueTooltip(activeChangeName, nextArtifactId, allArtifactsComplete));
            applyIconButton.setToolTipText(applyReady
                    ? "Apply: " + activeChangeName
                    : "Apply (finish the artifacts it needs first)");
            verifyIconButton.setToolTipText(verifyTooltip(activeChangeName, allArtifactsComplete));
            syncSpecsIconButton.setToolTipText(hasDeltaSpecs
                    ? "Sync Specs: " + activeChangeName
                    : "Sync Specs (no delta specs)");
            archiveIconButton.setToolTipText(!allArtifactsComplete
                    ? "Archive (complete all artifacts first)"
                    : hasTasksRemaining
                            ? "Archive: " + activeChangeName + " (tasks remain; Verify comes first)"
                            : "Archive: " + activeChangeName);
        }
    }

    private void checkDeltaSpecs() {
        if (activeChangeName == null) {
            hasDeltaSpecs = false;
            return;
        }
        String changeName = activeChangeName;
        onPool(() -> {
            com.johnnyblabs.openspec.services.SpecSyncService syncService =
                    project.getService(com.johnnyblabs.openspec.services.SpecSyncService.class);
            hasDeltaSpecs = syncService.hasDeltaSpecs(changeName);
        });
    }

    /**
     * Ids of done artifacts whose file still looks like an unfilled template, for the current change. Read by every
     * chip render (including the re-render while an artifact generates), so the hint can't drop out mid-run.
     */
    private Set<String> templateHintIds = Set.of();

    static final String TEMPLATE_HINT_SUFFIX = " \u00B7 template";

    /** The chip's label: the artifact id, marked when a done file still looks like a template. */
    static String chipName(ArtifactInfo artifact, boolean templateLooking) {
        return artifact.status() == ArtifactStatus.DONE && templateLooking ? artifact.id() + TEMPLATE_HINT_SUFFIX : artifact.id();
    }

    /** The DONE chip's tooltip; a template-looking file says so and points at Regenerate. */
    static String doneChipTooltip(boolean templateLooking) {
        return templateLooking
                ? "<html>Click to open \u00B7 Right-click for options<br>"
                        + "Looks like an unfilled template \u00B7 Right-click \u2192 Regenerate to replace it</html>"
                : "Click to open \u00B7 Right-click for options";
    }

    @org.jetbrains.annotations.TestOnly
    String activeChangeForTest() {
        return activeChangeName;
    }

    @org.jetbrains.annotations.TestOnly
    Set<String> templateHintIdsForTest() {
        return templateHintIds;
    }

    private JPanel createPipelineChip(ArtifactInfo artifact) {
        boolean templateLooking = artifact.status() == ArtifactStatus.DONE && templateHintIds.contains(artifact.id());
        JPanel chip = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 1));
        chip.setOpaque(true);

        Color color;
        switch (artifact.status()) {
            case DONE -> {
                color = COLOR_DONE;
                chip.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                chip.setBackground(COLOR_CHIP_BG_TRANSPARENT);
                chip.setBorder(JBUI.Borders.empty(1));
            }
            case READY -> {
                color = COLOR_READY;
                chip.setBackground(COLOR_READY_BG);
                chip.setBorder(BorderFactory.createLineBorder(COLOR_READY, 1, true));
            }
            case GENERATING -> {
                color = COLOR_GENERATING;
                chip.setBackground(COLOR_READY_BG);
                boolean bright = (pulseTimer != null && System.currentTimeMillis() % 1200 < 600);
                Color borderColor = bright ? COLOR_GENERATING_BORDER_BRIGHT : COLOR_GENERATING_BORDER_DIM;
                chip.setBorder(BorderFactory.createLineBorder(borderColor, 2, true));
            }
            case ERROR -> {
                color = COLOR_ERROR;
                chip.setBackground(COLOR_ERROR_BG);
                chip.setBorder(BorderFactory.createLineBorder(COLOR_ERROR, 2, true));
            }
            default -> {
                color = COLOR_BLOCKED;
                chip.setBackground(COLOR_CHIP_BG_TRANSPARENT);
                chip.setBorder(JBUI.Borders.empty(1));
            }
        }

        // Icon
        JBLabel iconLabel;
        if (artifact.status() == ArtifactStatus.GENERATING) {
            iconLabel = new JBLabel(getSpinnerIcon());
        } else if (artifact.status() == ArtifactStatus.ERROR) {
            iconLabel = new JBLabel(AllIcons.General.Error);
        } else if (artifact.status() == ArtifactStatus.DONE) {
            iconLabel = new JBLabel(AllIcons.Actions.Checked);
        } else {
            String iconText = artifact.status() == ArtifactStatus.READY ? "\u25CF" : "\u25CB";
            iconLabel = new JBLabel(iconText);
            iconLabel.setForeground(color);
            iconLabel.setFont(iconLabel.getFont().deriveFont(12f));
        }

        JBLabel nameLabel = new JBLabel(chipName(artifact, templateLooking));
        // A template-looking done file keeps its check mark (the CLI says done) but reads as secondary text.
        nameLabel.setForeground(templateLooking ? JBUI.CurrentTheme.ContextHelp.FOREGROUND : color);
        nameLabel.setFont(nameLabel.getFont().deriveFont(Font.PLAIN, 12f));

        chip.add(iconLabel);
        chip.add(nameLabel);

        // State-aware tooltips
        switch (artifact.status()) {
            case READY -> chip.setToolTipText("Click to generate \u00B7 Right-click for options");
            case DONE -> chip.setToolTipText(doneChipTooltip(templateLooking));
            case GENERATING -> chip.setToolTipText("Generating...");
            case BLOCKED -> {
                String desc = ARTIFACT_DESCRIPTIONS.getOrDefault(artifact.id(), artifact.id());
                String deps = artifact.missingDeps() != null && !artifact.missingDeps().isEmpty()
                        ? "Waiting on: " + String.join(", ", artifact.missingDeps())
                        : desc;
                chip.setToolTipText(deps);
            }
            default -> chip.setToolTipText(ARTIFACT_DESCRIPTIONS.getOrDefault(artifact.id(), artifact.id()));
        }

        if (templateLooking) {
            chip.getAccessibleContext().setAccessibleDescription(
                    "Looks like an unfilled template. Right-click, then Regenerate, to replace it.");
        }

        // Cursors
        if (artifact.status() == ArtifactStatus.READY || artifact.status() == ArtifactStatus.DONE) {
            chip.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        // Hover effect for READY chips
        if (artifact.status() == ArtifactStatus.READY) {
            Color normalBg = COLOR_READY_BG;
            Color hoverBg = new JBColor(new Color(200, 220, 255), new Color(45, 60, 90));
            chip.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    chip.setBackground(hoverBg);
                }
                @Override
                public void mouseExited(MouseEvent e) {
                    chip.setBackground(normalBg);
                }
            });
        }

        // Click and context menu handlers
        chip.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    switch (artifact.status()) {
                        case READY -> {
                            nextArtifactId = artifact.id();
                            lastClickedChip = chip;
                            onGenerate();
                        }
                        case DONE -> openArtifactFile(artifact);
                        default -> { /* BLOCKED, GENERATING: no click action */ }
                    }
                }
            }
            @Override
            public void mousePressed(MouseEvent e) {
                if (e.isPopupTrigger()) showChipContextMenu(e, artifact);
            }
            @Override
            public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) showChipContextMenu(e, artifact);
            }
        });

        return chip;
    }

    private void openArtifactFile(ArtifactInfo artifact) {
        if (activeChangeName == null || artifact.outputPath() == null) return;
        String basePath = project.getBasePath();
        if (basePath == null) return;

        String outputPath = artifact.outputPath();
        if (outputPath.contains("*")) {
            outputPath = "";
        }
        String filePath = com.johnnyblabs.openspec.util.OpenSpecFileUtil.openspecPath(project) + "/changes/" + activeChangeName + "/" + outputPath;
        VirtualFile file = LocalFileSystem.getInstance().refreshAndFindFileByPath(filePath);
        if (file != null) {
            new OpenFileDescriptor(project, file).navigate(true);
        }
    }

    private void showChipContextMenu(MouseEvent e, ArtifactInfo artifact) {
        JPopupMenu menu = chipContextMenu(artifact, (Component) e.getSource());
        if (menu != null) menu.show(e.getComponent(), e.getX(), e.getY());
    }

    /** The chip's right-click menu, or null when its state has none. */
    @Nullable JPopupMenu chipContextMenu(ArtifactInfo artifact, Component chip) {
        JPopupMenu menu = new JPopupMenu();

        switch (artifact.status()) {
            case DONE -> {
                JMenuItem openItem = new JMenuItem("Open file");
                openItem.addActionListener(ev -> openArtifactFile(artifact));
                menu.add(openItem);

                JMenuItem regenItem = new JMenuItem("Regenerate");
                regenItem.addActionListener(ev -> {
                    lastClickedChip = chip;
                    onRegenerateArtifact(artifact);
                });
                menu.add(regenItem);

                JMenuItem copyPromptItem = new JMenuItem("Copy prompt");
                copyPromptItem.addActionListener(ev -> onCopyPromptForArtifact(artifact));
                menu.add(copyPromptItem);

                VirtualFile historyTarget = localHistoryTarget(artifact);
                AnAction showHistory = showHistoryAction.get();
                if (historyTarget != null && showHistory != null) {
                    JMenuItem historyItem = new JMenuItem(SHOW_LOCAL_HISTORY_LABEL);
                    historyItem.addActionListener(ev ->
                            launcher.accept(showHistory, new LocalHistorySource(project, historyTarget)));
                    menu.add(historyItem);
                }

                List<DiffVsCurrentSpec.Entry> diffs = DiffVsCurrentSpec.entries(
                        artifact, activeChangeDirPath(), activeDeltaSpecNames());
                if (!diffs.isEmpty()) {
                    menu.addSeparator();
                    JMenu diffMenu = new JMenu(DiffVsCurrentSpec.LABEL);
                    for (DiffVsCurrentSpec.Entry entry : diffs) {
                        JMenuItem item = new JMenuItem(entry.capability());
                        item.setToolTipText(DiffVsCurrentSpec.tooltip(entry.capability()));
                        item.addActionListener(ev -> openDiff(entry, chip));
                        diffMenu.add(item);
                    }
                    menu.add(diffMenu);
                }
            }
            case READY -> {
                JMenuItem genItem = new JMenuItem("Generate");
                genItem.addActionListener(ev -> {
                    nextArtifactId = artifact.id();
                    lastClickedChip = chip;
                    onGenerate();
                });
                menu.add(genItem);

                // Generate All Remaining
                if (getSelectedDeliveryMode() == DeliveryMode.DIRECT_API && countReadyArtifacts() >= 2) {
                    JMenuItem genAllItem = new JMenuItem("Generate All Remaining");
                    genAllItem.addActionListener(ev -> onGenerateAll());
                    menu.add(genAllItem);
                }

                JMenuItem copyPromptItem = new JMenuItem("Copy prompt");
                copyPromptItem.addActionListener(ev -> onCopyPromptForArtifact(artifact));
                menu.add(copyPromptItem);
            }
            case GENERATING -> {
                JMenuItem cancelItem = new JMenuItem("Cancel");
                cancelItem.addActionListener(ev -> onCancelGeneration(artifact.id()));
                menu.add(cancelItem);
            }
            default -> {
                return null;
            }
        }

        return menu;
    }

    // --- Show Local History ---

    static final String SHOW_LOCAL_HISTORY_LABEL = "Show Local History";
    /** The IDE's own Local History view. There is no public API to open it, so it is run by its action id. */
    static final String SHOW_LOCAL_HISTORY_ACTION_ID = "LocalHistory.ShowHistory";

    private java.util.function.Supplier<@Nullable AnAction> showHistoryAction =
            () -> ActionManager.getInstance().getAction(SHOW_LOCAL_HISTORY_ACTION_ID);

    @org.jetbrains.annotations.TestOnly
    void setShowHistoryActionForTest(java.util.function.Supplier<@Nullable AnAction> action) {
        this.showHistoryAction = action;
    }

    /**
     * What "Show Local History" opens for a done artifact: its file, or for a multi-file artifact (a glob output path,
     * like {@code specs/**}/{@code *.md}) the folder the glob starts in. Null when it doesn't exist or Local History doesn't
     * track it.
     */
    private @Nullable VirtualFile localHistoryTarget(ArtifactInfo artifact) {
        String changeDir = activeChangeDirPath();
        String relative = historyRelativePath(artifact.outputPath());
        if (changeDir == null || relative == null) return null;
        // A plain find: this runs on the EDT each time the menu opens, and a done artifact is already in the VFS.
        VirtualFile target = LocalFileSystem.getInstance().findFileByPath(changeDir + "/" + relative);
        return ArtifactLocalHistory.isTracked(target) ? target : null;
    }

    /** The output path itself, or the folder before a glob's first wildcard; null when there is nothing to name. */
    static @Nullable String historyRelativePath(@Nullable String outputPath) {
        if (outputPath == null || outputPath.isBlank()) return null;
        int star = outputPath.indexOf('*');
        if (star < 0) return outputPath;
        String folder = outputPath.substring(0, star);
        while (folder.endsWith("/")) folder = folder.substring(0, folder.length() - 1);
        return folder.isEmpty() ? null : folder;
    }

    /**
     * The data context the Local History view reads: the project and the one file or folder to show. On 2024.2 the
     * view reads only the VCS file list, so that is set too, by its key name ({@code VCS_VIRTUAL_FILES} on 2024.2
     * through 2026.2), which needs no dependency on the VCS module.
     */
    static final class LocalHistorySource extends JComponent implements com.intellij.openapi.actionSystem.UiDataProvider {
        static final com.intellij.openapi.actionSystem.DataKey<Iterable<VirtualFile>> VCS_VIRTUAL_FILES =
                com.intellij.openapi.actionSystem.DataKey.create("VCS_VIRTUAL_FILES");

        private final Project project;
        private final VirtualFile target;

        LocalHistorySource(Project project, VirtualFile target) {
            this.project = project;
            this.target = target;
        }

        VirtualFile target() {
            return target;
        }

        @Override
        public void uiDataSnapshot(@NotNull com.intellij.openapi.actionSystem.DataSink sink) {
            sink.set(com.intellij.openapi.actionSystem.CommonDataKeys.PROJECT, project);
            sink.set(com.intellij.openapi.actionSystem.CommonDataKeys.VIRTUAL_FILE, target);
            sink.set(com.intellij.openapi.actionSystem.CommonDataKeys.VIRTUAL_FILE_ARRAY, new VirtualFile[] {target});
            sink.set(VCS_VIRTUAL_FILES, List.of(target));
        }
    }

    // --- Diff vs current spec ---

    /** The active change as ChangeService lists it, or null when there is none. */
    private @Nullable Change activeChange() {
        if (activeChangeName == null) return null;
        for (Change change : project.getService(ChangeService.class).getActiveChanges()) {
            if (activeChangeName.equals(change.getName())) return change;
        }
        return null;
    }

    /** The active change's directory, or null when there is none. */
    private @Nullable String activeChangeDirPath() {
        Change change = activeChange();
        return change == null ? null : change.getPath();
    }

    /** The active change's capabilities with a delta spec, read when asked so they reflect the files on disk. */
    private List<String> activeDeltaSpecNames() {
        Change change = activeChange();
        return change == null ? List.of() : project.getService(ChangeService.class).getDeltaSpecNames(change);
    }

    /** Opens one capability's diff against the current main spec, as Preview Diff does, launched from {@code source}. */
    private void openDiff(DiffVsCurrentSpec.Entry entry, Component source) {
        launcher.accept(new com.johnnyblabs.openspec.actions.DeltaSpecDiffAction(entry.deltaSpecPath()), source);
    }

    /**
     * The popover link after generating specs: opens the diff of the only capability, or asks which one when there are
     * several. The capabilities are read on click, so they are the files just written.
     */
    void openDiffVsCurrentSpec(Component source) {
        List<DiffVsCurrentSpec.Entry> entries = DiffVsCurrentSpec.entries(activeChangeDirPath(), activeDeltaSpecNames());
        if (entries.size() == 1) {
            openDiff(entries.getFirst(), source);
        } else if (entries.size() > 1) {
            diffChooser.accept(entries, entry -> openDiff(entry, source));
        }
    }

    /** Asks which capability's diff to open; replaced in tests, which can't show a popup. */
    private java.util.function.BiConsumer<List<DiffVsCurrentSpec.Entry>, java.util.function.Consumer<DiffVsCurrentSpec.Entry>>
            diffChooser = (entries, open) -> JBPopupFactory.getInstance()
                    .createPopupChooserBuilder(entries.stream().map(DiffVsCurrentSpec.Entry::capability).toList())
                    .setTitle(DiffVsCurrentSpec.LABEL)
                    .setItemChosenCallback(capability -> entries.stream()
                            .filter(entry -> entry.capability().equals(capability))
                            .findFirst().ifPresent(open))
                    .createPopup()
                    .showInFocusCenter();

    void setDiffChooserForTest(java.util.function.BiConsumer<List<DiffVsCurrentSpec.Entry>,
            java.util.function.Consumer<DiffVsCurrentSpec.Entry>> chooser) {
        this.diffChooser = chooser;
    }

    /** The extra popover link after a Direct API generation: "Diff vs current spec" for specs, none otherwise. */
    @Nullable GuidanceLink directApiGuidanceLink(@Nullable String outputPath, Component anchor) {
        if (!DiffVsCurrentSpec.isSpecsOutput(outputPath)) return null;
        return new GuidanceLink(DiffVsCurrentSpec.LABEL, () -> openDiffVsCurrentSpec(anchor));
    }

    /** A link a guidance popover offers besides "Copy again". */
    record GuidanceLink(String text, Runnable action) {
    }

    private void onRegenerateArtifact(ArtifactInfo artifact) {
        if (activeChangeName == null) return;

        ArtifactOrchestrationService orchestration = project.getService(ArtifactOrchestrationService.class);
        List<String> downstream = orchestration.getCompletedDownstream(activeChangeName, artifact.id());

        // One dialog: an optional one-off note, plus the downstream warning when there is one.
        String note = regenerateDialog.apply(new RegenerateRequest(artifact.id(), downstream));
        if (note == null) return;

        nextArtifactId = artifact.id();
        executeGeneration(getSelectedDeliveryMode(), note, true);
    }

    /** What the Regenerate dialog is asked: the artifact, and the completed artifacts that depend on it. */
    record RegenerateRequest(String artifactId, List<String> downstream) {
    }

    /**
     * Asks for the regeneration note: the note (possibly empty) to regenerate, or null to cancel. Replaced in tests,
     * which can't show a dialog.
     */
    private java.util.function.Function<RegenerateRequest, @Nullable String> regenerateDialog = this::askRegenerateNote;

    private @Nullable String askRegenerateNote(RegenerateRequest request) {
        com.johnnyblabs.openspec.dialogs.RegenerateArtifactDialog dialog =
                new com.johnnyblabs.openspec.dialogs.RegenerateArtifactDialog(project, request.artifactId(),
                        request.downstream());
        return dialog.outcome(dialog.showAndGet());
    }

    void setRegenerateDialogForTest(java.util.function.Function<RegenerateRequest, @Nullable String> dialog) {
        this.regenerateDialog = dialog;
    }

    /** Reviews a Direct API regeneration before it writes; replaced in tests, which can't show a dialog. */
    private ArtifactReviewer reviewer = ArtifactReviewer.DIALOG;

    void setReviewerForTest(ArtifactReviewer reviewer) {
        this.reviewer = reviewer;
    }

    private void onCopyPromptForArtifact(ArtifactInfo artifact) {
        if (activeChangeName == null) return;
        nextArtifactId = artifact.id();
        executeGeneration(DeliveryMode.CLIPBOARD);
    }

    private int countReadyArtifacts() {
        int count = 0;
        for (Component comp : pipelinePanel.getComponents()) {
            if (comp instanceof JPanel chipPanel) {
                String tooltip = ((JComponent) chipPanel).getToolTipText();
                if (tooltip != null && tooltip.startsWith("Click to generate")) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * In-flight single-artifact generations, keyed by artifact id, so each chip's Cancel targets its
     * own run. A single shared field would mis-target: right-clicking Generate on two chips in a row
     * (each mutates {@code nextArtifactId}) runs both concurrently, and one indicator would overwrite
     * the other — cancelling chip A would then cancel B. Entries are removed when their run ends.
     */
    private final java.util.Map<String, com.intellij.openapi.progress.ProgressIndicator> activeGenerations =
            new java.util.concurrent.ConcurrentHashMap<>();

    private void onCancelGeneration(String artifactId) {
        // Cancel this artifact's own generation indicator (not the Generate-All flag); the isCanceled()
        // guard in executeGeneration then discards the result — no file written, no success UI.
        com.intellij.openapi.progress.ProgressIndicator ind = activeGenerations.get(artifactId);
        if (ind != null) {
            ind.cancel();
        }
    }

    // --- Apply ---

    /**
     * Selects the given change and triggers apply.
     */
    public void selectChangeAndApply(String changeName) {
        activeChangeName = changeName;
        refresh();
        ApplicationManager.getApplication().invokeLater(this::onApplyTasks);
    }

    private void showApplyState(ChangeArtifactDag dag) {
        String changeName = activeChangeName;
        String changeDir = com.johnnyblabs.openspec.util.OpenSpecFileUtil.openspecPath(project) + "/changes/" + changeName;

        onPool(() -> {
            // The tasks as `instructions apply` counts them: the CLI's progress, or the target release's reading.
            int[] counts = applyCounts(changeName, changeDir);
            if (released) return;
            ApplicationManager.getApplication().invokeLater(() -> {
                if (!released) applyStateToUi(counts);
            }, project.getDisposed());
        });
    }

    /** {@code [complete, total]} as {@code instructions apply} counts them, or null when there's no count. Off the EDT. */
    private int[] applyCounts(String changeName, String changeDir) {
        com.johnnyblabs.openspec.services.TaskProgress.ApplyCounts c =
                com.johnnyblabs.openspec.services.TaskProgress.applyCounts(project, changeName, changeDir);
        return c == null ? null : new int[]{c.complete(), c.total()};
    }

    private void applyStateToUi(int[] counts) {
        if (counts == null) {
            hasTasksRemaining = false;
            taskProgressStatusLabel.setVisible(false);
            updateIconBarState();
            return;
        }

        int complete = counts[0];
        int total = counts[1];
        int remaining = total - complete;

        if (total == 0 || remaining == 0) {
            hasTasksRemaining = false;
            if (total > 0) {
                taskProgressStatusLabel.setText(" \u00B7 " + complete + "/" + total + " tasks");
                taskProgressStatusLabel.setVisible(true);
            } else {
                taskProgressStatusLabel.setVisible(false);
            }
            updateIconBarState();
            return;
        }

        // Tasks remaining
        hasTasksRemaining = true;
        taskProgressStatusLabel.setText(" \u00B7 " + complete + "/" + total + " tasks");
        taskProgressStatusLabel.setVisible(true);
        updateIconBarState();
    }

    private void onApplyTasks() {
        if (activeChangeName == null || refusedAsHidden("Apply")) return;
        String changeName = activeChangeName;
        String changeDir = com.johnnyblabs.openspec.util.OpenSpecFileUtil.openspecPath(project) + "/changes/" + changeName;

        // Capture UI state on EDT before dispatching to background thread
        DeliveryMode mode = getSelectedDeliveryMode();
        String toolName = getSelectedToolName();

        onPool(() -> {
            // Clipboard and editor tab send the short handoff when the selected tool has the apply command or skill,
            // as Explore does; otherwise the full prompt.
            String selectedHandoff = mode == DeliveryMode.DIRECT_API ? null
                    : applyHandoff(project, toolName, changeName);
            // From 2.3 the agent's router forbids substituting another workflow for a missing one, so the plugin's own
            // prompt isn't sent either: say what's missing and how to add it.
            if (selectedHandoff == null && mode != DeliveryMode.DIRECT_API && MissingWorkflow.stops(project)) {
                WorkflowInvocation.Found any = WorkflowInvocation.find(project,
                        WorkflowInvocation.APPLY, WorkflowInvocation.APPLY_SKILL);
                boolean toolPicked = AiToolRegistry.byName(toolName) != null;
                if (any != null && !toolPicked) {
                    // No particular tool is picked: any tool's workflow will do, as menu Apply and Direct API find it.
                    selectedHandoff = WorkflowInvocation.handoff(any.invocation(), WorkflowInvocation.APPLY_SKILL, changeName);
                } else {
                    MissingWorkflow.show(project, "Apply", MissingWorkflow.message("Apply", WorkflowInvocation.APPLY,
                            MissingWorkflow.cause(project, WorkflowInvocation.APPLY, any != null), toolName));
                    return;
                }
            }
            String shortHandoff = selectedHandoff;
            // The full prompt reads the CLI's apply answer once, when Apply runs: its inputs, context files and the
            // files its tasks are marked in.
            com.johnnyblabs.openspec.services.TaskProgress.ApplyAnswer read = shortHandoff != null ? null
                    : com.johnnyblabs.openspec.services.TaskProgress.applyAnswer(project, changeName, changeDir);
            com.johnnyblabs.openspec.services.TaskProgress.ApplyCounts answer = read == null ? null : read.counts();
            // Direct API hands off to any tool's apply workflow, found once here for the stop and the delivery.
            WorkflowInvocation.Found directFound = mode == DeliveryMode.DIRECT_API
                    ? WorkflowInvocation.find(project, WorkflowInvocation.APPLY, WorkflowInvocation.APPLY_SKILL) : null;
            // Without an apply answer, stop where the Apply action stops, before anything is recorded or delivered.
            if (read != null) {
                String stop = com.johnnyblabs.openspec.actions.ApplyGate.panelStop(changeName, read.refusal(), read.error(),
                        read.stateMissing(), read.cliDetected(), directFound != null,
                        java.nio.file.Files.exists(java.nio.file.Path.of(changeDir, "tasks.md")));
                if (stop != null) {
                    OpenSpecNotifier.warn(project, "Apply", stop);
                    return;
                }
            }
            com.johnnyblabs.openspec.util.ApplyContext applyContext = answer == null ? null
                    : com.johnnyblabs.openspec.services.TaskProgress.withTrackedFiles(project, changeDir, answer.context());
            String prompt = shortHandoff != null ? shortHandoff
                    : ApplyPromptBuilder.build(changeName, changeDir, answer == null ? null : answer.inputs(),
                            read.cliDetected(), applyContext);
            // A handoff's agent marks the files the CLI tracks: the panel names those that exist, as the full prompt does.
            List<String> trackedNames = shortHandoff != null ? trackedTaskFiles(changeDir)
                    : ApplyPromptBuilder.trackedNames(applyContext, changeDir);
            String trackedText = trackedNames.isEmpty() ? null : ApplyPromptBuilder.joinedNames(trackedNames);
            // The watcher follows one file: the first tracked one.
            String watchedText = trackedNames.isEmpty() ? null : trackedNames.getFirst();
            boolean untracked = applyContext != null && Boolean.FALSE.equals(applyContext.trackingConfigured());
            // The plugin's own prompt carries no lifecycle actions; the agent's apply workflow does. Say so when the
            // project configures apply actions (or its lifecycle config is invalid).
            String lifecycleLine = com.johnnyblabs.openspec.dialogs.LifecycleNotice.applyGuidanceLine(
                    shortHandoff == null && mode != DeliveryMode.DIRECT_API,
                    () -> com.johnnyblabs.openspec.services.LifecycleGate.applyNotice(project, changeName));

            lastPrompt = prompt;

            switch (mode) {
                case CLIPBOARD -> {
                    String clipboardPrompt = prompt;
                    if (shortHandoff == null && !toolName.isBlank() && AiToolDetectionService.isCliTool(toolName)) {
                        clipboardPrompt = ApplyPromptBuilder.appendSavePathHint(prompt, changeDir, trackedNames);
                    }
                    lastPrompt = clipboardPrompt;
                    // The platform's clipboard: works without a display, where the AWT one throws.
                    com.intellij.openapi.ide.CopyPasteManager.getInstance()
                            .setContents(new StringSelection(clipboardPrompt));
                    ApplicationManager.getApplication().invokeLater(() -> {
                        String toolLabel = toolName.isBlank() ? null : toolName;
                        AiToolDetectionService.ToolGuidance guidance =
                                AiToolDetectionService.getToolGuidance(toolLabel != null ? toolLabel : "your AI tool");
                        String detail = withLine(trackedText == null ? guidance.pasteAction() + "."
                                : guidance.canAutoSave()
                                ? guidance.pasteAction() + " \u2014 watching " + watchedText + " for progress..."
                                : guidance.pasteAction() + ". Save " + trackedText + " when done.", lifecycleLine);
                        showGuidancePopover(archiveIconButton,
                                "\u2713 Implementation prompt copied", detail,
                                () -> {
                                    com.intellij.openapi.ide.CopyPasteManager.getInstance()
                                            .setContents(new StringSelection(lastPrompt));
                                    OpenSpecNotifier.info(project, "Generate", "Prompt re-copied to clipboard");
                                });
                        if (!untracked) startTaskWatcher(changeName, changeDir); // nothing to watch when nothing is tracked
                    });
                }
                case EDITOR_TAB -> ApplicationManager.getApplication().invokeLater(() -> {
                    // An unsaved tab, like Explore and Revise: the prompt is never written to disk.
                    com.intellij.testFramework.LightVirtualFile scratch = new com.intellij.testFramework.LightVirtualFile(
                            "openspec-apply-" + changeName + "-prompt.md", prompt);
                    lastEditorTabPrompt = scratch;
                    new OpenFileDescriptor(project, scratch).navigate(true);
                    showGuidancePopover(archiveIconButton,
                            "\u2713 Opened in editor tab",
                            withLine(trackedText == null ? "Copy the prompt to your AI tool."
                                    : "Copy the prompt to your AI tool, then save " + trackedText + " when done.", lifecycleLine),
                            null);
                    if (!untracked) startTaskWatcher(changeName, changeDir); // nothing to watch when nothing is tracked
                });
                case DIRECT_API -> {
                    // Like Revise and Explore: the agent does the work, so the handoff is copied for the user to paste.
                    WorkflowInvocation.Found found = directFound;
                    if (found == null) {
                        // Any tool's workflow would do here, so the selected tool's setup is never the cause.
                        MissingWorkflow.show(project, "Apply", MissingWorkflow.message("Apply", WorkflowInvocation.APPLY,
                                MissingWorkflow.cause(project, WorkflowInvocation.APPLY, false), toolName));
                        return;
                    }
                    String handoff = WorkflowInvocation.handoff(found.invocation(), WorkflowInvocation.APPLY_SKILL, changeName);
                    ApplicationManager.getApplication().invokeLater(() ->
                            WorkflowHandoffDelivery.deliver(project, "Apply", "openspec-apply-change.md", APPLY_DIRECT_API_NOTE,
                                    found, handoff, DeliveryMode.DIRECT_API));
                }
            }
        });
    }

    /**
     * The short apply handoff for the selected tool when the project has its apply command or skill, else {@code null}.
     * Only that tool is checked, so the handoff names the tool the user pastes into.
     */
    @Nullable
    static String applyHandoff(@Nullable String basePath, @Nullable String toolName, String changeName) {
        return applyHandoff(basePath, toolName, changeName, com.johnnyblabs.openspec.services.HomeSkills.NONE, null, () -> true);
    }

    /**
     * {@link #applyHandoff(String, String, String)} for {@code project}: its machine-wide skills (the cache) and the
     * detected CLI's version, which the tool list is read by. Reads the project: off the EDT.
     */
    @Nullable
    static String applyHandoff(Project project, @Nullable String toolName, String changeName) {
        com.johnnyblabs.openspec.services.AiToolDetectionService tools =
                project.getService(com.johnnyblabs.openspec.services.AiToolDetectionService.class);
        return applyHandoff(project.getBasePath(), toolName, changeName,
                com.johnnyblabs.openspec.services.GlobalSkillsCache.getInstance(project).snapshot(),
                tools == null ? null : tools.detectedCliVersion(), () -> tools != null && tools.projectHasOwnSkills());
    }

    /** {@link #applyHandoff(String, String, String)}, also finding the selected tool's machine-wide skill in {@code home}. */
    @Nullable
    static String applyHandoff(@Nullable String basePath, @Nullable String toolName, String changeName,
                               com.johnnyblabs.openspec.services.HomeSkills home, @Nullable String cliVersion,
                               java.util.function.BooleanSupplier projectHasOwnSkills) {
        AiTool tool = AiToolRegistry.byName(toolName);
        if (tool == null || basePath == null) return null;
        WorkflowInvocation.Found found = WorkflowInvocation.find(Path.of(basePath), cliVersion, List.of(tool),
                WorkflowInvocation.APPLY, WorkflowInvocation.APPLY_SKILL, home, tool, projectHasOwnSkills); // the panel's tool is the user's pick
        return found == null ? null : WorkflowInvocation.handoff(found.invocation(), WorkflowInvocation.APPLY_SKILL, changeName);
    }

    /** The guidance detail with {@code line} after it, escaped: the popover renders HTML, and titles are the user's. */
    private static String withLine(String detail, @Nullable String line) {
        return line == null ? detail : detail + "<br><br>" + com.intellij.openapi.util.text.StringUtil.escapeXmlEntities(line);
    }

    /** Apply's Direct API note: the agent does the work, so the handoff was copied for the user to paste. */
    private static final String APPLY_DIRECT_API_NOTE =
            "Apply runs in your AI agent, which asks before writing, so it was copied for you to paste.";

    private void startTaskWatcher(String changeName, String changeDir) {
        disposeWatcher();
        int generation = watcherGeneration;
        // Its periodic refresh looks at the first file the change's schema tracks (tasks.md for spec-driven), so an
        // agent's external edit to a custom schema's task file is noticed too. Finding that file reads the schema and,
        // on 2.4, the project's linked presets (possibly outside the project), so it's read off the EDT.
        onPool(() -> {
            String tracked = trackedTaskFile(changeDir);
            ApplicationManager.getApplication().invokeLater(() -> {
                // Another watcher started, or the panel switched change or stopped watching, while this was found.
                if (released || generation != watcherGeneration) return;
                activeWatcher = new ArtifactFileWatcher(
                        changeDir, tracked,
                        () -> onTaskFileChanged(changeName, changeDir),
                        () -> OpenSpecNotifier.info(project, "Apply", "No task progress detected yet. Check " + tracked + " manually.")
                );
                activeWatcher.start();
            }, project.getDisposed());
        });
    }

    /**
     * The first file the change's schema tracks for apply, relative to the change, or {@code tasks.md}. Read from disk
     * even with a CLI, so at the detected release (the target without one): a 2.4 preset change tracks its preset's.
     */
    /**
     * The tracked files that exist, as {@link #trackedTaskFile} reads them: what the panel names for an agent's own apply
     * workflow. None when nothing is tracked or no tracked file exists (OpenSpec then reports the change blocked).
     */
    private List<String> trackedTaskFiles(String changeDir) {
        try {
            if (project.isDisposed()) return List.of("tasks.md");
            String openspec = com.johnnyblabs.openspec.util.OpenSpecFileUtil.openspecPath(project);
            if (openspec == null) return List.of("tasks.md");
            return com.johnnyblabs.openspec.util.TaskFiles.trackedTaskFiles(Path.of(changeDir), Path.of(openspec),
                    com.johnnyblabs.openspec.services.TaskProgress.reading(project));
        } catch (RuntimeException e) {
            return List.of("tasks.md");
        }
    }

    private String trackedTaskFile(String changeDir) {
        try {
            if (project.isDisposed()) return "tasks.md";
            String openspec = com.johnnyblabs.openspec.util.OpenSpecFileUtil.openspecPath(project);
            if (openspec == null) return "tasks.md";
            return com.johnnyblabs.openspec.util.TaskFiles.trackedTaskFile(Path.of(changeDir), Path.of(openspec),
                    com.johnnyblabs.openspec.services.TaskProgress.reading(project));
        } catch (RuntimeException e) {
            return "tasks.md";
        }
    }

    private void onTaskFileChanged(String changeName, String changeDir) {
        onPool(() -> {
            // A file under the change changed: recount every tracked file, as `instructions apply` counts them.
            int[] counts = applyCounts(changeName, changeDir);
            if (counts != null && counts[1] == 0 && !released) {
                // No task to count (a deleted tasks file, an untracked schema): no progress to show.
                ApplicationManager.getApplication().invokeLater(() -> {
                    if (!released) applyStateToUi(counts);
                }, project.getDisposed());
            } else if (counts != null && !released) {
                int complete = counts[0];
                int total = counts[1];

                ApplicationManager.getApplication().invokeLater(() -> {
                    if (released) return;
                    taskProgressStatusLabel.setText(" \u00B7 " + complete + "/" + total + " tasks");
                    taskProgressStatusLabel.setVisible(true);

                    if (total > 0 && complete == total) {
                        hasTasksRemaining = false;
                        updateIconBarState();
                        runChangeValidation();
                        if (onRefreshRequested != null) onRefreshRequested.run();
                    } else {
                        hasTasksRemaining = true;
                        updateIconBarState();
                    }
                }, project.getDisposed());
            }
        });
    }

    // --- Sync Specs ---

    private void onSyncSpecs() {
        if (activeChangeName == null) return;
        String changeName = activeChangeName;

        ProgressManager.getInstance().run(new Task.Backgroundable(project, "Computing spec sync...", true) {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                com.johnnyblabs.openspec.services.SpecSyncService syncService =
                        project.getService(com.johnnyblabs.openspec.services.SpecSyncService.class);
                java.util.List<com.johnnyblabs.openspec.model.SpecSyncResult> results =
                        syncService.computeSync(changeName);
                com.johnnyblabs.openspec.services.RetireMarkerFix.Offer offer =
                        com.johnnyblabs.openspec.services.RetireMarkerFix.offer(project, changeName,
                                com.johnnyblabs.openspec.services.RetireMarkerFix.refusals(results));

                ApplicationManager.getApplication().invokeLater(() -> {
                    if (results.isEmpty()) {
                        OpenSpecNotifier.info(project, "Sync Specs",
                                "No delta specs to sync for \"" + changeName + "\"");
                        return;
                    }

                    com.johnnyblabs.openspec.dialogs.SyncPreviewDialog dialog =
                            new com.johnnyblabs.openspec.dialogs.SyncPreviewDialog(project, results, offer,
                                    () -> com.johnnyblabs.openspec.services.RetireMarkerFix.apply(project, offer,
                                            () -> com.johnnyblabs.openspec.actions.OpenSpecSyncAction.syncChange(project, changeName)));
                    // OK on a preview with nothing to apply just closes it: no write, no "synced" notice.
                    if (dialog.showAndGet() && results.stream().anyMatch(com.johnnyblabs.openspec.model.SpecSyncResult::hasChanges)) {
                        ProgressManager.getInstance().run(new Task.Backgroundable(project, "Applying spec sync...", false) {
                            @Override
                            public void run(@NotNull ProgressIndicator ind) {
                                try {
                                    syncService.applySync(results);
                                    OpenSpecNotifier.info(project, "Sync Specs",
                                            "Specs synced for \"" + changeName + "\"");
                                    if (onRefreshRequested != null) {
                                        ApplicationManager.getApplication().invokeLater(onRefreshRequested);
                                    }
                                } catch (java.io.IOException ex) {
                                    OpenSpecNotifier.error(project, "Sync Specs",
                                            "Failed to apply sync: " + ex.getMessage());
                                }
                            }
                        });
                    }
                });
            }
        });
    }

    // --- Fast-Forward (inline) ---

    private JPanel buildNoChangesCard(JBLabel moreWorkflowsHint) {
        JPanel card = new JPanel(new FlowLayout(FlowLayout.LEFT, JBUI.scale(6), JBUI.scale(4)));
        card.setOpaque(false);

        JBLabel emptyLabel = new JBLabel("No changes yet.");
        emptyLabel.setForeground(JBColor.GRAY);
        card.add(emptyLabel);

        com.intellij.ui.HyperlinkLabel proposeLink = new com.intellij.ui.HyperlinkLabel("Propose a change");
        proposeLink.addHyperlinkListener(ev -> {
            AnAction action = ActionManager.getInstance().getAction("OpenSpec.Propose");
            if (action != null) {
                com.johnnyblabs.openspec.actions.ActionLauncher.launch(action, proposeLink, "WorkflowPanel");
            }
        });
        card.add(proposeLink);

        com.intellij.ui.HyperlinkLabel exploreLink = new com.intellij.ui.HyperlinkLabel("Explore an idea first");
        exploreLink.addHyperlinkListener(ev -> {
            AnAction action = ActionManager.getInstance().getAction("OpenSpec.Explore");
            if (action != null) {
                com.johnnyblabs.openspec.actions.ActionLauncher.launch(action, exploreLink, "WorkflowPanel");
            }
        });
        card.add(exploreLink);
        applyMoreWorkflowsHint(moreWorkflowsHint, workflowsBeyondCore);
        card.add(moreWorkflowsHint);
        // No Fast-Forward here: Propose already creates the change and generates its artifacts, and ff isn't in the
        // core profile. Fast-Forward stays reachable through its menu and toolbar action.
        return card;
    }

    /** The status strip's verdict line, for tests. */
    String verifyStatusTextForTest() {
        return verifyStatusLabel.getText();
    }

    static final String MORE_WORKFLOWS_HINT = "More workflows are in the OpenSpec menu.";

    private static JBLabel moreWorkflowsHintLabel() {
        JBLabel label = new JBLabel(MORE_WORKFLOWS_HINT);
        label.setForeground(JBColor.GRAY);
        label.setVisible(false);
        return label;
    }

    /** The installed "No changes yet" card's hint line, for tests. */
    JBLabel moreWorkflowsLabelForTest() {
        return moreWorkflowsLabel;
    }

    /** Shows the hint only for a custom profile's workflows beyond core, naming them in its tooltip. */
    static void applyMoreWorkflowsHint(@Nullable JBLabel label, Set<String> beyondCore) {
        if (label == null) return;
        label.setVisible(!beyondCore.isEmpty());
        label.setToolTipText(beyondCore.isEmpty() ? null : "Also in your profile: " + String.join(", ", beyondCore));
    }

    /** Continue is enabled for an active change with a ready artifact. */
    static boolean continueEnabled(@Nullable String changeName, @Nullable String nextArtifactId) {
        return changeName != null && nextArtifactId != null;
    }

    /**
     * The panel's Verify is the plugin's own readiness check, so unlike the menu Verify it isn't gated on the profile's
     * {@code verify} workflow; only its report's agent handoff needs that skill.
     */
    static String verifyTooltip(String changeName, boolean allArtifactsComplete) {
        return allArtifactsComplete
                ? "Verify " + changeName + ": the plugin's readiness check (completeness, validation, spec sync), on every profile"
                : "Verify (complete all artifacts first)";
    }

    /** Continue's tooltip: what it continues, or why it can't. */
    static String continueTooltip(String changeName, @Nullable String nextArtifactId, boolean allArtifactsComplete) {
        if (nextArtifactId != null) return "Continue: " + changeName;
        return allArtifactsComplete ? "Continue (all artifacts done)" : "Continue (no artifact is ready)";
    }

    @org.jetbrains.annotations.TestOnly
    void setProfileStateForTest(boolean continueInProfile, Set<String> beyondCore) {
        continueOffered = continueInProfile;
        workflowsBeyondCore = beyondCore;
        applyMoreWorkflowsHint(moreWorkflowsLabel, beyondCore);
        updateIconBarState();
    }

    /** A freshly built "no changes" card, for tests. */
    JPanel noChangesCardForTest() {
        return buildNoChangesCard(moreWorkflowsHintLabel());
    }

    private final JBLabel statusErrorLabel = new JBLabel();
    private final com.intellij.ui.HyperlinkLabel statusErrorOpenMetadata = new com.intellij.ui.HyperlinkLabel("Open .openspec.yaml");
    private @Nullable String statusErrorChange;

    private JPanel buildStatusErrorCard() {
        JPanel card = new JPanel(new FlowLayout(FlowLayout.LEFT, JBUI.scale(6), JBUI.scale(4)));
        card.setOpaque(false);
        statusErrorLabel.setForeground(JBColor.GRAY);
        // A theme-aware icon rather than a coloured glyph baked into the HTML, so a theme switch can't leave it stale.
        statusErrorLabel.setIcon(AllIcons.General.Warning);
        card.add(statusErrorLabel);

        statusErrorOpenMetadata.addHyperlinkListener(ev -> {
            VirtualFile metadata = statusErrorMetadataFile();
            if (metadata != null) {
                new OpenFileDescriptor(project, metadata).navigate(true);
            }
        });
        card.add(statusErrorOpenMetadata);

        com.intellij.ui.HyperlinkLabel refreshLink = new com.intellij.ui.HyperlinkLabel("Refresh");
        refreshLink.addHyperlinkListener(ev -> {
            // The CLI reads the files on disk: save the user's edits first (e.g. a just-fixed .openspec.yaml),
            // or the re-run sees the old content until the IDE's autosave catches up.
            com.intellij.openapi.fileEditor.FileDocumentManager.getInstance().saveAllDocuments();
            if (statusErrorChange != null) refreshForChange(statusErrorChange);
        });
        card.add(refreshLink);
        return card;
    }

    private @Nullable VirtualFile statusErrorMetadataFile() {
        String openspec = com.johnnyblabs.openspec.util.OpenSpecFileUtil.openspecPath(project);
        if (openspec == null || statusErrorChange == null) return null;
        return com.intellij.openapi.vfs.LocalFileSystem.getInstance()
                .findFileByPath(openspec + "/changes/" + statusErrorChange + "/.openspec.yaml");
    }

    /** Shows why the CLI rejected the selected change. EDT. */
    private void showStatusError(String changeName, String reason) {
        statusErrorChange = changeName;
        statusErrorLabel.setText(statusErrorSummary(changeName, reason));
        statusErrorLabel.setToolTipText(statusErrorTooltip(reason));
        statusErrorOpenMetadata.setVisible(statusErrorMetadataFile() != null);
        contentCardLayout.show(contentCards, CARD_STATUS_ERROR);
    }

    /** One line: the change and the first line of the CLI's reason. Package-private for tests. */
    static String statusErrorSummary(String changeName, String reason) {
        String first = reason.strip().lines().findFirst().orElse("").strip();
        if (first.endsWith(":")) first = first.substring(0, first.length() - 1);
        return "<html>Can't read change '"
                + com.intellij.openapi.util.text.StringUtil.escapeXmlEntities(changeName) + "': "
                + com.intellij.openapi.util.text.StringUtil.escapeXmlEntities(first) + "</html>";
    }

    /** The CLI's full reason, preformatted so a YAML error's caret stays under its column. Package-private for tests. */
    static String statusErrorTooltip(String reason) {
        return "<html><pre>" + com.intellij.openapi.util.text.StringUtil.escapeXmlEntities(reason.strip()) + "</pre></html>";
    }

    private JPanel buildFfInputCard() {
        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setOpaque(false);
        card.setBorder(JBUI.Borders.empty(JBUI.scale(2), 0));

        JBLabel hint = new JBLabel("<html><body style='width:" + JBUI.scale(380) + "px'>" +
                "Describe what you want to build. A change will be created and artifacts " +
                "generated using your selected tool." +
                "</body></html>");
        hint.setAlignmentX(Component.LEFT_ALIGNMENT);
        hint.setBorder(JBUI.Borders.emptyBottom(4));
        card.add(hint);

        // Description
        JBLabel descLabel = new JBLabel("Description:");
        descLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(descLabel);

        JBScrollPane descScroll = new JBScrollPane(ffDescriptionField);
        descScroll.setAlignmentX(Component.LEFT_ALIGNMENT);
        descScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, JBUI.scale(60)));
        card.add(descScroll);
        card.add(Box.createVerticalStrut(JBUI.scale(2)));

        // Name override
        JBLabel nameLabel = new JBLabel("Name override:");
        nameLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(nameLabel);

        ffNameOverrideField.setAlignmentX(Component.LEFT_ALIGNMENT);
        ffNameOverrideField.setMaximumSize(new Dimension(Integer.MAX_VALUE, ffNameOverrideField.getPreferredSize().height));
        card.add(ffNameOverrideField);
        card.add(Box.createVerticalStrut(JBUI.scale(2)));

        // Preset or schema selector and its notice (each shown only when it applies)
        ffChoiceSlot.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(ffChoiceSlot);

        // Status label
        ffStatusLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(ffStatusLabel);

        // Buttons
        JPanel buttonRow = new JPanel(new FlowLayout(FlowLayout.LEFT, JBUI.scale(4), 0));
        buttonRow.setOpaque(false);
        buttonRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        buttonRow.add(ffGoButton);
        buttonRow.add(ffCancelButton);
        card.add(buttonRow);

        return card;
    }

    /**
     * Rebuilds the FF form's selector and notice from the project as it is now (its schemas, linked presets and CLI),
     * since the form outlives a CLI detection or a config edit. Gathers off the EDT (reading the schemas can run the
     * CLI), then shows the result on it.
     */
    private void refreshFfChoice() {
        int generation = ++ffChoiceGeneration;
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            if (released || project.isDisposed()) return;
            com.johnnyblabs.openspec.util.CreationOptions.Built built =
                    com.johnnyblabs.openspec.dialogs.SchemaChoice.gather(project);
            ApplicationManager.getApplication().invokeLater(() -> {
                // Only the latest opening's result counts; an earlier one landing last is stale.
                if (released || generation != ffChoiceGeneration) return;
                com.johnnyblabs.openspec.dialogs.SchemaChoice next = com.johnnyblabs.openspec.dialogs.SchemaChoice.of(built);
                keepSelection(ffChoice, next);
                showFfChoice(next);
            }, ModalityState.any(), project.getDisposed());
        });
    }

    /** Keeps what the user already picked in {@code from} when {@code to} still offers it, by its label. */
    private static void keepSelection(com.johnnyblabs.openspec.dialogs.SchemaChoice from,
                                      com.johnnyblabs.openspec.dialogs.SchemaChoice to) {
        if (!from.visible() || !(from.combo().getSelectedItem() instanceof
                com.johnnyblabs.openspec.util.CreationOptions.Item picked)) return;
        for (int i = 0; i < to.combo().getItemCount(); i++) {
            if (to.combo().getItemAt(i).label().equals(picked.label())) to.combo().setSelectedIndex(i);
        }
    }

    /** Shows {@code choice} in the FF form: the selector when it has a choice, and the notice even when it doesn't. */
    private void showFfChoice(com.johnnyblabs.openspec.dialogs.SchemaChoice choice) {
        ffChoice = choice;
        ffChoiceSlot.removeAll();
        if (ffChoice.visible()) {
            JBLabel label = new JBLabel(ffChoice.label());
            label.setAlignmentX(Component.LEFT_ALIGNMENT);
            ffChoiceSlot.add(label);
            JComboBox<?> combo = ffChoice.combo();
            combo.setAlignmentX(Component.LEFT_ALIGNMENT);
            combo.setMaximumSize(new Dimension(Integer.MAX_VALUE, combo.getPreferredSize().height));
            ffChoiceSlot.add(combo);
            ffChoiceSlot.add(Box.createVerticalStrut(JBUI.scale(2)));
        }
        if (ffChoice.notice() != null) {
            JBLabel notice = com.johnnyblabs.openspec.dialogs.NewChangeDialog.comment(ffChoice.notice());
            notice.setAlignmentX(Component.LEFT_ALIGNMENT);
            notice.getAccessibleContext().setAccessibleName("Preset notice");
            ffChoiceSlot.add(notice);
            ffChoiceSlot.add(Box.createVerticalStrut(JBUI.scale(2)));
        }
        ffChoiceSlot.revalidate();
        ffChoiceSlot.repaint();
    }

    /** The FF form's selector, for tests. */
    @org.jetbrains.annotations.TestOnly
    com.johnnyblabs.openspec.dialogs.SchemaChoice ffChoiceForTest() {
        return ffChoice;
    }

    /**
     * Activates the FF input form in the panel. Can be called externally
     * (e.g., from OpenSpecFfAction) to show the FF form without opening a dialog.
     */
    public void activateFfInput() {
        DirectApiService apiService = project.getService(DirectApiService.class);
        if (apiService == null || !apiService.isConfigured()) {
            ffStatusLabel.setText(com.johnnyblabs.openspec.actions.OpenSpecFfAction.NEEDS_PROVIDER);
            ffStatusLabel.setForeground(COLOR_ERROR);
            contentCardLayout.show(contentCards, CARD_FF_INPUT);
            ffGoButton.setEnabled(false);
            ffCancelButton.setEnabled(true);
            return;
        }

        ffInputActive = true;
        refreshFfChoice();
        ffDescriptionField.setText("");
        ffNameOverrideField.setText("");
        ffStatusLabel.setText("");
        ffGoButton.setEnabled(false);
        ffCancelButton.setEnabled(true);
        contentCardLayout.show(contentCards, CARD_FF_INPUT);
        ffDescriptionField.requestFocusInWindow();
    }

    private void onFfCancel() {
        ffInputActive = false;
        ChangeService changeService = project.getService(ChangeService.class);
        if (changeService.getActiveChanges().isEmpty()) {
            contentCardLayout.show(contentCards, CARD_NO_CHANGES);
        } else {
            contentCardLayout.show(contentCards, CARD_PIPELINE);
        }
    }

    private void resetVerifyStatus() {
        verifyStatusLabel.setText("Not verified");
        verifyStatusLabel.setForeground(COLOR_BLOCKED);
    }

    /** Reflect a readiness result in the status strip, in the three native verify states. */
    private void applyVerifyStatus(com.johnnyblabs.openspec.model.ArchiveReadinessResult result) {
        switch (result.classify()) {
            case READY -> {
                verifyStatusLabel.setText("\u2713 Ready to archive");
                verifyStatusLabel.setForeground(COLOR_DONE);
            }
            case IN_PROGRESS -> {
                // Neutral, NOT red/orange \u2014 a valid-but-unfinished change is not a defect.
                verifyStatusLabel.setText("In progress \u00b7 archive anyway");
                verifyStatusLabel.setForeground(JBColor.foreground());
            }
            case BLOCKED -> {
                int errors = result.errorCount();
                verifyStatusLabel.setText("\u2717 " + errors + " issue" + (errors > 1 ? "s" : "") + " \u2014 blocked");
                verifyStatusLabel.setForeground(COLOR_ERROR);
            }
        }
    }

    private void updateFfGoEnabled() {
        ffGoButton.setEnabled(!ffDescriptionField.getText().isBlank());
    }

    /** Presses the panel's Archive for the active change, with its open tasks already confirmed. */
    @org.jetbrains.annotations.TestOnly
    void archiveForTest() {
        onArchive(true);
    }

    /** Whether the Fast-Forward form is still the panel's input (a handoff or Cancel closes it). */
    @org.jetbrains.annotations.TestOnly
    boolean ffInputActiveForTest() {
        return ffInputActive;
    }

    /** Fills the Fast-Forward form's description and presses Go, as a user would. */
    @org.jetbrains.annotations.TestOnly
    void ffGoForTest(String description) {
        ffGoForTest(description, "");
    }

    /** {@link #ffGoForTest(String)} with {@code name} typed in the form's name field. */
    @org.jetbrains.annotations.TestOnly
    void ffGoForTest(String description, String name) {
        ffInputActive = true; // as opening the form does
        ffDescriptionField.setText(description);
        ffNameOverrideField.setText(name);
        onFfGo();
    }

    /** The Fast-Forward form's status line. */
    @org.jetbrains.annotations.TestOnly
    String ffStatusTextForTest() {
        return ffStatusLabel.getText();
    }

    /** Whether the Fast-Forward form still takes input (Cancel leaves it so). */
    @org.jetbrains.annotations.TestOnly
    boolean ffFormEnabledForTest() {
        return ffDescriptionField.isEnabled();
    }

    private void onFfGo() {
        String description = ffDescriptionField.getText().trim();
        String changeName = ffNameOverrideField.getText().isBlank()
                ? deriveKebabName(description)
                : ffNameOverrideField.getText().trim();
        // A name OpenSpec's new change refuses is said in the form, which stays open, before anything is asked or made.
        String nameProblem = com.johnnyblabs.openspec.util.ChangeNames.problem(changeName,
                ffNameOverrideField.getText().isBlank(), com.johnnyblabs.openspec.validation.ValidationRelease.followed(project));
        if (nameProblem != null) {
            ffStatusLabel.setText(nameProblem);
            ffStatusLabel.setForeground(COLOR_ERROR);
            ffNameOverrideField.requestFocusInWindow();
            return;
        }
        // The form creates the change itself (Direct API), which runs OpenSpec directly and so no lifecycle actions:
        // with create actions configured the notice asks first. Cancel leaves the form as it is; a handoff to the
        // fast-forward workflow closes it without creating anything.
        com.johnnyblabs.openspec.util.ChangeCreation ffCreation = ffChoice.selected();
        com.johnnyblabs.openspec.services.LifecycleGate.Choice gate = getSelectedDeliveryMode() != DeliveryMode.DIRECT_API
                ? com.johnnyblabs.openspec.services.LifecycleGate.Choice.CONTINUE
                : com.johnnyblabs.openspec.services.LifecycleGate.ask(project,
                        com.johnnyblabs.openspec.services.LifecycleGate.prepareCreateWithProgress(project,
                                com.johnnyblabs.openspec.services.LifecycleGate.Flow.FAST_FORWARD, ffCreation),
                        com.johnnyblabs.openspec.services.LifecycleGate.createInput(description,
                                ffNameOverrideField.getText().isBlank() ? null : changeName, ffCreation), this);
        if (gate == com.johnnyblabs.openspec.services.LifecycleGate.Choice.CANCEL) return;
        if (gate == com.johnnyblabs.openspec.services.LifecycleGate.Choice.HANDOFF) {
            onFfCancel();
            return;
        }
        ffInputActive = false;

        // Disable form
        ffGoButton.setEnabled(false);
        ffCancelButton.setEnabled(false);
        ffDescriptionField.setEnabled(false);
        ffNameOverrideField.setEnabled(false);
        ffStatusLabel.setText("Creating change '" + changeName + "'...");
        ffStatusLabel.setForeground(JBColor.GRAY);

        // The form is opened only with Direct API (clipboard and editor tab hand off the AI tool's ff workflow instead),
        // and creates its change through the CLI only, as its spec says; a missing CLI is reported in the form.
        proposeAndGenerate(changeName, description, ffCreation, false, error -> {
            ffStatusLabel.setText(error);
            ffStatusLabel.setForeground(COLOR_ERROR);
            ffGoButton.setEnabled(true);
            ffCancelButton.setEnabled(true);
            ffDescriptionField.setEnabled(true);
            ffNameOverrideField.setEnabled(true);
        }, () -> {
            // Reset FF form for next use
            ffDescriptionField.setEnabled(true);
            ffNameOverrideField.setEnabled(true);
            ffGoButton.setEnabled(false);
            ffCancelButton.setEnabled(true);
        }, null);
    }

    /**
     * Creates a change and generates it with Direct API, as OpenSpec's propose and ff workflows do:
     * {@code openspec new change} (or, without the CLI, {@link com.johnnyblabs.openspec.scaffolding.ScaffoldingService#createEmptyChange}),
     * then {@link #startFastForwardGeneration}. Shared by Propose and Fast-Forward. Call on the EDT.
     *
     * @param withoutCli     whether to scaffold the change without the CLI when it isn't available (Propose)
     * @param onError        on the EDT, with a message, when the change can't be created
     * @param onCreated      on the EDT, once the change exists and before generation starts
     * @param afterGenerated on the EDT, when a Direct API run finishes; may be null
     */
    public void proposeAndGenerate(String changeName, String description,
                                   com.johnnyblabs.openspec.util.ChangeCreation creation, boolean withoutCli,
                                   java.util.function.Consumer<String> onError,
                                   Runnable onCreated, @Nullable Runnable afterGenerated) {
        // Propose and Fast-Forward: OpenSpec's new change refuses the name before it writes anything, and so does this.
        String nameProblem = com.johnnyblabs.openspec.util.ChangeNames.problem(changeName,
                com.johnnyblabs.openspec.validation.ValidationRelease.followed(project));
        if (nameProblem != null) {
            onError.accept(nameProblem);
            return;
        }
        Runnable created = () -> {
            if (released) return; // the tool window went away while the change was created
            activeChangeName = changeName;
            onCreated.run();
            if (onRefreshRequested != null) onRefreshRequested.run();
            startFastForwardGeneration(changeName, description, afterGenerated);
        };
        var detection = project.getService(com.johnnyblabs.openspec.services.CliDetectionService.class);
        if (withoutCli && (detection == null || !detection.isAvailable())) {
            // No CLI: write what `openspec new change` writes, in a write action here on the EDT. Only OpenSpec applies a
            // preset, so a chosen preset is an error rather than dropped.
            if (creation instanceof com.johnnyblabs.openspec.util.ChangeCreation.Preset preset) {
                onError.accept(com.johnnyblabs.openspec.util.ChangeCreation.needsCli(preset));
                return;
            }
            try {
                project.getService(com.johnnyblabs.openspec.scaffolding.ScaffoldingService.class)
                        .createEmptyChange(changeName, creation instanceof
                                com.johnnyblabs.openspec.util.ChangeCreation.Schema chosen ? chosen.name() : null);
            } catch (java.io.IOException e) {
                onError.accept("Error: " + e.getMessage());
                return;
            }
            created.run();
            return;
        }
        ProgressManager.getInstance().run(new Task.Backgroundable(project, "Creating change: " + changeName, false) {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                try {
                    // Never --description or --goal: --description writes a README.md, which is no schema artifact.
                    com.johnnyblabs.openspec.util.CliRunner.CliResult result = newChangeCli.run(
                            project, com.johnnyblabs.openspec.util.CliCommands.newChange(changeName, creation));
                    if (!result.isSuccess()) {
                        ApplicationManager.getApplication().invokeLater(() -> onError.accept("Error: " + result.stderr()),
                                ModalityState.defaultModalityState(), project.getDisposed());
                        return;
                    }
                    // The CLI wrote outside the VFS: refresh the change folder before the panel and tree look for it.
                    refreshChangeDirInVfs(changeName);
                    ApplicationManager.getApplication().invokeLater(created, ModalityState.defaultModalityState(),
                            project.getDisposed());
                } catch (com.johnnyblabs.openspec.util.CliRunner.CliException e) {
                    ApplicationManager.getApplication().invokeLater(() -> onError.accept("CLI error: " + e.getMessage()),
                            ModalityState.defaultModalityState(), project.getDisposed());
                }
            }
        });
    }

    /**
     * The generation a Fast-Forward run starts once its change exists: Generate All over Direct API, otherwise the
     * first ready artifact through the selected delivery mode. The user's {@code description} goes into those prompts
     * as the request, as OpenSpec's ff workflow uses it; it isn't kept, so later generations don't carry it.
     */
    void startFastForwardGeneration(String changeName, String description, @Nullable Runnable afterGenerated) {
        onPool(() -> {
            refreshForChangeOnPool(changeName);
            // The run names its change, so a tree refresh that reselects another change meanwhile can't redirect it.
            ApplicationManager.getApplication().invokeLater(() -> onGenerateAll(changeName, description, true, afterGenerated),
                    ModalityState.defaultModalityState(), project.getDisposed());
        });
    }

    /** Runs the CLI's {@code new change}; tests replace it, on any thread. */
    interface NewChangeCli {
        com.johnnyblabs.openspec.util.CliRunner.CliResult run(Project project, com.johnnyblabs.openspec.util.CliArgs args)
                throws com.johnnyblabs.openspec.util.CliRunner.CliException;
    }

    private static final NewChangeCli REAL_NEW_CHANGE_CLI = com.johnnyblabs.openspec.util.CliRunner::run;
    private static volatile NewChangeCli newChangeCli = REAL_NEW_CHANGE_CLI;

    @org.jetbrains.annotations.TestOnly
    static void setNewChangeCliForTest(@Nullable NewChangeCli cli) {
        newChangeCli = cli == null ? REAL_NEW_CHANGE_CLI : cli;
    }

    /** Refreshes {@code changes/<name>} in the VFS after the CLI created it outside the IDE. Call off the EDT. */
    private void refreshChangeDirInVfs(String changeName) {
        java.nio.file.Path openspec = com.johnnyblabs.openspec.util.OpenSpecFileUtil.openspecNioPath(project);
        if (openspec == null) return;
        java.nio.file.Path dir = openspec.resolve("changes").resolve(changeName);
        com.intellij.openapi.vfs.LocalFileSystem.getInstance().refreshAndFindFileByNioFile(dir);
    }

    /**
     * A change name from a description, as Propose and Fast-Forward offer when no name is typed: lowercase letters, digits
     * and single hyphens, at most five words. The five-word cap and the {@code unnamed-change} fallback are the plugin's
     * (upstream's workflows have the agent pick a name); the result still goes through {@link
     * com.johnnyblabs.openspec.util.ChangeNames}, which can refuse it, for example a leading digit before 1.7.0.
     */
    public static String deriveKebabName(String description) {
        if (description == null || description.isBlank()) return "unnamed-change";
        String kebab = description.toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^a-z0-9\\s-]", "")
                .trim()
                .replaceAll("[\\s-]+", "-")
                .replaceAll("^-+|-+$", "");
        String[] parts = kebab.split("-");
        if (parts.length > 5) {
            kebab = String.join("-", java.util.Arrays.copyOf(parts, 5));
        }
        return kebab.isEmpty() ? "unnamed-change" : kebab;
    }

    // --- Verify ---

    private void onVerify() {
        if (activeChangeName == null || refusedAsHidden("Verify")) return;
        String changeName = activeChangeName;
        verifyStatusLabel.setText("Verifying…");
        verifyStatusLabel.setForeground(JBColor.GRAY);

        // Verify (completeness + validation + spec-sync) spawns the CLI + a blocking AI call — off the EDT.
        ProgressManager.getInstance().run(new Task.Backgroundable(project, "Verifying " + changeName, true) {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                com.johnnyblabs.openspec.services.ArchiveReadinessService readinessService =
                        project.getService(com.johnnyblabs.openspec.services.ArchiveReadinessService.class);
                com.johnnyblabs.openspec.model.ArchiveReadinessResult result =
                        readinessService.verify(changeName);
                boolean archiveOffered = com.johnnyblabs.openspec.dialogs.VerifyDialog.archiveOffered(project);
                var agent = com.johnnyblabs.openspec.actions.VerifyHandoff.resolve(project);

                ApplicationManager.getApplication().invokeLater(() -> {
                    applyVerifyStatus(result);
                    // A report: OK closes, as upstream's verify never archives. Its Archive… button (only when the
                    // profile includes archive) hands off to the archive step; the open-task question was its label.
                    // Outside Direct API, "Verify with <tool>…" hands the change to the agent's verify skill.
                    var dialog = com.johnnyblabs.openspec.dialogs.VerifyDialog.report(project, result, archiveOffered,
                            agent.label());
                    dialog.show();
                    if (com.johnnyblabs.openspec.dialogs.VerifyDialog.archiveRequested(dialog.getExitCode())) {
                        onArchive(true);
                    } else if (com.johnnyblabs.openspec.dialogs.VerifyDialog.handoffRequested(dialog.getExitCode())) {
                        com.johnnyblabs.openspec.actions.VerifyHandoff.deliver(project, changeName, agent);
                    }
                });
            }
        });
    }

    // --- Archive ---

    /**
     * Whether the Archive button is enabled: every artifact complete. Open tasks don't disable it, because the CLI only
     * warns about them, so the plugin must not be stricter. With tasks open, Archive goes through Verify instead.
     */
    static boolean archiveEnabled(boolean allArtifactsComplete) {
        return allArtifactsComplete;
    }

    private void onArchive() {
        onArchive(false);
    }

    /** {@code openTasksConfirmed}: the user already chose to archive with tasks open (Verify's "Archive anyway…"). */
    private void onArchive(boolean openTasksConfirmed) {
        if (activeChangeName == null) return;
        // Open tasks don't block archive, as the CLI does; warn and let the user choose. This is the panel's own check,
        // not the Verify action, which is gated on a workflow the core profile doesn't include.
        if (hasTasksRemaining && !openTasksConfirmed && Messages.showOkCancelDialog(project,
                "\"" + activeChangeName + "\" still has open tasks. Archive it anyway?",
                "Archive", "Archive anyway", "Cancel", Messages.getWarningIcon()) != Messages.OK) {
            return;
        }
        String changeName = activeChangeName;

        // Archiving here runs OpenSpec directly, which runs no lifecycle actions: say so first when some are configured.
        com.johnnyblabs.openspec.services.LifecycleGate.Prepared lifecycle =
                com.johnnyblabs.openspec.services.LifecycleGate.prepareWithProgress(project,
                        com.johnnyblabs.openspec.services.LifecycleGate.Flow.ARCHIVE, changeName);
        if (!com.johnnyblabs.openspec.services.LifecycleGate.proceed(project, lifecycle, changeName, this)) return;

        // Where the deltas stand (needs sync, blocked, already synced) and what a sync would delete, read for this
        // change now (it reads the disk, perhaps the CLI): never a stale value.
        com.johnnyblabs.openspec.services.SyncAssessment syncState = !hasDeltaSpecs
                ? com.johnnyblabs.openspec.services.SyncAssessment.NONE
                : com.intellij.openapi.progress.ProgressManager.getInstance().runProcessWithProgressSynchronously(
                        () -> project.getService(com.johnnyblabs.openspec.services.SpecSyncService.class).assess(changeName),
                        "Checking Delta Specs", true, project);
        if (syncState == null) return; // the check was cancelled: archive nothing
        Boolean sync = ArchiveSyncPrompt.choose(project, changeName, hasDeltaSpecs, syncState);
        if (sync == null) {
            return;
        }
        boolean syncSpecs = sync;

        archiveIconButton.setEnabled(false);

        ChangeService changeService = project.getService(ChangeService.class);
        Change target = null;
        for (Change c : changeService.getActiveChanges()) {
            if (changeName.equals(c.getName())) {
                target = c;
                break;
            }
        }
        if (target == null) {
            archiveIconButton.setEnabled(true);
            OpenSpecNotifier.error(project, "Archive", "Change not found: " + changeName);
            return;
        }

        // The archive may run the OpenSpec CLI, so it runs in a background task; the outcome comes back on the UI thread.
        com.johnnyblabs.openspec.services.ArchiveDispatch.start(project, target, syncSpecs,
                outcome -> {
                    showGuidancePopover(archiveIconButton, "\u2713 " + changeName + " archived", null, null);
                    OpenSpecNotifier.info(project, "Archive",
                            com.johnnyblabs.openspec.services.ArchiveDispatch.summary(changeName, outcome));
                    if (onRefreshRequested != null) onRefreshRequested.run();
                    refresh();
                },
                error -> {
                    archiveIconButton.setEnabled(true);
                    com.johnnyblabs.openspec.services.ArchiveDispatch.notifyFailure(project, "Archive", "Archive failed: ", error);
                });
    }

    // --- Change-level validation ---

    private void runChangeValidation() {
        if (activeChangeName == null) return;
        String changeName = activeChangeName;

        ProgressManager.getInstance().run(new Task.Backgroundable(project, "Validating " + changeName, false) {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                BuiltInValidator validator = project.getService(BuiltInValidator.class);
                ValidationResult result = validator.validateChange(changeName);

                SwingUtilities.invokeLater(() -> {
                    long errorCount = result.issues().stream()
                            .filter(i -> i.severity() == ValidationIssue.Severity.ERROR).count();
                    long warnCount = result.issues().stream()
                            .filter(i -> i.severity() == ValidationIssue.Severity.WARNING).count();

                    if (errorCount > 0) {
                        verifyStatusLabel.setText("\u2717 " + errorCount + " error" + (errorCount > 1 ? "s" : ""));
                        verifyStatusLabel.setForeground(COLOR_ERROR);
                    } else if (warnCount > 0) {
                        verifyStatusLabel.setText("\u26A0 " + warnCount + " warning" + (warnCount > 1 ? "s" : ""));
                        verifyStatusLabel.setForeground(JBColor.ORANGE);
                    } else {
                        verifyStatusLabel.setText("\u2713 Valid");
                        verifyStatusLabel.setForeground(COLOR_SUCCESS);
                    }
                });
            }
        });
    }

    // --- Generation ---

    private void onGenerate() {
        if (activeChangeName == null || nextArtifactId == null) return;
        executeGeneration(getSelectedDeliveryMode());
    }

    private void executeGeneration(DeliveryMode mode) {
        executeGeneration(mode, "", false);
    }

    /**
     * Generates the next artifact through {@code mode}. {@code note} is the one-off regeneration note (empty for none),
     * added to this run's prompt only. A Direct API {@code regenerate} is reviewed before anything is written.
     */
    private void executeGeneration(DeliveryMode mode, String note, boolean regenerate) {
        executeGeneration(mode, note, regenerate, null);
    }

    /** {@link #executeGeneration(DeliveryMode, String, boolean)} with a Fast-Forward request (null for none). */
    private void executeGeneration(DeliveryMode mode, String note, boolean regenerate, @Nullable String request) {
        if (activeChangeName == null || nextArtifactId == null) return;

        String changeName = activeChangeName;
        String artifactId = nextArtifactId;
        Component chipAnchor = lastClickedChip;

        ProgressManager.getInstance().run(new Task.Backgroundable(project, "Generating " + artifactId, true) {
            /** A Direct API regeneration's planned writes, waiting for review in onSuccess. */
            private volatile List<ArtifactOrchestrationService.PlannedWrite> pendingReview;
            private volatile ArtifactInstruction pendingInstruction;

            @Override
            public void onSuccess() {
                // On the EDT, and skipped when the run was cancelled.
                if (pendingReview != null && !project.isDisposed()) {
                    reviewAndWrite(changeName, artifactId, pendingInstruction, pendingReview, chipAnchor);
                }
            }

            private void notifyWriteFailed(IOException ex) {
                ApplicationManager.getApplication().invokeLater(() ->
                        OpenSpecNotifier.notify(project, OpenSpecNotifier.GROUP_GENERATION, "Generate",
                                "Failed to write artifact: " + ex.getMessage(),
                                com.intellij.notification.NotificationType.ERROR));
            }

            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                activeGenerations.put(artifactId, indicator);
                try {
                    ArtifactOrchestrationService orchestration = project.getService(ArtifactOrchestrationService.class);
                    ArtifactInstruction instruction = orchestration.getInstruction(changeName, artifactId);
                    String prompt = instruction.buildPrompt(request, note);

                    lastPrompt = prompt;
                    lastOutputPath = instruction.outputPath();

                    switch (mode) {
                        case CLIPBOARD -> {
                            String toolName = getSelectedToolName();
                            String clipboardPrompt = prompt;
                            if (!toolName.isBlank() && AiToolDetectionService.isCliTool(toolName)
                                    && instruction.changeDir() != null && lastOutputPath != null) {
                                clipboardPrompt = prompt + "\n\nSave your response to: "
                                        + instruction.changeDir() + "/" + lastOutputPath;
                            }
                            lastPrompt = clipboardPrompt;
                            Toolkit.getDefaultToolkit().getSystemClipboard()
                                    .setContents(new StringSelection(clipboardPrompt), null);
                            ApplicationManager.getApplication().invokeLater(() -> {
                                String toolLabel = toolName.isBlank() ? null : toolName;
                                AiToolDetectionService.ToolGuidance guidance =
                                        AiToolDetectionService.getToolGuidance(toolLabel != null ? toolLabel : "your AI tool");
                                String savePath = (instruction.changeDir() != null && lastOutputPath != null)
                                        ? instruction.changeDir() + "/" + lastOutputPath : lastOutputPath;
                                String detail = guidance.canAutoSave()
                                        ? guidance.pasteAction() + " \u2014 it will save automatically."
                                        : guidance.pasteAction() + ". Save to: " + savePath;
                                showGuidancePopover(chipAnchor, "\u2713 Copied to clipboard", detail,
                                        () -> {
                                            Toolkit.getDefaultToolkit().getSystemClipboard()
                                                    .setContents(new StringSelection(lastPrompt), null);
                                            OpenSpecNotifier.info(project, "Generate", "Prompt re-copied to clipboard");
                                        });
                                if (instruction.changeDir() != null && lastOutputPath != null) {
                                    startFileWatcher(instruction.changeDir(), lastOutputPath);
                                }
                            });
                        }
                        case EDITOR_TAB -> ApplicationManager.getApplication().invokeLater(() -> {
                            // An unsaved tab, like Explore and Revise: the prompt (and any regeneration note) is
                            // never written to disk.
                            com.intellij.testFramework.LightVirtualFile scratch =
                                    new com.intellij.testFramework.LightVirtualFile(
                                            "openspec-" + artifactId + "-prompt.md", prompt);
                            lastEditorTabPrompt = scratch;
                            new OpenFileDescriptor(project, scratch).navigate(true);
                            String savePath = (instruction.changeDir() != null && lastOutputPath != null)
                                    ? instruction.changeDir() + "/" + lastOutputPath : lastOutputPath;
                            showGuidancePopover(chipAnchor, "\u2713 Opened in editor tab",
                                    "Copy to your AI tool. Save response to: " + savePath, null);
                            if (instruction.changeDir() != null && lastOutputPath != null) {
                                startFileWatcher(instruction.changeDir(), lastOutputPath);
                            }
                        });
                        case DIRECT_API -> {
                            DirectApiService apiService = project.getService(DirectApiService.class);
                            String result = apiService.generateRaw(instruction.buildDirectApiPrompt(request, note));
                            // Honor cancellation: the blocking HTTP call isn't interruptible, but a
                            // cancelled run must not write the artifact or show a success notification.
                            if (indicator.isCanceled()) return;
                            if (regenerate) {
                                // A regeneration overwrites files: plan here, off the EDT, and let the user review
                                // the plan in onSuccess before anything is written.
                                try {
                                    pendingReview = ReviewedArtifactWriter.withLiveText(
                                            orchestration.planArtifactResult(instruction, result));
                                    pendingInstruction = instruction;
                                } catch (IOException ex) {
                                    notifyWriteFailed(ex);
                                }
                                return;
                            }
                            // One writer for every Direct API path: it also handles a glob output path (specs), parsing
                            // the response into one file per capability. It runs here, off the EDT.
                            List<java.nio.file.Path> written;
                            try {
                                written = orchestration.writeArtifactResult(instruction, result);
                            } catch (IOException ex) {
                                notifyWriteFailed(ex);
                                return;
                            }
                            ApplicationManager.getApplication().invokeLater(() ->
                                    onDirectApiWritten(changeName, artifactId, instruction, written, chipAnchor, orchestration));
                        }
                    }
                } catch (AiApiException ex) {
                    ApplicationManager.getApplication().invokeLater(() -> {
                        String content = "AI generation failed: " + ex.describe();
                        OpenSpecNotifier.notify(project, OpenSpecNotifier.GROUP_GENERATION, "Generate",
                                content, com.intellij.notification.NotificationType.ERROR,
                                OpenSpecNotifier.openSettingsAction());
                    });
                } catch (com.intellij.openapi.progress.ProcessCanceledException pce) {
                    throw pce; // never swallow cancellation — let the platform complete it
                } catch (Exception ex) {
                    ApplicationManager.getApplication().invokeLater(() ->
                            OpenSpecNotifier.notify(project, OpenSpecNotifier.GROUP_GENERATION, "Generate",
                                    "Generation failed: " + ex.getMessage(), com.intellij.notification.NotificationType.ERROR));
                } finally {
                    // Deregister only if still ours — a newer run for the same artifact may have replaced it.
                    activeGenerations.remove(artifactId, indicator);
                }
            }
        });
    }

    /**
     * Shows a Direct API regeneration's planned files for review and writes them only on Accept. A file changed since
     * the review aborts the write. Call on the EDT.
     */
    private void reviewAndWrite(String changeName, String artifactId, ArtifactInstruction instruction,
                                List<ArtifactOrchestrationService.PlannedWrite> plan, Component anchor) {
        String changeDir = instruction.changeDir() != null ? instruction.changeDir() : "";
        List<ArtifactOrchestrationService.PlannedWrite> accepted = reviewer.review(project, artifactId, changeDir, plan);
        if (accepted == null) {
            OpenSpecNotifier.info(project, "Regenerate", "Discarded the regenerated " + artifactId + "; nothing was written");
            return;
        }
        List<java.nio.file.Path> written;
        try {
            written = ReviewedArtifactWriter.write(project, "Regenerate " + artifactId,
                    ArtifactLocalHistory.regeneratingLabel(artifactId), accepted);
        } catch (ReviewedArtifactWriter.ChangedSinceReviewException ex) {
            OpenSpecNotifier.notify(project, OpenSpecNotifier.GROUP_GENERATION, "Regenerate",
                    ex.getMessage() + ", so nothing was written. Regenerate again to review the current version.",
                    com.intellij.notification.NotificationType.WARNING);
            return;
        } catch (IOException ex) {
            OpenSpecNotifier.notify(project, OpenSpecNotifier.GROUP_GENERATION, "Regenerate",
                    "Failed to write artifact: " + ex.getMessage(), com.intellij.notification.NotificationType.ERROR);
            return;
        }
        onDirectApiWritten(changeName, artifactId, instruction, written, anchor,
                project.getService(ArtifactOrchestrationService.class), "Regenerated", compareWithPreviousLink(accepted));
    }

    static final String COMPARE_WITH_PREVIOUS_LABEL = "Compare with previous";

    /**
     * The popover link after an accepted Regenerate: the text the user reviewed against what was written, for each file
     * that existed before. Null when every file was new. The reviewed text lives only in this link, so it is gone when
     * the popover closes; nothing is stored.
     */
    @Nullable GuidanceLink compareWithPreviousLink(List<ArtifactOrchestrationService.PlannedWrite> accepted) {
        List<ArtifactOrchestrationService.PlannedWrite> replaced = accepted.stream().filter(w -> !w.isNew()).toList();
        if (replaced.isEmpty()) return null;
        return new GuidanceLink(COMPARE_WITH_PREVIOUS_LABEL, () -> compareShower.accept(compareRequests(replaced)));
    }

    /** One diff per replaced file: the reviewed text on the left, the file as written on the right. */
    private List<com.intellij.diff.requests.SimpleDiffRequest> compareRequests(
            List<ArtifactOrchestrationService.PlannedWrite> replaced) {
        com.intellij.diff.DiffContentFactory factory = com.intellij.diff.DiffContentFactory.getInstance();
        List<com.intellij.diff.requests.SimpleDiffRequest> requests = new java.util.ArrayList<>();
        for (ArtifactOrchestrationService.PlannedWrite write : replaced) {
            // A plain find on the EDT: the plugin just wrote these files through the VFS.
            VirtualFile file = LocalFileSystem.getInstance().findFileByNioFile(write.path());
            if (file == null) continue;
            requests.add(new com.intellij.diff.requests.SimpleDiffRequest(
                    file.getName() + ": before regenerating vs now",
                    factory.create(project, write.currentText(), file.getFileType()),
                    factory.create(project, file),
                    "Before regenerating", "Now"));
        }
        return requests;
    }

    /** Shows the compare diffs, one after another when there are several; replaced in tests, which can't show them. */
    private java.util.function.Consumer<List<com.intellij.diff.requests.SimpleDiffRequest>> compareShower = this::showCompare;

    private void showCompare(List<com.intellij.diff.requests.SimpleDiffRequest> requests) {
        if (requests.isEmpty()) return;
        com.intellij.diff.DiffManager.getInstance().showDiff(project,
                new com.intellij.diff.chains.SimpleDiffRequestChain(requests), com.intellij.diff.DiffDialogHints.DEFAULT);
    }

    @org.jetbrains.annotations.TestOnly
    void setCompareShowerForTest(java.util.function.Consumer<List<com.intellij.diff.requests.SimpleDiffRequest>> shower) {
        this.compareShower = shower;
    }

    private void onDirectApiWritten(String changeName, String artifactId, ArtifactInstruction instruction,
                                    List<java.nio.file.Path> written, Component chipAnchor,
                                    ArtifactOrchestrationService orchestration) {
        onDirectApiWritten(changeName, artifactId, instruction, written, chipAnchor, orchestration, "Generated", null);
    }

    /** Reports a Direct API write (notification and popover) and refreshes the panel. Call on the EDT. */
    private void onDirectApiWritten(String changeName, String artifactId, ArtifactInstruction instruction,
                                    List<java.nio.file.Path> written, Component chipAnchor,
                                    ArtifactOrchestrationService orchestration, String verb,
                                    @Nullable GuidanceLink compareLink) {
        VirtualFile generatedFile = written.isEmpty() ? null
                : LocalFileSystem.getInstance().findFileByNioFile(written.getFirst());
        String what = written.size() > 1 ? artifactId + " (" + written.size() + " files)" : artifactId;
        if (generatedFile != null) {
            OpenSpecNotifier.notify(project, OpenSpecNotifier.GROUP_GENERATION, "Generate",
                    verb + " " + what, com.intellij.notification.NotificationType.INFORMATION,
                    OpenSpecNotifier.openFileAction(generatedFile));
        } else {
            OpenSpecNotifier.notify(project, OpenSpecNotifier.GROUP_GENERATION, "Generate",
                    verb + " " + what, com.intellij.notification.NotificationType.INFORMATION);
        }
        String savedTo = written.size() == 1 ? written.getFirst().toString()
                : instruction.changeDir() + "/" + instruction.outputPath();
        List<GuidanceLink> links = new java.util.ArrayList<>();
        if (compareLink != null) links.add(compareLink);
        GuidanceLink diffLink = directApiGuidanceLink(instruction.outputPath(), chipAnchor);
        if (diffLink != null) links.add(diffLink);
        showGuidancePopover(chipAnchor,
                "\u2713 " + verb + " " + what,
                "Saved to: " + savedTo, null, links);
        orchestration.invalidateCache(changeName);
        refresh();
        if (onRefreshRequested != null) onRefreshRequested.run();
    }

    // --- Guidance popover ---

    private void showGuidancePopover(Component anchor, String title, String detail, Runnable copyAction) {
        showGuidancePopover(anchor, title, detail, copyAction, List.of());
    }

    /** The links of the last popover shown, for tests: a headless run builds the popover but doesn't show it. */
    private List<GuidanceLink> lastGuidanceLinks = List.of();

    @org.jetbrains.annotations.TestOnly
    List<GuidanceLink> lastGuidanceLinksForTest() {
        return lastGuidanceLinks;
    }

    /** The text of the last popover shown, for tests. */
    private String lastGuidanceDetail = "";

    @org.jetbrains.annotations.TestOnly
    String lastGuidanceDetailForTest() {
        return lastGuidanceDetail;
    }

    private void showGuidancePopover(Component anchor, String title, String detail, Runnable copyAction,
                                     List<GuidanceLink> extraLinks) {
        dismissActivePopup();

        lastGuidanceLinks = List.copyOf(extraLinks);
        lastGuidanceDetail = detail;
        JPanel content = guidanceContent(title, detail, copyAction, extraLinks);

        activeGuidancePopup = JBPopupFactory.getInstance()
                .createComponentPopupBuilder(content, null)
                .setResizable(false)
                .setMovable(false)
                .setRequestFocus(false)
                .setCancelOnClickOutside(true)
                .setCancelOnOtherWindowOpen(true)
                .createPopup();

        if (anchor != null && anchor.isShowing()) {
            activeGuidancePopup.showUnderneathOf(anchor);
        } else if (!ApplicationManager.getApplication().isHeadlessEnvironment()) {
            activeGuidancePopup.showInFocusCenter();
        } else {
            return; // nothing to show or dismiss in a headless run
        }

        // Auto-dismiss after 8 seconds
        guidanceDismissTimer = new javax.swing.Timer(8000, e -> dismissActivePopup());
        guidanceDismissTimer.setRepeats(false);
        guidanceDismissTimer.start();
    }

    private javax.swing.Timer guidanceDismissTimer;

    /** The guidance popover's content: title, optional detail, optional "Copy again", optional extra link. */
    static JPanel guidanceContent(String title, String detail, Runnable copyAction, List<GuidanceLink> extraLinks) {
        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBorder(JBUI.Borders.empty(8));

        JBLabel titleLabel = new JBLabel(title);
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, 12f));
        titleLabel.setForeground(title.contains("\u2717") ? COLOR_ERROR : COLOR_SUCCESS);
        titleLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        content.add(titleLabel);

        if (detail != null) {
            JBLabel detailLabel = new JBLabel("<html><body style='width:250px'>" + detail + "</body></html>");
            detailLabel.setFont(detailLabel.getFont().deriveFont(Font.PLAIN, 11f));
            detailLabel.setForeground(JBColor.GRAY);
            detailLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
            content.add(Box.createVerticalStrut(JBUI.scale(4)));
            content.add(detailLabel);
        }

        if (copyAction != null) {
            com.intellij.ui.HyperlinkLabel copyLink = new com.intellij.ui.HyperlinkLabel("Copy again");
            copyLink.setAlignmentX(Component.LEFT_ALIGNMENT);
            copyLink.addHyperlinkListener(ev -> copyAction.run());
            content.add(Box.createVerticalStrut(JBUI.scale(4)));
            content.add(copyLink);
        }

        for (GuidanceLink extraLink : extraLinks) {
            com.intellij.ui.HyperlinkLabel link = new com.intellij.ui.HyperlinkLabel(extraLink.text());
            link.setAlignmentX(Component.LEFT_ALIGNMENT);
            link.addHyperlinkListener(ev -> extraLink.action().run());
            content.add(Box.createVerticalStrut(JBUI.scale(4)));
            content.add(link);
        }

        return content;
    }

    private void dismissActivePopup() {
        if (guidanceDismissTimer != null) {
            guidanceDismissTimer.stop();
            guidanceDismissTimer = null;
        }
        if (activeGuidancePopup != null && !activeGuidancePopup.isDisposed()) {
            activeGuidancePopup.cancel();
        }
        activeGuidancePopup = null;
    }

    // --- File watcher ---

    private void startFileWatcher(String changeDir, String outputPath) {
        disposeWatcher();
        activeWatcher = new ArtifactFileWatcher(
                changeDir, outputPath,
                () -> {
                    ArtifactOrchestrationService orchestration = project.getService(ArtifactOrchestrationService.class);
                    if (activeChangeName != null) {
                        orchestration.invalidateCache(activeChangeName);
                    }
                    refresh();
                    if (onRefreshRequested != null) onRefreshRequested.run();
                },
                () -> OpenSpecNotifier.info(project, "Generate",
                        "Artifact not detected yet. Right-click chip for options.")
        );
        activeWatcher.start();
    }

    /**
     * Bumped each time the watcher is disposed (every start and every change switch disposes first), so a task watcher
     * whose tracked file was found off the EDT starts only if nothing replaced or stopped it meanwhile. EDT only.
     */
    private int watcherGeneration;

    private void disposeWatcher() {
        watcherGeneration++;
        if (activeWatcher != null) {
            activeWatcher.dispose();
            activeWatcher = null;
        }
    }

    /**
     * Stops the artifact watcher, popover and animations. Runs from {@link #removeNotify()} when the panel leaves the
     * component tree, and from the owning {@link OpenSpecToolWindowPanel#dispose()} so the watcher's Swing timers stop
     * even when the panel was never shown (a headless test's panel is never removed, so removeNotify never fires).
     */
    /** Set once the panel's resources are released, so late callbacks don't start work on a dead panel. */
    private volatile boolean released;

    void releaseResources() {
        released = true;
        if (restoreTimer != null) restoreTimer.stop(); // its refresh would run on a released panel
        disposeAnimations();
        disposeWatcher();
        dismissActivePopup();
    }

    /** Restores the panel a few seconds after Generate All finishes; stopped when the panel is released. */
    private javax.swing.Timer restoreTimer;

    @org.jetbrains.annotations.TestOnly
    void disposeForTest() {
        releaseResources();
    }

    @org.jetbrains.annotations.TestOnly
    void startTaskWatcherForTest(String changeName, String changeDir) {
        startTaskWatcher(changeName, changeDir);
    }

    /** The running watcher's change folder and file ({@code dir|file}), or null when none runs. */
    @org.jetbrains.annotations.TestOnly
    @Nullable String runningWatcherForTest() {
        return activeWatcher != null && activeWatcher.isRunning()
                ? activeWatcher.changeDirForTest() + "|" + activeWatcher.outputPathForTest() : null;
    }

    @org.jetbrains.annotations.TestOnly
    void startFileWatcherForTest(String changeDir, String outputPath) {
        startFileWatcher(changeDir, outputPath);
    }

    @org.jetbrains.annotations.TestOnly
    boolean hasRunningWatcherForTest() {
        return activeWatcher != null && activeWatcher.isRunning();
    }

    // --- Generate All ---

    private void onGenerateAll() {
        if (activeChangeName != null) onGenerateAll(activeChangeName, null, false, null);
    }

    /**
     * Generate All, with a Fast-Forward request for every artifact in the run (null for none). With
     * {@code untilApplyReady} it stops once the change is ready to apply (a Propose or Fast-Forward run) and then runs
     * {@code afterGenerated}; otherwise it completes the change.
     */
    private void onGenerateAll(String changeName, @Nullable String request, boolean untilApplyReady,
                               @Nullable Runnable afterGenerated) {

        // Reset UI state
        disposeAnimations();
        generatingArtifactId = null;
        generateAllInProgress = true;
        cancelGenerationButton.setVisible(true);

        // Count remaining artifacts
        ArtifactOrchestrationService orch = project.getService(ArtifactOrchestrationService.class);
        ChangeArtifactDag currentDag = orch.getCachedArtifactStatus(changeName);
        int totalRemaining = currentDag != null
                ? (int) currentDag.getArtifacts().stream().filter(a -> a.status() != ArtifactStatus.DONE).count()
                : 4;

        // Start elapsed timer
        generateAllStartNanos = System.nanoTime();
        elapsedTimer = new javax.swing.Timer(1000, e -> updateGenerateAllStatus());
        elapsedTimer.start();

        // Update status strip for generation progress
        updateGenerateAllStatusText(0, totalRemaining);

        final int totalCount = totalRemaining;

        GenerateAllListener listener = new GenerateAllListener() {
            private int completedCount = 0;

            @Override
            public void onArtifactStarted(String artifactId, int index, int total) {
                ApplicationManager.getApplication().invokeLater(() -> {
                    if (!isDisplayable()) return;
                    generatingArtifactId = artifactId;
                    updateGenerateAllStatusText(completedCount, totalCount);
                    ArtifactOrchestrationService o = project.getService(ArtifactOrchestrationService.class);
                    ChangeArtifactDag dag = o.getCachedArtifactStatus(changeName);
                    if (dag != null) {
                        refreshPipelineChips(dag);
                    }
                    startPulseAnimation();
                });
            }

            @Override
            public void onArtifactCompleted(String artifactId) {
                ApplicationManager.getApplication().invokeLater(() -> {
                    if (!isDisplayable()) return;
                    completedCount++;
                    generatingArtifactId = null;
                    stopPulseAnimation();
                    updateGenerateAllStatusText(completedCount, totalCount);
                    ArtifactOrchestrationService o = project.getService(ArtifactOrchestrationService.class);
                    ChangeArtifactDag dag = o.getCachedArtifactStatus(changeName);
                    if (dag != null) {
                        refreshPipelineChips(dag);
                    }
                });
            }

            @Override
            public void onAllComplete() {
                ApplicationManager.getApplication().invokeLater(() -> {
                    // Only a released panel is gone; a hidden tool window still finishes the run and what follows it.
                    if (released) return;
                    disposeAnimations();
                    generatingArtifactId = null;
                    generateAllInProgress = false;
                    cancelGenerationButton.setVisible(false);

                    long elapsedSeconds = (System.nanoTime() - generateAllStartNanos) / 1_000_000_000L;

                    // Flash chips green
                    flashPipelineChipsGreen(changeName);

                    // Show completion in status strip briefly
                    verifyStatusLabel.setText(untilApplyReady ? "\u2713 Ready to apply" : "\u2713 All generated");
                    verifyStatusLabel.setForeground(COLOR_SUCCESS);
                    taskProgressStatusLabel.setText(" \u00B7 " + formatElapsed(elapsedSeconds));
                    taskProgressStatusLabel.setVisible(true);

                    // Notify
                    OpenSpecNotifier.generateAllSummary(project, untilApplyReady ? completedCount : totalCount, elapsedSeconds);
                    if (afterGenerated != null) afterGenerated.run();

                    // Restore normal state after 3 seconds
                    if (restoreTimer != null) restoreTimer.stop();
                    restoreTimer = new javax.swing.Timer(3000, ev -> {
                        if (released) return;
                        resetVerifyStatus();
                        refresh();
                        if (onRefreshRequested != null) onRefreshRequested.run();
                    });
                    restoreTimer.setRepeats(false);
                    restoreTimer.start();
                });
            }

            @Override
            public void onError(String artifactId, Exception exception) {
                ApplicationManager.getApplication().invokeLater(() -> {
                    if (!isDisplayable()) return;
                    disposeAnimations();
                    generatingArtifactId = null;
                    generateAllInProgress = false;
                    cancelGenerationButton.setVisible(false);

                    // Show error in status strip
                    String msg = artifactId != null ? artifactId + " failed" : "Generation failed";
                    verifyStatusLabel.setText("\u2717 " + msg);
                    verifyStatusLabel.setForeground(COLOR_ERROR);

                    // Show error chip
                    errorArtifactId = artifactId;
                    ArtifactOrchestrationService o = project.getService(ArtifactOrchestrationService.class);
                    ChangeArtifactDag dag = o.getCachedArtifactStatus(changeName);
                    if (dag != null) {
                        refreshPipelineChips(dag);
                    }

                    // Show error details via notification
                    String detail = exception instanceof AiApiException apiEx ? apiEx.describe() : exception.getMessage();
                    OpenSpecNotifier.error(project, "Generate All", msg + ": " + detail);
                });
            }

            @Override
            public void onCancelled(String artifactId) {
                ApplicationManager.getApplication().invokeLater(() -> {
                    if (!isDisplayable()) return;
                    disposeAnimations();
                    generatingArtifactId = null;
                    generateAllInProgress = false;
                    cancelGenerationButton.setVisible(false);
                    OpenSpecNotifier.notify(project, OpenSpecNotifier.GROUP_GENERATION, "Generate All",
                            "Generation cancelled", com.intellij.notification.NotificationType.INFORMATION);
                    refresh();
                    if (onRefreshRequested != null) onRefreshRequested.run();
                });
            }
        };

        onPool(() -> {
            ArtifactOrchestrationService orchestration = project.getService(ArtifactOrchestrationService.class);
            DirectApiService apiService = project.getService(DirectApiService.class);
            orchestration.generateAllRemaining(changeName, apiService, listener, request, untilApplyReady);
        });
    }

    private void updateGenerateAllStatus() {
        // Called by elapsedTimer every second during Generate All
        if (!generateAllInProgress) return;
        // Status strip is already being updated by the listener callbacks
        // Just update the elapsed time portion
        long elapsed = (System.nanoTime() - generateAllStartNanos) / 1_000_000_000L;
        deliveryModeStatusLabel.setText(" \u00B7 " + formatElapsed(elapsed)
                + deliveryModeStatusText(DeliveryMode.DIRECT_API, "", getSelectedModel()));
    }

    private void updateGenerateAllStatusText(int completed, int total) {
        long elapsed = (System.nanoTime() - generateAllStartNanos) / 1_000_000_000L;
        verifyStatusLabel.setText("Generating " + (completed + 1) + "/" + total + "...");
        verifyStatusLabel.setForeground(COLOR_GENERATING);
        taskProgressStatusLabel.setVisible(false);
        deliveryModeStatusLabel.setText(" \u00B7 " + formatElapsed(elapsed)
                + deliveryModeStatusText(DeliveryMode.DIRECT_API, "", getSelectedModel()));
    }

    private String formatElapsed(long seconds) {
        if (seconds < 60) return seconds + "s";
        return (seconds / 60) + "m " + (seconds % 60) + "s";
    }

    private void onCancelGenerateAll() {
        ArtifactOrchestrationService orchestration = project.getService(ArtifactOrchestrationService.class);
        orchestration.cancelGenerateAll();
    }

    private void refreshPipelineChips(ChangeArtifactDag dag) {
        pipelinePanel.removeAll();
        List<ArtifactInfo> artifacts = dag.getArtifacts();
        for (int i = 0; i < artifacts.size(); i++) {
            ArtifactInfo a = artifacts.get(i);
            ArtifactInfo displayArtifact = a;
            if (a.id().equals(generatingArtifactId) && a.status() != ArtifactStatus.DONE) {
                displayArtifact = new ArtifactInfo(a.id(), a.outputPath(), ArtifactStatus.GENERATING, a.missingDeps());
            } else if (a.id().equals(errorArtifactId) && a.status() != ArtifactStatus.DONE) {
                displayArtifact = new ArtifactInfo(a.id(), a.outputPath(), ArtifactStatus.ERROR, a.missingDeps());
            }
            pipelinePanel.add(createPipelineChip(displayArtifact));
            if (i < artifacts.size() - 1) {
                JBLabel arrow = new JBLabel("\u2192");
                arrow.setForeground(JBColor.GRAY);
                pipelinePanel.add(arrow);
            }
        }
        pipelinePanel.revalidate();
        pipelinePanel.repaint();
    }

    // --- Animation helpers ---

    private void startPulseAnimation() {
        stopPulseAnimation();
        spinnerStep = 0;
        spinnerTimer = new javax.swing.Timer(100, e -> {
            spinnerStep = (spinnerStep + 1) % 12;
            pipelinePanel.repaint();
        });
        spinnerTimer.start();

        pulseTimer = new javax.swing.Timer(600, e -> pipelinePanel.repaint());
        pulseTimer.start();
    }

    private void stopPulseAnimation() {
        if (pulseTimer != null) {
            pulseTimer.stop();
            pulseTimer = null;
        }
        if (spinnerTimer != null) {
            spinnerTimer.stop();
            spinnerTimer = null;
        }
    }

    private void flashPipelineChipsGreen(String changeName) {
        Color flashColor = COLOR_FLASH_GREEN;
        for (Component comp : pipelinePanel.getComponents()) {
            if (comp instanceof JPanel chip) {
                chip.setBorder(BorderFactory.createLineBorder(flashColor, 2, true));
            }
        }
        pipelinePanel.repaint();

        javax.swing.Timer flashTimer = new javax.swing.Timer(300, e -> {
            ArtifactOrchestrationService o = project.getService(ArtifactOrchestrationService.class);
            ChangeArtifactDag dag = o.getCachedArtifactStatus(changeName);
            if (dag != null) {
                refreshPipelineChips(dag);
            }
        });
        flashTimer.setRepeats(false);
        flashTimer.start();
    }

    private void disposeAnimations() {
        stopPulseAnimation();
        if (elapsedTimer != null) {
            elapsedTimer.stop();
            elapsedTimer = null;
        }
        errorArtifactId = null;
    }

    @Override
    public void removeNotify() {
        releaseResources();
        super.removeNotify();
    }

    Icon getSpinnerIcon() {
        return switch (spinnerStep) {
            case 0 -> AllIcons.Process.Step_1;
            case 1 -> AllIcons.Process.Step_2;
            case 2 -> AllIcons.Process.Step_3;
            case 3 -> AllIcons.Process.Step_4;
            case 4 -> AllIcons.Process.Step_5;
            case 5 -> AllIcons.Process.Step_6;
            case 6 -> AllIcons.Process.Step_7;
            case 7 -> AllIcons.Process.Step_8;
            default -> AllIcons.Process.Step_1;
        };
    }
}
