package com.johnnyblabs.openspec.scaffolding;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.openapi.vfs.VirtualFile;
import com.johnnyblabs.openspec.services.AiToolDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.settings.OpenSpecSettings;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;
import com.johnnyblabs.openspec.util.OpenSpecNotifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Consumer;

@Service(Service.Level.PROJECT)
public final class ScaffoldingService {
    private static final Logger LOG = Logger.getInstance(ScaffoldingService.class);

    /** How the init's CLI command is run; a test replaces it, from any thread. */
    @FunctionalInterface
    interface InitRunner {
        CliRunner.CliResult run(Project project, com.johnnyblabs.openspec.util.CliArgs args) throws CliRunner.CliException;
    }

    private volatile InitRunner cliRunner = CliRunner::run;

    @org.jetbrains.annotations.TestOnly
    void setCliRunnerForTest(InitRunner runner) {
        cliRunner = runner;
    }

    private final Project project;

    public ScaffoldingService(Project project) {
        this.project = project;
    }

    /** The schema {@code new change} gives a change with no flag, from the root's config, on the target release. */
    private String configSchema() {
        String config = ApplicationManager.getApplication().runReadAction(
                (com.intellij.openapi.util.Computable<String>) () -> OpenSpecFileUtil.rootConfigText(project));
        return config == null ? com.johnnyblabs.openspec.util.ConfigYaml.DEFAULT_SCHEMA
                : com.johnnyblabs.openspec.util.ConfigYaml.newChangeSchema(config, null);
    }

    /**
     * Creates a change the way {@code openspec new change <name> [--schema <schema>]} does, for when the CLI isn't
     * available: the change folder with only {@code .openspec.yaml} (schema and created date), and no artifact. Every
     * artifact, the proposal first, is then generated or written. A blank {@code schema} uses the schema {@code new
     * change} would with no {@code --schema}: the root's config's ({@link
     * com.johnnyblabs.openspec.util.ConfigYaml#newChangeSchema}), else {@code spec-driven}, never the Settings default.
     * With no schema list it can't refuse an unknown name as the CLI does, but one that can't be written as {@code
     * schema: <name>} and read back the same ({@link com.johnnyblabs.openspec.util.ConfigYaml#writableSchema}: blank,
     * space-padded, {@code yes}, {@code a: b}), which names no listed schema, is refused. A name the CLI's check refuses
     * ({@link com.johnnyblabs.openspec.util.ChangeNames}, for the followed release) is refused in its words, never
     * rewritten, and so is a name a change already has. From 1.5.0 it then completes the resolved root as {@code
     * createChange} does: {@code specs/}, {@code changes/archive/}, and {@code config.yaml} as {@code schema:
     * spec-driven} (the root's default, never the change's schema) when neither {@code config.yaml} nor {@code
     * config.yml} exists. From 1.10.0 it writes {@code skip_specs: true} after {@code created:} when the change's
     * schema has no artifact that generates specs ({@link com.johnnyblabs.openspec.util.SchemaSpecsArtifact}). Every
     * check runs before the first write, and every write is one undoable command.
     */
    public VirtualFile createEmptyChange(String changeName, @Nullable String schema) throws IOException {
        // The name as given, refused as the CLI refuses it, before anything is written: never rewritten.
        String problem = com.johnnyblabs.openspec.util.ChangeNames.problem(changeName,
                com.johnnyblabs.openspec.validation.ValidationRelease.followed(project));
        if (problem != null) throw new IOException(problem);
        VirtualFile root = OpenSpecFileUtil.getOpenSpecRoot(project);
        if (root == null) throw new IOException("OpenSpec root not found");
        String followed = com.johnnyblabs.openspec.validation.ValidationRelease.followed(project);
        Prepared prepared = prepare(root, schema, followed);
        boolean completesRoot = com.johnnyblabs.openspec.validation.ValidationRelease.has(followed,
                com.johnnyblabs.openspec.validation.ValidationRelease.NEW_CHANGE_COMPLETES_ROOT);
        String effective = prepared.schema();
        if (!com.johnnyblabs.openspec.util.ConfigYaml.writableSchema(effective)) {
            throw new IOException("The schema '" + effective + "' the config names can't be a schema here: it is blank,"
                    + " has spaces around it, or would read back as something else. Fix the schema: line in the config.");
        }
        // After the name and schema checks, as createChange refuses it, and before any write. A file or dangling link at
        // the name is refused here too; the CLI refuses it with mkdir's own error.
        VirtualFile existingChanges = root.findChild("changes");
        if (existingChanges != null && existingChanges.findChild(changeName) != null) {
            throw new IOException("Change '" + changeName + "' already exists at " + existingChanges.getPath() + "/" + changeName);
        }
        // A file where a folder goes fails the CLI's mkdir too; here it fails before anything is written.
        for (VirtualFile folder : new VirtualFile[]{existingChanges, root.findChild("specs"),
                existingChanges == null ? null : existingChanges.findChild("archive")}) {
            if (folder != null && !folder.isDirectory()) {
                throw new IOException(folder.getPath() + " is a file, not a folder: OpenSpec needs a folder there.");
            }
        }
        // A user action creates it, so it's one undoable command with a name: the change first, then the root's layout.
        return com.intellij.openapi.command.WriteCommandAction.writeCommandAction(project)
                .withName("Create Change " + changeName)
                .compute(() -> {
                    VirtualFile changesDir = childDirectory(root, "changes");
                    VirtualFile changeDir = changesDir.createChildDirectory(this, changeName);
                    writeFile(changeDir, ".openspec.yaml", TemplateProvider.openspecYamlTemplate(effective,
                            prepared.skipsSpecs()));
                    if (completesRoot) {
                        childDirectory(root, "specs");
                        childDirectory(changesDir, "archive");
                        if (root.findChild("config.yaml") == null && root.findChild("config.yml") == null) {
                            writeFile(root, "config.yaml", "schema: "
                                    + com.johnnyblabs.openspec.util.ConfigYaml.DEFAULT_SCHEMA + "\n");
                        }
                    }
                    return changeDir;
                });
    }

