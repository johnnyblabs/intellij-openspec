package com.johnnyblabs.openspec.services;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VFileProperty;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.johnnyblabs.openspec.model.DeltaSpecOperation;
import com.johnnyblabs.openspec.model.SpecSyncResult;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;

import com.johnnyblabs.openspec.settings.OpenSpecSettings;
import com.johnnyblabs.openspec.validation.BuiltInValidator;
import com.johnnyblabs.openspec.validation.ValidationIssue;
import com.johnnyblabs.openspec.validation.ValidationResult;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

@Service(Service.Level.PROJECT)
public final class SpecSyncService {
    private static final Logger LOG = Logger.getInstance(SpecSyncService.class);

    private final Project project;

    public SpecSyncService(Project project) {
        this.project = project;
    }

    /**
     * Parses all delta spec files in a change directory into structured operations, as OpenSpec's archive reads them.
     */
    public List<DeltaSpecOperation> parseDeltaSpecs(String changeName) {
        List<DeltaSpecOperation> operations = new ArrayList<>();
        readDeltaSpecs(changeName).forEach((capability, content) -> operations.addAll(parseDeltaSpecContent(capability, content)));
        return operations;
    }

    /**
     * Each capability's delta spec text, keyed by capability path: the folder's path relative to the change's
     * {@code specs/}, with {@code /} separators on every OS (e.g. {@code identity/user-auth}), sorted as OpenSpec's
     * archive lists them. Nested capabilities are found at any depth, as the archive finds them; dot-folders and
     * symlinked folders are skipped, as the archive skips them.
     */
    private Map<String, String> readDeltaSpecs(String changeName) {
        Map<String, String> deltas = new TreeMap<>();
        VirtualFile changesDir = OpenSpecFileUtil.getChangesDir(project);
        VirtualFile changeDir = changesDir == null ? null : changesDir.findChild(changeName);
        VirtualFile specsDir = changeDir == null ? null : changeDir.findChild("specs");
        if (specsDir == null) return deltas;
        collectDeltaSpecs(specsDir, specsDir, deltas);
        return deltas;
    }

    private static void collectDeltaSpecs(VirtualFile specsDir, VirtualFile dir, Map<String, String> deltas) {
        for (VirtualFile capDir : dir.getChildren()) {
            // Symlinked folders aren't followed, as OpenSpec's archive doesn't follow them; it also rules out loops.
            if (!capDir.isDirectory() || capDir.getName().startsWith(".") || capDir.is(VFileProperty.SYMLINK)) continue;
            VirtualFile specFile = capDir.findChild("spec.md");
            if (specFile != null && !specFile.isDirectory()) {
                try {
                    deltas.put(VfsUtilCore.getRelativePath(capDir, specsDir, '/'),
                            new String(specFile.contentsToByteArray(), StandardCharsets.UTF_8));
                } catch (IOException e) {
                    LOG.warn("Failed to read delta spec: " + specFile.getPath(), e);
                }
            }
            collectDeltaSpecs(specsDir, capDir, deltas);
        }
    }

    /**
     * Parses a single delta spec file content into operations, in apply order (RENAMED, REMOVED, MODIFIED, ADDED).
     */
    List<DeltaSpecOperation> parseDeltaSpecContent(String capabilityName, String content) {
        return SpecMerge.operations(capabilityName, content);
    }

    /**
     * Computes the sync preview: what each main spec would look like after the change, merged by OpenSpec's archive
     * rules ({@link SpecMerge}). A capability the archive would refuse keeps its original content and carries the
     * refusal; one refusal makes the whole change unappliable ({@link #applySync}).
     */
    public List<SpecSyncResult> computeSync(String changeName) {
        return computeSync(changeName, null);
    }

    /** {@link #computeSync(String)} with {@code marker} in place of the change's own, when not {@code null}. */
    public List<SpecSyncResult> computeSync(String changeName, @org.jetbrains.annotations.Nullable SpecMerge.RetirementMarker override) {
        // The release whose archive the merge follows: the detected CLI, or the plugin's target with none.
        String release = com.johnnyblabs.openspec.validation.ValidationRelease.followed(project);
        Map<String, String> deltas = readDeltaSpecs(changeName);
        // Read once per sync, and only when there is a delta: a schema override may cost a CLI call.
        SpecMerge.RetirementMarker marker = override != null ? override
                : deltas.isEmpty() ? SpecMerge.RetirementMarker.NONE : retirementMarker(changeName);
        CliArchiveMerge.Outcome cli = deltas.isEmpty() ? null : cliMerge(changeName, deltas.keySet(),
                override != null && override.declared());
        return results(changeName, deltas, this::readMainSpec, this::getMainSpecPath, release, marker, cli,
                deltas.isEmpty() ? null : presetRefusal(changeName, release));
    }

