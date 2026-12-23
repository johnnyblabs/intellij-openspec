package com.johnnyblabs.openspec.services;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.ThrowableComputable;
import com.intellij.openapi.vfs.VirtualFile;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.model.ChangeMetadata;
import com.johnnyblabs.openspec.model.ChangeMetadataParser;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;
import com.johnnyblabs.openspec.util.OpenSpecNotifier;
import com.johnnyblabs.openspec.version.VersionSupport;
import com.johnnyblabs.openspec.settings.OpenSpecSettings;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Service(Service.Level.PROJECT)
public final class ChangeService {
    private static final Logger LOG = Logger.getInstance(ChangeService.class);

    private final Project project;

    public ChangeService(Project project) {
        this.project = project;
    }

    /**
     * The active changes as {@code openspec list} lists them (dist/core/list.js): every subfolder of the changes folder
     * except {@code archive}, a hidden one ({@code .draft}) included. The CLI's other discoveries skip hidden folders
     * ({@link #isHidden}).
     */
    public List<Change> getActiveChanges() {
        return getChangesFromDir(OpenSpecFileUtil.getChangesDir(project), false);
    }

    /**
     * The active changes Apply, Continue, Verify and Revise offer: {@link #getActiveChanges} without hidden ones.
     * {@code status --change} and {@code instructions --change}, which Apply, Continue, Verify and Revise run, refuse a
     * name that starts with a dot on every release: before 1.7.0 by the kebab-case rule, from 1.7.0 with "cannot start
     * with a dot" ({@code change-discovery/cases.json}, {@code statusDraft} and {@code applyDraft}).
     */
    public List<Change> getWorkflowChanges() {
        return getActiveChanges().stream().filter(c -> !isHidden(c.getName())).toList();
    }

    /**
     * What to say when there's no change a workflow can run on: {@code none} as given, or, when the only active changes
     * are hidden, why they aren't offered.
     */
    public static String noWorkflowChange(List<Change> active, String none) {
        List<String> hidden = active.stream().map(Change::getName).filter(ChangeService::isHidden).toList();
        if (hidden.isEmpty()) return none;
        none = none.endsWith(".") ? none.substring(0, none.length() - 1) : none;
        return hidden.size() == 1 ? none + ". " + hiddenChangeRefused(hidden.getFirst())
                : none + ". " + String.join(", ", hidden) + " are hidden: OpenSpec's status and instructions commands, which "
                + "this workflow runs, refuse a name that starts with a dot. Rename a folder to work on it.";
    }

    /** Why a workflow can't run on the hidden change {@code name}. */
    public static String hiddenChangeRefused(String name) {
        return name + " is hidden: OpenSpec's status and instructions commands, which this workflow runs, refuse a name that starts with a dot. Rename the folder to work on it.";
    }

    /**
     * Whether any active change exists: a subfolder of the changes folder other than the reserved ones, by the rule
     * {@link #getChangesFromDir} uses. Reads no metadata, so it is cheap enough for an action's update.
     */
    public boolean hasActiveChanges() {
        VirtualFile dir = OpenSpecFileUtil.getChangesDir(project);
        if (dir == null || !dir.exists()) return false;
        for (VirtualFile child : dir.getChildren()) {
            if (isChangeDir(child)) return true;
        }
        return false;
    }

    /**
     * A change folder: a subfolder of the changes (or archive) folder other than the reserved ones, and not a symbolic
     * link. Every release's {@code list}, {@code list --archived}, {@code validate --all} and {@code archive}'s chooser
     * keep only entries whose {@code Dirent.isDirectory()} is true, which a link's isn't (2.4.1 {@code dist/core/list.js:114},
     * {@code commands/workflow/shared.js:84}; 1.3.0 {@code list.js:77}). A changes folder that is itself a link is
     * still read: only its entries are tested.
     */
    private static boolean isChangeDir(VirtualFile child) {
        return child.isDirectory() && !child.is(com.intellij.openapi.vfs.VFileProperty.SYMLINK)
                && !RESERVED_DIRS.contains(child.getName());
    }

    /**
     * A folder whose name starts with {@code .}. {@code list --archived} (1.14.0+) drops a hidden archived folder, and
     * {@code validate --all}, {@code show} and completion drop hidden folders, active and archived, on every release
     * ({@code commands/workflow/shared.js} {@code getAvailableChanges}, {@code utils/item-discovery.js}). Only
     * {@code list}'s active list keeps them.
     */
    public static boolean isHidden(String folderName) {
        return folderName.startsWith(".");
    }