    /** The change's schema, and whether {@code new change} would mark the change {@code skip_specs: true}. */
    private record Prepared(String schema, boolean skipsSpecs) {
    }

    /**
     * Reloads what the root and its {@code changes/} hold from the disk, so the checks see a change or config written
     * outside the IDE (the create calls would otherwise write over a file the cache doesn't know of); then resolves the
     * change's schema and, from 1.10.0, reads it for a specs artifact. Behind a short cancellable progress, off the UI
     * thread. A root outside the local file system (test fixtures) has no disk to refresh, so it runs in place.
     */
    private Prepared prepare(VirtualFile root, @Nullable String schema, String followed) throws IOException {
        java.util.function.Supplier<Prepared> read = () -> {
            if (root.isInLocalFileSystem()) {
                com.intellij.openapi.vfs.VfsUtil.markDirtyAndRefresh(false, false, true, root);
                if (!root.isValid()) return null;
                VirtualFile changes = root.findChild("changes");
                if (changes != null) com.intellij.openapi.vfs.VfsUtil.markDirtyAndRefresh(false, false, true, changes);
            }
            String effective = schema != null && !schema.isBlank() ? schema : configSchema();
            boolean skips = com.johnnyblabs.openspec.validation.ValidationRelease.has(followed,
                    com.johnnyblabs.openspec.validation.ValidationRelease.NEW_CHANGE_SKIPS_SPECS)
                    && com.johnnyblabs.openspec.util.SchemaSpecsArtifact.skipsSpecs(effective,
                    name -> projectSchema(root, name), name -> userSchema(name));
            return new Prepared(effective, skips);
        };
        if (!root.isInLocalFileSystem()) return read.get();
        com.intellij.openapi.util.Ref<Prepared> out = new com.intellij.openapi.util.Ref<>();
        boolean done = ProgressManager.getInstance().runProcessWithProgressSynchronously(() -> out.set(read.get()),
                "Reading the OpenSpec folder", true, project);
        if (!done) throw new IOException("Cancelled before anything was created.");
        // The refresh found the root gone (deleted or moved outside the IDE): nothing to create the change in.
        if (out.isNull() || !root.isValid()) throw new IOException("OpenSpec root not found");
        return out.get();
    }

