package com.johnnyblabs.openspec.settings;

import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory;
import com.intellij.openapi.fileEditor.OpenFileDescriptor;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.TextBrowseFolderListener;
import com.intellij.openapi.ui.TextFieldWithBrowseButton;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.ui.ContextHelpLabel;
import com.intellij.ui.HyperlinkLabel;
import com.intellij.ui.IdeBorderFactory;
import com.intellij.ui.components.JBCheckBox;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBList;
import com.intellij.util.ui.FormBuilder;
import com.intellij.util.ui.JBUI;
import com.intellij.util.ui.update.UiNotifyConnector;
import com.johnnyblabs.openspec.actions.OpenSpecManageToolsAction;
import com.johnnyblabs.openspec.ai.AiApiException;
import com.johnnyblabs.openspec.ai.AiCredentialStore;
import com.johnnyblabs.openspec.ai.AiModelOptions;
import com.johnnyblabs.openspec.ai.AiProvider;
import com.johnnyblabs.openspec.ai.DirectApiService;
import com.johnnyblabs.openspec.ai.ErrorKind;
import com.johnnyblabs.openspec.ai.ProviderRequestSettings;
import com.johnnyblabs.openspec.dialogs.NewSchemaDialog;
import com.johnnyblabs.openspec.model.SchemaInfo;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.SchemaService;
import com.johnnyblabs.openspec.services.WorkflowProfileService;
import com.johnnyblabs.openspec.services.WorkflowProfileSwitchService;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.OpenSpecNotifier;
import com.johnnyblabs.openspec.util.OpenSpecTerminalLauncher;
import com.johnnyblabs.openspec.util.PluginVersions;
import org.jetbrains.annotations.Nullable;
import com.intellij.notification.NotificationAction;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;

import com.intellij.ui.JBColor;

import org.jetbrains.annotations.TestOnly;

import javax.swing.*;
import java.awt.*;
import java.util.List;

public class OpenSpecSettingsPanel {

    private static final Logger LOG = Logger.getInstance(OpenSpecSettingsPanel.class);
    static final String API_KEY_MASK = "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022";

    private final JPanel mainPanel;
    /** Set once the panel is first shown in the Settings dialog; CLI-backed loads wait for it (see onFirstShown). */
    private boolean firstShown;

    // CLI section
    private final TextFieldWithBrowseButton cliPathField;
    private final JBLabel cliStatusLabel;
    /** Where the project's skills are, read once the panel is showing (no install action here). */
    private final com.johnnyblabs.openspec.dialogs.SkillsScopeLine scopeLine;
    /** The About line: this plugin's version, the CLI it targets, and the CLI detected on this machine. */
    private final JBLabel aboutLabel;

    // General section
    /**
     * Workflow profile combo. Replaces the pre-1.x "Schema profile:" combo that was
     * populated with {@code ["", "spec-driven"]} (schema-flavored values fed into the
     * workflow profile CLI API). Now populated with {@code ["", "core", "custom"]} —
     * the OpenSpec workflow profile presets. Persisted via
     * {@link OpenSpecSettings#getProfile()}.
     */
    private final JComboBox<String> profileCombo;
    private final JBLabel profileCliUnavailableLabel;
    private final JBLabel profileOrphanHelpLabel;
    private JButton customizeWorkflowsButton;
    private JPanel customizeBanner;
    private JButton customizeDoneButton;
    private TerminalLauncher terminalLauncher = OpenSpecTerminalLauncher::launchCommand;
    private final JSpinner cliTimeoutSpinner;
    private final JBCheckBox autoRefreshCheckbox;

    /**
     * Workflow profile presets the combo offers as switch targets. Empty string means
     * "use CLI's active profile." Only CLI-accepted presets are listed — selecting an
     * entry triggers {@code openspec config profile <preset>}, and unaccepted values
     * would fail on apply. {@code "custom"} is intentionally absent: the CLI rejects
     * {@code openspec config profile custom} ("Unknown profile preset 'custom'. Available
     * presets: core"). A persisted legacy {@code "custom"} value renders as an orphan
     * (see {@link #setProfile} + {@link WorkflowProfileRenderer}).
     */
    static final java.util.List<String> WORKFLOW_PROFILE_PRESETS =
            java.util.List.of("", "core");

    // Direct API section
    private HyperlinkLabel manageAiToolsLink;
    private JComboBox<String> aiProviderCombo;
    private JPasswordField apiKeyField;
    private JComboBox<String> aiModelCombo;
    private JBLabel aiTestResultLabel;
    // Shown when the provider's own complete model list, fetched by Test, doesn't hold the selected model.
    private JBLabel aiModelHintLabel;
    // The last list Test fetched; forgotten when the provider, the key or the provider's request settings change,
    // since the list may no longer describe them.
    private @org.jetbrains.annotations.Nullable List<String> fetchedModels;
    private boolean fetchedModelsComplete;
    // Bumped whenever the fetched list is forgotten, so a fetch started before that (before a provider switch or a
    // key edit) can't apply its result.
    private int fetchGeneration;
    // Bumped by each Test, so a discarded late result clears the result line only when no newer Test is running.
    private int testRun;
    // True while the panel itself writes the saved-key placeholder, which is not a key edit.
    private boolean settingKeyPlaceholder;
    // The hint's plain text while shown, else null (the label holds it wrapped as HTML).
    private @org.jetbrains.annotations.Nullable String modelHint;
    // Claude-only: the workspace for keys that aren't scoped to one (sent as anthropic-workspace-id).
    private com.intellij.ui.components.JBTextField aiWorkspaceField;
    private JBLabel aiWorkspaceLabel;
    private JBLabel aiWorkspaceHelpLabel;
    // OpenAI-only: the organization and project for legacy user keys or multi-org users (sent as
    // OpenAI-Organization / OpenAI-Project). An unexpected prefix warns below the field but never blocks.
    private com.intellij.ui.components.JBTextField aiOpenAiOrgField;
    private JBLabel aiOpenAiOrgLabel;
    private JBLabel aiOpenAiOrgWarning;
    private com.intellij.ui.components.JBTextField aiOpenAiProjectField;
    private JBLabel aiOpenAiProjectLabel;
    private JBLabel aiOpenAiProjectWarning;
    private JBLabel aiOpenAiHelpLabel;


    // Config Profile section
    private JBLabel profileNameLabel;
    private JPanel workflowListPanel;
    private JBLabel profileFallbackLabel;

    // Schema section
    private JBList<SchemaInfo> schemaList;
    private boolean schemaManagementSupported;
    private DefaultListModel<SchemaInfo> schemaListModel;
    private JComboBox<String> defaultSchemaCombo;
    /** What the setting does now that a new change follows the project's config.yaml, as the CLI does. */
    static final String DEFAULT_SCHEMA_TOOLTIP = "The schema written to config.yaml when the plugin sets up a project"
            + " without the OpenSpec CLI. New changes use the schema in the project's config.yaml, as openspec new change does.";
    private JButton forkButton;
    private JButton newSchemaButton;
    private JButton refreshSchemasButton;
    private JButton validateSchemaButton;
    private JButton openTemplatesButton;
    private JBLabel schemaValidationResultLabel;
    private java.util.Map<String, com.johnnyblabs.openspec.model.SchemaResolution> schemaOrigins = java.util.Map.of();
    private JBLabel schemaUnsupportedLabel;
    private JPanel schemasContentPanel;

    // State
    private final Project project;