    /** The archived changes as {@code openspec list --archived} lists them: hidden folders dropped. */
    public List<Change> getArchivedChanges() {
        return getChangesFromDir(OpenSpecFileUtil.getArchiveDir(project), true);
    }

    /** Whether the archive holds an archived change: a folder that isn't hidden. Reads no metadata. */
    public static boolean hasArchivedChange(@org.jetbrains.annotations.Nullable VirtualFile archiveDir) {
        if (archiveDir == null || !archiveDir.exists()) return false;
        for (VirtualFile child : archiveDir.getChildren()) {
            if (isChangeDir(child) && !isHidden(child.getName())) return true;
        }
        return false;
    }

    private java.time.Clock clock = java.time.Clock.systemDefaultZone();

    /** Replaces the clock used for dated archive names; {@code null} restores the system clock. */
    @org.jetbrains.annotations.TestOnly
    public void setClockForTest(@org.jetbrains.annotations.Nullable java.time.Clock clock) {
        this.clock = clock == null ? java.time.Clock.systemDefaultZone() : clock;
    }

    /**
     * The folder name a change archives to, as the detected CLI's {@code openspec archive} names it (see
     * {@link ArchiveRules#targetName(String, java.time.Clock)}); with no CLI, as the target release does.
     */
    public String archiveTargetName(String changeName) {
        return ArchiveRules.of(detectedCliVersion()).targetName(changeName, clock);
    }

    /** {@code release}'s folder name for a date already in the zone that release dates by (UTC before 1.7). */
    public static String archiveTargetName(String changeName, java.time.LocalDate date, @org.jetbrains.annotations.Nullable String release) {
        return ArchiveRules.of(release).targetName(changeName, date);
    }

    /** The rules of the detected CLI, or the target release's with none. */
    public ArchiveRules archiveRules() {
        return ArchiveRules.of(detectedCliVersion());
    }

    private @org.jetbrains.annotations.Nullable String detectedCliVersion() {
        CliDetectionService cli = project.getService(CliDetectionService.class);
        return cli != null && cli.isAvailable() ? cli.getDetectedVersion() : null;
    }

    /** The plugin's lead when a refusal of an existing target came after the main specs were written. */
    public static String specsWrittenLead(String changeName) {
        return "The main specs were updated, but '" + changeName + "' was not archived and is still active.";
    }

    /** The plugin's next step after a refusal of an existing target (OpenSpec gives no fix for it). */
    public static final String EXISTING_TARGET_HINT = "Rename or remove the existing archive folder, then archive again.";

    /**
     * The next step when the specs were written before the refusal on a release that would re-apply them (before 1.7):
     * archiving again with sync would be refused by the merge, so the retry must skip the sync.
     */
    public static final String RETRY_WITHOUT_SYNC_HINT =
            "Rename or remove the existing archive folder, then archive again without syncing: the main specs already have this change.";

    /** The next step after a refusal of an existing target, given whether specs were written before it. */
    static String existingTargetHint(ArchiveRules rules, boolean specsWritten) {
        return specsWritten && rules.reappliesWrittenDeltas() ? RETRY_WITHOUT_SYNC_HINT : EXISTING_TARGET_HINT;
    }

    /** OpenSpec's refusal code for an archive folder that already exists. */
    public static final String TARGET_EXISTS_CODE = "archive_target_exists";

    /** OpenSpec's refusal when the archive folder already exists. */
    public static String archiveExistsMessage(String target) {
        return "Archive '" + target + "' already exists.";
    }

    /** OpenSpec's refusal when the change's archive folder already exists, or {@code null} when it can archive. */
    public @org.jetbrains.annotations.Nullable String archiveConflict(String changeName) {
        String target = existingArchiveTarget(changeName, archiveRules());
        return target == null ? null : archiveExistsMessage(target);
    }

    /**
     * The archive folder {@code rules} name the change with, when it already exists (on disk or in the VFS); otherwise
     * {@code null}. The name is computed once, so the folder reported is the folder checked.
     */
    public @org.jetbrains.annotations.Nullable String existingArchiveTarget(String changeName, ArchiveRules rules) {
        VirtualFile changesDir = OpenSpecFileUtil.getChangesDir(project);
        if (changesDir == null) return null;
        String target = rules.targetName(changeName, clock);
        VirtualFile archive = changesDir.findChild("archive");
        // The disk too, not only the VFS cache: a folder the CLI or git just created may not be refreshed yet. A link
        // there counts whether or not it resolves: from 1.8.0 `archive` refuses any (`lstat`, 1.8.0 dist/core/archive.js
        // :436), and before it the rename onto one fails, so the change is never moved onto a link.
        java.nio.file.Path onDisk = changesDir.getFileSystem().getNioPath(changesDir); // null for in-memory files
        boolean exists = archive != null && archive.findChild(target) != null
                || onDisk != null && java.nio.file.Files.exists(onDisk.resolve("archive").resolve(target),
                java.nio.file.LinkOption.NOFOLLOW_LINKS);
        return exists ? target : null;
    }