    /**
     * The root's {@code schemas/<name>/schema.yaml}: from the disk for a root on it (the refresh above isn't recursive,
     * so the VFS may not know the file), else (an in-memory test root) as the VFS holds it.
     */
    private com.johnnyblabs.openspec.util.SchemaSpecsArtifact.@Nullable Found projectSchema(VirtualFile root, String name) {
        java.nio.file.Path disk = root.getFileSystem().getNioPath(root);
        if (disk != null) return schemaFile(disk.resolve("schemas").resolve(name).resolve("schema.yaml"));
        return ApplicationManager.getApplication().runReadAction(
                (com.intellij.openapi.util.Computable<com.johnnyblabs.openspec.util.SchemaSpecsArtifact.Found>) () -> {
                    VirtualFile file = root.findFileByRelativePath("schemas/" + name + "/schema.yaml");
                    if (file == null) return null;
                    if (file.isDirectory()) return new com.johnnyblabs.openspec.util.SchemaSpecsArtifact.Found(null);
                    try {
                        return new com.johnnyblabs.openspec.util.SchemaSpecsArtifact.Found(
                                com.intellij.openapi.vfs.VfsUtilCore.loadText(file));
                    } catch (IOException e) {
                        return new com.johnnyblabs.openspec.util.SchemaSpecsArtifact.Found(null);
                    }
                });
    }

    /** The user's {@code <data>/schemas/<name>/schema.yaml}, read from the disk. */
    private com.johnnyblabs.openspec.util.SchemaSpecsArtifact.@Nullable Found userSchema(String name) {
        java.nio.file.Path file;
        try {
            file = com.johnnyblabs.openspec.root.OpenSpecRootResolver.getInstance(project).dataPaths()
                    .globalDataDir().resolve("schemas").resolve(name).resolve("schema.yaml");
        } catch (ProcessCanceledException e) {
            throw e;
        } catch (RuntimeException e) {
            return null;
        }
        return schemaFile(file);
    }

    /**
     * A {@code schema.yaml} on the disk, as {@code getSchemaCandidateDir} takes it: null when nothing is there
     * ({@code existsSync}), or when it resolves outside its folder through a link ({@code assertPathWithin}), so the
     * next location is tried; else its text, or a {@link com.johnnyblabs.openspec.util.SchemaSpecsArtifact.Found} with
     * none when it can't be read.
     */
    private static com.johnnyblabs.openspec.util.SchemaSpecsArtifact.@Nullable Found schemaFile(java.nio.file.Path file) {
        try {
            if (!java.nio.file.Files.exists(file)) return null;
            try {
                if (!file.toRealPath().startsWith(file.getParent().toRealPath())) return null;
            } catch (IOException e) {
                return null; // can't be shown to stay in its folder
            }
            return new com.johnnyblabs.openspec.util.SchemaSpecsArtifact.Found(java.nio.file.Files.isRegularFile(file)
                    ? java.nio.file.Files.readString(file, java.nio.charset.StandardCharsets.UTF_8) : null);
        } catch (ProcessCanceledException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            return new com.johnnyblabs.openspec.util.SchemaSpecsArtifact.Found(null);
        }
    }