    public OpenSpecSettingsPanel(Project project) {
        this.project = project;

        // --- CLI Section ---
        cliPathField = new TextFieldWithBrowseButton();
        cliPathField.addBrowseFolderListener(
                new TextBrowseFolderListener(
                        FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor(),
                        project));
        cliPathField.setToolTipText(com.johnnyblabs.openspec.util.CliInstallHints.cliPathTooltip(com.intellij.openapi.util.SystemInfo.isWindows));

        JButton detectButton = new JButton("Detect");
        detectButton.addActionListener(e -> detectCli(true));

        JPanel cliPathRow = new JPanel();
        cliPathRow.setLayout(new BoxLayout(cliPathRow, BoxLayout.X_AXIS));
        cliPathRow.add(cliPathField);
        cliPathRow.add(Box.createHorizontalStrut(4));
        cliPathRow.add(detectButton);

        cliStatusLabel = new JBLabel("Checking...");
        scopeLine = new com.johnnyblabs.openspec.dialogs.SkillsScopeLine(project, null);
        aboutLabel = new JBLabel(aboutText(null));
        aboutLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        JPanel cliSection = FormBuilder.createFormBuilder()
                .addLabeledComponent(new JBLabel("CLI path:"), cliPathRow)
                .addComponent(cliStatusLabel)
                .addComponent(scopeLine.component())
                .addComponent(aboutLabel)
                .getPanel();
        cliSection.setBorder(IdeBorderFactory.createTitledBorder("OpenSpec CLI"));

        // --- General Section ---
        profileCombo = new JComboBox<>(new DefaultComboBoxModel<>(
                WORKFLOW_PROFILE_PRESETS.toArray(new String[0])));
        profileCombo.setEditable(false);
        profileCombo.setRenderer(new WorkflowProfileRenderer());

        // Label combining "Workflow profile:" + ContextHelpLabel "?" icon
        JPanel profileLabelPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, JBUI.scale(4), 0));
        profileLabelPanel.add(new JBLabel("Workflow profile:"));
        profileLabelPanel.add(ContextHelpLabel.createWithLink(
                "Workflow profile",
                "Workflow profiles control which OpenSpec workflows are installed for your AI tools. " +
                        "Core ships a small essential set to keep AI context windows lean. " +
                        "To use additional workflows, click \"Customize workflows…\" — " +
                        "the OpenSpec CLI will show you what's available. " +
                        "Switching profiles is a two-step process: change profile, then run " +
                        "`openspec update` to install the corresponding skills.",
                "Read the full guide",
                () -> com.intellij.ide.BrowserUtil.browse(
                        com.johnnyblabs.openspec.statusbar.OpenSpecProfileStatusBarWidget.DOCS_URL)));

        // Inline message shown when the CLI is unavailable
        profileCliUnavailableLabel = new JBLabel("Install OpenSpec CLI to switch profiles.");
        profileCliUnavailableLabel.setForeground(JBUI.CurrentTheme.ContextHelp.FOREGROUND);
        profileCliUnavailableLabel.setVisible(false);

        // Inline recovery help shown when an orphan (legacy persisted preset no longer
        // accepted by the CLI, e.g. "custom" from plugin v0.2.10) is the selected combo
        // value. Paired with Apply being disabled while the orphan is selected — see
        // OpenSpecConfigurable.isModified().
        profileOrphanHelpLabel = new JBLabel(
                "This entry is from a previous plugin version. Pick \"core\" to switch to the supported preset.");
        profileOrphanHelpLabel.setForeground(JBUI.CurrentTheme.ContextHelp.FOREGROUND);
        profileOrphanHelpLabel.setVisible(false);

        // Combo + Customize workflows… button on a single row. The button launches the
        // CLI's interactive picker in IntelliJ's Terminal tool window — see
        // onCustomizeWorkflowsClicked().
        customizeWorkflowsButton = new JButton("Customize workflows…");
        customizeWorkflowsButton.addActionListener(e -> onCustomizeWorkflowsClicked());
        JPanel profileComboRow = new JPanel();
        profileComboRow.setLayout(new BoxLayout(profileComboRow, BoxLayout.X_AXIS));
        profileComboRow.add(profileCombo);
        profileComboRow.add(Box.createHorizontalStrut(JBUI.scale(4)));
        profileComboRow.add(customizeWorkflowsButton);

        customizeBanner = buildCustomizeBanner();

        cliTimeoutSpinner = new JSpinner(new SpinnerNumberModel(30, 1, 3600, 1));

        autoRefreshCheckbox = new JBCheckBox("Auto-refresh tool window on file changes");

        JPanel generalSection = FormBuilder.createFormBuilder()
                .addLabeledComponent(profileLabelPanel, profileComboRow)
                .addComponentToRightColumn(profileCliUnavailableLabel)
                .addComponentToRightColumn(profileOrphanHelpLabel)
                .addComponentToRightColumn(customizeBanner)
                .addLabeledComponent(new JBLabel("CLI Timeout (seconds):"), cliTimeoutSpinner)
                .addComponent(autoRefreshCheckbox)
                .getPanel();
        generalSection.setBorder(IdeBorderFactory.createTitledBorder("General"));

        // --- Config Profile Section ---
        JPanel configProfileSection = buildConfigProfileSection();

        // Wire profile combo to refresh dependent UI on selection change.
        profileCombo.addActionListener(e -> {
            refreshConfigProfileSection();
            updateOrphanHelpVisibility();
        });

        // --- Direct API Section ---
        JPanel directApiSection = buildDirectApiSection();

        // --- Setup Wizard + Manage Tools shortcuts ---
        JButton wizardButton = new JButton("Run Setup Wizard...");
        wizardButton.addActionListener(e -> {
            com.johnnyblabs.openspec.dialogs.SetupWizardDialog dialog =
                    new com.johnnyblabs.openspec.dialogs.SetupWizardDialog(project);
            dialog.show();
        });
        JButton manageToolsButton = new JButton("Manage AI Tools...");
        manageToolsButton.addActionListener(e -> {
            com.johnnyblabs.openspec.dialogs.ManageAiToolsDialog dialog =
                    new com.johnnyblabs.openspec.dialogs.ManageAiToolsDialog(project);
            dialog.show();
        });
        JPanel wizardRow = new JPanel(new FlowLayout(FlowLayout.LEFT, JBUI.scale(4), 0));
        wizardRow.add(wizardButton);
        wizardRow.add(manageToolsButton);

        // --- Schemas Section ---
        JPanel schemasSection = buildSchemasSection();

        // --- Assemble main panel ---
        mainPanel = new JPanel();
        mainPanel.setLayout(new BoxLayout(mainPanel, BoxLayout.Y_AXIS));
        wizardRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        cliSection.setAlignmentX(Component.LEFT_ALIGNMENT);
        generalSection.setAlignmentX(Component.LEFT_ALIGNMENT);
        configProfileSection.setAlignmentX(Component.LEFT_ALIGNMENT);
        schemasSection.setAlignmentX(Component.LEFT_ALIGNMENT);
        directApiSection.setAlignmentX(Component.LEFT_ALIGNMENT);
        mainPanel.add(wizardRow);
        mainPanel.add(Box.createVerticalStrut(8));
        mainPanel.add(cliSection);
        mainPanel.add(Box.createVerticalStrut(4));
        mainPanel.add(generalSection);
        mainPanel.add(Box.createVerticalStrut(4));
        mainPanel.add(configProfileSection);
        mainPanel.add(Box.createVerticalStrut(4));
        mainPanel.add(schemasSection);
        mainPanel.add(Box.createVerticalStrut(4));
        mainPanel.add(directApiSection);

        // Initialize state
        // The CLI-backed loads wait until the panel is actually showing in the Settings dialog: only then can their
        // results be posted with the dialog's modality (see uiModality()).
        UiNotifyConnector.doWhenFirstShown(mainPanel, this::onFirstShown);
        onProviderChanged();
    }

    /** First time the panel is shown: run the CLI-backed loads that construction deferred. */
    private void onFirstShown() {
        firstShown = true;
        // Same order as construction used: the loads read the current detection state before detectCli() re-runs
        // detection (which marks the CLI unavailable until its probe finishes).
        refreshConfigProfileSection();
        updateSchemaSectionVisibility();
        detectCli(false);
        scopeLine.refresh(uiModality(), ignored -> !mainPanel.isDisplayable());
    }

    /** Headless stand-in for the panel being shown in the Settings dialog (a light test can't show a window). */
    @TestOnly
    void simulateFirstShownForTest() {
        onFirstShown();
    }

    private JPanel buildConfigProfileSection() {
        profileNameLabel = new JBLabel(" ");

        workflowListPanel = new JPanel();
        workflowListPanel.setLayout(new BoxLayout(workflowListPanel, BoxLayout.Y_AXIS));

        profileFallbackLabel = new JBLabel("CLI required for profile details");
        profileFallbackLabel.setForeground(new JBColor(new Color(180, 80, 0), new Color(230, 160, 80)));
        profileFallbackLabel.setVisible(false);

        JPanel panel = FormBuilder.createFormBuilder()
                .addLabeledComponent(new JBLabel("Active profile:"), profileNameLabel)
                .addComponent(workflowListPanel)
                .addComponent(profileFallbackLabel)
                .getPanel();
        panel.setBorder(IdeBorderFactory.createTitledBorder("Config Profile"));

        // Load initial profile details
        refreshConfigProfileSection();

        return panel;
    }

    /**
     * View model for the Config Profile section \u2014 the active profile name and its workflows, or a
     * fallback marker (carrying the locally-stored name) when the CLI is unavailable. Has NO
     * description field: OpenSpec models no profile-description concept, so the section shows name +
     * workflows only.
     */
    record ConfigProfileView(String displayName, List<String> workflows, boolean fallback) {}

    /**
     * Resolves what the Config Profile section should show, off the EDT. Sources the active profile
     * name and workflows from {@link WorkflowProfileService} (which reads {@code openspec config list
     * --json}) \u2014 the same source the status-bar profile widget uses \u2014 and returns a fallback view
     * carrying the locally-stored name when the CLI is unavailable. Pure and static so it can be
     * unit-tested without a Swing panel. NB: {@code openspec config profile --json} is deliberately
     * NOT used \u2014 that option does not exist in OpenSpec.
     */
    static ConfigProfileView computeConfigProfileView(CliDetectionService detection,
                                                      WorkflowProfileService profileService,
                                                      String localProfileName) {
        String local = localProfileName != null ? localProfileName : "";
        if (detection == null || !detection.isAvailable() || profileService == null) {
            return new ConfigProfileView(local, List.of(), true);
        }
        profileService.refresh();
        return new ConfigProfileView(profileService.getActiveProfileName(),
                List.copyOf(profileService.getActiveWorkflows()), false);
    }

    /**
     * Refreshes the Config Profile section from {@link WorkflowProfileService} (off the EDT), the same
     * source the status-bar profile widget uses. Falls back to the locally-stored profile name when
     * the CLI is unavailable.
     */
    void refreshConfigProfileSection() {
        CliDetectionService detection = project.getService(CliDetectionService.class);
        WorkflowProfileService profileService = project.getService(WorkflowProfileService.class);
        String localProfile = getProfile();
        // Loading state (EDT): show the local name, drop stale workflows, hide the fallback marker.
        profileNameLabel.setText(localProfile.isEmpty() ? "(default)" : localProfile);
        workflowListPanel.removeAll();
        workflowListPanel.revalidate();
        workflowListPanel.repaint();
        profileFallbackLabel.setVisible(false);
        if (!firstShown) {
            return; // the CLI read runs once the dialog is showing (onFirstShown), so its result can reach it
        }

        ModalityState modality = uiModality(); // captured on the EDT, before leaving it
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            ConfigProfileView view;
            try {
                view = computeConfigProfileView(detection, profileService, localProfile);
            } catch (Exception ex) {
                LOG.debug("Failed to load profile details", ex);
                view = new ConfigProfileView(localProfile, List.of(), true);
            }
            ConfigProfileView finalView = view;
            ApplicationManager.getApplication().invokeLater(() -> applyConfigProfileView(finalView), modality);
        });
    }

    /** Renders a {@link ConfigProfileView} into the section. EDT only. */
    private void applyConfigProfileView(ConfigProfileView view) {
        workflowListPanel.removeAll();
        if (view.fallback()) {
            profileNameLabel.setText(view.displayName().isEmpty() ? "(not set)" : view.displayName());
            profileFallbackLabel.setVisible(true);
            workflowListPanel.revalidate();
            workflowListPanel.repaint();
            return;
        }
        profileNameLabel.setText(view.displayName().isEmpty() ? "(default)" : view.displayName());
        profileFallbackLabel.setVisible(false);
        if (view.workflows().isEmpty()) {
            JBLabel noWorkflows = new JBLabel("No workflow information available");
            noWorkflows.setForeground(JBUI.CurrentTheme.ContextHelp.FOREGROUND);
            workflowListPanel.add(noWorkflows);
        } else {
            for (String workflow : view.workflows()) {
                workflowListPanel.add(new JBLabel("  \u2022 " + workflow));
            }
        }
        workflowListPanel.revalidate();
        workflowListPanel.repaint();
    }

    private JPanel buildSchemasSection() {
        schemaListModel = new DefaultListModel<>();
        schemaList = new JBList<>(schemaListModel);
        schemaList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof SchemaInfo info) {
                    setText(schemaRowLabel(info, schemaOrigins.get(info.name())));
                }
                return this;
            }
        });
        schemaList.setVisibleRowCount(4);
        schemaList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateSelectionActions();
            }
        });

        defaultSchemaCombo = new JComboBox<>();
        defaultSchemaCombo.setEditable(true);
        defaultSchemaCombo.setToolTipText(DEFAULT_SCHEMA_TOOLTIP);

        forkButton = new JButton("Fork");
        forkButton.addActionListener(e -> forkSelectedSchema());

        newSchemaButton = new JButton("New...");
        newSchemaButton.addActionListener(e -> createNewSchema());

        refreshSchemasButton = new JButton("Refresh");
        refreshSchemasButton.addActionListener(e -> refreshSchemaList());

        validateSchemaButton = new JButton("Validate");
        validateSchemaButton.setToolTipText("Check the selected schema's structure and templates (openspec schema validate)");
        validateSchemaButton.addActionListener(e -> validateSelectedSchema());

        openTemplatesButton = new JButton("Open Templates");
        openTemplatesButton.setToolTipText("Open the selected schema's artifact templates in the editor");
        openTemplatesButton.addActionListener(e -> openSelectedSchemaTemplates());

        JPanel buttonRow = new JPanel(new FlowLayout(FlowLayout.LEFT, JBUI.scale(4), 0));
        buttonRow.add(forkButton);
        buttonRow.add(newSchemaButton);
        buttonRow.add(validateSchemaButton);
        buttonRow.add(openTemplatesButton);
        buttonRow.add(refreshSchemasButton);

        schemaUnsupportedLabel = new JBLabel("Schema management requires OpenSpec CLI v1.3.0+");
        schemaUnsupportedLabel.setForeground(new JBColor(new Color(180, 80, 0), new Color(230, 160, 80)));

        schemasContentPanel = new JPanel();
        schemasContentPanel.setLayout(new BoxLayout(schemasContentPanel, BoxLayout.Y_AXIS));

        JScrollPane scrollPane = new JScrollPane(schemaList);
        scrollPane.setAlignmentX(Component.LEFT_ALIGNMENT);
        schemasContentPanel.add(scrollPane);

        JPanel defaultRow = new JPanel(new FlowLayout(FlowLayout.LEFT, JBUI.scale(4), 0));
        defaultRow.add(new JBLabel("Default schema:"));
        defaultRow.add(defaultSchemaCombo);
        defaultRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        schemasContentPanel.add(defaultRow);

        buttonRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        schemasContentPanel.add(buttonRow);

        schemaValidationResultLabel = new JBLabel();
        schemaValidationResultLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        schemaValidationResultLabel.setBorder(JBUI.Borders.emptyLeft(4));
        schemaValidationResultLabel.setVisible(false);
        schemasContentPanel.add(schemaValidationResultLabel);

        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        schemaUnsupportedLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        schemasContentPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(schemaUnsupportedLabel);
        panel.add(schemasContentPanel);
        panel.setBorder(IdeBorderFactory.createTitledBorder("Schemas"));

        // Initial state — will be updated after CLI detection
        updateSchemaSectionVisibility();

        return panel;
    }

    /**
     * Fork, Validate and Open Templates act on the selected schema, so they're enabled only while one is selected —
     * otherwise a click would silently do nothing. New and Refresh don't need a selection.
     */
    private void updateSelectionActions() {
        boolean enabled = schemaManagementSupported && schemaList.getSelectedValue() != null;
        String hint = enabled ? null : "Select a schema in the list first";
        forkButton.setEnabled(enabled);
        validateSchemaButton.setEnabled(enabled);
        openTemplatesButton.setEnabled(enabled);
        forkButton.setToolTipText(hint);
        validateSchemaButton.setToolTipText(enabled
                ? "Check the selected schema's structure and templates (openspec schema validate)" : hint);
        openTemplatesButton.setToolTipText(enabled ? "Open the selected schema's artifact templates in the editor" : hint);
    }

    private void updateSchemaSectionVisibility() {
        SchemaService schemaService = project.getService(SchemaService.class);
        boolean supported = schemaService != null && schemaService.isSchemaSupported();
        schemaUnsupportedLabel.setVisible(!supported);
        schemasContentPanel.setVisible(supported);
        schemaManagementSupported = supported;
        newSchemaButton.setEnabled(supported);
        refreshSchemasButton.setEnabled(supported);
        updateSelectionActions();
        if (supported) {
            loadSchemaList();
        }
    }

    /**
     * The modality to post background results back with. A plain {@code invokeLater} from a pooled thread is
     * NON_MODAL, and the platform holds it until the modal Settings dialog closes, so the update would land on a panel
     * nobody can see. Capture this on the EDT, before leaving it, from code that runs while the dialog is showing: a
     * user action, or the first-shown callback. (During construction the dialog isn't showing yet, which is why the
     * initial loads are deferred to {@link #onFirstShown()}.)
     */
    private static ModalityState uiModality() {
        return ModalityState.current();
    }

    private void loadSchemaList() {
        if (!firstShown) {
            return; // loaded once the dialog is showing (onFirstShown), so the result can reach it
        }
        SchemaService schemaService = project.getService(SchemaService.class);
        if (schemaService == null) return;

        ModalityState modality = uiModality(); // captured on the EDT, before leaving it
        com.intellij.openapi.application.ApplicationManager.getApplication().executeOnPooledThread(() -> {
            List<SchemaInfo> schemas = schemaService.listSchemas();
            // Provenance rides the same cache lifecycle as the listing (cleared on fork/init).
            java.util.Map<String, com.johnnyblabs.openspec.model.SchemaResolution> origins = new java.util.HashMap<>();
            for (SchemaInfo info : schemas) {
                com.johnnyblabs.openspec.model.SchemaResolution resolution =
                        schemaService.getSchemaResolution(info.name());
                if (resolution != null) {
                    origins.put(info.name(), resolution);
                }
            }
            com.intellij.openapi.application.ApplicationManager.getApplication().invokeLater(() -> {
                schemaOrigins = origins;
                schemaListModel.clear();
                defaultSchemaCombo.removeAllItems();
                for (SchemaInfo info : schemas) {
                    schemaListModel.addElement(info);
                    defaultSchemaCombo.addItem(info.name());
                }
                // Restore default selection
                OpenSpecSettings settings = OpenSpecSettings.getInstance(project);
                String defaultSchema = settings.getDefaultSchema();
                if (defaultSchema != null && !defaultSchema.isEmpty()) {
                    defaultSchemaCombo.setSelectedItem(defaultSchema);
                }
            }, modality);
        });
    }

    /**
     * Row label for the schemas list: name — description (built-in) [origin]. The origin
     * tag comes from {@code openspec schema which} and is omitted when provenance is
     * unavailable; a project/user copy that shadows another source says so explicitly.
     */
    static String schemaRowLabel(SchemaInfo info,
                                 com.johnnyblabs.openspec.model.SchemaResolution resolution) {
        String label = info.name();
        if (!info.description().isEmpty()) {
            label += " — " + info.description();
        }
        if (info.isBuiltIn()) {
            label += " (built-in)";
        }
        if (resolution != null && resolution.source() != null && !resolution.source().isEmpty()) {
            label += resolution.isShadowing()
                    ? "  [" + resolution.source() + ", shadows " + String.join(", ", resolution.shadowedSources()) + "]"
                    : "  [" + resolution.source() + "]";
        }
        return label;
    }

    /**
     * Inline HTML for a schema validation report: a green confirmation for a valid schema,
     * or one line per issue with its severity and offending path. CLI-failure reports are
     * not rendered here — they go to the notification surface.
     */
    static String formatValidationReport(com.johnnyblabs.openspec.model.SchemaValidationReport report) {
        if (report.valid()) {
            return "<html>Schema '" + escapeHtml(report.name()) + "' is valid.</html>";
        }
        StringBuilder html = new StringBuilder("<html>Schema '")
                .append(escapeHtml(report.name())).append("' has ")
                .append(report.issues().size())
                .append(report.issues().size() == 1 ? " problem:" : " problems:");
        for (com.johnnyblabs.openspec.model.SchemaValidationReport.Issue issue : report.issues()) {
            html.append("<br>&nbsp;&nbsp;")
                    .append(escapeHtml(issue.level().toUpperCase(java.util.Locale.ROOT)))
                    .append(' ').append(escapeHtml(issue.path()))
                    .append(" — ").append(escapeHtml(firstLine(issue.message())));
        }
        return html.append("</html>").toString();
    }

    private static String firstLine(String s) {
        int nl = s.indexOf('\n');
        return nl >= 0 ? s.substring(0, nl) : s;
    }

    private static String escapeHtml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private void validateSelectedSchema() {
        SchemaInfo selected = schemaList.getSelectedValue();
        if (selected == null) return;
        SchemaService schemaService = project.getService(SchemaService.class);
        if (schemaService == null) return;

        ModalityState modality = uiModality(); // captured on the EDT, before leaving it
        com.intellij.openapi.application.ApplicationManager.getApplication().executeOnPooledThread(() -> {
            com.johnnyblabs.openspec.model.SchemaValidationReport report =
                    schemaService.validateSchema(selected.name());
            com.intellij.openapi.application.ApplicationManager.getApplication().invokeLater(() -> {
                if (report.isCliFailure()) {
                    schemaValidationResultLabel.setVisible(false);
                    com.johnnyblabs.openspec.util.OpenSpecNotifier.error(project,
                            "Schema validation failed to run: " + report.cliError());
                    return;
                }
                schemaValidationResultLabel.setText(formatValidationReport(report));
                schemaValidationResultLabel.setVisible(true);
            }, modality);
        });
    }

    private void openSelectedSchemaTemplates() {
        SchemaInfo selected = schemaList.getSelectedValue();
        if (selected == null) return;
        SchemaService schemaService = project.getService(SchemaService.class);
        if (schemaService == null) return;

        ModalityState modality = uiModality(); // captured on the EDT, before leaving it
        com.intellij.openapi.application.ApplicationManager.getApplication().executeOnPooledThread(() -> {
            java.util.Map<String, String> templates = schemaService.resolveTemplates(selected.name());
            com.intellij.openapi.application.ApplicationManager.getApplication().invokeLater(() -> {
                if (templates == null) {
                    com.johnnyblabs.openspec.util.OpenSpecNotifier.error(project,
                            "Could not resolve templates for schema '" + selected.name() + "'");
                    return;
                }
                java.util.List<String> missing = new java.util.ArrayList<>();
                for (java.util.Map.Entry<String, String> entry : templates.entrySet()) {
                    VirtualFile file = LocalFileSystem.getInstance().refreshAndFindFileByPath(entry.getValue());
                    if (file != null) {
                        new OpenFileDescriptor(project, file).navigate(true);
                    } else {
                        // Creation is the CLI's job (schema init scaffolds templates) — report, don't create.
                        missing.add(entry.getKey() + ": " + entry.getValue());
                    }
                }
                if (!missing.isEmpty()) {
                    com.johnnyblabs.openspec.util.OpenSpecNotifier.warn(project,
                            "Template file(s) not found on disk — " + String.join("; ", missing));
                }
            }, modality);
        });
    }

    private void forkSelectedSchema() {
        SchemaInfo selected = schemaList.getSelectedValue();
        if (selected == null) return;

        String forkName = JOptionPane.showInputDialog(mainPanel, "Fork name:", "Fork Schema",
                JOptionPane.PLAIN_MESSAGE);
        if (forkName == null || forkName.isBlank()) return;

        SchemaService schemaService = project.getService(SchemaService.class);
        if (schemaService == null) return;

        ModalityState modality = uiModality(); // captured on the EDT, before leaving it
        com.intellij.openapi.application.ApplicationManager.getApplication().executeOnPooledThread(() -> {
            String path = schemaService.forkSchema(selected.name(), forkName.trim());
            com.intellij.openapi.application.ApplicationManager.getApplication().invokeLater(() -> {
                if (path != null) {
                    loadSchemaList();
                    LocalFileSystem.getInstance().refreshAndFindFileByPath(path);
                    VirtualFile file = LocalFileSystem.getInstance().findFileByPath(path);
                    if (file != null) {
                        new OpenFileDescriptor(project, file).navigate(true);
                    }
                }
            }, modality);
        });
    }

    private void createNewSchema() {
        NewSchemaDialog dialog = new NewSchemaDialog(project);
        if (!dialog.showAndGet()) return;

        String name = dialog.getSchemaName();
        String description = dialog.getDescription();
        java.util.List<String> artifacts = dialog.getSelectedArtifacts();
        SchemaService schemaService = project.getService(SchemaService.class);
        if (schemaService == null) return;

        ModalityState modality = uiModality(); // captured on the EDT, before leaving it
        com.intellij.openapi.application.ApplicationManager.getApplication().executeOnPooledThread(() -> {
            String path = schemaService.initSchema(name, description, artifacts);
            com.intellij.openapi.application.ApplicationManager.getApplication().invokeLater(() -> {
                if (path != null) {
                    loadSchemaList();
                    LocalFileSystem.getInstance().refreshAndFindFileByPath(path);
                    VirtualFile file = LocalFileSystem.getInstance().findFileByPath(path);
                    if (file != null) {
                        new OpenFileDescriptor(project, file).navigate(true);
                    }
                }
            }, modality);
        });
    }

    private void refreshSchemaList() {
        // A reload rebuilds the list and drops the selection, so a validation result would no longer sit next to the
        // schema it describes — clear it.
        schemaValidationResultLabel.setText("");
        schemaValidationResultLabel.setVisible(false);
        SchemaService schemaService = project.getService(SchemaService.class);
        if (schemaService != null) {
            schemaService.clearCache();
        }
        loadSchemaList();
    }

    /** The Direct API section's help: what it is, that it's optional, and that an agent needs no key. */
    static final String DIRECT_API_HELP = "Generate specs and artifacts inside the IDE with your own API key. "
            + "Optional: an agent like Claude Code needs no key. Prompts are copied for it to paste.";
    static final String MANAGE_AI_TOOLS_LINK = "Manage AI Tools\u2026";

    private JPanel buildDirectApiSection() {
        JBLabel helpLabel = new JBLabel(
                "<html><body style='width:" + JBUI.scale(400) + "px'>" + DIRECT_API_HELP + "</body></html>");
        helpLabel.setForeground(JBUI.CurrentTheme.ContextHelp.FOREGROUND);
        manageAiToolsLink = new HyperlinkLabel(MANAGE_AI_TOOLS_LINK);
        // A modal dialog over the modal Settings dialog, which the platform allows.
        manageAiToolsLink.addHyperlinkListener(e -> OpenSpecManageToolsAction.showFromModal(project));

        // Provider dropdown with display names
        aiProviderCombo = new JComboBox<>();
        for (AiProvider p : AiProvider.values()) {
            aiProviderCombo.addItem(p.getDisplayName());
        }
        aiProviderCombo.addActionListener(e -> onProviderChanged());

        // API key + test button
        apiKeyField = new JPasswordField(30);
        JButton testButton = new JButton("Test");
        testButton.addActionListener(e -> testApiConnection());

        JPanel apiKeyRow = new JPanel();
        apiKeyRow.setLayout(new BoxLayout(apiKeyRow, BoxLayout.X_AXIS));
        apiKeyRow.add(apiKeyField);
        apiKeyRow.add(Box.createHorizontalStrut(4));
        apiKeyRow.add(testButton);

        // Model dropdown
        aiModelCombo = new JComboBox<>();
        aiModelCombo.setEditable(true);

        aiTestResultLabel = new JBLabel(" ");
        aiModelHintLabel = warningLabel();
        aiModelCombo.addActionListener(e -> refreshModelHint());

        aiWorkspaceField = new com.intellij.ui.components.JBTextField(30);
        aiWorkspaceField.getEmptyText().setText("wrkspc_\u2026");
        aiWorkspaceLabel = new JBLabel(WORKSPACE_ID_LABEL + ":");
        aiWorkspaceHelpLabel = new JBLabel(WORKSPACE_ID_HELP);
        aiWorkspaceHelpLabel.setForeground(JBUI.CurrentTheme.ContextHelp.FOREGROUND);

        aiOpenAiOrgField = new com.intellij.ui.components.JBTextField(30);
        aiOpenAiOrgField.getEmptyText().setText(OPENAI_ORG_PREFIX + "\u2026");
        aiOpenAiOrgLabel = new JBLabel(OPENAI_ORG_LABEL + ":");
        aiOpenAiOrgWarning = warningLabel();
        aiOpenAiProjectField = new com.intellij.ui.components.JBTextField(30);
        aiOpenAiProjectField.getEmptyText().setText(OPENAI_PROJECT_PREFIX + "\u2026");
        aiOpenAiProjectLabel = new JBLabel(OPENAI_PROJECT_LABEL + ":");
        aiOpenAiProjectWarning = warningLabel();
        aiOpenAiHelpLabel = new JBLabel(OPENAI_SCOPE_HELP);
        aiOpenAiHelpLabel.setForeground(JBUI.CurrentTheme.ContextHelp.FOREGROUND);
        watchPrefix(aiOpenAiOrgField, aiOpenAiOrgWarning, OpenSpecSettingsPanel::validateOpenAiOrganization);
        watchPrefix(aiOpenAiProjectField, aiOpenAiProjectWarning, OpenSpecSettingsPanel::validateOpenAiProject);
        for (javax.swing.text.JTextComponent scope : List.of(apiKeyField, aiWorkspaceField, aiOpenAiOrgField,
                aiOpenAiProjectField)) {
            scope.getDocument().addDocumentListener(new com.intellij.ui.DocumentAdapter() {
                @Override
                protected void textChanged(@org.jetbrains.annotations.NotNull javax.swing.event.DocumentEvent e) {
                    if (!settingKeyPlaceholder) {
                        forgetFetchedModels();
                    }
                }
            });
        }

        JPanel panel = FormBuilder.createFormBuilder()
                .addComponent(helpLabel)
                .addComponent(manageAiToolsLink)
                .addVerticalGap(8)
                .addLabeledComponent(new JBLabel("Provider:"), aiProviderCombo)
                .addLabeledComponent(new JBLabel("API key:"), apiKeyRow)
                .addLabeledComponent(aiWorkspaceLabel, aiWorkspaceField)
                .addComponentToRightColumn(aiWorkspaceHelpLabel)
                .addLabeledComponent(aiOpenAiOrgLabel, aiOpenAiOrgField)
                .addComponentToRightColumn(aiOpenAiOrgWarning)
                .addLabeledComponent(aiOpenAiProjectLabel, aiOpenAiProjectField)
                .addComponentToRightColumn(aiOpenAiProjectWarning)
                .addComponentToRightColumn(aiOpenAiHelpLabel)
                .addLabeledComponent(new JBLabel("Model:"), aiModelCombo)
                .addComponentToRightColumn(aiModelHintLabel)
                .addComponent(aiTestResultLabel)
                .getPanel();
        panel.setBorder(IdeBorderFactory.createTitledBorder("Direct API"));
        return panel;
    }

    // --- CLI detection ---

    /** Detects the CLI off the EDT. {@code freshShellPath} when the user pressed Detect: read the shell's PATH again. */
    private void detectCli(boolean freshShellPath) {
        CliDetectionService detection = project.getService(CliDetectionService.class);
        if (detection == null) return;

        cliStatusLabel.setText("Detecting...");
        cliStatusLabel.setForeground(UIManager.getColor("Label.foreground"));
        // Any, not stateForComponent(mainPanel): before the panel is shown that is NON_MODAL, and a NON_MODAL update
        // waits for the modal Settings dialog to close. These updates set a label or a placeholder, which is safe while it's open.
        com.intellij.openapi.application.ModalityState modality =
                com.intellij.openapi.application.ModalityState.any();
        com.intellij.openapi.application.ApplicationManager.getApplication().executeOnPooledThread(() -> {
            try {
                detection.detect(freshShellPath);
                com.intellij.openapi.application.ApplicationManager.getApplication().invokeLater(() -> {
                    if (detection.isAvailable()) {
                        cliPathField.setText(detection.getDetectedPath());
                        cliPathField.repaint();
                    }
                    updateCliStatus();
                    aboutLabel.setText(aboutText(detection.isAvailable() ? detection.getDetectedVersion() : null));
                    cliStatusLabel.repaint();
                }, modality);
            } catch (Exception e) {
                LOG.warn("CLI detection failed unexpectedly", e);
                com.intellij.openapi.application.ApplicationManager.getApplication().invokeLater(() -> {
                    cliStatusLabel.setText("Detection failed: " + e.getMessage());
                    cliStatusLabel.setForeground(JBColor.RED);
                    cliStatusLabel.repaint();
                }, modality);
            }
        });
    }

    /** The About line's text: this plugin's version, the CLI it targets, and the CLI detected here, if any. */
    static String aboutText(@Nullable String detectedCli) {
        String detected = detectedCli == null || detectedCli.isBlank() ? "not detected" : detectedCli;
        return "Plugin " + PluginVersions.pluginVersion() + "; targets OpenSpec CLI " + PluginVersions.targetCliVersion()
                + "; detected CLI " + detected;
    }

    private void updateCliStatus() {
        CliDetectionService detection = project.getService(CliDetectionService.class);
        boolean available = detection != null && detection.isAvailable();
        if (available) {
            String version = detection.getDetectedVersion();
            cliStatusLabel.setText("OpenSpec CLI " + (version != null ? "v" + version : "available"));
            cliStatusLabel.setForeground(new JBColor(new Color(0, 128, 0), new Color(100, 210, 100)));
        } else {
            cliStatusLabel.setText("OpenSpec CLI not found");
            cliStatusLabel.setForeground(new JBColor(new Color(180, 80, 0), new Color(230, 160, 80)));
        }
        // Workflow profile combo follows CLI availability.
        profileCombo.setEnabled(available);
        profileCliUnavailableLabel.setVisible(!available);
    }

    // --- Provider change handler ---

    private void onProviderChanged() {
        AiProvider provider = getSelectedProvider();
        // The Workspace ID applies to Claude only; toggle it synchronously, before any pooled hop.
        boolean claude = provider == AiProvider.CLAUDE;
        aiWorkspaceLabel.setVisible(claude);
        aiWorkspaceField.setVisible(claude);
        aiWorkspaceHelpLabel.setVisible(claude);
        // The Organization and Project IDs apply to OpenAI only.
        boolean openAi = provider == AiProvider.OPENAI;
        aiOpenAiOrgLabel.setVisible(openAi);
        aiOpenAiOrgField.setVisible(openAi);
        aiOpenAiProjectLabel.setVisible(openAi);
        aiOpenAiProjectField.setVisible(openAi);
        aiOpenAiHelpLabel.setVisible(openAi);
        updatePrefixWarning(aiOpenAiOrgField, aiOpenAiOrgWarning, OpenSpecSettingsPanel::validateOpenAiOrganization);
        updatePrefixWarning(aiOpenAiProjectField, aiOpenAiProjectWarning, OpenSpecSettingsPanel::validateOpenAiProject);
        // A list fetched for the previous provider says nothing about this one.
        forgetFetchedModels();
        aiModelCombo.removeAllItems();
        for (String model : provider.getModels()) {
            aiModelCombo.addItem(model);
        }
        boolean enabled = provider != AiProvider.NONE;
        apiKeyField.setEnabled(enabled);
        aiModelCombo.setEnabled(enabled);

        if (!enabled) {
            apiKeyField.setText("");
            return;
        }
        // PasswordSafe.get is blocking (@RequiresBackgroundThread) — read off the EDT, then set the
        // masked placeholder back on the EDT (mirrors detectCli). Guard against a rapid provider
        // switch so a late result doesn't mask the wrong provider.
        // Any, not stateForComponent(mainPanel): before the panel is shown that is NON_MODAL, and a NON_MODAL update
        // waits for the modal Settings dialog to close. These updates set a label or a placeholder, which is safe while it's open.
        com.intellij.openapi.application.ModalityState modality =
                com.intellij.openapi.application.ModalityState.any();
        com.intellij.openapi.application.ApplicationManager.getApplication().executeOnPooledThread(() -> {
            boolean hasKey = AiCredentialStore.hasApiKey(provider);
            com.intellij.openapi.application.ApplicationManager.getApplication().invokeLater(() -> {
                if (getSelectedProvider() == provider && hasKey) {
                    // The placeholder stands for the provider's saved key, which the provider switch already
                    // accounted for, so it must not discard a fetched list or a running Test.
                    settingKeyPlaceholder = true;
                    try {
                        apiKeyField.setText(API_KEY_MASK);
                    } finally {
                        settingKeyPlaceholder = false;
                    }
                }
            }, modality);
        });
    }

    private AiProvider getSelectedProvider() {
        Object selected = aiProviderCombo.getSelectedItem();
        return AiProvider.fromString(selected != null ? selected.toString() : "None");
    }

    // --- Test API connection ---

    private void testApiConnection() {
        aiTestResultLabel.setText("Testing...");
        aiTestResultLabel.setForeground(JBColor.GRAY);

        AiProvider provider = getSelectedProvider();
        // Read the UI fields on the EDT; the blocking PasswordSafe store/get happens in the worker below.
        final String uiKey = getApiKey();
        // Test uses the provider settings as currently typed (like the unsaved key), and never sends an invalid
        // Workspace ID. An OpenAI ID with an unexpected prefix is still sent: its check only warns.
        final String workspaceId = provider == AiProvider.CLAUDE ? getAiWorkspaceId() : "";
        final ProviderRequestSettings requestSettings = formRequestSettings(provider);
        String workspaceError = validateWorkspaceId(workspaceId);
        if (workspaceError != null) {
            aiTestResultLabel.setText("Failed: " + workspaceError);
            aiTestResultLabel.setForeground(JBColor.RED);
            return;
        }

        DirectApiService apiService = project.getService(DirectApiService.class);
        if (apiService == null) {
            aiTestResultLabel.setText("Service not available");
            aiTestResultLabel.setForeground(JBColor.RED);
            return;
        }

        final int generation = fetchGeneration;
        final int run = ++testRun;
        new SwingWorker<DirectApiService.ModelList, Void>() {
            @Override
            protected DirectApiService.ModelList doInBackground() throws Exception {
                // Credential store I/O is blocking (@RequiresBackgroundThread) — do it here, off the EDT.
                String key = uiKey;
                if (key != null && !key.isBlank() && !key.equals(API_KEY_MASK)) {
                    AiCredentialStore.storeApiKey(provider, key);
                } else if (key != null && key.equals(API_KEY_MASK)) {
                    // Masked key means use the already-stored one
                    key = AiCredentialStore.getApiKey(provider);
                }
                // Validate the key by listing the account's models — a free GET, no token cost — and
                // return them to populate the selector. Network I/O runs here, off the EDT.
                return apiService.listModelPage(provider, key, requestSettings);
            }

            @Override
            protected void done() {
                // done() runs on the EDT, so the combo mutation below is EDT-safe.
                if (generation != fetchGeneration) {
                    // The provider, key or request settings changed while the list was fetched, so this result
                    // describes something the form no longer shows.
                    if (run == testRun) {
                        aiTestResultLabel.setText(" ");
                    }
                    return;
                }
                try {
                    DirectApiService.ModelList page = get();
                    List<String> models = page.ids();
                    applyModelOptions(provider, models, true, page.complete());
                    // A 200 with no models means the key is valid but nothing was returned — applyModelOptions
                    // shows the static defaults, so say that rather than the misleading "0 models".
                    aiTestResultLabel.setText(models.isEmpty()
                            ? "Connected — no models returned; showing defaults"
                            : "Connected — " + models.size() + " models");
                    aiTestResultLabel.setForeground(new JBColor(new Color(0, 128, 0), new Color(100, 210, 100)));
                } catch (Exception e) {
                    Throwable cause = e.getCause() != null ? e.getCause() : e;
                    aiTestResultLabel.setText("Failed: " + testFailureMessage(cause));
                    aiTestResultLabel.setForeground(JBColor.RED);
                    // Never leave the selector empty — fall back to the static list, keeping the selection.
                    applyModelOptions(provider, null, false, false);
                }
            }
        }.execute();
    }

    /**
     * The message Test shows for a failure: "Check your API key" for a rejected key or permission (any status the
     * provider uses for it, such as Gemini's 400), the OpenAI ID hint for a 401 with an Organization or Project ID
     * set, the note about older unrestricted keys for a Gemini permission error, and otherwise the error's message with its suggestion (billing, limits, rate limit, overload).
     */
    static String testFailureMessage(Throwable cause) {
        if (cause instanceof AiApiException aae) {
            if (aae.getKind() == ErrorKind.AUTH
                    && DirectApiService.OPENAI_SCOPE_SUGGESTION.equals(aae.getSuggestion())) {
                return OPENAI_SCOPE_TEST_FAILURE;
            }
            if (aae.getKind() == ErrorKind.PERMISSION
                    && AiProvider.GEMINI.getDisplayName().equals(aae.getProvider())) {
                return GEMINI_PERMISSION_TEST_FAILURE;
            }
            if (aae.getKind() == ErrorKind.AUTH || aae.getKind() == ErrorKind.PERMISSION) {
                return "Check your API key";
            }
            if (aae.getMessage() != null) {
                return aae.describe();
            }
        }
        return cause.getMessage() != null ? cause.getMessage() : "Connection failed";
    }

    static final String WORKSPACE_ID_LABEL = "Workspace ID (optional)";
    static final String WORKSPACE_ID_HELP = "Required for keys that aren't scoped to a workspace. "
            + "Find it under Console \u2192 Settings \u2192 Workspaces.";
    private static final String WORKSPACE_ID_PREFIX = "wrkspc_";

    /**
     * Validates a Claude Workspace ID: empty is allowed (the header is then omitted); otherwise it must be
     * {@code wrkspc_} followed by at least one character, with no whitespace. Returns an error message, or
     * {@code null} when valid. Leading/trailing whitespace is ignored, matching the trimming setter.
     */
    static @org.jetbrains.annotations.Nullable String validateWorkspaceId(@org.jetbrains.annotations.Nullable String id) {
        String value = id == null ? "" : id.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (!value.startsWith(WORKSPACE_ID_PREFIX) || value.length() == WORKSPACE_ID_PREFIX.length()
                || value.chars().anyMatch(Character::isWhitespace)) {
            return "Workspace ID must start with \"" + WORKSPACE_ID_PREFIX + "\" (find it under Console \u2192 Settings \u2192 Workspaces)";
        }
        return null;
    }

    /** The provider's settings as currently typed in the form, which Test sends; other providers' fields are left out. */
    ProviderRequestSettings formRequestSettings(AiProvider provider) {
        return switch (provider) {
            case CLAUDE -> ProviderRequestSettings.claudeWorkspace(getAiWorkspaceId());
            case OPENAI -> ProviderRequestSettings.openAi(getAiOpenAiOrganization(), getAiOpenAiProject());
            case GEMINI, NONE -> ProviderRequestSettings.NONE;
        };
    }

    static final String OPENAI_SCOPE_TEST_FAILURE =
            "Check your API key, and that the Organization ID and Project ID belong to it";
    static final String GEMINI_PERMISSION_TEST_FAILURE =
            "Check your API key. " + DirectApiService.GEMINI_KEY_RESTRICTION_NOTE;
    static final String OPENAI_ORG_LABEL = "Organization ID (optional)";
    static final String OPENAI_PROJECT_LABEL = "Project ID (optional)";
    static final String OPENAI_SCOPE_HELP = "<html>Only needed for legacy user API keys, or if you belong to more than "
            + "one organization.<br>Organization ID: Settings \u2192 Organization \u2192 General. "
            + "Project ID: Settings \u2192 Project \u2192 General.</html>";
    private static final String OPENAI_ORG_PREFIX = "org-";
    private static final String OPENAI_PROJECT_PREFIX = "proj_";

    /**
     * Checks an OpenAI Organization ID's prefix. Returns a warning, or {@code null} for a blank or {@code org-}
     * value. Never blocks: OpenAI shows the prefix only by example and may change identifier formats.
     */
    static @org.jetbrains.annotations.Nullable String validateOpenAiOrganization(@org.jetbrains.annotations.Nullable String id) {
        return prefixWarning(id, OPENAI_ORG_PREFIX, "Organization IDs usually start with");
    }

    /** Checks an OpenAI Project ID's prefix ({@code proj_}). Returns a warning or {@code null}; never blocks. */
    static @org.jetbrains.annotations.Nullable String validateOpenAiProject(@org.jetbrains.annotations.Nullable String id) {
        return prefixWarning(id, OPENAI_PROJECT_PREFIX, "Project IDs start with");
    }

    private static @org.jetbrains.annotations.Nullable String prefixWarning(@org.jetbrains.annotations.Nullable String id,
                                                                           String prefix, String what) {
        String value = id == null ? "" : id.trim();
        if (value.isEmpty() || value.startsWith(prefix)) {
            return null;
        }
        return what + " \"" + prefix + "\". It will still be sent as entered.";
    }

    private static JBLabel warningLabel() {
        JBLabel label = new JBLabel(" ", com.intellij.icons.AllIcons.General.Warning, SwingConstants.LEADING);
        label.setForeground(JBUI.CurrentTheme.ContextHelp.FOREGROUND);
        label.setVisible(false);
        return label;
    }

    private void watchPrefix(com.intellij.ui.components.JBTextField field, JBLabel warning,
                             java.util.function.Function<String, @org.jetbrains.annotations.Nullable String> check) {
        field.getDocument().addDocumentListener(new com.intellij.ui.DocumentAdapter() {
            @Override
            protected void textChanged(@org.jetbrains.annotations.NotNull javax.swing.event.DocumentEvent e) {
                updatePrefixWarning(field, warning, check);
            }
        });
    }

    /** Shows the field's warning only while the field is shown and its value has an unexpected prefix. */
    private static void updatePrefixWarning(com.intellij.ui.components.JBTextField field, JBLabel warning,
                                            java.util.function.Function<String, @org.jetbrains.annotations.Nullable String> check) {
        String message = check.apply(field.getText());
        warning.setText(message != null ? message : " ");
        warning.setVisible(field.isVisible() && message != null);
    }

    /**
     * Applies a resolved model list to the editable Model selector, preserving the user's current
     * selection (see {@link AiModelOptions}). Call on the EDT — it mutates the combo.
     */
    private void applyModelOptions(AiProvider provider, List<String> fetched, boolean fetchOk, boolean complete) {
        AiModelOptions.Resolution resolution =
                AiModelOptions.resolve(fetched, fetchOk, provider.getModels(), getAiModel());
        // Record the list before repopulating: removeAllItems/addItem fire selection events that refresh the hint.
        // A failed fetch records nothing, so the static fallback never judges a model.
        fetchedModels = fetchOk && fetched != null ? List.copyOf(fetched) : null;
        fetchedModelsComplete = fetchOk && complete;
        aiModelCombo.removeAllItems();
        for (String model : resolution.options()) {
            aiModelCombo.addItem(model);
        }
        aiModelCombo.setSelectedItem(resolution.selection());
        // setSelectedItem fires the combo's action event, which refreshes the hint too; this keeps it explicit.
        refreshModelHint();
    }

    /** Forgets the last fetched list, and so the hint, once it may no longer describe the provider and key. */
    private void forgetFetchedModels() {
        fetchGeneration++;
        fetchedModels = null;
        fetchedModelsComplete = false;
        refreshModelHint();
    }

    /** Shows the hint while the provider's complete fetched list doesn't hold the selected model. EDT only. */
    private void refreshModelHint() {
        if (aiModelHintLabel == null) {
            return;
        }
        AiProvider provider = getSelectedProvider();
        String model = getAiModel();
        boolean show = AiModelOptions.notListed(provider, model, fetchedModels, fetchedModels != null,
                fetchedModelsComplete);
        modelHint = show ? modelNotListedHint(model, provider) : null;
        // Wrapped like the section's other help text, so a long model name can't widen the dialog.
        aiModelHintLabel.setText(show
                ? "<html><body style='width:" + JBUI.scale(400) + "px'>" + escapeHtml(modelHint) + "</body></html>"
                : " ");
        aiModelHintLabel.setVisible(show);
        aiModelCombo.getAccessibleContext().setAccessibleDescription(modelHint);
    }

    /** The hint's wording. It names no replacement: providers' own pages disagree on what replaces a model. */
    static String modelNotListedHint(String model, AiProvider provider) {
        return model.trim() + " isn't in " + provider.getDisplayName() + "'s current model list for this key. "
                + "It may have been retired, or the provider may route its requests to another model. "
                + "Choose a model from the list.";
    }

    // --- Public accessors ---

    public JPanel getPanel() {
        return mainPanel;
    }

    public String getCliPath() {
        return cliPathField.getText();
    }

    public void setCliPath(String path) {
        cliPathField.setText(path != null ? path : "");
    }

    public String getProfile() {
        Object selected = profileCombo.getSelectedItem();
        return selected != null ? selected.toString() : "";
    }

    /**
     * Sets the workflow profile. If {@code profile} is not one of the known presets
     * ({@code "", "core", "custom"}), it is added to the combo as an orphan entry
     * (rendered with a "(not found in CLI)" suffix in red) so the user can see it
     * and explicitly revert.
     */
    public void setProfile(String profile) {
        String value = profile != null ? profile : "";
        DefaultComboBoxModel<String> model = (DefaultComboBoxModel<String>) profileCombo.getModel();

        // Remove any pre-existing orphan entry from a previous setProfile() call.
        for (int i = model.getSize() - 1; i >= 0; i--) {
            String item = model.getElementAt(i);
            if (!WORKFLOW_PROFILE_PRESETS.contains(item)) {
                model.removeElementAt(i);
            }
        }

        if (!WORKFLOW_PROFILE_PRESETS.contains(value)) {
            model.insertElementAt(value, 0);
        }
        profileCombo.setSelectedItem(value);
        updateOrphanHelpVisibility();
    }

    /**
     * @return {@code true} when the combo's currently selected value is an orphan —
     * a non-empty preset that is not in {@link #WORKFLOW_PROFILE_PRESETS}. Used by
     * {@link OpenSpecConfigurable} to gate Apply (D6 recovery UX), and internally to
     * toggle the orphan recovery help label.
     */
    public boolean isWorkflowProfileOrphanSelected() {
        return isOrphanValue(profileCombo.getSelectedItem());
    }

    /**
     * Pure orphan classifier — testable without instantiating the panel. {@code null}
     * and the empty string are NOT orphan (the empty string is the "use CLI's active
     * profile" sentinel). Any other value not in {@link #WORKFLOW_PROFILE_PRESETS}
     * is orphan.
     */
    static boolean isOrphanValue(Object selected) {
        if (selected == null) return false;
        String value = selected.toString();
        if (value.isEmpty()) return false;
        return !WORKFLOW_PROFILE_PRESETS.contains(value);
    }

    private void updateOrphanHelpVisibility() {
        if (profileOrphanHelpLabel == null) return;
        profileOrphanHelpLabel.setVisible(isWorkflowProfileOrphanSelected());
    }

    public int getCliTimeout() {
        return (Integer) cliTimeoutSpinner.getValue();
    }

    public void setCliTimeout(int timeout) {
        cliTimeoutSpinner.setValue(timeout);
    }

    public boolean isAutoRefresh() {
        return autoRefreshCheckbox.isSelected();
    }

    public void setAutoRefresh(boolean autoRefresh) {
        autoRefreshCheckbox.setSelected(autoRefresh);
    }

    /**
     * Returns the AI provider as the enum name (e.g., "CLAUDE") for persistence.
     */
    public String getAiProvider() {
        return getSelectedProvider().name();
    }

    /**
     * Sets the AI provider from the enum name (e.g., "CLAUDE").
     */
    public void setAiProvider(String provider) {
        AiProvider p = AiProvider.fromString(provider);
        aiProviderCombo.setSelectedItem(p.getDisplayName());
        onProviderChanged();
    }

    public String getApiKey() {
        return new String(apiKeyField.getPassword());
    }

    public void setApiKey(String key) {
        apiKeyField.setText(key != null ? key : "");
    }

    public String getAiModel() {
        Object selected = aiModelCombo.getSelectedItem();
        return selected != null ? selected.toString() : "";
    }

    public void setAiModel(String model) {
        aiModelCombo.setSelectedItem(model != null ? model : "");
    }

    public String getAiWorkspaceId() {
        return aiWorkspaceField.getText().trim();
    }

    public void setAiWorkspaceId(String workspaceId) {
        aiWorkspaceField.setText(workspaceId != null ? workspaceId : "");
    }

    public String getAiOpenAiOrganization() {
        return aiOpenAiOrgField.getText().trim();
    }

    public void setAiOpenAiOrganization(String organization) {
        aiOpenAiOrgField.setText(organization != null ? organization : "");
    }

    public String getAiOpenAiProject() {
        return aiOpenAiProjectField.getText().trim();
    }

    public void setAiOpenAiProject(String project) {
        aiOpenAiProjectField.setText(project != null ? project : "");
    }

    @TestOnly
    boolean isOpenAiScopeRowsVisible() {
        return aiOpenAiOrgField.isVisible() && aiOpenAiOrgLabel.isVisible() && aiOpenAiProjectField.isVisible()
                && aiOpenAiProjectLabel.isVisible() && aiOpenAiHelpLabel.isVisible();
    }

    @TestOnly
    boolean isOpenAiScopeRowsHidden() {
        return !aiOpenAiOrgField.isVisible() && !aiOpenAiOrgLabel.isVisible() && !aiOpenAiProjectField.isVisible()
                && !aiOpenAiProjectLabel.isVisible() && !aiOpenAiHelpLabel.isVisible()
                && !aiOpenAiOrgWarning.isVisible() && !aiOpenAiProjectWarning.isVisible();
    }

    /** The prefix warnings currently shown, organization first; empty when none is. */
    @TestOnly
    List<String> visibleOpenAiWarningsForTest() {
        List<String> shown = new java.util.ArrayList<>();
        if (aiOpenAiOrgWarning.isVisible()) shown.add(aiOpenAiOrgWarning.getText());
        if (aiOpenAiProjectWarning.isVisible()) shown.add(aiOpenAiProjectWarning.getText());
        return shown;
    }

    @TestOnly
    String openAiHelpTextForTest() {
        return aiOpenAiHelpLabel.getText();
    }

    @TestOnly
    boolean isWorkspaceIdRowVisible() {
        return aiWorkspaceField.isVisible() && aiWorkspaceLabel.isVisible() && aiWorkspaceHelpLabel.isVisible();
    }

    public String getDefaultSchema() {
        Object selected = defaultSchemaCombo.getSelectedItem();
        return selected != null ? selected.toString() : "";
    }

    public void setDefaultSchema(String schema) {
        defaultSchemaCombo.setSelectedItem(schema != null ? schema : "");
    }

    /**
     * Builds the display text for a workflow profile combo entry. Pure function —
     * testable without instantiating the panel.
     */
    static String renderWorkflowProfileItem(String preset, boolean isOrphan) {
        if (isOrphan) {
            return preset + " (not found in CLI)";
        }
        if (preset == null || preset.isEmpty()) {
            return "(default — uses CLI's active profile)";
        }
        return switch (preset) {
            case "core" -> "core — essentials only";
            default -> preset;
        };
    }

    /**
     * Indirection over the static {@link OpenSpecTerminalLauncher#launchCommand} so tests
     * can stub the terminal launch outcome without standing up the Terminal tool window.
     */
    @FunctionalInterface
    interface TerminalLauncher {
        boolean launch(Project project, String command, String tabName);
    }

    /** Test-only injection point. */
    void setTerminalLauncher(TerminalLauncher launcher) {
        this.terminalLauncher = launcher;
    }

    /** Visible for tests. */
    boolean isCustomizeBannerVisible() {
        return customizeBanner != null && customizeBanner.isVisible();
    }

    /** Visible for tests. */
    void clickCustomizeWorkflowsForTest() {
        onCustomizeWorkflowsClicked();
    }

    /** Visible for tests. */
    @TestOnly
    HyperlinkLabel manageAiToolsLinkForTest() {
        return manageAiToolsLink;
    }

    JBLabel schemaValidationResultLabelForTest() {
        return schemaValidationResultLabel;
    }

    @TestOnly
    JBList<SchemaInfo> schemaListForTest() {
        return schemaList;
    }

    /** Enabled state of Fork, Validate, Open Templates, New and Refresh, in that order. */
    @TestOnly
    boolean[] schemaButtonsEnabledForTest() {
        return new boolean[]{forkButton.isEnabled(), validateSchemaButton.isEnabled(), openTemplatesButton.isEnabled(),
                newSchemaButton.isEnabled(), refreshSchemasButton.isEnabled()};
    }

    @TestOnly
    /** Clicks Test. */
    void clickTestForTest() {
        testApiConnection();
    }

    /** The model hint's text while it's shown, else null. */
    @org.jetbrains.annotations.Nullable String modelHintTextForTest() {
        return aiModelHintLabel.isVisible() ? modelHint : null;
    }

    /** The selector's first option. */
    String firstModelForTest() {
        return aiModelCombo.getItemCount() == 0 ? null : aiModelCombo.getItemAt(0);
    }

    /** The Test result line. */
    String testResultTextForTest() {
        return aiTestResultLabel.getText();
    }

    void clickRefreshSchemasForTest() {
        refreshSchemasButton.doClick();
    }

    @TestOnly
    ListModel<SchemaInfo> schemaListModelForTest() {
        return schemaListModel;
    }

    @TestOnly
    JComboBox<String> defaultSchemaComboForTest() {
        return defaultSchemaCombo;
    }

    void clickImDoneForTest() {
        onImDoneClicked();
    }

    private JPanel buildCustomizeBanner() {
        JPanel banner = new JPanel(new FlowLayout(FlowLayout.LEFT, JBUI.scale(4), 0));
        JBLabel msg = new JBLabel("Waiting for the workflow picker — click \"I'm done\" when finished.");
        msg.setForeground(JBUI.CurrentTheme.ContextHelp.FOREGROUND);
        customizeDoneButton = new JButton("I'm done");
        customizeDoneButton.addActionListener(e -> onImDoneClicked());
        JButton cancelButton = new JButton("Cancel");
        cancelButton.addActionListener(e -> resetCustomizeBanner());
        banner.add(msg);
        banner.add(customizeDoneButton);
        banner.add(cancelButton);
        banner.setVisible(false);
        return banner;
    }

    private void onCustomizeWorkflowsClicked() {
        String command = "openspec config profile";
        boolean launched = terminalLauncher.launch(project, command, "OpenSpec");
        if (launched) {
            resetCustomizeBanner();
            customizeBanner.setVisible(true);
        } else {
            java.awt.datatransfer.StringSelection sel = new java.awt.datatransfer.StringSelection(command);
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(sel, sel);
            OpenSpecNotifier.notify(project, OpenSpecNotifier.GROUP_SYSTEM,
                    "Customize workflows",
                    OpenSpecTerminalLauncher.fallbackMessage(command),
                    NotificationType.WARNING,
                    aboutProfilesAction());
        }
    }

    /**
     * Handles the "I'm done" click: refreshes {@link WorkflowProfileService} on a pooled
     * thread (so the EDT isn't blocked on the CLI call), then on EDT updates the Config
     * Profile section, hides the banner, surfaces a confirmation toast, and triggers the
     * existing two-step {@code openspec update} prompt — but only when the workflow set
     * actually changed (per {@link WorkflowProfileService#hasChangedSinceLastRefresh}).
     */
    private void onImDoneClicked() {
        if (customizeDoneButton != null) {
            customizeDoneButton.setEnabled(false);
            customizeDoneButton.setText("Refreshing…");
        }
        WorkflowProfileService service = project.getService(WorkflowProfileService.class);
        if (service == null) {
            resetCustomizeBanner();
            customizeBanner.setVisible(false);
            return;
        }
        // Prime the cache so hasChangedSinceLastRefresh() is meaningful on the next call —
        // first refresh() with no prior state always returns false.
        service.getActiveWorkflows();

        ModalityState modality = uiModality(); // captured on the EDT, before leaving it
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            try {
                service.refresh();
            } catch (Throwable t) {
                LOG.warn("WorkflowProfileService.refresh() failed", t);
            }
            ApplicationManager.getApplication().invokeLater(() -> {
                String newProfile = service.getActiveProfileName();
                java.util.Set<String> newWorkflows = service.getActiveWorkflows();
                boolean changed = service.hasChangedSinceLastRefresh();
                resetCustomizeBanner();
                customizeBanner.setVisible(false);
                refreshConfigProfileSection();
                if (changed) {
                    String label = newProfile == null || newProfile.isEmpty() ? "(default)" : newProfile;
                    OpenSpecNotifier.info(project, "Profile",
                            "Now on " + label + " · " + newWorkflows.size() + " workflows");
                    WorkflowProfileSwitchService switchService = project.getService(WorkflowProfileSwitchService.class);
                    if (switchService != null && newProfile != null) {
                        switchService.promptAndRunUpdateIfConfirmed(newProfile);
                    }
                }
            }, modality);
        });
    }

    private void resetCustomizeBanner() {
        if (customizeDoneButton != null) {
            customizeDoneButton.setEnabled(true);
            customizeDoneButton.setText("I'm done");
        }
    }

    private NotificationAction aboutProfilesAction() {
        return NotificationAction.createSimpleExpiring("About profiles…",
                () -> com.intellij.ide.BrowserUtil.browse(
                        com.johnnyblabs.openspec.statusbar.OpenSpecProfileStatusBarWidget.DOCS_URL));
    }

    /** Renderer for {@link #profileCombo}. Highlights orphan entries in red. */
    private static final class WorkflowProfileRenderer extends javax.swing.DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                      boolean isSelected, boolean cellHasFocus) {
            super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            String raw = value == null ? "" : value.toString();
            boolean isOrphan = !WORKFLOW_PROFILE_PRESETS.contains(raw);
            setText(renderWorkflowProfileItem(raw, isOrphan));
            if (isOrphan && !isSelected) {
                setForeground(JBColor.RED);
            }
            return this;
        }
    }
}