    /** The first CLI version whose {@code archive --json} the plugin delegates to (1.4 has no {@code --json}). */
    public static final String CLI_ARCHIVE_FLOOR = "1.5.0";

    /** Runs the OpenSpec CLI; a seam so tests can feed captured output and check the arguments. */
    public interface ArchiveCli {
        com.johnnyblabs.openspec.util.CliRunner.CliResult run(Project project, com.johnnyblabs.openspec.util.CliArgs args)
                throws com.johnnyblabs.openspec.util.CliRunner.CliException;
    }

    private static final ArchiveCli REAL_CLI = (p, args) -> com.johnnyblabs.openspec.util.CliRunner.run(p, 120_000, args);

    private ArchiveCli archiveCli = REAL_CLI;

    /** The check of whether a sync would write a spec, replaced in tests; {@code null} is the real one. */
    private java.util.function.@org.jetbrains.annotations.Nullable Predicate<String> syncCheck;

    /** Replaces the check of whether a sync would write a spec; {@code null} restores the real one. */
    @org.jetbrains.annotations.TestOnly
    public void setSyncCheckForTest(@org.jetbrains.annotations.Nullable java.util.function.Predicate<String> check) {
        this.syncCheck = check;
    }

    private boolean realSyncCheck(String changeName) {
        SpecSyncService sync = project.getService(SpecSyncService.class);
        return sync != null && sync.computeSync(changeName).stream()
                .anyMatch(com.johnnyblabs.openspec.model.SpecSyncResult::hasChanges);
    }

    /** Replaces the CLI runner; {@code null} restores the real one. */
    @org.jetbrains.annotations.TestOnly
    public void setArchiveCliForTest(@org.jetbrains.annotations.Nullable ArchiveCli cli) {
        this.archiveCli = cli == null ? REAL_CLI : cli;
    }

    /**
     * Archives a change. With OpenSpec CLI 1.5 or later this runs {@code openspec archive <name> --yes --json}, adding
     * {@code --skip-specs} when {@code syncSpecs} is false, so the user's CLI applies its own validation and rules.
     * Otherwise the plugin archives the change itself: spec sync first when asked, then the dated move.
     * Must be called off the UI thread (it may run a CLI process). Throws {@link ArchiveRefusedException} with
     * OpenSpec's reason when the archive is refused; the change then stays active.
     */
    public ArchiveJson.Outcome archiveChange(Change change, boolean syncSpecs) throws IOException {
        if (ApplicationManager.getApplication().isDispatchThread()) {
            throw new IllegalStateException("archiveChange must not run on the UI thread: it may run the OpenSpec CLI");
        }
        String version = detectedCliVersion();
        if (version != null && com.johnnyblabs.openspec.util.CliVersion.atLeast(version, CLI_ARCHIVE_FLOOR)) {
            return archiveWithCli(change, syncSpecs, ArchiveRules.of(version));
        }
        return archiveItself(change, syncSpecs, ArchiveRules.of(version));
    }

    /**
     * Whether syncing {@code changeName} now would write any main spec, as the CLI's own sync would. Only the wording
     * of a later refusal depends on it, so a sync check that fails says no, and the CLI still runs and decides.
     */
    private boolean syncWouldWrite(String changeName) {
        try {
            return syncCheck != null ? syncCheck.test(changeName) : realSyncCheck(changeName);
        } catch (com.intellij.openapi.progress.ProcessCanceledException e) {
            throw e;
        } catch (RuntimeException e) {
            com.intellij.openapi.diagnostic.Logger.getInstance(ChangeService.class)
                    .warn("Could not tell whether archiving " + changeName + " would write specs", e);
            return false;
        }
    }