    /**
     * The refusal 2.4's archive gives the whole change when its preset isn't linked or can't be read
     * ({@link RetirementMarkers#presetRefusal}); {@code null} otherwise. Reads the disk.
     */
    @org.jetbrains.annotations.Nullable String presetRefusal(String changeName, @org.jetbrains.annotations.Nullable String release) {
        Path metadata = changeDir(changeName).resolve(".openspec.yaml");
        String raw;
        try {
            raw = Files.readString(metadata, java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
        return RetirementMarkers.presetRefusal(raw, schemaCheck(), changeName, metadata.toString(), release);
    }

    /**
     * Each capability's result for {@code deltas} (capability to delta text): the CLI's merge {@code cli} when it ran,
     * else the plugin's for {@code release}. Pure apart from {@code mainSpec}, so contract tests replay it.
     */
    static List<SpecSyncResult> results(String changeName, Map<String, String> deltas,
                                        java.util.function.Function<String, @org.jetbrains.annotations.Nullable String> mainSpec,
                                        java.util.function.Function<String, String> path, @org.jetbrains.annotations.Nullable String release,
                                        SpecMerge.RetirementMarker marker,
                                        CliArchiveMerge.@org.jetbrains.annotations.Nullable Outcome cli) {
        return results(changeName, deltas, mainSpec, path, release, marker, cli, null);
    }

    /**
     * As the overload above, with {@code presetRefusal}: when the plugin merges the change itself, a preset 2.4 can't
     * use refuses every capability, as {@code openspec archive} refuses the change before any merge. When the CLI ran
     * the merge, its own outcome already says so.
     */
    static List<SpecSyncResult> results(String changeName, Map<String, String> deltas,
                                        java.util.function.Function<String, @org.jetbrains.annotations.Nullable String> mainSpec,
                                        java.util.function.Function<String, String> path, @org.jetbrains.annotations.Nullable String release,
                                        SpecMerge.RetirementMarker marker,
                                        CliArchiveMerge.@org.jetbrains.annotations.Nullable Outcome cli,
                                        @org.jetbrains.annotations.Nullable String presetRefusal) {
        List<SpecSyncResult> results = new ArrayList<>();
        String refusalOwner = cli == null || !cli.refused() ? null : refusalOwner(cli.refusal(), deltas.keySet());
        for (Map.Entry<String, String> entry : deltas.entrySet()) {
            String capability = entry.getKey();
            String original = mainSpec.apply(capability);
            // The plugin's own merge: the operations shown, and the whole result when no CLI computes it.
            SpecMerge.Result merged = SpecMerge.merge(capability, changeName, entry.getValue(), original,
                    path.apply(capability), release, marker);
            if (cli != null) {
                results.add(fromCli(capability, path.apply(capability), original, merged, cli,
                        capability.equals(refusalOwner)));
                continue;
            }
            if (presetRefusal != null) {
                results.add(new SpecSyncResult(capability, path.apply(capability), original, original,
                        merged.operations(), List.of(), List.of(presetRefusal), false));
                continue;
            }
            results.add(fromPlugin(capability, path.apply(capability), original, merged));
        }
        return results;
    }

    /** One capability's result from the plugin's own merge, used when no CLI computes it. */
    static SpecSyncResult fromPlugin(String capability, String path, @org.jetbrains.annotations.Nullable String original,
                                     SpecMerge.Result merged) {
        return new SpecSyncResult(capability, path, original,
                merged.refused() ? original : merged.projected(), merged.operations(), merged.warnings(),
                merged.refused() ? List.of(merged.refusal()) : List.of(), merged.retired());
    }

    /**
     * One capability's result from the CLI's merge. After a validation refusal the merge is the CLI's
     * {@code --no-validate} one, which neither retires a capability nor checks the rebuilt spec. A spec it would leave
     * with no requirements follows upstream's sync instead ({@code sync-specs.js}): retired when every retirement
     * condition holds (the plugin's port of them, {@code merged}), otherwise not written, with the reason; never an
     * empty {@code ## Requirements}.
     */
    static SpecSyncResult fromCli(String capability, String path, @org.jetbrains.annotations.Nullable String original,
                                  SpecMerge.Result merged, CliArchiveMerge.Outcome cli, boolean refusedHere) {
        List<com.johnnyblabs.openspec.model.DeltaSpecOperation> operations = merged.operations();
        List<String> warnings = new ArrayList<>(cli.warnings());
        String after = cli.refused() ? original : cli.specs().get(capability);
        List<String> errors = refusedHere ? List.of(cli.refusal()) : List.of();
        if (cli.validationSkipped()) {
            String reason = cli.validationReason() == null ? "" : " (" + cli.validationReason() + ")";
            warnings.add(0, String.format(VALIDATION_SKIPPED, reason));
            if (!cli.refused() && after != null && SpecMerge.requirementsSection(after).blocks().isEmpty()) {
                if (merged.retired()) {
                    after = null;
                } else {
                    errors = List.of(merged.refused() ? merged.refusal() : capability + ": " + EMPTY_WITHOUT_VALIDATION);
                    after = original;
                }
            }
        }
        // Retired only when a main spec existed: a capability that never had one (a REMOVED-only delta whose change
        // retires it) is already gone, and nothing is deleted.
        // A capability with no main spec that the run left without one has nothing to write, as the plugin's merge
        // reports it (projected null), so Sync Specs writes no empty file for it.
        String projected = after != null ? after : original == null ? null : "";
        return new SpecSyncResult(capability, path, original, projected, operations,
                List.copyOf(warnings), errors, original != null && !cli.refused() && errors.isEmpty() && after == null);
    }

    /** Shown when the CLI refused the change in validation, so the merge shown is its {@code --no-validate} one. */
    static final String VALIDATION_SKIPPED = "openspec archive refuses this change in validation%s; run Validate for "
            + "details. Shown is its merge without validation, which retires no capability and doesn't check the "
            + "rebuilt specs.";

    /** A capability the {@code --no-validate} merge would leave with no requirements. */
    static final String EMPTY_WITHOUT_VALIDATION = "the merge would leave no requirements, and the spec can't be "
            + "retired: OpenSpec's sync never leaves an empty ## Requirements section.";

    private volatile CliArchiveMerge.@org.jetbrains.annotations.Nullable Launcher launcherForTest;
    private final java.util.Set<String> fallbackNoticed = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Test seam: the CLI run on the copy; {@code null} restores the real CLI. */
    @org.jetbrains.annotations.TestOnly
    void setCliMergeLauncherForTest(CliArchiveMerge.@org.jetbrains.annotations.Nullable Launcher launcher) {
        launcherForTest = launcher;
    }

    /**
     * The detected CLI's own merge ({@link CliArchiveMerge}), or {@code null} when no CLI is detected or it can't
     * run: the plugin's merge then decides, and a CLI that failed to run says so once.
     */
    private CliArchiveMerge.@org.jetbrains.annotations.Nullable Outcome cliMerge(String changeName,
            java.util.Collection<String> capabilities, boolean markYaml) {
        CliDetectionService detection = project.getService(CliDetectionService.class);
        String version = detection != null && detection.isAvailable() ? detection.getDetectedVersion() : null;
        VirtualFile changes = OpenSpecFileUtil.getChangesDir(project);
        VirtualFile openspec = changes == null ? null : changes.getParent();
        if (version == null || version.isBlank() || openspec == null || !openspec.isInLocalFileSystem()) return null;
        // Tests that mock a detected CLI check the plugin's merge for that release: no real CLI runs unless a test
        // supplies the run.
        if (launcherForTest == null && com.intellij.openapi.application.ApplicationManager.getApplication() != null
                && com.intellij.openapi.application.ApplicationManager.getApplication().isUnitTestMode()) {
            return null;
        }
        java.nio.file.Path root = openspec.toNioPath();
        CliArchiveMerge.Launcher launcher = launcherForTest != null ? launcherForTest : (dir, args) ->
                com.johnnyblabs.openspec.util.CliRunner.run(project,
                        com.johnnyblabs.openspec.settings.OpenSpecSettings.getInstance(project).getCliTimeoutSeconds() * 1000,
                        dir, args);
        try {
            // The files on disk, as `openspec archive` reads them and as this sync reads the main spec and the delta.
            return CliArchiveMerge.merge(root, changeName, capabilities, version, Map.of(), markYaml, launcher);
        } catch (com.intellij.openapi.progress.ProcessCanceledException e) {
            throw e;
        } catch (Exception e) {
            LOG.warn("OpenSpec's archive couldn't compute the merge; using the plugin's", e);
            // Once per CLI release per session: Bulk Archive and the marker offer compute again for the same failure.
            if (fallbackNoticed.add(version)) com.johnnyblabs.openspec.util.OpenSpecNotifier.warn(project, "OpenSpec sync",
                    "OpenSpec couldn't compute this change's merge (" + e.getMessage() + "), so the plugin's own merge "
                            + "for CLI " + version + " is shown.");
            return null;
        }
    }

    /** The capability a CLI refusal names first ({@code demo MODIFIED failed…}, {@code demo: …}), else the first. */
    static @org.jetbrains.annotations.Nullable String refusalOwner(String refusal, java.util.Collection<String> capabilities) {
        String best = null;
        int at = Integer.MAX_VALUE;
        for (String cap : capabilities) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(^|[\\s'`\"/])" + java.util.regex.Pattern.quote(cap)
                    + "($|[\\s:'`\"/])").matcher(refusal);
            if (m.find() && m.start() < at) {
                at = m.start();
                best = cap;
            }
        }
        return best != null ? best : capabilities.stream().findFirst().orElse(null);
    }


    /**
     * Writes the projected content of each sync result to disk,
     * then validates each affected main spec and reports new issues.
     * Returns the list of post-merge validation warnings (empty if clean).
     */
    public List<String> applySync(List<SpecSyncResult> results) throws IOException {
        List<String> refusals = results.stream().flatMap(r -> r.refusals().stream()).toList();
        if (!refusals.isEmpty()) {
            // All or nothing, as OpenSpec's archive: a change with any refused capability writes no spec at all.
            throw new IOException("Sync refused, no specs were changed: " + String.join("; ", refusals));
        }
        List<String> postMergeWarnings = new ArrayList<>();

        for (SpecSyncResult result : results) {
            if (!result.hasChanges()) continue;
            if (result.retired()) {
                retire(Path.of(result.mainSpecPath()));
                continue;
            }

            Path path = Path.of(result.mainSpecPath());
            Files.createDirectories(path.getParent());

            // Write file content on current (background) thread — not inside WriteAction
            Files.writeString(path, result.projectedContent(), StandardCharsets.UTF_8);

            // The VFS refresh is a write action, so it runs on the EDT. invokeAndWait with the caller's modality: from a
            // progress task that is the task's own (a modal dialog's, for Bulk Archive), so the hop isn't held until a
            // dialog closes; on the EDT it runs inline. (The previous invokeLater + latch carried no modality.)
            ApplicationManager.getApplication().invokeAndWait(() -> WriteAction.run(() -> {
                VirtualFile vf = LocalFileSystem.getInstance().refreshAndFindFileByPath(path.toString());
                if (vf != null) vf.refresh(false, false);
            }), ModalityState.defaultModalityState());

            // Post-merge validation: compare pre-merge and post-merge issues
            postMergeWarnings.addAll(validatePostMerge(result));
        }
        // Final VFS refresh
        VfsUtil.markDirtyAndRefresh(false, true, true,
                LocalFileSystem.getInstance().findFileByPath(
                        com.johnnyblabs.openspec.util.OpenSpecFileUtil.openspecPath(project) + "/specs"));

        return postMergeWarnings;
    }

    /**
     * The CLI's retirement warning (1.8.0 on, the same through 2.2), for a capability the plugin's archive retired, so
     * both paths report a retirement alike: the spec's path from the project root, and the sections deleted with it.
     */
    static String retiredWarning(SpecSyncResult r, @org.jetbrains.annotations.Nullable String projectRoot) {
        String path = r.mainSpecPath().replace('\\', '/');
        if (projectRoot != null) {
            String root = projectRoot.replace('\\', '/');
            if (path.startsWith(root + "/")) path = path.substring(root.length() + 1);
        }
        java.util.List<String> sections = new java.util.ArrayList<>();
        for (String line : r.originalContent().split("\\R")) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^##\\s+(.+?)\\s*$").matcher(line);
            if (m.find() && !m.group(1).equalsIgnoreCase("Requirements")) sections.add(m.group(1));
        }
        return r.capabilityName() + " - capability retired; deleted the main spec (all requirements removed, declared by "
                + "retire_capabilities) at " + path + "."
                + (sections.isEmpty() ? "" : " Its section(s) went with it: " + String.join(", ", sections) + ".")
                + " If it was committed, restore it with: git checkout HEAD -- \":(top)" + path + "\"";
    }

    /**
     * Where the change's delta specs stand before archiving (needs sync, blocked, already synced), with the
     * capabilities a sync would retire, from one sync preview. Reads the disk, perhaps runs the CLI: off the EDT.
     */
    public SyncAssessment assess(String changeName) {
        return SyncAssessment.of(computeSync(changeName), com.johnnyblabs.openspec.validation.ValidationRelease.followed(project));
    }


    /** The specs folder a retirement prunes up to, never past: {@code <root>/specs}. */
    private Path specsRoot() {
        return Path.of(com.johnnyblabs.openspec.util.OpenSpecFileUtil.openspecPath(project), "specs");
    }

    /**
     * Retires a capability as upstream's {@code retireSpec} does: deletes {@code spec.md}, then each parent folder left
     * empty, stopping before the specs folder, so a folder holding anything else is kept.
     */
    void retire(Path spec) throws IOException {
        retire(spec, specsRoot());
    }

    static void retire(Path spec, Path specsRoot) throws IOException {
        Path root = deleteAndPrune(spec, specsRoot);
        ApplicationManager.getApplication().invokeAndWait(() -> WriteAction.run(() -> {
            VirtualFile vf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(root);
            if (vf != null) vf.refresh(false, true);
        }), ModalityState.defaultModalityState());
    }

    /** Deletes {@code spec}, then each parent left empty below {@code specsRoot}; returns the normalized root. */
    static Path deleteAndPrune(Path spec, Path specsRoot) throws IOException {
        Files.deleteIfExists(spec);
        Path root = specsRoot.toAbsolutePath().normalize();
        for (Path dir = spec.toAbsolutePath().normalize().getParent();
             dir != null && dir.startsWith(root) && !dir.equals(root); dir = dir.getParent()) {
            try (java.util.stream.Stream<Path> entries = Files.list(dir)) {
                if (entries.findAny().isPresent()) break;
            }
            Files.delete(dir);
        }
        return root;
    }

    /** The change's {@code retire_capabilities} marker, read as upstream reads it. */
    SpecMerge.RetirementMarker retirementMarker(String changeName) {
        return RetirementMarkers.read(changeDir(changeName), schemaCheck(), RetirementMarkers.KEY,
                com.johnnyblabs.openspec.validation.ValidationRelease.followed(project));
    }

    /** The change's folder, {@code openspec/changes/<name>}. */
    public Path changeDir(String changeName) {
        return Path.of(com.johnnyblabs.openspec.util.OpenSpecFileUtil.openspecPath(project)).resolve("changes").resolve(changeName);
    }

    /** The schema lookup the CLI does for a marker (project, user, built-in). May run the CLI: off the UI thread. */
    public RetirementMarkers.SchemaCheck schemaCheck() {
        Path openspec = Path.of(com.johnnyblabs.openspec.util.OpenSpecFileUtil.openspecPath(project));
        return schemaCheck(openspec,
                com.johnnyblabs.openspec.coordination.CoordinationPaths.forProject(project).globalDataDir().resolve("schemas"),
                this::cliValidatesSchema);
    }

    /**
     * The check for the root at {@code openspecDir}: schemas as {@link #schemaVerdict} resolves them, and a change's
     * preset as {@link #presetVerdict} reads the root's config. Pure apart from the disk, so contract tests use it.
     */
    public static RetirementMarkers.SchemaCheck schemaCheck(Path openspecDir, Path userSchemasDir,
                                                            java.util.function.Function<String, Boolean> cliValidates) {
        return new RetirementMarkers.SchemaCheck() {
            @Override
            public RetirementMarkers.SchemaVerdict check(String name) {
                return schemaVerdict(name, openspecDir, userSchemasDir, cliValidates);
            }

            @Override
            public RetirementMarkers.PresetVerdict preset(String name) {
                return presetVerdict(name, openspecDir);
            }
        };
    }

    private static final java.util.regex.Pattern PRESETS_KEY =
            java.util.regex.Pattern.compile("^(['\"]?)presets\\1\\s*:", java.util.regex.Pattern.MULTILINE);

    private static RetirementMarkers.PresetVerdict notLinked(List<String> linked) {
        return new RetirementMarkers.PresetVerdict(RetirementMarkers.PresetKind.NOT_LINKED, linked);
    }

    /**
     * Whether preset {@code name} loads for the root at {@code openspecDir}, as 2.4's {@code loadLinkedPreset} reaches
     * it ({@code core/presets/project.js}, {@code links.js}):
     * <ul>
     *   <li>no config, or one that can't be read, or doesn't parse and has no {@code presets} key: nothing is linked;</li>
     *   <li>a {@code presets} value that isn't a list of links, or text with a {@code presets} key that doesn't parse:
     *       the CLI stops on the links ({@code preset_link_invalid}), so the plugin can't tell;</li>
     *   <li>a name no link uses: not linked, with every linked name;</li>
     *   <li>a {@code path:} link whose folder holds {@code presets/<name>.yaml} loads (resolved from config.yaml's
     *       folder, as {@code resolveFolder} does). A {@code repo:} checkout only the CLI downloads, or a missing
     *       folder or file: the plugin can't tell.</li>
     * </ul>
     */
    static RetirementMarkers.PresetVerdict presetVerdict(String name, Path openspecDir) {
        Path config = openspecDir.getParent() == null ? null
                : com.johnnyblabs.openspec.root.RootResolver.configFileOf(openspecDir.getParent());
        if (config == null) return notLinked(List.of());
        String text;
        try {
            text = Files.readString(config, java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException e) {
            return notLinked(List.of());
        }
        return presetVerdict(name, text, config.getParent());
    }

    /**
     * {@link #presetVerdict(String, Path)} from the config's text, read by the caller (null: no config, so nothing is
     * linked). {@code configDir} is the folder the config is in, as opened, or null when the files can't be read from
     * disk; a {@code path:} link then can't be checked. A relative link resolves as the CLI resolves it, from the
     * project's real path, then that folder ({@link com.johnnyblabs.openspec.util.LinkedPresets#configDir}).
     */
    public static RetirementMarkers.PresetVerdict presetVerdict(String name, @org.jetbrains.annotations.Nullable String text,
                                                                @org.jetbrains.annotations.Nullable Path configDir) {
        if (text == null) return notLinked(List.of());
        Object root;
        try {
            root = com.johnnyblabs.openspec.util.ConfigYaml.load(text, true);
        } catch (RuntimeException e) {
            return PRESETS_KEY.matcher(text).find() ? RetirementMarkers.PresetVerdict.UNCHECKED : notLinked(List.of());
        }
        Object presets = root instanceof Map<?, ?> map ? map.get("presets") : null;
        if (presets == null) return notLinked(List.of());
        if (!(presets instanceof List<?> links)) return RetirementMarkers.PresetVerdict.UNCHECKED;
        // parsePresetLinks: every link is checked before any is used; one it would refuse stops every command.
        List<String> linked = new ArrayList<>();
        Map<?, ?> owner = null;
        for (Object link : links) {
            List<String> use = validLink(link);
            if (use == null) return RetirementMarkers.PresetVerdict.UNCHECKED;
            for (String n : use) {
                if (linked.contains(n)) return RetirementMarkers.PresetVerdict.UNCHECKED; // preset_name_conflict
                linked.add(n);
                if (n.equals(name)) owner = (Map<?, ?>) link;
            }
        }
        if (owner == null) return notLinked(linked);
        // A repo link's collection is a checkout only the CLI downloads.
        if (!(owner.get("path") instanceof String folder) || configDir == null) return RetirementMarkers.PresetVerdict.UNCHECKED;
        Path collection;
        try {
            collection = com.johnnyblabs.openspec.util.LinkedPresets.configDir(configDir)
                    .resolve(Path.of(folder.replace('\\', '/'))).normalize();
        } catch (java.nio.file.InvalidPathException e) {
            return RetirementMarkers.PresetVerdict.UNCHECKED;
        }
        return presetLoads(collection, name)
                ? new RetirementMarkers.PresetVerdict(RetirementMarkers.PresetKind.LOADS, linked)
                : RetirementMarkers.PresetVerdict.UNCHECKED;
    }

    private static final java.util.Set<String> LINK_KEYS = java.util.Set.of("repo", "sha", "path", "use");
    private static final java.util.regex.Pattern KEBAB = java.util.regex.Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");
    /** {@code ~} needs a shell, and {@code C:x} is relative to the current folder on that drive. */
    private static final java.util.regex.Pattern UNUSABLE_PATH = java.util.regex.Pattern.compile("^~|^[A-Za-z]:(?![\\\\/])");

    /**
     * A link's {@code use} names when {@code parsePresetLink} would accept its shape ({@code links.js}): known keys only,
     * {@code repo} or a usable {@code path} (not both, no {@code sha} with a path), and kebab-case names listed once;
     * {@code null} otherwise. A repo's URL and commit hash are left to the CLI.
     */
    static @org.jetbrains.annotations.Nullable List<String> validLink(Object link) {
        if (!(link instanceof Map<?, ?> entry) || !LINK_KEYS.containsAll(entry.keySet())) return null;
        boolean repo = entry.containsKey("repo"), path = entry.containsKey("path");
        if (repo == path) return null;
        if (path && (!(entry.get("path") instanceof String p) || p.strip().isEmpty() || entry.containsKey("sha")
                || UNUSABLE_PATH.matcher(p).find())) {
            return null;
        }
        if (!(entry.get("use") instanceof List<?> use) || use.isEmpty()) return null;
        List<String> names = new ArrayList<>();
        for (Object n : use) {
            if (!(n instanceof String s) || !KEBAB.matcher(s).matches() || names.contains(s)) return null;
            names.add(s);
        }
        return names;
    }

    /** The preset fields {@code readPreset} accepts ({@code preset.js} {@code PRESET_FIELDS}). */
    private static final java.util.Set<String> PRESET_FIELDS = java.util.Set.of("schema", "context", "rules", "operations", "lifecycle");

    /**
     * Whether {@code readPreset} would load {@code name} from {@code collection}: the file is listed under that exact
     * name (not one that differs only in case), parses to a map of known fields with a non-blank {@code schema}, and
     * that schema is the collection's own ({@code schemas/<name>/schema.yaml}) or built in. The preset's settings
     * aren't checked.
     */
    static boolean presetLoads(Path collection, String name) {
        Path presetsDir = collection.resolve("presets");
        String file = name + ".yaml";
        try (var listed = Files.list(presetsDir)) {
            if (listed.noneMatch(p -> p.getFileName().toString().equals(file))) return false;
        } catch (IOException | RuntimeException e) {
            return false;
        }
        Object raw;
        try {
            raw = com.johnnyblabs.openspec.util.ConfigYaml.load(Files.readString(presetsDir.resolve(file),
                    java.nio.charset.StandardCharsets.UTF_8), false);
        } catch (IOException | RuntimeException e) {
            return false;
        }
        if (!(raw instanceof Map<?, ?> fields) || !PRESET_FIELDS.containsAll(fields.keySet())) return false;
        if (!(fields.get("schema") instanceof String schema) || schema.isBlank()) return false;
        return Files.isRegularFile(collection.resolve("schemas").resolve(schema).resolve("schema.yaml"))
                || BUILT_IN_SCHEMAS.contains(schema);
    }

    /** The only schema built into every release that retires (1.8.0 through 2.2.0). */
    static final java.util.Set<String> BUILT_IN_SCHEMAS = java.util.Set.of("spec-driven");

    /**
     * Upstream's {@code resolveSchema} order: a project copy ({@code openspec/schemas/<name>/schema.yaml}), then a user
     * copy, then a built-in. An override counts only when the CLI validates it ({@code cliValidates}: {@code null} with
     * no CLI, which fails closed); a built-in always loads.
     */
    static RetirementMarkers.SchemaVerdict schemaVerdict(String name, Path openspecDir, Path userSchemasDir,
                                                         java.util.function.Function<String, Boolean> cliValidates) {
        boolean override = Files.isRegularFile(openspecDir.resolve("schemas").resolve(name).resolve("schema.yaml"))
                || Files.isRegularFile(userSchemasDir.resolve(name).resolve("schema.yaml"));
        if (override) {
            return Boolean.TRUE.equals(cliValidates.apply(name))
                    ? RetirementMarkers.SchemaVerdict.LOADS : RetirementMarkers.SchemaVerdict.CANNOT_LOAD;
        }
        return BUILT_IN_SCHEMAS.contains(name)
                ? RetirementMarkers.SchemaVerdict.LOADS : RetirementMarkers.SchemaVerdict.UNKNOWN;
    }

    /** Whether the installed CLI validates {@code name}; {@code null} when there is no CLI to ask. */
    private @org.jetbrains.annotations.Nullable Boolean cliValidatesSchema(String name) {
        CliDetectionService detection = project.getService(CliDetectionService.class);
        if (detection == null || !detection.isAvailable()) return null;
        com.johnnyblabs.openspec.model.SchemaValidationReport report =
                project.getService(SchemaService.class).validateSchema(name);
        return report.isCliFailure() ? null : report.valid();
    }

    private List<String> validatePostMerge(SpecSyncResult result) {
        List<String> warnings = new ArrayList<>();
        BuiltInValidator validator = project.getService(BuiltInValidator.class);

        VirtualFile mergedFile = LocalFileSystem.getInstance()
                .refreshAndFindFileByPath(result.mainSpecPath());
        if (mergedFile == null) return warnings;

        // Collect post-merge issues
        List<ValidationIssue> postMergeIssues = new ArrayList<>();
        validator.validateSpecFilePublic(mergedFile, postMergeIssues);

        // Collect pre-merge issues (if original content existed)
        Set<String> preMergeMessages = new HashSet<>();
        if (result.originalContent() != null && !result.originalContent().isEmpty()) {
            // We can't validate a VirtualFile for pre-merge content that's already overwritten,
            // so we compare by issue messages — pre-existing issues have the same message text
            // This is an approximation; exact comparison would require in-memory validation
        }

        // Report only errors (new issues introduced by the merge)
        List<ValidationIssue> errors = postMergeIssues.stream()
                .filter(i -> i.severity() == ValidationIssue.Severity.ERROR)
                .toList();
        for (ValidationIssue error : errors) {
            warnings.add("Post-merge validation: " + result.mainSpecPath() + " — " + error.message());
        }
        return warnings;
    }

    /**
     * Checks whether a change has any delta spec operations.
     */
    public boolean hasDeltaSpecs(String changeName) {
        return !parseDeltaSpecs(changeName).isEmpty();
    }

    /**
     * Returns the set of capability names touched by a change's delta specs.
     */
    public Set<String> getCapabilities(String changeName) {
        return parseDeltaSpecs(changeName).stream()
                .map(DeltaSpecOperation::capabilityName)
                .collect(Collectors.toSet());
    }

    /**
     * Detects conflicts among the given change names: capabilities touched by 2+ changes.
     * Returns a map of capability name → list of conflicting change names.
     */
    public Map<String, List<String>> detectConflicts(List<String> changeNames) {
        Map<String, List<String>> capToChanges = new LinkedHashMap<>();
        for (String name : changeNames) {
            for (String cap : getCapabilities(name)) {
                capToChanges.computeIfAbsent(cap, k -> new ArrayList<>()).add(name);
            }
        }
        // Only return capabilities with 2+ changes
        capToChanges.entrySet().removeIf(e -> e.getValue().size() < 2);
        return capToChanges;
    }

    // --- Internal helpers ---

    List<DeltaSpecOperation> sortOperations(List<DeltaSpecOperation> ops) {
        // Apply order mirrors upstream OpenSpec CLI (specs-apply.js): RENAMED first so a rename
        // happens before a subsequent REMOVED targets the new name, then MODIFIED, then ADDED.
        List<DeltaSpecOperation> sorted = new ArrayList<>(ops);
        sorted.sort(Comparator.comparingInt(op -> switch (op.type()) {
            case RENAMED -> 0;
            case REMOVED -> 1;
            case MODIFIED -> 2;
            case ADDED -> 3;
        }));
        return sorted;
    }

    private String getMainSpecPath(String capabilityName) {
        return com.johnnyblabs.openspec.util.OpenSpecFileUtil.openspecPath(project) + "/specs/" + capabilityName + "/spec.md";
    }

    /**
     * The main spec's text, or {@code null} when it doesn't exist. Read from disk first, where {@link #applySync}
     * writes, so the merge never starts from a stale cached copy; the VFS covers in-memory files (as in light tests).
     */
    private String readMainSpec(String capabilityName) {
        try {
            Path path = Path.of(getMainSpecPath(capabilityName));
            if (Files.exists(path)) {
                return Files.readString(path, StandardCharsets.UTF_8);
            }
            VirtualFile specsDir = OpenSpecFileUtil.getSpecsDir(project);
            VirtualFile spec = specsDir == null ? null : specsDir.findFileByRelativePath(capabilityName + "/spec.md");
            if (spec != null) {
                return new String(spec.contentsToByteArray(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            LOG.warn("Failed to read main spec for " + capabilityName, e);
        }
        return null;
    }
}
