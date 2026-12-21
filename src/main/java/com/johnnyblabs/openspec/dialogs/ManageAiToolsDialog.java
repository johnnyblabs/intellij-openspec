package com.johnnyblabs.openspec.dialogs;

import com.intellij.icons.AllIcons;
import com.intellij.notification.Notification;
import com.intellij.notification.NotificationAction;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.util.Condition;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.VirtualFileManager;
import com.intellij.openapi.vfs.newvfs.RefreshQueue;
import com.intellij.ui.JBColor;
import com.intellij.ui.SearchTextField;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.util.ui.JBUI;
import com.johnnyblabs.openspec.services.AiToolDetectionService;
import com.johnnyblabs.openspec.services.AiToolDetectionService.ToolInfo;
import com.johnnyblabs.openspec.services.AiToolDetectionService.ToolStatus;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.OpenSpecNotifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.VisibleForTesting;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

public class ManageAiToolsDialog extends DialogWrapper {

    private final Project project;
    private final SearchTextField searchField;
    private final JPanel toolListPanel;
    private List<ToolInfo> allTools = List.of();
    /** The last scan's built-in add decisions, by tool name, for the Add tooltips. */
    private java.util.Map<String, com.johnnyblabs.openspec.services.AiToolRegistry.BuiltInAdd> builtInAdds = java.util.Map.of();
    /** Bumped by each scan, so an older scan finishing late can't replace a newer one's list. */
    private final java.util.concurrent.atomic.AtomicLong scanGeneration = new java.util.concurrent.atomic.AtomicLong();
    /**
     * The dialog's modality, captured once after {@code init()}. Background results posted without it are held by
     * the platform until this modal dialog closes (see {@code BulkArchiveDialog}).
     */
    private ModalityState dialogModality;
    /** Where the project's skills are, with "Install into this project" for a machine-scoped project. */
    private final SkillsScopeLine scopeLine;
    /** The subtitle, reworded once the scan knows the CLI line. */
    private @Nullable JBLabel subtitleLabel;

    public ManageAiToolsDialog(Project project) {
        super(project, false);
        this.project = project;
        setTitle("Manage AI Tools");
        setOKButtonText("Close");

        searchField = new SearchTextField(false);
        searchField.addDocumentListener(new com.intellij.ui.DocumentAdapter() {
            @Override
            protected void textChanged(@NotNull javax.swing.event.DocumentEvent e) {
                filterTools(searchField.getText().trim());
            }
        });

        toolListPanel = new JPanel();
        toolListPanel.setLayout(new BoxLayout(toolListPanel, BoxLayout.Y_AXIS));
        scopeLine = new SkillsScopeLine(project, this::installIntoProject);

        init();
        // A headless peer has no content panel; fall back rather than fail (that path is never modal anyway).
        JComponent content = getContentPanel();
        dialogModality = content != null ? ModalityState.stateForComponent(content) : ModalityState.defaultModalityState();
        loadTools();
    }

    @Override
    protected @Nullable JComponent createCenterPanel() {
        JPanel mainPanel = new JPanel(new BorderLayout());
        mainPanel.setPreferredSize(new Dimension(JBUI.scale(520), JBUI.scale(480)));

        // Header
        JPanel headerPanel = new JPanel(new BorderLayout(JBUI.scale(8), 0));
        headerPanel.setBorder(JBUI.Borders.emptyBottom(8));

        CliDetectionService detected = project.getService(CliDetectionService.class);
        // From the detected version here; with no CLI, the tool scan refines it from the project's layout.
        JBLabel title = new JBLabel(subtitle(detected != null && detected.isAvailable()
                && cli2x(detected.getDetectedVersion(), null)));
        subtitleLabel = title;
        title.setForeground(JBColor.GRAY);
        headerPanel.add(title, BorderLayout.NORTH);

        searchField.getTextEditor().getEmptyText().setText("Filter tools...");
        headerPanel.add(searchField, BorderLayout.CENTER);

        JButton refreshButton = new JButton("Refresh");
        refreshButton.addActionListener(e -> loadTools());
        headerPanel.add(refreshButton, BorderLayout.EAST);

        mainPanel.add(headerPanel, BorderLayout.NORTH);

        // Tool list
        JBScrollPane scrollPane = new JBScrollPane(toolListPanel);
        scrollPane.setBorder(JBUI.Borders.empty());
        scrollPane.getVerticalScrollBar().setUnitIncrement(16);
        mainPanel.add(scrollPane, BorderLayout.CENTER);

        // Footer: the skills scope, then the CLI hint when there is no CLI.
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBorder(JBUI.Borders.emptyTop(8));
        footer.add(scopeLine.component(), BorderLayout.NORTH);
        mainPanel.add(footer, BorderLayout.SOUTH);
        CliDetectionService cliService = project.getService(CliDetectionService.class);
        if (cliService == null || !cliService.isAvailable()) {
            JBLabel cliHint = new JBLabel(
                    "<html>" + com.johnnyblabs.openspec.util.CliInstallHints.manageToolsHintBody(com.intellij.openapi.util.SystemInfo.isWindows) + "</html>");
            cliHint.setForeground(JBColor.GRAY);
            cliHint.setFont(cliHint.getFont().deriveFont(Font.PLAIN, 11f));
            JPanel hint = new JPanel(new BorderLayout());
            hint.setBorder(JBUI.Borders.emptyTop(4));
            hint.add(cliHint, BorderLayout.CENTER);
            hint.add(SetupWizardDialog.installInstructionsLink(), BorderLayout.SOUTH);
            footer.add(hint, BorderLayout.CENTER);
        }

        return mainPanel;
    }