    private ArchiveJson.Outcome archiveWithCli(Change change, boolean syncSpecs, ArchiveRules rules) throws IOException {
        // Through 1.7 the CLI writes the main specs before it refuses an existing target, and its --json refusal doesn't
        // say so. Whether it will write is decided before it runs: afterwards the deltas are already in the main specs.
        boolean writesBeforeRefusing = syncSpecs && !rules.checksTargetFirst() && syncWouldWrite(change.getName());
        com.johnnyblabs.openspec.util.CliArgs args = com.johnnyblabs.openspec.util.CliCommands.archive(change.getName(), syncSpecs);
        com.johnnyblabs.openspec.util.CliRunner.CliResult result;
        try {
            result = archiveCli.run(project, args);
        } catch (com.johnnyblabs.openspec.util.CliRunner.CliException e) {
            throw new IOException("Could not run openspec archive: " + e.getMessage(), e);
        }
        try {
            return ArchiveJson.parse(result.stdout(), result.stderr(), result.exitCode());
        } catch (ArchiveRefusedException refused) {
            if (!TARGET_EXISTS_CODE.equals(refused.code())) throw refused;
            throw refused.withPluginText(writesBeforeRefusing ? specsWrittenLead(change.getName()) : null,
                    existingTargetHint(rules, writesBeforeRefusing));
        } finally {
            // Whatever the CLI did on disk (a move, spec edits, or nothing), the tree and editors must see it.
            VirtualFile root = OpenSpecFileUtil.getOpenSpecRoot(project);
            if (root != null) {
                com.intellij.openapi.vfs.VfsUtil.markDirtyAndRefresh(false, true, true, root);
            }
        }
    }

    /**
     * The plugin's own archive (no CLI, or one older than 1.5), in the release's order. From 1.8, and with no CLI, an
     * existing target is refused before anything is written; through 1.7 (here, CLI 1.3 and 1.4) the specs are synced
     * first, as those releases do, and the refusal then says so. Sync is all-or-nothing, as {@code openspec archive}.
     */
    private ArchiveJson.Outcome archiveItself(Change change, boolean syncSpecs, ArchiveRules rules) throws IOException {
        VirtualFile changesDir = OpenSpecFileUtil.getChangesDir(project);
        if (changesDir == null) throw new IOException("Changes directory not found");
        VirtualFile changeDir = changesDir.findChild(change.getName());
        if (changeDir == null) throw new IOException("Change directory not found: " + change.getName());

        if (rules.checksTargetFirst()) {
            String conflict = archiveConflict(change.getName());
            if (conflict != null) {
                throw new ArchiveRefusedException(conflict, null, TARGET_EXISTS_CODE).withPluginText(null, EXISTING_TARGET_HINT);
            }
        }

        boolean specsUpdated = false;
        List<String> warnings = new ArrayList<>();
        if (syncSpecs) {
            SpecSyncService sync = project.getService(SpecSyncService.class);
            List<com.johnnyblabs.openspec.model.SpecSyncResult> results = sync.computeSync(change.getName());
            for (com.johnnyblabs.openspec.model.SpecSyncResult r : results) {
                if (r.refused()) throw new ArchiveRefusedException(r.refusals().get(0), null);
                warnings.addAll(r.warnings());
                if (r.retired()) warnings.add(SpecSyncService.retiredWarning(r, project.getBasePath()));
            }
            if (results.stream().anyMatch(com.johnnyblabs.openspec.model.SpecSyncResult::hasChanges)) {
                sync.applySync(results);
                specsUpdated = true;
            }
        }

        if (!rules.checksTargetFirst()) {
            String conflict = archiveConflict(change.getName());
            if (conflict != null) {
                throw new ArchiveRefusedException(conflict, null, TARGET_EXISTS_CODE)
                        .withPluginText(specsUpdated ? specsWrittenLead(change.getName()) : null,
                                existingTargetHint(rules, specsUpdated));
            }
        }

        String target = archiveTargetName(change.getName());
        IOException[] failure = new IOException[1];
        // The move is a write action, so it runs on the UI thread, carrying the caller's modality (a progress task's
        // own inside a modal dialog, as for Bulk Archive), like SpecSyncService.applySync.
        ApplicationManager.getApplication().invokeAndWait(() -> {
            try {
                WriteAction.run(() -> {
                    VirtualFile archive = changesDir.findChild("archive");
                    if (archive == null) {
                        archive = changesDir.createChildDirectory(this, "archive");
                    }
                    changeDir.move(this, archive);
                    if (!target.equals(changeDir.getName())) {
                        changeDir.rename(this, target);
                    }
                });
            } catch (IOException e) {
                failure[0] = e;
            }
        }, com.intellij.openapi.application.ModalityState.defaultModalityState());
        if (failure[0] != null) throw failure[0];

        // Archived-ness is directory location (changes/archive/), not a metadata field — the invented
        // status: write is retired. (This line previously did an unguarded getMetadata().setStatus on
        // possibly-null metadata AFTER the move committed, NPE-ing into a half-succeeded archive.)
        return new ArchiveJson.Outcome(target, specsUpdated, List.copyOf(warnings));
    }