    /** {@code parent}'s child folder {@code name}, created when it's missing. Call in a write action. */
    private VirtualFile childDirectory(VirtualFile parent, String name) throws IOException {
        VirtualFile child = parent.findChild(name);
        return child != null ? child : parent.createChildDirectory(this, name);
    }

    public VirtualFile createDeltaSpec(VirtualFile changeDir, String domain) throws IOException {
        return WriteAction.compute(() -> {
            VirtualFile specsDir = changeDir.findChild("specs");
            if (specsDir == null) {
                specsDir = changeDir.createChildDirectory(this, "specs");
            }
            String domainName = domain.toLowerCase().replaceAll("[^a-z0-9-]", "-");
            VirtualFile domainDir = specsDir.findChild(domainName);
            if (domainDir == null) {
                domainDir = specsDir.createChildDirectory(this, domainName);
            }
            return writeFile(domainDir, "spec.md", TemplateProvider.deltaSpecTemplate(domain));
        });
    }

    /**
     * Sets up OpenSpec in the project. The CLI's init runs in a background task (CLI 2.1.0 clones its skills over the
     * network); the VFS refresh and the built-in fallback then run on the EDT under {@code modality}, the caller's
     * (a dialog's, when started from one). Without a CLI the built-in init runs at once. Call on the EDT.
     *
     * @param onDone    gets the {@code openspec/} directory, on the EDT
     * @param onFailure gets the error when neither the CLI nor the built-in init could set it up, on the EDT
     */
    public void initOpenSpec(ModalityState modality, Consumer<VirtualFile> onDone, Consumer<IOException> onFailure) {
        String basePath = project.getBasePath();
        if (basePath == null) {
            onFailure.accept(new IOException("Project base path is null"));
            return;
        }
        CliDetectionService cliService = project.getService(CliDetectionService.class);
        if (cliService == null || !cliService.isAvailable()) {
            finishInit(basePath, null, null, onDone, onFailure);
            return;
        }
        ProgressManager.getInstance().run(new Task.Backgroundable(project, "Initializing OpenSpec", false) {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                Exception failure = null;
                try {
                    initWithCli();
                } catch (ProcessCanceledException e) {
                    throw e;
                } catch (Exception e) {
                    failure = e;
                }
                Exception cliFailure = failure;
                ApplicationManager.getApplication().invokeLater(
                        () -> finishInit(basePath, cliService, cliFailure, onDone, onFailure),
                        modality, project.getDisposed());
            }
        });
    }

    /**
     * The EDT half of {@link #initOpenSpec}: picks up what the CLI wrote, or reports its failure and keeps the
     * {@code openspec/} it already wrote, or runs the built-in init. {@code cli} is null when the CLI didn't run.
     */
    private void finishInit(String basePath, @Nullable CliDetectionService cli, @Nullable Exception cliFailure,
                            Consumer<VirtualFile> onDone, Consumer<IOException> onFailure) {
        try {
            VirtualFile written = cli == null ? null
                    : LocalFileSystem.getInstance().refreshAndFindFileByPath(basePath + "/openspec");
            if (cliFailure != null) {
                LOG.warn("CLI init failed, falling back to built-in: " + cliFailure.getMessage());
                // A CLI can fail after writing openspec/ (2.1.0 creates it, then fails to fetch the skills); that
                // tree is the CLI's own, so it is kept rather than set up again.
                OpenSpecNotifier.warn(project, failedInitNotice(String.valueOf(cliFailure.getMessage()),
                        cli.getDetectedVersion(), written != null));
            }
            if (written != null) {
                // Ensure children (config.yaml, specs/, changes/) are also indexed
                VfsUtil.markDirtyAndRefresh(false, true, true, written);
                onDone.accept(written);
                return;
            }
            onDone.accept(initBuiltIn(basePath));
        } catch (IOException e) {
            onFailure.accept(e);
        }
    }

    /** {@code init --tools <ids>} for the detected tools, or {@code --tools none} when there are none. */
    static com.johnnyblabs.openspec.util.CliArgs initArgs(List<String> toolIds) {
        return com.johnnyblabs.openspec.util.CliCommands.initInProject(toolIds.isEmpty() ? "none" : String.join(",", toolIds));
    }

    private void initWithCli() throws CliRunner.CliException {
        AiToolDetectionService toolService = project.getService(AiToolDetectionService.class);
        if (toolService != null) {
            toolService.detect();
        }

        List<String> toolIds = toolService != null ? toolService.getDetectedCliToolIds() : List.of();
        CliRunner.CliResult result = cliRunner.run(project, initArgs(toolIds));
        if (!result.isSuccess()) throw new CliRunner.CliException(cliErrorText(result));
    }

    /**
     * The CLI's own words for a failed run: its stderr, plus the {@code Failed:} lines its stdout summary carries (2.1
     * names the reason there, and only the tool on stderr). With an empty stderr, its whole stdout.
     */
    static String cliErrorText(CliRunner.CliResult result) {
        String err = result.stderr() == null ? "" : result.stderr().strip();
        String out = result.stdout() == null ? "" : result.stdout().strip();
        if (err.isEmpty()) return out.isEmpty() ? "openspec init exited with code " + result.exitCode() : out;
        StringBuilder text = new StringBuilder(err);
        for (String line : out.split("\\R")) {
            if (line.startsWith("Failed:")) text.append('\n').append(line);
        }
        return text.toString();
    }

    /** CLI 2.1.0 clones its skills with Git during init; 2.1.1 ships them in the package. */
    static final String GIT_NETWORK_HINT = "OpenSpec CLI 2.1.0 downloads its skills with Git during init; check that "
            + "Git is installed and the network is reachable, or use CLI 2.1.1 or later.";

    /**
     * The warning for a failed CLI init: the CLI's text as it wrote it, and what the plugin did instead (kept the
     * {@code openspec/} the CLI wrote, or ran the built-in init).
     */
    static String failedInitNotice(String cliText, @Nullable String detectedVersion, boolean keptCliTree) {
        StringBuilder notice = new StringBuilder(keptCliTree
                ? "The OpenSpec CLI set up openspec/ but couldn't finish. The CLI said:"
                : "The OpenSpec CLI couldn't set up this project, so the plugin's built-in setup ran instead. "
                + "The CLI said:")
                .append("<br><pre>").append(StringUtil.escapeXmlEntities(cliText)).append("</pre>");
        if (detectedVersion != null && "2.1.0".equals(detectedVersion.trim())) notice.append(GIT_NETWORK_HINT);
        return notice.toString();
    }

    private VirtualFile initBuiltIn(String basePath) throws IOException {
        VirtualFile baseDir = LocalFileSystem.getInstance().findFileByPath(basePath);
        if (baseDir == null) throw new IOException("Project base directory not found");

        return WriteAction.compute(() -> {
            VirtualFile openspecDir = baseDir.createChildDirectory(this, "openspec");

            // config.yaml — schema-only, matching upstream `openspec init`. Honor the user's Default
            // schema setting; fall back to "spec-driven". No plugin-invented version:/profile: fields.
            String schema = OpenSpecSettings.getInstance(project).getEffectiveSchema(project);
            writeFile(openspecDir, "config.yaml", TemplateProvider.configYamlTemplate(schema));

            // specs/
            openspecDir.createChildDirectory(this, "specs");
            // changes/
            VirtualFile changesDir = openspecDir.createChildDirectory(this, "changes");
            // archive/ inside changes/
            changesDir.createChildDirectory(this, "archive");

            return openspecDir;
        });
    }

    private VirtualFile writeFile(VirtualFile dir, String name, String content) throws IOException {
        VirtualFile file = dir.createChildData(this, name);
        file.setBinaryContent(content.getBytes(StandardCharsets.UTF_8));
        return file;
    }
}