    @Override
    protected Action @NotNull [] createActions() {
        return new Action[]{getOKAction()};
    }

    /**
     * Rescans the tools on a pooled thread (it reads the project and the home folder) and fills the list under the
     * dialog's modality; "Loading…" until then. A newer scan wins over an older one that finishes later.
     */
    private void loadTools() {
        AiToolDetectionService toolService = project.getService(AiToolDetectionService.class);
        if (dialogModality != null) scopeLine.refresh(dialogModality, ignored -> isDisposed());
        if (toolService == null || dialogModality == null) {
            allTools = List.of();
            filterTools("");
            return;
        }
        showLoading();
        long generation = scanGeneration.incrementAndGet();
        String version = detectedVersion(project);
        String basePath = project.getBasePath();
        scanThenPost(toolService, version, basePath == null ? null : java.nio.file.Path.of(basePath), dialogModality,
                ignored -> isDisposed() || project.isDisposed(), scan -> {
                    if (scanGeneration.get() != generation) return;
                    allTools = scan.tools();
                    builtInAdds = scan.builtInAdds();
                    if (subtitleLabel != null) subtitleLabel.setText(subtitle(scan.cli2x()));
                    filterTools(searchField.getText().trim());
                });
    }

    /**
     * What a scan found: the tools to list, whether the CLI line is 2.x (with no CLI, by the project's layout), and
     * each tool's built-in add decision by name (it reads the project, so the tooltips don't).
     */
    record Scan(List<ToolInfo> tools, boolean cli2x,
                java.util.Map<String, com.johnnyblabs.openspec.services.AiToolRegistry.BuiltInAdd> builtInAdds) {
    }