    public List<String> getMissingArtifacts(Change change) {
        String version = OpenSpecSettings.getInstance(project).getEffectiveVersion(project);
        VersionSupport vs = VersionSupport.fromString(version);
        Set<String> required = vs.getRequiredArtifacts();
        List<String> missing = new ArrayList<>();
        for (String artifact : required) {
            if (!change.getArtifactFiles().contains(artifact)) {
                missing.add(artifact);
            }
        }
        return missing;
    }

    public List<String> getDeltaSpecNames(Change change) {
        List<String> names = new ArrayList<>();
        VirtualFile changesDir = OpenSpecFileUtil.getChangesDir(project);
        if (changesDir == null) return names;
        VirtualFile changeDir = changesDir.findChild(change.getName());
        if (changeDir == null) return names;
        VirtualFile specsDir = changeDir.findChild("specs");
        if (specsDir == null) return names;
        for (VirtualFile domainDir : specsDir.getChildren()) {
            if (!domainDir.isDirectory()) continue;
            VirtualFile specFile = domainDir.findChild("spec.md");
            if (specFile != null) {
                names.add(domainDir.getName());
            }
        }
        return names;
    }

    private static final Set<String> RESERVED_DIRS = Set.of("archive");

    /**
     * Each malformed {@code .openspec.yaml} the parse-error warning was shown for, by path, with the text it was shown
     * for. The change list is read on every tool window refresh, so without this one broken file would warn each time.
     * A file is forgotten once a read of its folder finds it not malformed (it parses, can't be read, or is gone), so
     * breaking it again, or bringing it back, warns again.
     */
    private final Map<String, String> warnedMalformed = new ConcurrentHashMap<>();

    private List<Change> getChangesFromDir(VirtualFile dir, boolean dropHidden) {
        List<Change> changes = new ArrayList<>();
        if (dir == null || !dir.exists()) return changes;

        Set<String> malformedNow = new HashSet<>();
        for (VirtualFile changeDir : dir.getChildren()) {
            if (!isChangeDir(changeDir) || dropHidden && isHidden(changeDir.getName())) continue;
            Change change = new Change(changeDir.getName(), changeDir.getPath());

            VirtualFile metaFile = changeDir.findChild(".openspec.yaml");
            if (metaFile != null) {
                try {
                    // Read the .openspec.yaml text inside the appropriate threading context, then hand
                    // it to the pure, lenient parser. Unknown/newer keys are ignored (upstream strip
                    // contract); the warning is reserved for genuinely malformed YAML.
                    String content;
                    if (ApplicationManager.getApplication() == null
                            || ApplicationManager.getApplication().isDispatchThread()) {
                        try (InputStream is = metaFile.getInputStream()) {
                            content = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                        }
                    } else {
                        content = ApplicationManager.getApplication().runReadAction((ThrowableComputable<String, IOException>) () -> {
                            try (InputStream is = metaFile.getInputStream()) {
                                return new String(is.readAllBytes(), StandardCharsets.UTF_8);
                            }
                        });
                    }
                    ChangeMetadataParser.ParseResult result = ChangeMetadataParser.parse(content);
                    if (result.isMalformed()) {
                        malformedNow.add(metaFile.getPath());
                        String previous = warnedMalformed.put(metaFile.getPath(), content);
                        String problem = result.problem() != null ? result.problem() : "invalid YAML";
                        if (!content.equals(previous)) {
                            LOG.warn("Failed to parse change metadata: " + metaFile.getPath() + " — " + problem);
                            OpenSpecNotifier.notify(project, OpenSpecNotifier.GROUP_SYSTEM, "Configuration",
                                    ".openspec.yaml parse error in '" + changeDir.getName() + "': " + problem,
                                    com.intellij.notification.NotificationType.WARNING);
                        } else {
                            LOG.debug("Change metadata still malformed (already reported): " + metaFile.getPath());
                        }
                    } else {
                        change.setMetadata(result.metadata());
                    }
                } catch (Exception e) {
                    LOG.warn("Failed to read change metadata: " + metaFile.getPath(), e);
                }
            }

            for (VirtualFile child : changeDir.getChildren()) {
                if (child.isDirectory() && "specs".equals(child.getName())) {
                    continue;
                }
                if (!child.isDirectory() && !child.getName().startsWith(".")) {
                    change.getArtifactFiles().add(child.getName());
                }
            }

            changes.add(change);
        }
        // Forget this folder's files that weren't found malformed this time: fixed, unreadable, or gone.
        String prefix = dir.getPath() + "/";
        warnedMalformed.keySet().removeIf(path -> path.startsWith(prefix)
                && path.indexOf('/', prefix.length()) == path.lastIndexOf('/')
                && !malformedNow.contains(path));
        return changes;
    }
}
