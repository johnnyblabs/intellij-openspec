package com.johnnyblabs.openspec.toolwindow;

import com.intellij.ide.util.treeView.PathElementIdProvider;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.johnnyblabs.openspec.model.*;
import com.johnnyblabs.openspec.services.ArtifactOrchestrationService;
import com.johnnyblabs.openspec.services.ChangeService;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.settings.OpenSpecSettings;
import com.johnnyblabs.openspec.util.ApplyPromptBuilder;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;
import com.johnnyblabs.openspec.version.VersionSupport;

import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public class SpecTreeModel {
    private static final Logger LOG = Logger.getInstance(SpecTreeModel.class);

    private final Project project;
    private final CliAccess cli;
    private final java.util.function.BiPredicate<com.johnnyblabs.openspec.root.RootResolution, Path> lifecycleBlockPossible;

    /**
     * What a hint directly under the root is about, kept in the hint's otherwise unused artifact-id slot. Only the
     * not-set-up hint initializes on activation: initializing next to a store pointer would create a local planning
     * tree that silently overrides the store.
     */
    public static final String HINT_NOT_SET_UP = "not-set-up";
    public static final String HINT_STORE_PROBLEM = "store-problem";
    public static final String HINT_IGNORED_POINTER = "ignored-pointer";

    /**
     * Whether activating {@code hintNode} (a double-click) runs Initialize: only the not-set-up hint directly under the
     * root. The store-problem and ignored-pointer hints don't, since a new local planning tree would override the store.
     */
    public static boolean initializesOnActivation(DefaultMutableTreeNode hintNode) {
        if (!(hintNode.getParent() instanceof DefaultMutableTreeNode parent)) return false;
        return parent.getUserObject() instanceof TreeNodeData rootData && rootData.type() == TreeNodeType.ROOT
                && hintNode.getUserObject() instanceof TreeNodeData hintData
                && hintData.type() == TreeNodeType.HINT && HINT_NOT_SET_UP.equals(hintData.artifactId());
    }

    public SpecTreeModel(Project project) {
        this(project, new CliAccess() {
            @Override
            public boolean available() {
                CliDetectionService detection = project.getService(CliDetectionService.class);
                return detection != null && detection.isAvailable();
            }

            @Override
            public @org.jetbrains.annotations.Nullable String version() {
                CliDetectionService detection = project.getService(CliDetectionService.class);
                return detection == null ? null : detection.getDetectedVersion();
            }

            @Override
            public com.johnnyblabs.openspec.util.CliRunner.CliResult run(com.johnnyblabs.openspec.util.CliArgs args)
                    throws Exception {
                return com.johnnyblabs.openspec.util.CliRunner.run(project, args);
            }
        });
    }

    /** With the CLI reached through {@code cli}, so tests can drive the lifecycle read with captured runs. */
    SpecTreeModel(Project project, CliAccess cli) {
        this(project, cli, SpecTreeModel::mayHaveLifecycleBlock);
    }

    /** With the on-disk "may there be a block" check replaced too (a light fixture's files aren't on disk). */
    SpecTreeModel(Project project, CliAccess cli,
                  java.util.function.BiPredicate<com.johnnyblabs.openspec.root.RootResolution, Path> lifecycleBlockPossible) {
        this.project = project;
        this.cli = cli;
        this.lifecycleBlockPossible = lifecycleBlockPossible;
    }

    /** How the tree reaches the CLI for the reads it makes itself (today, only {@code lifecycle actions}). */
    interface CliAccess {
        boolean available();

        @org.jetbrains.annotations.Nullable String version();

        com.johnnyblabs.openspec.util.CliRunner.CliResult run(com.johnnyblabs.openspec.util.CliArgs args) throws Exception;
    }

    public DefaultTreeModel buildModel() {
        com.johnnyblabs.openspec.root.OpenSpecRootResolver resolver =
                com.johnnyblabs.openspec.root.OpenSpecRootResolver.getInstance(project);
        com.johnnyblabs.openspec.root.RootResolution resolution = resolver == null
                ? com.johnnyblabs.openspec.root.RootResolution.none() : resolver.snapshot().resolution();
        java.nio.file.Path base = project.getBasePath() == null ? null : java.nio.file.Path.of(project.getBasePath());
        // The root says where the specs live when that isn't the project's own openspec/.
        String rootLabel = com.johnnyblabs.openspec.root.RootProvenance.treeLabel(resolution, base);
        DefaultMutableTreeNode root = new DefaultMutableTreeNode(new TreeNodeData(rootLabel, TreeNodeType.ROOT,
                null, null, null, com.johnnyblabs.openspec.root.RootProvenance.treeTooltip(resolution, base)));

        if (!OpenSpecFileUtil.isOpenSpecProject(project)) {
            // A project pointing at a store that can't be used is set up: say why, not "initialize".
            com.johnnyblabs.openspec.root.RootResolution.Problem problem = resolution.problem();
            if (problem != null) {
                String hint = com.johnnyblabs.openspec.root.RootProvenance.problemTitle(problem) + ": "
                        + GettingStartedPanel.problemText(problem);
                root.add(new DefaultMutableTreeNode(
                        new TreeNodeData(hint, TreeNodeType.HINT, null, null, HINT_STORE_PROBLEM, hint)));
            } else {
                String hint = "No openspec/ directory found — click Initialize to set up.";
                root.add(new DefaultMutableTreeNode(
                        new TreeNodeData(hint, TreeNodeType.HINT, null, null, HINT_NOT_SET_UP, hint)));
            }
            return new DefaultTreeModel(root);
        }

        String ignored = com.johnnyblabs.openspec.root.RootProvenance.ignoredPointerText(resolution);
        if (ignored != null) {
            root.add(new DefaultMutableTreeNode(
                    new TreeNodeData(ignored, TreeNodeType.HINT, null, null, HINT_IGNORED_POINTER, ignored)));
        }

        // The tool-window tree shows only the model/process surface — the Changes subtree. File
        // navigation (spec files, archived changes, config.yaml) is owned by the Project View, and
        // spec content-search is re-homed to the Search Everywhere contributor — so there is no
        // second file-navigation tree here and no always-on tree filter.
        root.add(buildChangesNode());
        DefaultMutableTreeNode lifecycle = buildLifecycleNode(resolution);
        if (lifecycle != null) root.add(lifecycle);
        return new DefaultTreeModel(root);
    }

    /**
     * The {@code Lifecycle actions} node, read with {@code lifecycle actions --json} where the installed CLI has it,
     * or {@code null}: no CLI, an older one, a failed or unreadable run, or no action attached to a hook. Never throws.
     */
    private DefaultMutableTreeNode buildLifecycleNode(com.johnnyblabs.openspec.root.RootResolution resolution) {
        if (!cli.available() || !com.johnnyblabs.openspec.util.CliVersion.atLeast(cli.version(),
                com.johnnyblabs.openspec.util.LifecycleActions.CLI_FLOOR)) {
            return null;
        }
        Path base = project.getBasePath() == null ? null : Path.of(project.getBasePath());
        if (!lifecycleBlockPossible.test(resolution, base)) return null;
        com.johnnyblabs.openspec.util.LifecycleActions.Result result;
        try {
            result = com.johnnyblabs.openspec.util.LifecycleActions.read(
                    cli.run(com.johnnyblabs.openspec.util.CliCommands.lifecycleActions()));
        } catch (Exception e) {
            LOG.debug("lifecycle actions failed", e);
            return null;
        }
        Path configFile = null;
        int line = 0;
        if (result instanceof com.johnnyblabs.openspec.util.LifecycleActions.Invalid) {
            // The CLI's error names no root: the file comes from the plugin's own resolution (a recorded difference).
            configFile = invalidConfigFile(resolution, base);
            line = configFile == null ? 0 : com.johnnyblabs.openspec.util.ConfigYaml.lifecycleKeyLine(read(configFile));
        }
        return lifecycleNode(result, configFile, line, com.johnnyblabs.openspec.util.CliVersion.atLeast(cli.version(),
                com.johnnyblabs.openspec.util.OperationLifecycle.PRESET_FLOOR));
    }

    /**
     * The config file the invalid-block row opens: {@code LifecycleConfigLocator}'s choice for the root the plugin
     * resolved, since the CLI's error names no root. Null when there is no root, no base path or no file.
     */
    public static Path invalidConfigFile(com.johnnyblabs.openspec.root.RootResolution resolution, Path base) {
        if (resolution.root() == null || base == null) return null;
        String source = resolution.source() == null ? "nearest" : resolution.source().cliName();
        return com.johnnyblabs.openspec.root.LifecycleConfigLocator.configFile(
                new com.johnnyblabs.openspec.util.CliOutputParser.ValidateRoot(resolution.root().toString(), source,
                        resolution.storeId()), base);
    }

    /**
     * Whether either config the CLI could read the block from (the resolved root's, the project's own) may hold a
     * {@code lifecycle} or {@code presets} key: false only when every such file reads cleanly and has neither, so the
     * CLI would list no hooks and no preset and the run can be skipped. A file whose YAML events can't be read counts as "may": the CLI may read it.
     */
    static boolean mayHaveLifecycleBlock(com.johnnyblabs.openspec.root.RootResolution resolution, Path base) {
        List<Path> configs = new ArrayList<>();
        if (resolution.root() != null) configs.add(com.johnnyblabs.openspec.root.RootResolver.configFileOf(resolution.root()));
        if (base != null) configs.add(com.johnnyblabs.openspec.root.RootResolver.configFileOf(base));
        for (Path config : configs) {
            if (config == null) continue;
            String text = read(config);
            Boolean key = com.johnnyblabs.openspec.util.ConfigYaml.hasLifecycleKey(text);
            if (key == null || key) return true;
            // From 2.4.0 a linked preset can add actions with no block in the project's own config.
            Boolean presets = com.johnnyblabs.openspec.util.ConfigYaml.hasPresetsKey(text);
            if (presets == null || presets) return true;
        }
        return false;
    }

    private static String read(Path file) {
        try {
            return java.nio.file.Files.readString(file, java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException | RuntimeException e) {
            return "";
        }
    }

    /**
     * The group node's label. Its count follows a middle dot, not parentheses: the CLI's own text output puts the
     * root's path in parentheses after "Lifecycle actions".
     */
    static final String LIFECYCLE_LABEL = "Lifecycle actions";

    /** The label of an action row: the CLI's own text-output form ({@code dist/commands/lifecycle.js} printAction). */
    static String actionLabel(com.johnnyblabs.openspec.util.LifecycleActions.Action action) {
        return action.id() + " (" + action.mode() + "): " + action.title();
    }

    /** A preset's label: the CLI's own text-output heading ({@code dist/commands/lifecycle.js} printPresetActions). */
    static String presetLabel(String preset) {
        return "Preset: " + preset;
    }

    /** A preset error's row: the CLI's text-output line for its first problem, and how many more there are. */
    static String presetErrorLabel(com.johnnyblabs.openspec.util.LifecycleActions.PresetError error) {
        List<String> issues = error.issues();
        if (issues.isEmpty()) return "Error: " + error.message();
        return "Error: " + issues.get(0) + (issues.size() > 1 ? " (and " + (issues.size() - 1) + " more)" : "");
    }

    /** The hook nodes under {@code parent}, each with its action rows; {@code preset} names whose they are, if a preset's. */
    private static void addHooks(DefaultMutableTreeNode parent, List<com.johnnyblabs.openspec.util.LifecycleActions.Hook> hooks,
                                 String preset) {
        for (com.johnnyblabs.openspec.util.LifecycleActions.Hook hook : hooks) {
            DefaultMutableTreeNode hookNode = new DefaultMutableTreeNode(new TreeNodeData(hook.hook(),
                    TreeNodeType.LIFECYCLE_HOOK, null, null, null, hook.hook(), null, null,
                    new LifecycleDetail.HookDetail(hook.hook(), hook.actions().size(), preset)));
            for (com.johnnyblabs.openspec.util.LifecycleActions.Action action : hook.actions()) {
                hookNode.add(new DefaultMutableTreeNode(new TreeNodeData(actionLabel(action),
                        TreeNodeType.LIFECYCLE_ACTION, null, null, null, action.title(), null, null,
                        new LifecycleDetail.ActionDetail(hook.hook(), action, preset))));
            }
            parent.add(hookNode);
        }
    }

    /**
     * The {@code Lifecycle actions} subtree for {@code result}, or {@code null} when there is nothing to show. Pure.
     * For an invalid block, {@code configFile} and {@code line} say where the row opens, when a file was found.
     */
    static DefaultMutableTreeNode lifecycleNode(com.johnnyblabs.openspec.util.LifecycleActions.Result result,
                                                Path configFile, int line) {
        return lifecycleNode(result, configFile, line, false);
    }

    /** {@link #lifecycleNode}, saying whether the CLI can link presets (2.4.0+), which the group's preview mentions. */
    static DefaultMutableTreeNode lifecycleNode(com.johnnyblabs.openspec.util.LifecycleActions.Result result,
                                                Path configFile, int line, boolean presets) {
        switch (result) {
            case com.johnnyblabs.openspec.util.LifecycleActions.Listed listed -> {
                if (listed.isEmpty()) return null;
                int rows = listed.hooks().stream().mapToInt(h -> h.actions().size()).sum()
                        + listed.presets().stream().flatMap(p -> p.hooks().stream()).mapToInt(h -> h.actions().size()).sum();
                // No count when only a preset's error is listed: "· 0" over a warning row would read as nothing wrong.
                String label = rows == 0 ? LIFECYCLE_LABEL : LIFECYCLE_LABEL + " \u00b7 " + rows;
                DefaultMutableTreeNode group = new DefaultMutableTreeNode(new TreeNodeData(label,
                        TreeNodeType.LIFECYCLE, null, null, null, "Lifecycle actions configured for " + listed.root().path(),
                        null, null, new LifecycleDetail.Group(listed.root(), presets)));
                addHooks(group, listed.hooks(), null);
                // After the project's hooks, as the CLI's text output prints them (first when the project has none).
                for (com.johnnyblabs.openspec.util.LifecycleActions.Preset preset : listed.presets()) {
                    int actions = preset.hooks().stream().mapToInt(h -> h.actions().size()).sum();
                    DefaultMutableTreeNode presetNode = new DefaultMutableTreeNode(new TreeNodeData(
                            presetLabel(preset.name()), TreeNodeType.LIFECYCLE_PRESET, null, null, null,
                            "Lifecycle actions from the linked preset " + preset.name(), null, null,
                            new LifecycleDetail.PresetDetail(preset.name(), actions)));
                    if (preset.error() != null) {
                        com.johnnyblabs.openspec.util.LifecycleActions.PresetError error = preset.error();
                        presetNode.add(new DefaultMutableTreeNode(new TreeNodeData(presetErrorLabel(error),
                                TreeNodeType.LIFECYCLE_PRESET_ERROR, null, null, null, error.message(), null, null,
                                new LifecycleDetail.PresetErrorDetail(preset.name(), error.message(), error.issues(),
                                        error.fix()))));
                    } else {
                        addHooks(presetNode, preset.hooks(), preset.name());
                    }
                    group.add(presetNode);
                }
                return group;
            }
            case com.johnnyblabs.openspec.util.LifecycleActions.Invalid invalid -> {
                DefaultMutableTreeNode group = new DefaultMutableTreeNode(new TreeNodeData(LIFECYCLE_LABEL,
                        TreeNodeType.LIFECYCLE, null, null, null, "The lifecycle configuration is invalid", null, null,
                        new LifecycleDetail.Group(null)));
                String label = configFile != null
                        ? "Lifecycle configuration is invalid. Double-click to open " + configFile.getFileName()
                        : "Lifecycle configuration is invalid. Run Validate for details.";
                List<String> messages = invalid.messages();
                String tooltip = messages.isEmpty() ? label
                        : messages.get(0) + (messages.size() > 1 ? " and " + (messages.size() - 1) + " more" : "");
                group.add(new DefaultMutableTreeNode(new TreeNodeData(label, TreeNodeType.LIFECYCLE_INVALID, null, null,
                        null, tooltip, null, null, new LifecycleDetail.InvalidDetail(messages, invalid.fix(),
                        configFile == null ? null : configFile.toString().replace('\\', '/'), line))));
                return group;
            }
            case com.johnnyblabs.openspec.util.LifecycleActions.Unavailable unavailable -> {
                return null;
            }
        }
    }

    private DefaultMutableTreeNode buildChangesNode() {
        DefaultMutableTreeNode changesNode = new DefaultMutableTreeNode(
                new TreeNodeData("Changes", TreeNodeType.CHANGES, null, null, null, "Active changes"));

        ChangeService changeService = project.getService(ChangeService.class);
        List<Change> changes = changeService.getActiveChanges();

        if (changes.isEmpty()) {
            String hint = "No active changes — double-click to propose one.";
            changesNode.add(new DefaultMutableTreeNode(
                    new TreeNodeData(hint, TreeNodeType.HINT, null, null, null, hint)));
            return changesNode;
        }

        boolean cliAvailable = isCliAvailable();
        // Every change's tasks as `list` counts them: one CLI run, or the plugin's target rules with no CLI.
        java.util.Map<String, int[]> listed = com.johnnyblabs.openspec.services.TaskProgress.listCounts(project, changes);

        for (Change change : changes) {
            // Resolve the artifact DAG once: it drives both the artifact child nodes and the
            // change-node apply-ready rollup badge.
            ChangeArtifactDag dag = cliAvailable ? loadArtifactDag(change) : null;
            int[] taskCounts = taskCounts(listed, change);

            String label = buildChangeLabel(change.getName(), taskCounts);
            TreeNodeType changeType = changeNodeType(dag, taskCounts);
            String changeTooltip = buildChangeTooltip(change, dag, taskCounts);

            DefaultMutableTreeNode changeNode = new DefaultMutableTreeNode(
                    new TreeNodeData(label, changeType, change.getPath(), change.getName(), null, changeTooltip, null,
                            new TreeNodeData.ChangeLabelParts(change.getName(), taskCounts)));

            // Try CLI-based artifact DAG first; fall back to on-disk artifact listing otherwise.
            boolean dagLoaded = addDagArtifactNodes(changeNode, change, dag);
            if (!dagLoaded) {
                addFallbackArtifactNodes(changeNode, change, changeService);
            }

            // Add delta-spec nodes (specs/<domain>/spec.md)
            List<String> deltaSpecs = changeService.getDeltaSpecNames(change);
            for (String domain : deltaSpecs) {
                String deltaPath = change.getPath() + "/specs/" + domain + "/spec.md";
                changeNode.add(new DefaultMutableTreeNode(
                        new TreeNodeData(domain, TreeNodeType.DELTA_SPEC, deltaPath,
                                null, null, "Delta spec — " + deltaPath)));
            }

            changesNode.add(changeNode);
        }

        return changesNode;
    }

    /**
     * Loads the CLI artifact DAG for a change, or null if unavailable/failed.
     */
    private ChangeArtifactDag loadArtifactDag(Change change) {
        try {
            ArtifactOrchestrationService orchestration = project.getService(ArtifactOrchestrationService.class);
            if (orchestration == null) return null;
            return orchestration.getArtifactStatus(change.getName());
        } catch (Exception e) {
            LOG.debug("Failed to load DAG for change: " + change.getName(), e);
            return null;
        }
    }

    /**
     * Builds the change node's label: {@code name X/Y}. The {@code X/Y} task-progress suffix is
     * omitted when {@code taskCounts} is null (no tasks artifact) or has zero tasks. (The invented
     * {@code [status]} tag is retired — active vs archived is directory location, not a metadata field.)
     */
    static String buildChangeLabel(String name, int[] taskCounts) {
        StringBuilder sb = new StringBuilder(name);
        if (taskCounts != null && taskCounts.length == 2 && taskCounts[1] > 0) {
            sb.append(" ").append(taskCounts[0]).append("/").append(taskCounts[1]);
        }
        return sb.toString();
    }

    /**
     * Routes a change node to its rollup state, from two client-owned signals:
     * <ul>
     *   <li>{@link TreeNodeType#CHANGE_ARCHIVE_READY} — the CLI reports every artifact complete AND every task
     *       is done ({@code completed == total}, {@code total > 0}; counts use the client's task-line grammar).
     *       The same condition under which {@code openspec archive} raises no open-tasks warning — a suggestion,
     *       never a guarantee (archive can still be refused, e.g. by validation).</li>
     *   <li>{@link TreeNodeType#CHANGE_DONE} — every artifact complete (apply-ready), tasks open or uncounted.</li>
     *   <li>{@link TreeNodeType#CHANGE} — otherwise, including when the CLI is unavailable ({@code dag == null}):
     *       the artifact half is never guessed.</li>
     * </ul>
     */
    static TreeNodeType changeNodeType(ChangeArtifactDag dag, int[] taskCounts) {
        if (dag == null || !dag.isComplete()) {
            return TreeNodeType.CHANGE;
        }
        return allTasksDone(taskCounts) ? TreeNodeType.CHANGE_ARCHIVE_READY : TreeNodeType.CHANGE_DONE;
    }

    private static boolean allTasksDone(int[] taskCounts) {
        return taskCounts != null && taskCounts.length == 2 && taskCounts[1] > 0 && taskCounts[0] == taskCounts[1];
    }

    private String buildChangeTooltip(Change change, ChangeArtifactDag dag, int[] taskCounts) {
        return changeTooltip(changeNodeType(dag, taskCounts), taskCounts,
                displayPath(project.getBasePath(), change.getPath()));
    }

    /**
     * The change path as shown in its tooltip: relative to the project root when the change lives under it
     * ({@code openspec/changes/<name>}), otherwise the absolute path unchanged (e.g. a change in a store outside
     * the project, or no project root).
     */
    static String displayPath(String projectBase, String changePath) {
        if (projectBase == null || changePath == null) {
            return changePath;
        }
        try {
            Path base = Path.of(projectBase).normalize();
            Path change = Path.of(changePath).normalize();
            if (change.startsWith(base) && !change.equals(base)) {
                return base.relativize(change).toString().replace('\\', '/');
            }
        } catch (java.nio.file.InvalidPathException ignored) {
            // fall through to the absolute path
        }
        return changePath;
    }

    /**
     * The change node's tooltip, one fact per line: the status first in bold (as every badged node names its
     * status), then the task count, then — for archive-ready — a hint deferring to Verify (which also checks
     * validation), and the path last in small text. A change with no status or count shows just its path.
     */
    static String changeTooltip(TreeNodeType type, int[] taskCounts, String path) {
        List<String> lines = new ArrayList<>();
        if (type == TreeNodeType.CHANGE_ARCHIVE_READY) {
            lines.add("<b>All tasks done</b> — ready to archive (suggestion)");
        } else if (type == TreeNodeType.CHANGE_DONE) {
            lines.add("<b>Apply-ready</b> — all artifacts complete");
        }
        if (taskCounts != null && taskCounts.length == 2 && taskCounts[1] > 0) {
            lines.add(taskCounts[0] + "/" + taskCounts[1] + " tasks");
        }
        if (lines.isEmpty()) {
            return path;
        }
        if (type == TreeNodeType.CHANGE_ARCHIVE_READY) {
            lines.add("<i>Run Verify to confirm — archiving may still be blocked by validation.</i>");
        }
        lines.add("<small>" + com.intellij.openapi.util.text.StringUtil.escapeXmlEntities(path) + "</small>");
        return "<html>" + String.join("<br>", lines) + "</html>";
    }

    /** The change's {@code [complete, total]} as {@code list} counts them, or null when there is no count or no task. */
    private static int[] taskCounts(java.util.Map<String, int[]> listed, Change change) {
        int[] counts = listed.get(change.getName());
        return counts != null && counts[1] > 0 ? counts : null;
    }

    private boolean addDagArtifactNodes(DefaultMutableTreeNode changeNode, Change change, ChangeArtifactDag dag) {
        try {
            if (dag == null || dag.getArtifacts().isEmpty()) return false;

            for (ArtifactInfo artifact : dag.getArtifacts()) {
                TreeNodeType nodeType = switch (artifact.status()) {
                    case DONE -> TreeNodeType.ARTIFACT_DONE;
                    case READY -> TreeNodeType.ARTIFACT_READY;
                    case BLOCKED -> TreeNodeType.ARTIFACT_BLOCKED;
                    default -> TreeNodeType.ARTIFACT;
                };

                String artifactLabel = buildArtifactLabel(artifact);
                String filePath = artifact.outputPath() != null
                        ? change.getPath() + "/" + artifact.outputPath() : null;
                String artifactTooltip = buildArtifactTooltip(artifact, filePath);

                changeNode.add(new DefaultMutableTreeNode(
                        new TreeNodeData(artifactLabel, nodeType, filePath, change.getName(), artifact.id(), artifactTooltip)));
            }

            // Add MISSING_ARTIFACT nodes for required artifacts not in the DAG
            Set<String> dagIds = dag.getArtifacts().stream()
                    .map(ArtifactInfo::id)
                    .collect(Collectors.toSet());
            String versionStr = OpenSpecSettings.getInstance(project).getEffectiveVersion(project);
            VersionSupport version = VersionSupport.fromString(versionStr);
            for (String required : version.getRequiredArtifacts()) {
                if (!dagIds.contains(required)) {
                    changeNode.add(new DefaultMutableTreeNode(
                            new TreeNodeData(required, TreeNodeType.MISSING_ARTIFACT, null, change.getName(), required, "Not yet created")));
                }
            }

            return true;
        } catch (Exception e) {
            LOG.debug("Failed to load DAG for change: " + change.getName(), e);
            return false;
        }
    }

    private String buildArtifactTooltip(ArtifactInfo artifact, String filePath) {
        return switch (artifact.status()) {
            case DONE -> "Complete" + (filePath != null ? " — " + filePath : "");
            case READY -> "Ready to generate";
            case BLOCKED -> "Blocked by: " + String.join(", ", artifact.missingDeps());
            default -> filePath != null ? filePath : artifact.id();
        };
    }

    /**
     * Builds a change-artifact node label. Status is now conveyed by the node's icon badge
     * (see {@link SpecTreeCellRenderer}), so the label is just the artifact id — the former
     * {@code ✓/○/−} glyph prefix is retired. The {@code (needs: …)} suffix is kept for a
     * blocked artifact because it names the specific unmet dependencies, which a badge cannot.
     */
    static String buildArtifactLabel(ArtifactInfo artifact) {
        String label = artifact.id();
        if (artifact.status() == ArtifactStatus.BLOCKED && !artifact.missingDeps().isEmpty()) {
            label += " (needs: " + String.join(", ", artifact.missingDeps()) + ")";
        }
        return label;
    }

    private void addFallbackArtifactNodes(DefaultMutableTreeNode changeNode, Change change, ChangeService changeService) {
        for (String artifact : change.getArtifactFiles()) {
            String path = change.getPath() + "/" + artifact;
            changeNode.add(new DefaultMutableTreeNode(
                    new TreeNodeData(artifact, TreeNodeType.ARTIFACT, path, null, null, path)));
        }
        List<String> missing = changeService.getMissingArtifacts(change);
        for (String missingArtifact : missing) {
            changeNode.add(new DefaultMutableTreeNode(
                    new TreeNodeData(missingArtifact, TreeNodeType.MISSING_ARTIFACT, null, null, null, "Not yet created")));
        }
    }

    private boolean isCliAvailable() {
        CliDetectionService detection = project.getService(CliDetectionService.class);
        return detection != null && detection.isAvailable();
    }

    /**
     * Resolves the active change name from a tree selection path.
     * Walks up from the selected node to find a CHANGE node, returning its changeName.
     * Returns null if the selection is not under a change.
     */
    public static String resolveChangeName(TreePath path) {
        if (path == null) return null;
        Object[] nodes = path.getPath();
        for (Object node : nodes) {
            if (node instanceof DefaultMutableTreeNode treeNode) {
                Object userObject = treeNode.getUserObject();
                if (userObject instanceof TreeNodeData data
                        && data.type().isChange()
                        && data.changeName() != null) {
                    return data.changeName();
                }
            }
        }
        return null;
    }

    public enum TreeNodeType {
        /** The tree's root: labelled with where the specs live. */
        ROOT,
        CHANGES, CHANGE, CHANGE_DONE, CHANGE_ARCHIVE_READY, ARTIFACT, MISSING_ARTIFACT,
        ARTIFACT_DONE, ARTIFACT_READY, ARTIFACT_BLOCKED,
        DELTA_SPEC, HINT,
        /**
         * The configured lifecycle actions (CLI 2.3+), a hook under them, an action under a hook, an invalid block; a
         * linked preset (CLI 2.4+) holding its own hooks, and the error that keeps a preset's actions out.
         */
        LIFECYCLE, LIFECYCLE_HOOK, LIFECYCLE_ACTION, LIFECYCLE_INVALID, LIFECYCLE_PRESET, LIFECYCLE_PRESET_ERROR;

        /** A node of the {@code Lifecycle actions} subtree. */
        public boolean isLifecycle() {
            return this == LIFECYCLE || this == LIFECYCLE_HOOK || this == LIFECYCLE_ACTION || this == LIFECYCLE_INVALID
                    || this == LIFECYCLE_PRESET || this == LIFECYCLE_PRESET_ERROR;
        }

        /** A change node in any rollup state (plain, apply-ready, archive-ready). */
        public boolean isChange() {
            return this == CHANGE || this == CHANGE_DONE || this == CHANGE_ARCHIVE_READY;
        }
    }

    /** What a lifecycle node shows in the preview pane. */
    public sealed interface LifecycleDetail {
        /**
         * The group node; {@code root} is the CLI's, null when the block was refused. {@code presets}: the CLI can link
         * presets (2.4.0+), whose actions the group may hold too.
         */
        record Group(com.johnnyblabs.openspec.util.CliOutputParser.ValidateRoot root, boolean presets)
                implements LifecycleDetail {
            public Group(com.johnnyblabs.openspec.util.CliOutputParser.ValidateRoot root) {
                this(root, false);
            }
        }

        /** A hook, the project's or ({@code preset} set) a linked preset's. */
        record HookDetail(String hook, int actions, String preset) implements LifecycleDetail {
            public HookDetail(String hook, int actions) {
                this(hook, actions, null);
            }
        }

        /** An action on a hook, the project's or ({@code preset} set) a linked preset's. */
        record ActionDetail(String hook, com.johnnyblabs.openspec.util.LifecycleActions.Action action, String preset)
                implements LifecycleDetail {
            public ActionDetail(String hook, com.johnnyblabs.openspec.util.LifecycleActions.Action action) {
                this(hook, action, null);
            }
        }

        /** A linked preset the CLI lists, with the count of its actions (zero when its error is shown instead). */
        record PresetDetail(String preset, int actions) implements LifecycleDetail {
        }

        /** Why a linked preset's actions can't be used: the CLI's message, problems and fix, verbatim. */
        record PresetErrorDetail(String preset, String message, List<String> issues, String fix)
                implements LifecycleDetail {
        }

        /** {@code fix} is the CLI's own; {@code configFile} is where the row opens, at {@code line}, null when none was found. */
        record InvalidDetail(List<String> messages, String fix, String configFile, int line) implements LifecycleDetail {
        }
    }

    public record TreeNodeData(String label, TreeNodeType type, String filePath, String changeName, String artifactId,
                               String tooltip, String searchText, ChangeLabelParts changeParts, LifecycleDetail lifecycle)
            implements PathElementIdProvider {
        public TreeNodeData(String label, TreeNodeType type, String filePath, String changeName, String artifactId,
                            String tooltip, String searchText, ChangeLabelParts changeParts) {
            this(label, type, filePath, changeName, artifactId, tooltip, searchText, changeParts, null);
        }

        public TreeNodeData(String label, TreeNodeType type, String filePath, String changeName, String artifactId, String tooltip, String searchText) {
            this(label, type, filePath, changeName, artifactId, tooltip, searchText, null);
        }

        public TreeNodeData(String label, TreeNodeType type, String filePath, String changeName, String artifactId, String tooltip) {
            this(label, type, filePath, changeName, artifactId, tooltip, null, null);
        }

        public TreeNodeData(String label, TreeNodeType type, String filePath, String changeName, String artifactId) {
            this(label, type, filePath, changeName, artifactId, null, null, null);
        }

        public TreeNodeData(String label, TreeNodeType type, String filePath) {
            this(label, type, filePath, null, null, null, null, null);
        }

        @Override
        public String toString() {
            return label;
        }

        /**
         * What the node is, for matching it across a tree rebuild ({@code TreeState}). Never the label or the raw
         * type: a change's label carries its task count and its type moves through the rollup states, and an
         * artifact's label gains {@code (needs: …)} and its type moves from missing to ready to done.
         */
        @Override
        public @org.jetbrains.annotations.NotNull String getPathElementId() {
            // Fixed, so expansion state survives the root's label changing with the resolved root.
            if (type == TreeNodeType.ROOT) return "root";
            if (type == TreeNodeType.CHANGES) return "changes";
            if (type.isChange()) return "change:" + changeName;
            // A lifecycle node's id never carries its count, mode or title, which a rebuild can change.
            // A preset's hooks and actions carry its name, so they never share an id with the project's.
            if (lifecycle instanceof LifecycleDetail.HookDetail hook) {
                return "lifecycle-hook:" + presetPrefix(hook.preset()) + hook.hook();
            }
            if (lifecycle instanceof LifecycleDetail.ActionDetail action) {
                return "lifecycle-action:" + presetPrefix(action.preset()) + action.hook() + "/" + action.action().id();
            }
            if (lifecycle instanceof LifecycleDetail.PresetDetail preset) return "lifecycle-preset:" + preset.preset();
            if (lifecycle instanceof LifecycleDetail.PresetErrorDetail error) {
                return "lifecycle-preset-error:" + error.preset();
            }
            return switch (type) {
                case LIFECYCLE -> "lifecycle";
                case LIFECYCLE_INVALID -> "lifecycle-invalid";
                case DELTA_SPEC -> "delta:" + label;
                case HINT -> "hint";
                // CLI-built artifact nodes carry their artifact id; the CLI-absent fallback nodes have only the
                // file name, which is stable within that mode.
                default -> "artifact:" + (artifactId != null ? artifactId : label);
            };
        }

        private static String presetPrefix(String preset) {
            return preset == null ? "" : preset + "|";
        }

        /**
         * Structured pieces of a change node's label, so the cell renderer can fragment it — name in
         * the default (primary) color and the {@code X/Y} task count dimmed — instead of painting one
         * concatenated string in one color. Null for every non-change node. The flat {@link #label}
         * still carries the concatenated form for search/tooltip/tests.
         */
        public record ChangeLabelParts(String name, int[] taskCounts) {}
    }
}