    /** Runs {@code service}'s scan on a pooled thread, then hands it to {@code sink} on the EDT under {@code modality}. */
    @VisibleForTesting
    static void scanThenPost(AiToolDetectionService service, @Nullable String cliVersion,
                             @Nullable java.nio.file.Path project, ModalityState modality, Condition<?> expired,
                             java.util.function.Consumer<Scan> sink) {
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            Scan scan;
            try {
                service.detect();
                List<ToolInfo> tools = service.getAllToolsWithStatus();
                java.util.Map<String, com.johnnyblabs.openspec.services.AiToolRegistry.BuiltInAdd> adds = new java.util.HashMap<>();
                for (ToolInfo tool : tools) {
                    var entry = com.johnnyblabs.openspec.services.AiToolRegistry.byName(tool.name());
                    var decision = entry == null || project == null ? null
                            : com.johnnyblabs.openspec.services.AiToolRegistry.builtInAdd(entry, project);
                    if (decision != null) adds.put(tool.name(), decision);
                }
                scan = new Scan(tools, cli2x(cliVersion, project), adds);
            } catch (RuntimeException e) {
                // A scan that fails still ends "Loading…": an empty list, the error in the log.
                com.intellij.openapi.diagnostic.Logger.getInstance(ManageAiToolsDialog.class).warn("Tool scan failed", e);
                scan = new Scan(List.of(), false, java.util.Map.of());
            }
            Scan result = scan;
            ApplicationManager.getApplication().invokeLater(() -> sink.accept(result), modality, expired);
        });
    }

    private void showLoading() {
        toolListPanel.removeAll();
        toolListPanel.add(new JBLabel("Loading…"));
        toolListPanel.revalidate();
        toolListPanel.repaint();
    }

    /**
     * "Install into this project": ticks the tool list off the EDT, opens it over this dialog, and on Install runs
     * {@code init --tools <ticked> --scope project}. From CLI 2.4.1 that run records {@code skillsScope: project} in
     * the project's config; the list says so first, and the result shows the line the CLI prints. Cancelling runs
     * nothing.
     */
    private void installIntoProject() {
        String basePath = project.getBasePath();
        if (basePath == null) return;
        Component parent = getContentPanel();
        Condition<?> expired = ignored -> isDisposed() || project.isDisposed();
        // Read on the EDT, as loadTools does: cached state only, and never a service lookup on a disposed project.
        String version = detectedVersion(project);
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            List<com.johnnyblabs.openspec.services.InstallToolTicks.Row> rows =
                    com.johnnyblabs.openspec.services.InstallToolTicks.rows(java.nio.file.Path.of(basePath),
                            installEnvironment(basePath), version);
            String savesTo = com.johnnyblabs.openspec.services.RecordedSkillsScope.installSaves(
                    java.nio.file.Path.of(basePath), version);
            ApplicationManager.getApplication().invokeLater(() -> {
                InstallToolListDialog list = new InstallToolListDialog(parent, rows, savesTo);
                if (!list.showAndGet()) return;
                runCliAction(installArgs(list.ticked()), "Installing skills into this project", null, null);
            }, dialogModality, expired);
        });
    }

    /** The detected CLI's version, or {@code null} when none is available. Cached state: safe on the EDT. */
    static @Nullable String detectedVersion(Project project) {
        CliDetectionService cli = project.getService(CliDetectionService.class);
        return cli != null && cli.isAvailable() ? cli.getDetectedVersion() : null;
    }

    /** The CLI environment the install's ticks read: the CLI runs in the project, so relative values resolve there. */
    static com.johnnyblabs.openspec.services.CliMachineEnvironment installEnvironment(String basePath) {
        return com.johnnyblabs.openspec.services.CliMachineEnvironment.current(java.nio.file.Path.of(basePath));
    }

    /** The install's command: the ticked tools, into the project. */
    static com.johnnyblabs.openspec.util.CliArgs installArgs(List<com.johnnyblabs.openspec.services.AiToolRegistry.AiTool> ticked) {
        return com.johnnyblabs.openspec.util.CliCommands.initChoosingProjectScope(
                com.johnnyblabs.openspec.services.InstallToolTicks.toolsArg(ticked));
    }

    private void filterTools(String query) {
        toolListPanel.removeAll();

        String lowerQuery = query.toLowerCase();
        List<ToolInfo> filtered = allTools.stream()
                .filter(t -> query.isEmpty() || t.name().toLowerCase().contains(lowerQuery))
                .toList();

        // Group by status
        List<ToolInfo> configured = filtered.stream().filter(t -> t.status() == ToolStatus.CONFIGURED).toList();
        List<ToolInfo> detected = filtered.stream().filter(t -> t.status() == ToolStatus.DETECTED).toList();
        List<ToolInfo> available = filtered.stream().filter(t -> t.status() == ToolStatus.AVAILABLE).toList();

        if (!configured.isEmpty()) {
            addSectionHeader("CONFIGURED");
            configured.forEach(this::addToolRow);
        }
        // Tools openspec init installs for this machine first, under their own caption: Configure doesn't touch the project.
        List<ToolInfo> covered = detected.stream().filter(ToolInfo::installsForMachine).toList();
        List<ToolInfo> needing = detected.stream().filter(t -> !t.installsForMachine()).toList();
        if (!covered.isEmpty()) {
            addSectionHeader(COVERED_HEADER);
            addCaption(COVERED_CAPTION);
            covered.forEach(this::addToolRow);
        }
        if (!needing.isEmpty()) {
            addSectionHeader("DETECTED — needs OpenSpec skills");
            needing.forEach(this::addToolRow);
        }
        if (!available.isEmpty()) {
            addSectionHeader("AVAILABLE");
            available.forEach(this::addToolRow);
        }

        if (filtered.isEmpty()) {
            JBLabel empty = new JBLabel("No tools match \"" + query + "\"");
            empty.setForeground(JBColor.GRAY);
            empty.setHorizontalAlignment(SwingConstants.CENTER);
            empty.setBorder(JBUI.Borders.empty(20));
            toolListPanel.add(empty);
        }

        toolListPanel.revalidate();
        toolListPanel.repaint();
    }

    private void addSectionHeader(String text) {
        JBLabel header = new JBLabel(text);
        header.setFont(header.getFont().deriveFont(Font.BOLD, 11f));
        header.setForeground(JBColor.GRAY);
        header.setBorder(JBUI.Borders.empty(12, 4, 4, 4));
        header.setAlignmentX(Component.LEFT_ALIGNMENT);
        header.setMaximumSize(new Dimension(Integer.MAX_VALUE, JBUI.scale(28)));
        toolListPanel.add(header);
    }

    private void addToolRow(ToolInfo tool) {
        JPanel row = new JPanel(new BorderLayout(JBUI.scale(8), 0));
        row.setBorder(JBUI.Borders.empty(4, 8, 4, 8));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, JBUI.scale(36)));

        // Left: status icon + name
        JPanel namePanel = new JPanel(new FlowLayout(FlowLayout.LEFT, JBUI.scale(6), 0));
        namePanel.setOpaque(false);

        Icon statusIcon = switch (tool.status()) {
            case CONFIGURED -> AllIcons.General.InspectionsOK;
            case DETECTED -> AllIcons.General.Warning;
            case AVAILABLE -> AllIcons.General.Information;
        };
        namePanel.add(new JBLabel(statusIcon));

        JBLabel nameLabel = new JBLabel(tool.name());
        nameLabel.setFont(nameLabel.getFont().deriveFont(Font.PLAIN, 13f));
        namePanel.add(nameLabel);
        String rowNote = rowNote(tool);
        if (rowNote != null && !tool.viaShared()) {
            JBLabel note = new JBLabel(rowNote);
            note.setForeground(JBColor.GRAY);
            note.setFont(note.getFont().deriveFont(Font.PLAIN, 11f));
            namePanel.add(note);
        }
        if (tool.viaShared()) {
            // Upstream's own label for the folder the tool's skills come from.
            JBLabel via = new JBLabel(VIA_SHARED);
            via.setForeground(JBColor.GRAY);
            via.setFont(via.getFont().deriveFont(Font.PLAIN, 11f));
            namePanel.add(via);
        }

        // Type badge; an unclassified tool gets none.
        String typeText = tool.type().badge();
        if (typeText != null) {
            JBLabel typeBadge = new JBLabel(typeText);
            typeBadge.setFont(typeBadge.getFont().deriveFont(Font.PLAIN, 10f));
            typeBadge.setForeground(JBColor.GRAY);
            typeBadge.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(JBColor.border(), 1),
                    JBUI.Borders.empty(1, 4)));
            namePanel.add(typeBadge);
        }

        row.add(namePanel, BorderLayout.CENTER);

        // Right: action button
        JButton actionButton = createActionButton(tool);
        if (actionButton != null) {
            row.add(actionButton, BorderLayout.EAST);
        }

        // Hover highlight
        row.setOpaque(true);
        row.setBackground(UIManager.getColor("List.background"));
        row.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseEntered(java.awt.event.MouseEvent e) {
                row.setBackground(UIManager.getColor("List.selectionInactiveBackground"));
            }

            @Override
            public void mouseExited(java.awt.event.MouseEvent e) {
                row.setBackground(UIManager.getColor("List.background"));
            }
        });

        toolListPanel.add(row);
    }

    /** The section heading for detected tools that {@code openspec init} installs for this machine. */
    static final String COVERED_HEADER = "DETECTED — skills for this machine";
    /** What Configure does for them, in upstream's words: it installs for every project on this machine, not this one. */
    static final String COVERED_CAPTION = "Not set up for this project. Configure installs or refreshes these tools' skills "
            + "for every project on this machine, as openspec init does here. To give one skills of its own, use Install "
            + "into this project above.";
    /** The row note for such a tool. */
    static final String COVERED_NOTE = "skills for this machine";

    /** A row's grey note, or {@code null}. */
    static @Nullable String rowNote(ToolInfo tool) {
        return tool.installsForMachine() ? COVERED_NOTE : null;
    }

    /**
     * What Configure runs. For a tool {@code init} installs for this machine, plain {@code init --tools <id>}: the CLI then
     * decides as it always does, which is what the row and the tooltip say. Otherwise as Add does.
     */
    static com.johnnyblabs.openspec.util.CliArgs configureArgs(Project project, ToolInfo tool) {
        return tool.installsForMachine() ? com.johnnyblabs.openspec.util.CliCommands.initKeepingScope(tool.cliId())
                : addArgs(project, tool.cliId());
    }

    /** Configure's tooltip: what {@code openspec init} will do for the tool. */
    static String configureTooltip(ToolInfo tool) {
        return tool.installsForMachine()
                ? "Install or refresh " + tool.name() + "'s OpenSpec skills for every project on this machine (openspec init)"
                : "Generate OpenSpec skills and commands for " + tool.name();
    }

    private void addCaption(String text) {
        JBLabel caption = new JBLabel("<html>" + com.intellij.openapi.util.text.StringUtil.escapeXmlEntities(text) + "</html>");
        caption.setForeground(JBColor.GRAY);
        caption.setFont(caption.getFont().deriveFont(Font.PLAIN, 11f));
        caption.setBorder(JBUI.Borders.empty(0, 8, 4, 8));
        caption.setAlignmentX(Component.LEFT_ALIGNMENT);
        toolListPanel.add(caption);
    }

    private @Nullable JButton createActionButton(ToolInfo tool) {
        CliDetectionService cliService = project.getService(CliDetectionService.class);
        boolean cliAvailable = cliService != null && cliService.isAvailable();

        return switch (tool.status()) {
            case CONFIGURED -> {
                if (!cliAvailable) yield null;
                JButton btn = new JButton("Update");
                btn.setToolTipText("Refresh this tool's OpenSpec skills (and, on CLI 1.x, command files)");
                btn.addActionListener(e -> updateTool(tool, btn));
                yield btn;
            }
            case DETECTED -> {
                JButton btn = new JButton("Configure");
                if (cliAvailable && tool.cliId() != null) {
                    btn.setToolTipText(configureTooltip(tool));
                    btn.addActionListener(e -> runCliAction(() -> configureArgs(project, tool),
                            "Configuring " + tool.name(), tool.name(), btn));
                } else {
                    btn.setToolTipText("Set as preferred tool (install CLI for full skill generation)");
                    btn.addActionListener(e -> {
                        setPreferredTool(tool.name());
                        btn.setText("Selected");
                        btn.setEnabled(false);
                    });
                }
                yield btn;
            }
            case AVAILABLE -> {
                JButton btn = new JButton("Add");
                if (cliAvailable && tool.cliId() != null) {
                    btn.setToolTipText("Add " + tool.name() + " to your project with OpenSpec skills");
                    btn.addActionListener(e -> runCliAction(() -> addArgs(project, tool.cliId()),
                            "Adding " + tool.name(), tool.name(), btn));
                } else {
                    btn.setToolTipText(addTooltip(tool.name(), builtInAdds.get(tool.name())));
                    btn.addActionListener(e -> {
                        addToolBuiltIn(tool);
                        btn.setText("Added");
                        btn.setEnabled(false);
                    });
                }
                yield btn;
            }
        };
    }

    /**
     * The Update button. {@code openspec update} always covers every configured tool, so on CLI 1.15+ the preview shows
     * the whole plan, with this tool's group first; older CLIs run the update directly.
     */
    private void updateTool(ToolInfo tool, JButton sourceButton) {
        com.johnnyblabs.openspec.services.UpdatePreviewService preview =
                com.johnnyblabs.openspec.services.UpdatePreviewService.getInstance(project);
        if (preview == null || !preview.supportsPreview()) {
            runCliAction(com.johnnyblabs.openspec.util.CliCommands.update(), "Updating " + tool.name(), null, sourceButton);
            return;
        }
        String title = "Updating " + tool.name();
        previewWithBusyButton(preview, tool.cliId(), sourceButton, () -> isDisposed() || project.isDisposed(), result -> {
            if (result.isSuccess()) {
                String basePath = project.getBasePath();
                VirtualFile projectDir = basePath != null
                        ? LocalFileSystem.getInstance().findFileByPath(basePath) : null;
                refreshThenPost(projectDir, dialogModality, ignored -> isDisposed() || project.isDisposed(), () -> {
                    loadTools();
                    OpenSpecNotifier.info(project, "AI Tools", title + " — done");
                });
            } else {
                OpenSpecNotifier.warn(project, "AI Tools", title + " failed: " + result.stderr().trim());
            }
        });
    }

    /**
     * Runs the update preview with {@code button} busy until the preview finishes, whatever its outcome, so a second
     * click can't start another preview. After a successful apply the caller's reload rebuilds the row; until then, and
     * on every other outcome, the button is usable again, reading "Retry" after a failed apply. Package-private for tests.
     */
    static void previewWithBusyButton(com.johnnyblabs.openspec.services.UpdatePreviewService preview,
                                      @Nullable String focusTool, JButton button, java.util.function.BooleanSupplier gone,
                                      java.util.function.Consumer<CliRunner.CliResult> onApplied) {
        String idleText = button.getText();
        boolean[] applyFailed = {false};
        button.setEnabled(false);
        button.setText("...");
        preview.previewAndApply(com.johnnyblabs.openspec.services.UpdatePreviewService.Origin.MANAGE_TOOLS, focusTool,
                result -> {
                    if (gone.getAsBoolean()) return;
                    applyFailed[0] = !result.isSuccess();
                    onApplied.accept(result);
                },
                () -> {
                    if (gone.getAsBoolean()) return;
                    button.setEnabled(true);
                    button.setText(applyFailed[0] ? "Retry" : idleText);
                });
    }

    /**
     * The dialog's subtitle: these are agents, and generating inside the IDE is something else. On CLI 2.x OpenSpec
     * writes skills, on 1.x its {@code /opsx} commands.
     */
    static String subtitle(boolean cli2x) {
        return "AI coding agents that run OpenSpec's " + (cli2x ? "skills" : "/opsx commands") + ". "
                + "To generate inside the IDE instead, set up Direct API in Settings.";
    }

    /**
     * What adding or configuring {@code tool} did, the CLI's setup note for it when there is one, and, without Direct
     * API, how to generate inside the IDE instead.
     */
    static String toolSetUpNotice(String tool, boolean directApiConfigured, boolean cli2x, @Nullable String setupLine) {
        String notice = tool + " is set up: OpenSpec wrote its " + (cli2x ? "skills" : "/opsx commands")
                + " to this project. Prompts are labeled \"Copy for " + tool + "\"; paste them into the agent.";
        // The CLI's own line, whole: its wording and its name for the tool.
        if (setupLine != null) notice += " " + setupLine;
        return directApiConfigured ? notice : notice + " To generate inside the IDE instead, set up Direct API.";
    }

    /** Whether the CLI line is 2.x: the detected CLI's version, or with none detected, the project's layout. Reads disk. */
    static boolean cli2x(@Nullable String cliVersion, @Nullable java.nio.file.Path project) {
        if (cliVersion != null && !cliVersion.isBlank()) return com.johnnyblabs.openspec.util.CliVersion.atLeast(cliVersion, "2.0.0");
        return project != null && com.johnnyblabs.openspec.services.DetectionRules.fromDisk(project).is2x();
    }



    /**
     * The line CLI 2.4.1 prints when a machine-scope {@code init} or an {@code update} stops at the global-skill guard: a
     * machine-wide skill holds edits or can't be verified, and nothing machine-wide was changed.
     */
    static final String GLOBAL_SKILL_GUARD = "Global skills were left unchanged.";
    static final String INIT_IN_TERMINAL = "Run openspec init in Terminal";
    /** What to do after the terminal run, which reviews the machine-wide skills but may not set this tool up. */
    static final String GUARD_RETRY = "Once you've reviewed the machine-wide skills there, set this tool up again here.";
    /**
     * The terminal tab for the CLI's own advice on the guard: run init again without --tools, where it can ask. The
     * command is {@code init --scope global} ({@code CliCommands.initInTerminal}), the failed run's scope.
     */
    static final String INIT_TAB = "openspec init";

    /** Whether a failed run's stderr is the global-skill guard. Package-private for tests. */
    static boolean isGlobalSkillGuard(String stderr) {
        return stderr != null && stderr.contains(GLOBAL_SKILL_GUARD);
    }

    /**
     * Warns that {@code title} failed with the CLI's message. When the CLI stopped at the global-skill guard, the warning
     * also offers to open the terminal with {@code openspec init --scope global}, where the CLI can ask about the edited
     * skills; the plugin never passes {@code --force} to {@code init}.
     */
    static void warnFailed(Project project, String title, String stderr) {
        String content = title + " failed: " + stderr.trim();
        if (!isGlobalSkillGuard(stderr)) {
            OpenSpecNotifier.warn(project, "AI Tools", content);
            return;
        }
        content += " " + GUARD_RETRY;
        OpenSpecNotifier.notify(project, OpenSpecNotifier.GROUP_WORKFLOW, "AI Tools", content, NotificationType.WARNING,
                new com.intellij.notification.NotificationAction(INIT_IN_TERMINAL) {
                    @Override
                    public void actionPerformed(@NotNull com.intellij.openapi.actionSystem.AnActionEvent e,
                                                @NotNull com.intellij.notification.Notification n) {
                        n.expire();
                        if (!project.isDisposed()) {
                            com.johnnyblabs.openspec.util.OpenSpecTerminalLauncher.handOff(project, INIT_TAB,
                                    com.johnnyblabs.openspec.util.CliCommands.initInTerminal(), null, null);
                        }
                    }
                });
    }

    /**
     * Says a CLI action succeeded: for setting up a tool ({@code setUpTool} non-null), what that did and, without Direct
     * API, a "Set up Direct API…" action; otherwise that {@code title} is done.
     */
    static void notifySucceeded(Project project, String title, @Nullable String setUpTool, boolean directApiConfigured,
                                boolean cli2x, @Nullable String setupNote) {
        notifySucceeded(project, title, setUpTool, directApiConfigured, cli2x, setupNote, null);
    }

    /**
     * {@link #notifySucceeded(Project, String, String, boolean, boolean, String)}, plus, for an install, the line CLI
     * 2.4.1 printed about the team's skills choice ({@code report}): the save, with an action that opens the config;
     * a failed or skipped save as a warning.
     */
    static void notifySucceeded(Project project, String title, @Nullable String setUpTool, boolean directApiConfigured,
                                boolean cli2x, @Nullable String setupNote, @Nullable com.johnnyblabs.openspec.services.InitScopeReport report) {
        if (setUpTool == null) {
            if (report == null) {
                OpenSpecNotifier.info(project, "AI Tools", title + " \u2014 done");
            } else if (report.saved() && project.getBasePath() != null) {
                OpenSpecNotifier.notify(project, OpenSpecNotifier.GROUP_SYSTEM, "AI Tools",
                        title + " \u2014 done. " + escapeHtml(report.text()), NotificationType.INFORMATION,
                        OpenSpecNotifier.openConfigKeyAction(
                                java.nio.file.Path.of(project.getBasePath()).resolve(report.file()), "skillsScope"));
            } else {
                OpenSpecNotifier.notify(project, OpenSpecNotifier.GROUP_SYSTEM, "AI Tools",
                        title + " \u2014 done. " + escapeHtml(report.text()), NotificationType.WARNING);
            }
            return;
        }
        String content = toolSetUpNotice(setUpTool, directApiConfigured, cli2x, setupNote);
        if (directApiConfigured) {
            OpenSpecNotifier.notify(project, OpenSpecNotifier.GROUP_SYSTEM, "AI Tools", content, NotificationType.INFORMATION);
        } else {
            OpenSpecNotifier.notify(project, OpenSpecNotifier.GROUP_SYSTEM, "AI Tools", content, NotificationType.INFORMATION,
                    new NotificationAction(SET_UP_DIRECT_API) {
                        @Override
                        public void actionPerformed(@NotNull AnActionEvent e, @NotNull Notification notification) {
                            // The notice outlives the dialog, so resolve the project now rather than trusting the capture.
                            Project target = e.getProject() != null ? e.getProject() : project;
                            if (!target.isDisposed()) {
                                com.johnnyblabs.openspec.actions.OpenSpecOpenSettingsAction.open(target);
                            }
                            notification.expire();
                        }
                    });
        }
    }

    private static String escapeHtml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    static final String SET_UP_DIRECT_API = "Set up Direct API\u2026";

    private boolean directApiConfigured() {
        com.johnnyblabs.openspec.ai.DirectApiService api = project.getService(com.johnnyblabs.openspec.ai.DirectApiService.class);
        return api != null && api.isConfigured();
    }

    /**
     * Add's command, and Configure's when the CLI doesn't install that tool for the machine. The project scope for a
     * project with skills of its own, or with none anywhere and no saved scope; otherwise no scope, and CLI 2.1+ chooses
     * (its {@code resolveSkillScope}): a project using the machine's skills, a saved {@code global} scope, and the home
     * folder, where the CLI refuses and says so. Reads the project and the home snapshot: off the EDT.
     */
    static com.johnnyblabs.openspec.util.CliArgs addArgs(Project project, String cliId) {
        com.johnnyblabs.openspec.services.AiToolDetectionService tools =
                project.getService(com.johnnyblabs.openspec.services.AiToolDetectionService.class);
        String basePath = project.getBasePath();
        String saved = com.johnnyblabs.openspec.services.AiToolDetectionService.savedScope(
                basePath == null ? null : java.nio.file.Path.of(basePath));
        if (tools == null || project.getBasePath() == null) {
            return addArgs(com.johnnyblabs.openspec.services.ProjectSkillsScope.NONE, false, false, saved, cliId);
        }
        boolean keeps = com.johnnyblabs.openspec.services.RecordedSkillsScope.keepsProject(
                java.nio.file.Path.of(basePath), tools.detectedCliVersion());
        return addArgs(tools.skillsScope(com.johnnyblabs.openspec.services.GlobalSkillsCache.getInstance(project).snapshot()),
                tools.isHomeFolder(), keeps, saved, cliId);
    }

    /**
     * {@link #addArgs(Project, String)} with the scope, the home-folder check and the saved scope already read. The
     * plugin's one choice of its own is the project scope for a project with no skills anywhere (a plain init would
     * install for the machine); it yields to a saved {@code global} scope, and never routes around the home-folder
     * refusal (captured: {@code machine-wide/project-is-home}). {@code keepsProject} (CLI 2.4.1+, the config records
     * {@code skillsScope: project}) sends it to the project as the CLI would, ahead of the machine's skills and a saved
     * {@code global} (captured: {@code init-records/saved-project+*}). The project scope goes through the environment
     * only, so the run records nothing in the config.
     */
    static com.johnnyblabs.openspec.util.CliArgs addArgs(com.johnnyblabs.openspec.services.ProjectSkillsScope scope,
                                                         boolean homeFolder, boolean keepsProject,
                                                         @Nullable String savedScope, String cliId) {
        boolean savedGlobal = savedScope != null && savedScope.trim().equals("global");
        boolean plain = homeFolder || (!keepsProject && (scope == com.johnnyblabs.openspec.services.ProjectSkillsScope.ON_MACHINE
                || (scope == com.johnnyblabs.openspec.services.ProjectSkillsScope.NONE && savedGlobal)));
        return plain ? com.johnnyblabs.openspec.util.CliCommands.initKeepingScope(cliId)
                : com.johnnyblabs.openspec.util.CliCommands.initInProject(cliId);
    }

    /** Runs the command {@code args} builds, built on the background thread so it may read the disk. */
    private void runCliAction(java.util.function.Supplier<com.johnnyblabs.openspec.util.CliArgs> args, String title,
                              @Nullable String setUpTool, @Nullable JButton sourceButton) {
        setBusy(sourceButton, true);

        ProgressManager.getInstance().run(new Task.Backgroundable(project, title, false) {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                Condition<?> expired = ignored -> isDisposed() || project.isDisposed();
                try {
                    com.johnnyblabs.openspec.util.CliArgs command = args.get();
                    CliRunner.CliResult result = CliRunner.run(project, command);
                    if (result.isSuccess()) {
                        // The wording reads the detected version and, with none, the project's layout: decided here.
                        String version = detectedVersion(project);
                        boolean twoX = cli2x(version, project.getBasePath() == null ? null : java.nio.file.Path.of(project.getBasePath()));
                        com.johnnyblabs.openspec.services.AiToolRegistry.AiTool entry =
                                setUpTool == null ? null : com.johnnyblabs.openspec.services.AiToolRegistry.byName(setUpTool);
                        // The note the CLI itself printed: whether it prints one follows the scope init chose.
                        String note = setUpTool == null ? null
                                : com.johnnyblabs.openspec.services.AiToolRegistry.setupLineFrom(result.stdout());
                        // The CLI wrote files outside the VFS. A synchronous refresh is illegal here (off the EDT),
                        // so refresh the project directory asynchronously and reload the list once it finishes.
                        // loadTools() rebuilds every row, which also replaces the "..." button.
                        String basePath = project.getBasePath();
                        VirtualFile projectDir = basePath != null
                                ? LocalFileSystem.getInstance().findFileByPath(basePath) : null;
                        // An install's run may record the team's skills choice in the config (CLI 2.4.1); the
                        // refresh below brings that edit into the IDE too.
                        com.johnnyblabs.openspec.services.InitScopeReport report = setUpTool == null
                                ? com.johnnyblabs.openspec.services.InitScopeReport.from(result.stdout()) : null;
                        refreshThenPost(projectDir, dialogModality, expired, () -> {
                            loadTools();
                            notifySucceeded(project, title, setUpTool, directApiConfigured(), twoX, note, report);
                        });
                    } else {
                        ApplicationManager.getApplication().invokeLater(() -> {
                            warnFailed(project, title, result.stderr());
                            setBusy(sourceButton, false);
                        }, dialogModality, expired);
                    }
                } catch (ProcessCanceledException ex) {
                    // Cancellation must propagate, but the button still comes back.
                    ApplicationManager.getApplication().invokeLater(() -> {
                        setBusy(sourceButton, false);
                    }, dialogModality, expired);
                    throw ex;
                } catch (Exception ex) {
                    // Any failure, not only a CLI error, must restore the button and tell the user.
                    String reason = ex instanceof CliRunner.CliException ? ex.getMessage() : ex.toString();
                    ApplicationManager.getApplication().invokeLater(() -> {
                        OpenSpecNotifier.error(project, "AI Tools", title + " failed: " + reason);
                        setBusy(sourceButton, false);
                    }, dialogModality, expired);
                }
            }
        });
    }

    static final String VIA_SHARED = "via shared .agents skills";

    /** The button a run started from: "..." while it runs, "Retry" after a failure. The install link has none. */
    private static void setBusy(@Nullable JButton button, boolean busy) {
        if (button == null) return;
        button.setEnabled(!busy);
        button.setText(busy ? "..." : "Retry");
    }

    /** {@link #runCliAction(java.util.function.Supplier, String, String, JButton)} for a fixed command. */
    private void runCliAction(com.johnnyblabs.openspec.util.CliArgs args, String title, @Nullable String setUpTool,
                              JButton sourceButton) {
        runCliAction(() -> args, title, setUpTool, sourceButton);
    }

    /**
     * Refreshes {@code dir} asynchronously, then runs {@code post} on the EDT under {@code modality}. Safe to call from
     * a background thread (never while holding a read action). The modality must be passed to the refresh itself:
     * {@code LocalFileSystem.refreshFiles} uses the calling thread's default modality, which on a
     * {@code Task.Backgroundable} is non-modal, so the refresh, and anything chained after it, would be held until the
     * dialog closes. With no directory, {@code post} is scheduled directly.
     */
    @VisibleForTesting
    static void refreshThenPost(@Nullable VirtualFile dir, ModalityState modality, Condition<?> expired, Runnable post) {
        Runnable onEdt = () -> ApplicationManager.getApplication().invokeLater(post, modality, expired);
        if (dir == null) {
            onEdt.run();
            return;
        }
        RefreshQueue.getInstance().refresh(true, true, onEdt, modality, List.of(dir));
    }

    private void addToolBuiltIn(ToolInfo tool) {
        com.johnnyblabs.openspec.services.AiToolRegistry.AiTool entry =
                com.johnnyblabs.openspec.services.AiToolRegistry.byName(tool.name());
        if (entry == null) return;
        com.johnnyblabs.openspec.services.AiToolRegistry.BuiltInAdd done = applyBuiltInAdd(project, entry, this);
        if (done == null || done == com.johnnyblabs.openspec.services.AiToolRegistry.BuiltInAdd.NEEDS_CLI) return;
        // syncRefresh() is legal only because this runs on the EDT (a button handler); never call it from runCliAction's
        // background task.
        VirtualFileManager.getInstance().syncRefresh();
        setPreferredTool(tool.name());
        loadTools();
        OpenSpecNotifier.info(project, "AI Tools",
                tool.name() + " directory created. Install the OpenSpec CLI to generate skills.");
    }

    /**
     * Adds {@code tool} without the CLI as {@link com.johnnyblabs.openspec.services.AiToolRegistry#builtInAdd} allows:
     * creates its folder, writes the single-id tool list only when the decision says so (never on a 2.x project, never
     * over an existing list), or, when only the CLI can record the tool, writes nothing and says so. Returns the
     * decision, or {@code null} when nothing could be done. EDT (a button handler): a handful of file checks.
     */
    @VisibleForTesting
    static com.johnnyblabs.openspec.services.AiToolRegistry.@Nullable BuiltInAdd applyBuiltInAdd(
            Project project, com.johnnyblabs.openspec.services.AiToolRegistry.AiTool entry, Object requestor) {
        String basePath = project.getBasePath();
        if (basePath == null) return null;
        String dirName = com.johnnyblabs.openspec.services.AiToolRegistry.builtInDir(entry);
        if (dirName == null) return null;
        com.johnnyblabs.openspec.services.AiToolRegistry.BuiltInAdd decision =
                com.johnnyblabs.openspec.services.AiToolRegistry.builtInAdd(entry, java.nio.file.Path.of(basePath));
        if (decision == com.johnnyblabs.openspec.services.AiToolRegistry.BuiltInAdd.NEEDS_CLI) {
            OpenSpecNotifier.warn(project, "AI Tools", builtInNeedsCliNotice(entry.name()));
            return decision;
        }
        boolean writeList = decision == com.johnnyblabs.openspec.services.AiToolRegistry.BuiltInAdd.CREATE_DIR_AND_LIST
                && com.johnnyblabs.openspec.services.AiToolRegistry.builtInMarker(entry) != null;
        try {
            com.intellij.openapi.vfs.VirtualFile baseDir =
                    com.intellij.openapi.vfs.LocalFileSystem.getInstance().findFileByPath(basePath);
            if (baseDir == null) {
                OpenSpecNotifier.error(project, "AI Tools", "Project directory not found");
                return null;
            }
            com.intellij.openapi.application.WriteAction.run(() -> {
                com.intellij.openapi.vfs.VirtualFile dir = com.intellij.openapi.vfs.VfsUtil.createDirectoryIfMissing(baseDir, dirName);
                if (writeList && dir != null && dir.findChild(".openspec-target") == null) {
                    com.intellij.openapi.vfs.VfsUtil.saveText(dir.createChildData(requestor, ".openspec-target"), entry.id() + "\n");
                }
            });
            return decision;
        } catch (Exception ex) {
            OpenSpecNotifier.error(project, "AI Tools",
                    "Failed to create " + dirName + ": " + ex.getMessage());
            return null;
        }
    }

    /** Why a tool can't be added without the CLI here: only the CLI records it in the project's tool list. */
    @VisibleForTesting
    static String builtInNeedsCliNotice(String toolName) {
        return toolName + " can't be set up in this project without the OpenSpec CLI: the CLI records it in the "
                + "project's list of AI tools (.agents/skills/.openspec-target). Install the OpenSpec CLI, then add "
                + toolName + " again.";
    }

    /**
     * The Add button's tooltip without the CLI. Only the two tools the tool list alone records need a disk check, so
     * the other rows cost nothing.
     */
    @VisibleForTesting
    static String addTooltip(Project project, ToolInfo tool) {
        var entry = com.johnnyblabs.openspec.services.AiToolRegistry.byName(tool.name());
        String basePath = project.getBasePath();
        var decision = entry == null || basePath == null ? null
                : com.johnnyblabs.openspec.services.AiToolRegistry.builtInAdd(entry, java.nio.file.Path.of(basePath));
        return addTooltip(tool.name(), decision);
    }

    /** The Add button's tooltip without the CLI, from the decision the scan made off the EDT. */
    static String addTooltip(String toolName,
                             com.johnnyblabs.openspec.services.AiToolRegistry.@Nullable BuiltInAdd decision) {
        if (decision == com.johnnyblabs.openspec.services.AiToolRegistry.BuiltInAdd.NEEDS_CLI) {
            return "Install the OpenSpec CLI to add " + toolName + " to this project";
        }
        return "Create tool directory and set as preferred (install CLI for skill generation)";
    }

    private void setPreferredTool(String toolName) {
        com.johnnyblabs.openspec.settings.OpenSpecSettings settings =
                com.johnnyblabs.openspec.settings.OpenSpecSettings.getInstance(project);
        settings.setPreferredTool(toolName);
    }
}
