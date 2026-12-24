package com.johnnyblabs.openspec.root;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.testFramework.HeavyPlatformTestCase;
import com.intellij.testFramework.PlatformTestUtil;
import com.johnnyblabs.openspec.coordination.CoordinationPaths;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.model.SpecSyncResult;
import com.johnnyblabs.openspec.services.ChangeService;
import com.johnnyblabs.openspec.services.SpecSyncService;
import com.johnnyblabs.openspec.toolwindow.GettingStartedPanel;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;
import com.johnnyblabs.openspec.validation.BuiltInValidator;
import com.johnnyblabs.openspec.validation.ValidationResult;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/**
 * A project whose {@code openspec/config.yaml} points at a store outside the project: every surface reads and writes
 * the store's tree. Real disk, so a heavy project; the machine-wide inputs (registry, global config) live in a temp
 * directory instead of the developer's own.
 */
public class StoreRootPlatformTest extends HeavyPlatformTestCase {

    private static final String SPEC = """
            # cap-a Specification

            ## Purpose
            Demo capability held in a store.

            ## Requirements
            ### Requirement: Demo behaviour
            The system SHALL do the demo thing.

            #### Scenario: Demo works
            - **WHEN** the demo runs
            - **THEN** it succeeds
            """;

    private Path machine;
    private Path base;
    private OpenSpecRootResolver resolver;
    private final AtomicInteger inputReads = new AtomicInteger();
    /** Whether each read of the machine-wide inputs ran on the UI thread. */
    private final List<Boolean> inputsOnEdt = java.util.Collections.synchronizedList(new java.util.ArrayList<>());

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        // Outside the test project, as a real store is; allowed for this test only.
        machine = Files.createTempDirectory("osp-store-root-test").toRealPath();
        com.intellij.openapi.vfs.newvfs.impl.VfsRootAccess.allowRootAccess(getTestRootDisposable(), machine.toString());
        base = Path.of(getProject().getBasePath());
        resolver = OpenSpecRootResolver.getInstance(getProject());
        resolver.setInputsForTests(release -> {
            inputReads.incrementAndGet();
            inputsOnEdt.add(ApplicationManager.getApplication().isDispatchThread());
            return new RootResolver.Inputs(machine.resolve("config/openspec/config.json"),
                    CoordinationPaths.resolve(Map.of("XDG_DATA_HOME", machine.resolve("data").toString())::get,
                            false, null),
                    release);
        });
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            // Delete through the VFS while access is still allowed, so it forgets these files; a later test's refresh
            // would otherwise trip over them outside its allowed roots.
            VirtualFile dir = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(machine);
            if (dir != null) WriteAction.run(() -> dir.delete(this));
            FileUtil.delete(machine.toFile());
        } finally {
            super.tearDown();
        }
    }

    // ---- Surfaces read and write the store ----------------------------------------------------------------------

    public void testThePointerResolvesTheStoreAndTheSurfacesReadIt() throws Exception {
        Path store = store("demo", "demo");
        Files.createDirectories(store.resolve("openspec/changes/add-thing/specs/cap-a"));
        Files.writeString(store.resolve("openspec/changes/add-thing/proposal.md"), "## Why\n\nA store change.\n");
        Files.writeString(store.resolve("openspec/changes/add-thing/specs/cap-a/spec.md"),
                "## ADDED Requirements\n\n### Requirement: Extra\nThe system SHALL do more.\n\n"
                        + "#### Scenario: More\n- **WHEN** more runs\n- **THEN** it succeeds\n");
        pointAt("demo");

        resolveOffEdt();

        VirtualFile root = OpenSpecFileUtil.getOpenSpecRoot(getProject());
        assertNotNull(root);
        assertEquals(store.resolve("openspec").toString().replace('\\', '/'), root.getPath());
        assertEquals("demo", resolver.snapshot().resolution().storeId());
        assertEquals(store.resolve("openspec").toString().replace('\\', '/'), OpenSpecFileUtil.openspecPath(getProject()));
        assertEquals("cap-a", OpenSpecFileUtil.getSpecsDir(getProject()).getChildren()[0].getName());

        List<Change> changes = getProject().getService(ChangeService.class).getActiveChanges();
        assertTrue("the store's change is listed: " + changes,
                changes.stream().anyMatch(c -> c.getName().equals("add-thing")));

        List<SpecSyncResult> sync = getProject().getService(SpecSyncService.class).computeSync("add-thing");
        assertEquals(1, sync.size());
        assertEquals("Sync Specs writes into the store",
                store.resolve("openspec/specs/cap-a/spec.md").toString().replace('\\', '/'),
                sync.get(0).mainSpecPath().replace('\\', '/'));
        assertTrue(sync.get(0).projectedContent().contains("Requirement: Extra"));
    }

    // ---- A store kept at changes/, beside a pointer, by release (captured: store-marker-beside-pointer) -----------

    private void pointerBesideStoreMarker() throws Exception {
        Path store = store("demo", "demo");
        Files.createDirectories(store.resolve("openspec/changes/add-thing"));
        Files.writeString(store.resolve("openspec/changes/add-thing/proposal.md"), "## Why\n\nA store change.\n");
        pointAt("demo");
        Files.createDirectories(base.resolve("openspec/changes/.openspec-store"));
        Files.writeString(base.resolve("openspec/changes/.openspec-store/store.yaml"), "version: 1\nid: changes\n");
        VfsUtil.markDirtyAndRefresh(false, true, true, LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base));
    }

    public void testBefore1131AStoreMarkerInChangesIsTheProjectsOwnTree() throws Exception {
        com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeAvailable(
                getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class), "1.13.0");
        try {
            pointerBesideStoreMarker();

            VirtualFile root = OpenSpecFileUtil.getOpenSpecRoot(getProject());

            assertNotNull(root);
            assertEquals("1.13.0 keeps the local tree", base.resolve("openspec").toString().replace('\\', '/'), root.getPath());
            assertEquals("the fast local check answered", 0, inputReads.get());
            resolveOffEdt();
            assertEquals("the resolver agrees on 1.13.0", base.resolve("openspec").toString().replace('\\', '/'),
                    resolver.snapshot().openspecDir().getPath());
        } finally {
            com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeUnavailable(
                    getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class));
        }
    }

    public void testFrom1131AStoreMarkerInChangesIsNotPlanningSoThePointerWins() throws Exception {
        com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeAvailable(
                getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class), "1.13.1");
        try {
            pointerBesideStoreMarker();

            resolveOffEdt();

            VirtualFile root = OpenSpecFileUtil.getOpenSpecRoot(getProject());
            assertNotNull(root);
            assertEquals("1.13.1 follows the pointer", machine.resolve("stores/demo/openspec").toString().replace('\\', '/'),
                    root.getPath());
            List<Change> changes = getProject().getService(ChangeService.class).getActiveChanges();
            assertTrue("the store's change is listed: " + changes,
                    changes.stream().anyMatch(c -> c.getName().equals("add-thing")));
        } finally {
            com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeUnavailable(
                    getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class));
        }
    }

    public void testWithNoCliAStoreMarkerInChangesFollowsTheTargetSoThePointerWins() throws Exception {
        com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeUnavailable(
                getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class));
        pointerBesideStoreMarker();

        resolveOffEdt();

        VirtualFile root = OpenSpecFileUtil.getOpenSpecRoot(getProject());
        assertNotNull(root);
        assertEquals("the target follows the pointer", machine.resolve("stores/demo/openspec").toString()
                .replace('\\', '/'), root.getPath());
    }

    public void testVerificationAndExploreReadTheStore() throws Exception {
        Path store = store("demo", "demo");
        Files.createDirectories(store.resolve("openspec/changes/add-thing"));
        Files.writeString(store.resolve("openspec/changes/add-thing/proposal.md"), "## Why\n\nA store change.\n");
        pointAt("demo");
        resolveOffEdt();

        var report = getProject().getService(com.johnnyblabs.openspec.services.VerificationService.class)
                .verify("add-thing");
        assertTrue("the store's change directory is found: " + report.getFindings(), report.getFindings().stream()
                .noneMatch(f -> f.description().startsWith("Change directory not found")));

        String context = getProject().getService(com.johnnyblabs.openspec.services.ExploreContextService.class)
                .assembleContext();
        assertTrue("Explore lists the store's capabilities", context.contains("cap-a"));
    }

    public void testTheStoreProblemReadsAsTheCliWroteIt() {
        // Upstream ends the identity message with the doctor hint and repeats it as the fix: show it once.
        var dup = new RootResolution.Problem("store_identity_mismatch",
                "Store 'x' metadata id 'y' does not match its registered id. Run openspec store doctor x to inspect it.",
                "Run openspec store doctor x to inspect it.");
        assertEquals(dup.message(), GettingStartedPanel.problemText(dup));
        var plain = new RootResolution.Problem("unknown_store", "Unknown store 'x'.", "Register it.");
        assertEquals("Unknown store 'x'. Register it.", GettingStartedPanel.problemText(plain));
        assertEquals("ENOTDIR", GettingStartedPanel.problemText(new RootResolution.Problem("context_failed", "ENOTDIR", null)));
    }

    public void testBuiltInValidationReadsTheStore() throws Exception {
        Path store = store("demo", "demo");
        Path delta = store.resolve("openspec/changes/broken/specs/cap-a/spec.md");
        Files.createDirectories(delta.getParent());
        Files.writeString(store.resolve("openspec/changes/broken/proposal.md"), "## Why\n\nBroken.\n");
        Files.writeString(delta, "## ADDED Requirements\n\n### Requirement: No scenario\nThe system SHALL x.\n");
        pointAt("demo");
        resolveOffEdt();

        ValidationResult result = new BuiltInValidator(getProject()).validateChanges();

        assertFalse("the store's broken change fails validation", result.passed());
        assertTrue(result.issues().stream().anyMatch(i -> i.filePath() != null
                && i.filePath().replace('\\', '/').startsWith(store.toString().replace('\\', '/'))));
    }

    public void testAProjectWithItsOwnPlanningTreeNeverAsksTheResolver() throws Exception {
        Files.createDirectories(base.resolve("openspec/changes"));
        Files.writeString(base.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        VfsUtil.markDirtyAndRefresh(false, true, true, LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base));

        VirtualFile root = OpenSpecFileUtil.getOpenSpecRoot(getProject());

        assertNotNull(root);
        assertEquals(base.resolve("openspec").toString().replace('\\', '/'), root.getPath());
        assertEquals("the fast local check needs no resolution", 0, inputReads.get());
    }

    public void testANewChangeWithoutTheCliLandsInTheStore() throws Exception {
        Path store = store("demo", "demo");
        pointAt("demo");
        resolveOffEdt();

        VirtualFile change = getProject().getService(com.johnnyblabs.openspec.scaffolding.ScaffoldingService.class)
                .createEmptyChange("add-thing", "spec-driven");

        assertEquals("as the CLI's new change does from the app",
                store.resolve("openspec/changes/add-thing").toString().replace('\\', '/'), change.getPath());
        assertFalse(Files.exists(base.resolve("openspec/changes")));
    }

    /**
     * From 1.6.0 a followed store with its config but no {@code specs/} or {@code changes/archive/} is healthy, and
     * {@code new change} completes it there: the {@code store-config} case of {@code new-change-layout}, replayed on
     * the target release. The project's own openspec/ keeps only its pointer.
     */
    public void testANewChangeWithoutTheCliCompletesTheStore() throws Exception {
        String release = com.johnnyblabs.openspec.validation.ValidationRelease.followed(getProject());
        com.google.gson.JsonObject captured = com.google.gson.JsonParser.parseString(Files.readString(
                        com.johnnyblabs.openspec.util.FixtureVersions.CLI.resolve(release)
                                .resolve("new-change-layout/cases.json")))
                .getAsJsonObject().getAsJsonObject("cases").getAsJsonObject("store-config");
        assertEquals("the target creates the change in the store", 0,
                captured.getAsJsonObject("run").get("exit").getAsInt());
        Path store = store("demo", "demo");
        deleteTree(store.resolve("openspec/specs"));
        deleteTree(store.resolve("openspec/changes/archive"));
        pointAt("demo");
        resolveOffEdt();

        getProject().getService(com.johnnyblabs.openspec.scaffolding.ScaffoldingService.class)
                .createEmptyChange("demo", null);

        java.util.Set<String> folders = new java.util.TreeSet<>();
        java.util.Map<String, String> files = new java.util.TreeMap<>();
        for (Path tree : List.of(base.resolve("openspec"), store.resolve("openspec"))) {
            String prefix = tree.startsWith(store) ? "store/openspec/" : "openspec/";
            try (var paths = Files.walk(tree)) {
                for (Path p : (Iterable<Path>) paths.skip(1)::iterator) {
                    String rel = prefix + tree.relativize(p).toString().replace('\\', '/');
                    if (Files.isDirectory(p)) folders.add(rel);
                    else if (!p.getFileName().toString().equals(".openspec.yaml")) files.put(rel, Files.readString(p));
                }
            }
        }
        java.util.Set<String> expectedFolders = new java.util.TreeSet<>();
        captured.getAsJsonObject("after").getAsJsonArray("folders").forEach(e -> expectedFolders.add(e.getAsString()));
        java.util.Map<String, String> expectedFiles = new java.util.TreeMap<>();
        captured.getAsJsonObject("after").getAsJsonObject("files").entrySet().stream()
                .filter(e -> !e.getKey().endsWith(".openspec.yaml"))
                .forEach(e -> expectedFiles.put(e.getKey(), e.getValue().getAsString()));
        assertEquals("the store completed, the project untouched", expectedFolders, folders);
        assertEquals(expectedFiles, files);
        assertTrue(Files.exists(store.resolve("openspec/changes/demo/.openspec.yaml")));
    }

    /** A schema of the {@code new-change-skip-specs} capture, as the script wrote it, for {@code release}. */
    private static String capturedSchema(String release, String caseName, String key) throws Exception {
        return com.google.gson.JsonParser.parseString(Files.readString(com.johnnyblabs.openspec.util.FixtureVersions.CLI
                        .resolve(release).resolve("new-change-skip-specs/cases.json")))
                .getAsJsonObject().getAsJsonObject("cases").getAsJsonObject(caseName)
                .getAsJsonObject("schemaTexts").get(key).getAsString();
    }

    /**
     * The store's own schema, written on disk after the root resolved, so the file cache hasn't seen it, marks the change
     * {@code skip_specs: true} on the target release, as {@code new change} does from 1.10.0.
     */
    public void testANewChangeReadsTheStoresSchemaFromTheDisk() throws Exception {
        String release = com.johnnyblabs.openspec.validation.ValidationRelease.followed(getProject());
        Path store = store("demo", "demo");
        pointAt("demo");
        resolveOffEdt();
        // The schema's folder is in the file cache, its listing loaded and empty: only the disk knows the file.
        Files.createDirectories(store.resolve("openspec/schemas/nospecs"));
        VirtualFile cached = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(
                store.resolve("openspec/schemas/nospecs"));
        assertNotNull(cached);
        assertEquals(0, cached.getChildren().length);
        Files.writeString(store.resolve("openspec/schemas/nospecs/schema.yaml"),
                capturedSchema(release, "no-specs", "project/nospecs"));

        getProject().getService(com.johnnyblabs.openspec.scaffolding.ScaffoldingService.class)
                .createEmptyChange("demo", "nospecs");

        assertEquals("schema: nospecs\ncreated: <date>\nskip_specs: true\n",
                Files.readString(store.resolve("openspec/changes/demo/.openspec.yaml"))
                        .replaceAll("(?m)^created: .*$", "created: <date>"));
        assertFalse("nothing written in the project", Files.exists(base.resolve("openspec/changes")));
    }

    /** The user's schema, in the CLI's data folder this machine gives it, counts when the store has none of that name. */
    public void testANewChangeReadsTheUsersSchema() throws Exception {
        String release = com.johnnyblabs.openspec.validation.ValidationRelease.followed(getProject());
        Path store = store("demo", "demo");
        pointAt("demo");
        resolveOffEdt();
        Path user = machine.resolve("data/openspec/schemas/nospecs");
        Files.createDirectories(user);
        Files.writeString(user.resolve("schema.yaml"), capturedSchema(release, "user", "user/nospecs"));
        inputsOnEdt.clear();

        getProject().getService(com.johnnyblabs.openspec.scaffolding.ScaffoldingService.class)
                .createEmptyChange("demo", "nospecs");

        assertTrue(Files.readString(store.resolve("openspec/changes/demo/.openspec.yaml")).endsWith("skip_specs: true\n"));
        assertFalse("the user's schema was looked up", inputsOnEdt.isEmpty());
        assertFalse("and off the UI thread, behind the progress: " + inputsOnEdt, inputsOnEdt.contains(Boolean.TRUE));
    }

    /**
     * A {@code schema.yaml} that is a folder still decides, as {@code existsSync} finds it, and can't be read: the
     * store's passes no marker on to the user's schema, and the user's alone gives none.
     */
    public void testASchemaYamlThatIsAFolderGivesNoMarker() throws Exception {
        String release = com.johnnyblabs.openspec.validation.ValidationRelease.followed(getProject());
        Path store = store("demo", "demo");
        pointAt("demo");
        resolveOffEdt();
        Path user = machine.resolve("data/openspec/schemas/nospecs");
        Files.createDirectories(user);
        Files.writeString(user.resolve("schema.yaml"), capturedSchema(release, "user", "user/nospecs"));
        Files.createDirectories(store.resolve("openspec/schemas/nospecs/schema.yaml"));
        Files.createDirectories(machine.resolve("data/openspec/schemas/other/schema.yaml"));
        var scaffolding = getProject().getService(com.johnnyblabs.openspec.scaffolding.ScaffoldingService.class);

        scaffolding.createEmptyChange("demo", "nospecs");
        scaffolding.createEmptyChange("demo-two", "other");

        for (String change : List.of("demo", "demo-two")) {
            assertFalse(change, Files.readString(store.resolve("openspec/changes/" + change + "/.openspec.yaml"))
                    .contains("skip_specs"));
        }
    }

    /**
     * The {@code linked-out} and {@code linked-in} cases of {@code new-change-skip-specs} on the target release, with real
     * links in the store: a {@code schema.yaml} that links outside its folder is passed over for the user's schema, as
     * {@code getSchemaCandidateDir} passes over it; one that links inside it is read.
     */
    public void testASchemaYamlLinkedOutsideItsFolderIsPassedOver() throws Exception {
        String release = com.johnnyblabs.openspec.validation.ValidationRelease.followed(getProject());
        com.google.gson.JsonObject cases = com.google.gson.JsonParser.parseString(Files.readString(
                        com.johnnyblabs.openspec.util.FixtureVersions.CLI.resolve(release)
                                .resolve("new-change-skip-specs/cases.json")))
                .getAsJsonObject().getAsJsonObject("cases");
        Path store = store("demo", "demo");
        pointAt("demo");
        resolveOffEdt();
        var scaffolding = getProject().getService(com.johnnyblabs.openspec.scaffolding.ScaffoldingService.class);
        for (String name : List.of("linked-out", "linked-in")) {
            com.google.gson.JsonObject c = cases.getAsJsonObject(name);
            assertEquals(name, 0, c.getAsJsonObject("run").get("exit").getAsInt());
            Path folder = store.resolve("openspec/schemas/nospecs");
            for (Path old : List.of(store.resolve("openspec/schemas"), machine.resolve("data/openspec/schemas"))) {
                if (Files.exists(old)) deleteTree(old);
            }
            Files.createDirectories(folder);
            boolean out = "out".equals(c.get("link").getAsString());
            Path target = out ? store.resolve("openspec/linked-nospecs.yaml") : folder.resolve("real.yaml");
            Files.writeString(target, c.getAsJsonObject("schemaTexts").get("project/nospecs").getAsString());
            try {
                Files.createSymbolicLink(folder.resolve("schema.yaml"),
                        Path.of(out ? "../../linked-nospecs.yaml" : "real.yaml"));
            } catch (java.io.IOException | UnsupportedOperationException e) {
                return; // This machine can't create symbolic links (Windows without the privilege): nothing to replay.
            }
            if (c.getAsJsonObject("schemaTexts").has("user/nospecs")) {
                Path user = machine.resolve("data/openspec/schemas/nospecs");
                Files.createDirectories(user);
                Files.writeString(user.resolve("schema.yaml"),
                        c.getAsJsonObject("schemaTexts").get("user/nospecs").getAsString());
            }
            String change = "demo-" + name;
            scaffolding.createEmptyChange(change, "nospecs");
            assertEquals(name, c.get("metadata").getAsString(),
                    Files.readString(store.resolve("openspec/changes/" + change + "/.openspec.yaml"))
                            .replaceAll("(?m)^created: .*$", "created: <date>"));
        }
    }

    /** A root deleted outside the IDE before New Change is reported as missing, not as an IDE error. */
    public void testARootDeletedOutsideTheIdeIsReportedNotThrown() throws Exception {
        Path store = store("demo", "demo");
        pointAt("demo");
        resolveOffEdt();
        assertNotNull(LocalFileSystem.getInstance().refreshAndFindFileByNioFile(store.resolve("openspec")));
        deleteTree(store.resolve("openspec"));
        try {
            getProject().getService(com.johnnyblabs.openspec.scaffolding.ScaffoldingService.class)
                    .createEmptyChange("demo", null);
            fail("created in a deleted root");
        } catch (java.io.IOException expected) {
            assertEquals("OpenSpec root not found", expected.getMessage());
        }
        assertFalse(Files.exists(store.resolve("openspec")));
    }

    /** Before 1.10.0 the same schema gets no marker, as 1.3.0 to 1.9.x write none. */
    public void testBefore1100ANewChangeHasNoMarker() throws Exception {
        com.johnnyblabs.openspec.services.CliDetectionService cli = getProject().getService(
                com.johnnyblabs.openspec.services.CliDetectionService.class);
        com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeAvailable(cli, "1.9.0");
        try {
            Path store = store("demo", "demo");
            pointAt("demo");
            resolveOffEdt();
            Files.createDirectories(store.resolve("openspec/schemas/nospecs"));
            Files.writeString(store.resolve("openspec/schemas/nospecs/schema.yaml"),
                    capturedSchema("1.9.0", "no-specs", "project/nospecs"));

            getProject().getService(com.johnnyblabs.openspec.scaffolding.ScaffoldingService.class)
                    .createEmptyChange("demo", "nospecs");

            assertEquals("schema: nospecs\ncreated: <date>\n",
                    Files.readString(store.resolve("openspec/changes/demo/.openspec.yaml"))
                            .replaceAll("(?m)^created: .*$", "created: <date>"));
        } finally {
            com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeUnavailable(cli);
        }
    }

    /**
     * A change written to the store outside the IDE, which the file cache hasn't seen, is refused as existing, as the
     * CLI refuses it, and nothing is written over it.
     */
    public void testAChangeTheCacheHasntSeenIsRefusedNotOverwritten() throws Exception {
        Path store = store("demo", "demo");
        pointAt("demo");
        resolveOffEdt();
        VirtualFile cached = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(store.resolve("openspec/changes"));
        assertNotNull(cached);
        // Its listing is loaded now, so a folder added on disk afterwards is unknown to the cache until a refresh.
        assertNull(cached.findChild("demo"));
        Files.createDirectories(store.resolve("openspec/changes/demo"));
        Files.writeString(store.resolve("openspec/changes/demo/.openspec.yaml"), "schema: mine\n");

        try {
            getProject().getService(com.johnnyblabs.openspec.scaffolding.ScaffoldingService.class)
                    .createEmptyChange("demo", null);
            fail("written over an existing change");
        } catch (java.io.IOException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().startsWith("Change 'demo' already exists at "));
        }
        assertEquals("schema: mine\n", Files.readString(store.resolve("openspec/changes/demo/.openspec.yaml")));
    }

    /**
     * A followed store with no config is unhealthy, so nothing resolves and nothing is written: the {@code store} case
     * of {@code new-change-layout}, which the CLI refuses on every release it's captured for.
     */
    public void testANewChangeIsRefusedForAStoreWithNoConfig() throws Exception {
        String release = com.johnnyblabs.openspec.validation.ValidationRelease.followed(getProject());
        com.google.gson.JsonObject captured = com.google.gson.JsonParser.parseString(Files.readString(
                        com.johnnyblabs.openspec.util.FixtureVersions.CLI.resolve(release)
                                .resolve("new-change-layout/cases.json")))
                .getAsJsonObject().getAsJsonObject("cases").getAsJsonObject("store");
        assertEquals("the target refuses it", 1, captured.getAsJsonObject("run").get("exit").getAsInt());
        Path store = store("demo", "demo");
        deleteTree(store.resolve("openspec/specs"));
        deleteTree(store.resolve("openspec/changes/archive"));
        Files.delete(store.resolve("openspec/config.yaml"));
        pointAt("demo");
        resolveOffEdt();

        try {
            getProject().getService(com.johnnyblabs.openspec.scaffolding.ScaffoldingService.class)
                    .createEmptyChange("demo", null);
            fail("created in an unhealthy store");
        } catch (java.io.IOException expected) {
            // refused
        }
        java.util.Set<String> folders = new java.util.TreeSet<>();
        for (Path tree : List.of(base.resolve("openspec"), store.resolve("openspec"))) {
            try (var paths = Files.walk(tree)) {
                paths.skip(1).forEach(p -> folders.add((tree.startsWith(store) ? "store/openspec/" : "openspec/")
                        + tree.relativize(p).toString().replace('\\', '/')));
            }
        }
        java.util.Set<String> expected = new java.util.TreeSet<>();
        captured.getAsJsonObject("after").getAsJsonArray("folders").forEach(e -> expected.add(e.getAsString()));
        expected.addAll(captured.getAsJsonObject("after").getAsJsonObject("files").keySet());
        assertEquals("both trees as they were", expected, folders);
    }

    private static void deleteTree(Path dir) throws java.io.IOException {
        try (var paths = Files.walk(dir)) {
            for (Path p : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p);
        }
    }

    public void testInitWritesTheProjectsOwnOpenspecEvenWithADefaultStore() throws Exception {
        store("demo", "demo");
        Files.createDirectories(machine.resolve("config/openspec"));
        Files.writeString(machine.resolve("config/openspec/config.json"), "{\"defaultStore\": \"demo\"}");
        resolveOffEdt();
        assertEquals(RootResolution.Source.GLOBAL_DEFAULT, resolver.snapshot().resolution().source());
        com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeUnavailable(
                getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class));

        Files.createDirectories(base);
        LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base);
        var done = new java.util.concurrent.atomic.AtomicReference<VirtualFile>();
        getProject().getService(com.johnnyblabs.openspec.scaffolding.ScaffoldingService.class).initOpenSpec(
                com.intellij.openapi.application.ModalityState.nonModal(), done::set, e -> fail(e.toString()));
        waitFor(() -> done.get() != null);

        assertEquals(base.resolve("openspec").toString().replace('\\', '/'), done.get().getPath());
        assertEquals("the new local tree wins over the default store",
                base.resolve("openspec").toString().replace('\\', '/'),
                OpenSpecFileUtil.getOpenSpecRoot(getProject()).getPath());
    }

    // ---- Problems ------------------------------------------------------------------------------------------------

    public void testAnUnknownStoreIsAProblemNotAnEmptyProject() throws Exception {
        store("demo", "demo");
        pointAt("ghost");

        resolveOffEdt();

        assertNull(OpenSpecFileUtil.getOpenSpecRoot(getProject()));
        RootResolution.Problem problem = resolver.snapshot().problem();
        assertNotNull(problem);
        assertEquals("unknown_store", problem.code());
        assertTrue(problem.message(), problem.message().startsWith("Declared in "));
        assertEquals(GettingStartedPanel.State.NOT_INITIALIZED, GettingStartedPanel.detectState(getProject()));

        // The Browse tree, already open when the pointer broke, says why instead of offering init.
        var model = new com.johnnyblabs.openspec.toolwindow.SpecTreeModel(getProject()).buildModel();
        String hint = String.valueOf(((javax.swing.tree.DefaultMutableTreeNode) model.getRoot()).getChildAt(0));
        assertTrue(hint, hint.startsWith("The OpenSpec store 'ghost' can't be used: Declared in "));
    }

    public void testUntilTheFirstResolutionTheToolWindowIsResolving() throws Exception {
        store("demo", "demo");
        pointAt("demo");
        // As before the first resolution finishes (the startup activity has already resolved this project).
        resolver.resetToPendingForTests();
        assertEquals(GettingStartedPanel.State.RESOLVING, GettingStartedPanel.detectState(getProject()));
    }

    // ---- The cache --------------------------------------------------------------------------------------------------

    public void testReadingTheRootDoesNoWork() throws Exception {
        store("demo", "demo");
        pointAt("demo");
        resolveOffEdt();
        int reads = inputReads.get();

        for (int i = 0; i < 100; i++) {
            assertNotNull(OpenSpecFileUtil.getOpenSpecRoot(getProject()));
            assertTrue(OpenSpecFileUtil.isOpenSpecProject(getProject()));
            assertNotNull(OpenSpecFileUtil.getSpecsDir(getProject()));
            assertNotNull(resolver.snapshot().openspecDir());
        }

        assertEquals("reading the root re-resolved nothing", reads, inputReads.get());
    }

    public void testADeletedRootIsNeverHandedOutAndIsReResolved() throws Exception {
        Path store = store("demo", "demo");
        pointAt("demo");
        resolveOffEdt();
        VirtualFile dir = resolver.snapshot().openspecDir();
        assertNotNull(dir);

        FileUtil.delete(store.resolve("openspec").toFile());
        VfsUtil.markDirtyAndRefresh(false, true, true, LocalFileSystem.getInstance().refreshAndFindFileByNioFile(store));
        assertFalse(dir.isValid());

        for (int i = 0; i < 50; i++) {
            assertNull("a dead directory handle is never returned", resolver.snapshot().openspecDir());
        }
        // Fifty reads queued one re-resolve, not fifty postponements: it finishes, and the store is now unhealthy.
        waitFor(() -> resolver.snapshot().problem() != null);
        assertEquals("unhealthy_store_root", resolver.snapshot().problem().code());
    }

    public void testTheFacadeNeverRefreshesTheFileSystem() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/johnnyblabs/openspec/util/OpenSpecFileUtil.java"));
        for (String forbidden : List.of("refreshAndFind", ".refresh(", "markDirty", "java.nio.file.Files")) {
            assertFalse("OpenSpecFileUtil must not use " + forbidden, source.contains(forbidden));
        }
    }

    public void testAddingAPointerReResolvesToTheStore() throws Exception {
        Path store = store("demo", "demo");
        Files.createDirectories(base.resolve("openspec"));
        Files.writeString(base.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        resolveOffEdt();
        assertEquals(RootResolution.Source.NEAREST, resolver.snapshot().resolution().source());

        VirtualFile config = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base.resolve("openspec/config.yaml"));
        WriteAction.run(() -> config.setBinaryContent("schema: spec-driven\nstore: demo\n".getBytes(StandardCharsets.UTF_8)));

        waitFor(() -> resolver.snapshot().resolution().source() == RootResolution.Source.DECLARED);
        assertEquals(store.resolve("openspec").toString().replace('\\', '/'),
                OpenSpecFileUtil.getOpenSpecRoot(getProject()).getPath());
    }

    public void testAStoreMarkerAppearingInChangesReResolvesToThePointer() throws Exception {
        // Default release (the target, 2.2.0): a marker in changes/ makes the folder a store, so the pointer wins.
        Path store = store("demo", "demo");
        pointAt("demo");
        Files.createDirectories(base.resolve("openspec/changes"));
        resolveOffEdt();
        assertEquals(RootResolution.Source.NEAREST, resolver.snapshot().resolution().source());

        VirtualFile changes = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base.resolve("openspec/changes"));
        WriteAction.run(() -> {
            VirtualFile meta = changes.createChildDirectory(this, ".openspec-store");
            meta.createChildData(this, "store.yaml").setBinaryContent("version: 1\nid: changes\n".getBytes(StandardCharsets.UTF_8));
        });

        waitFor(() -> resolver.snapshot().resolution().source() == RootResolution.Source.DECLARED);
        assertEquals(store.resolve("openspec").toString().replace('\\', '/'),
                OpenSpecFileUtil.getOpenSpecRoot(getProject()).getPath());
    }

    public void testTheOldStoreIsNoLongerWatchedAfterTheRootMoves() throws Exception {
        Path one = store("one", "one");
        Path two = store("two", "two");
        pointAt("one");
        resolveOffEdt();
        assertTrue(watched().contains(sys(one.resolve("openspec"))));

        pointAt("two");
        resolveOffEdt();

        assertTrue(watched().contains(sys(two.resolve("openspec"))));
        assertFalse("the first store's watch was released", watched().contains(sys(one.resolve("openspec"))));
    }

    // ---- Dedicated checkouts (2.4.0) ----------------------------------------------------------------------------

    private void on240(com.intellij.util.ThrowableRunnable<Exception> body) throws Exception {
        var cli = getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class);
        com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeAvailable(cli, "2.4.0");
        try {
            body.run();
        } finally {
            com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeUnavailable(cli);
        }
    }

    /** A checkout of store {@code id} at {@code dir}, unregistered, as a dedicated checkout is. */
    private static Path checkout(Path dir, String id) throws Exception {
        Files.createDirectories(dir.resolve(".openspec-store"));
        Files.writeString(dir.resolve(".openspec-store/store.yaml"), "version: 1\nid: " + id + "\n");
        Files.createDirectories(dir.resolve("openspec/specs/cap-a"));
        Files.writeString(dir.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(dir.resolve("openspec/specs/cap-a/spec.md"), SPEC);
        return dir;
    }

    private void declareDedicated(String id) throws Exception {
        Files.createDirectories(base.resolve("openspec"));
        Files.writeString(base.resolve("openspec/config.yaml"), "store:\n  id: " + id + "\n  checkout: dedicated\n");
    }

    /**
     * The binding {@code openspec store bind} writes: native paths, as Node's {@code path} gives them (backslashes on
     * Windows), since the CLI compares {@code project} with the project directory as an exact string.
     */
    private String binding(String id, Path checkout) throws Exception {
        return "version: 1\nstore: " + id + "\npath: " + checkout.toRealPath() + "\nproject: " + base.toRealPath()
                + "\n";
    }

    public void testBindingAndUnbindingADedicatedCheckoutReResolves() throws Exception {
        on240(() -> {
            store("demo", "demo");
            Path mine = checkout(machine.resolve("checkouts/demo"), "demo");
            declareDedicated("demo");
            resolveOffEdt();
            assertEquals("store_checkout_unbound", resolver.snapshot().problem().code());
            assertEquals(RootResolution.Problem.AGENT, resolver.snapshot().problem().recovery());

            VirtualFile openspec = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base.resolve("openspec"));
            String text = binding("demo", mine);
            WriteAction.run(() -> openspec.createChildDirectory(this, ".local")
                    .createChildData(this, "store-checkout.yaml").setBinaryContent(text.getBytes(StandardCharsets.UTF_8)));

            waitFor(() -> resolver.snapshot().resolution().binding() != null);
            RootResolution bound = resolver.snapshot().resolution();
            assertEquals(mine.toRealPath(), bound.root());
            assertTrue("a dedicated checkout isn't the project's own root", resolver.snapshot().outsideProject());
            assertEquals("OpenSpec · store demo (declared, dedicated checkout)", RootProvenance.treeLabel(bound, base));
            assertEquals(sys(mine.resolve("openspec").toRealPath()), OpenSpecFileUtil.getOpenSpecRoot(getProject()).getPath());

            VirtualFile file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(
                    base.resolve("openspec/.local/store-checkout.yaml"));
            WriteAction.run(() -> file.delete(this));

            waitFor(() -> resolver.snapshot().problem() != null);
            assertEquals("store_checkout_unbound", resolver.snapshot().problem().code());
        });
    }

    public void testACheckoutKeptInTheProjectsLocalFolderIsTheStore() throws Exception {
        on240(() -> {
            Path mine = checkout(base.resolve("openspec/.local/demo"), "demo");
            declareDedicated("demo");
            Files.writeString(base.resolve("openspec/.local/store-checkout.yaml"), binding("demo", mine));

            resolveOffEdt();

            assertEquals(mine.toRealPath(), resolver.snapshot().resolution().root());
            assertTrue("inside the project, but not its own root", resolver.snapshot().outsideProject());
            VirtualFile spec = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(
                    mine.resolve("openspec/specs/cap-a/spec.md"));
            assertTrue("the checkout's own specs are the root's", OpenSpecFileUtil.isUnderOpenSpec(spec, getProject()));
        });
    }

    /** With no CLI the plugin follows its target release: from a 2.4 target, a bound dedicated checkout is the root. */
    public void testWithNoCliADedicatedCheckoutFollowsTheTarget() throws Exception {
        com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeUnavailable(
                getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class));
        assertTrue("this release targets 2.4 or later", com.johnnyblabs.openspec.util.CliVersion.atLeast(
                com.johnnyblabs.openspec.util.PluginVersions.targetCliVersion(), "2.4.0"));
        Path mine = checkout(base.resolve("openspec/.local/demo"), "demo");
        declareDedicated("demo");
        Files.writeString(base.resolve("openspec/.local/store-checkout.yaml"), binding("demo", mine));

        resolveOffEdt();

        assertEquals(mine.toRealPath(), resolver.snapshot().resolution().root());
    }

    public void testFilesInTheLocalStateFolderAreNotOpenSpecFiles() throws Exception {
        Files.createDirectories(base.resolve("openspec/specs/own"));
        Files.writeString(base.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(base.resolve("openspec/specs/own/spec.md"), SPEC);
        checkout(base.resolve("openspec/.local/demo"), "demo");
        VfsUtil.markDirtyAndRefresh(false, true, true, LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base));

        LocalFileSystem lfs = LocalFileSystem.getInstance();
        VirtualFile own = lfs.refreshAndFindFileByNioFile(base.resolve("openspec/specs/own/spec.md"));
        VirtualFile clone = lfs.refreshAndFindFileByNioFile(base.resolve("openspec/.local/demo/openspec/specs/cap-a/spec.md"));

        assertTrue(OpenSpecFileUtil.isUnderOpenSpec(own, getProject()));
        assertFalse("the CLI never reads openspec/.local/", OpenSpecFileUtil.isUnderOpenSpec(clone, getProject()));
        assertFalse(OpenSpecFileUtil.isUnderOpenSpec(clone.getParent(), getProject()));

        // The inspections ask the same: a malformed spec is flagged beside the planning tree, not in the clone.
        String malformed = "# Broken\n\n## Requirements\n\n### Requirement: No keyword\nIt has no keyword.\n";
        Files.writeString(base.resolve("openspec/specs/own/spec.md"), malformed);
        Files.writeString(base.resolve("openspec/.local/demo/openspec/specs/cap-a/spec.md"), malformed);
        VfsUtil.markDirtyAndRefresh(false, false, false, own, clone);
        assertTrue("the planning tree's spec is inspected", inspect(own) > 0);
        assertEquals("the clone's spec is not", 0, inspect(clone));
        assertFalse(OpenSpecFileUtil.isLocalState(own, getProject()));
        assertTrue(OpenSpecFileUtil.isLocalState(clone, getProject()));
    }

    // ---- Helpers ----------------------------------------------------------------------------------------------------

    private int inspect(VirtualFile file) {
        return com.intellij.openapi.application.ReadAction.compute(() -> {
            var psi = com.intellij.psi.PsiManager.getInstance(getProject()).findFile(file);
            var problems = new com.johnnyblabs.openspec.validation.SpecFormatInspection().checkFile(psi,
                    com.intellij.codeInspection.InspectionManager.getInstance(getProject()), false);
            return problems == null ? 0 : problems.length;
        });
    }

    /**
     * A new change's default schema is the store's, where the pointer is followed ({@code new-change-schema}'s
     * {@code store-followed}: the change records {@code store-flow}). Before 1.9.0 {@code openspec schemas} lists the
     * project's schemas there, so the store's isn't called unknown; from 1.9.0 the list is the store's. Without the CLI
     * the scaffold writes the store's schema too.
     */
    public void testANewChangesDefaultIsTheStoresSchema() throws Exception {
        Path store = store("demo", "demo");
        Files.writeString(store.resolve("openspec/config.yaml"), "schema: store-flow\n");
        Files.createDirectories(base.resolve("openspec"));
        Files.writeString(base.resolve("openspec/config.yaml"), "store: demo\nschema: beta-flow\n");
        List<String> captured = com.johnnyblabs.openspec.util.FixtureVersions.versionsWith(
                "new-change-schema/scenarios.json", List.of("1.8.0", "1.9.0"));
        String before = com.johnnyblabs.openspec.util.FixtureVersions.below(captured, "1.9.0").getLast();
        String from = com.johnnyblabs.openspec.util.FixtureVersions.atLeast(captured, "1.9.0").getFirst();
        for (String version : List.of(before, from)) {
            com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeAvailable(
                    getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class), version);
            resolver.invalidate();
            resolveOffEdt();
            com.johnnyblabs.openspec.services.SchemaService schemas = new com.johnnyblabs.openspec.services.SchemaService(getProject());
            schemas.seedSchemaListForTest(listedBeside(before));   // the project's schemas, as a release before 1.9.0 lists them
            com.intellij.testFramework.ServiceContainerUtil.replaceService(getProject(),
                    com.johnnyblabs.openspec.services.SchemaService.class, schemas, getTestRootDisposable());
            com.johnnyblabs.openspec.util.CreationOptions.Built built = com.johnnyblabs.openspec.dialogs.SchemaChoice.gather(getProject());
            assertEquals(version, "store-flow (default)", built.items().get(built.selected()).label());
            assertEquals(com.johnnyblabs.openspec.util.ChangeCreation.DEFAULT, built.items().get(built.selected()).creation());
            if (version.equals(before)) {
                assertNull(version + " lists the project's schemas beside a store: not the CLI's refusal", built.notice());
            } else {
                assertNotNull("from 1.9.0 the list is the store's: one without store-flow is the CLI's refusal", built.notice());
                assertTrue(built.notice(), built.notice().contains(
                        ": Unknown schema 'store-flow'. Available: alpha-flow, beta-flow, spec-driven, zeta-flow. Pick"));
            }
        }
        com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeUnavailable(
                getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class));
        VirtualFile change = getProject().getService(com.johnnyblabs.openspec.scaffolding.ScaffoldingService.class)
                .createEmptyChange("add-thing", null);
        assertTrue(new String(change.findChild(".openspec.yaml").contentsToByteArray()).startsWith("schema: store-flow\n"));
    }

    /** A project with no store at all, before 1.9.0: its own list, so an unlisted default is the CLI's refusal. */
    public void testWithNoStoreAnUnlistedDefaultIsCalledUnknownBefore190() throws Exception {
        List<String> captured = com.johnnyblabs.openspec.util.FixtureVersions.versionsWith(
                "new-change-schema/scenarios.json", List.of("1.8.0", "1.9.0"));
        String before = com.johnnyblabs.openspec.util.FixtureVersions.below(captured, "1.9.0").getLast();
        com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeAvailable(
                getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class), before);
        com.johnnyblabs.openspec.services.SchemaService schemas = new com.johnnyblabs.openspec.services.SchemaService(getProject());
        schemas.seedSchemaListForTest(listedBeside(before));
        com.intellij.testFramework.ServiceContainerUtil.replaceService(getProject(),
                com.johnnyblabs.openspec.services.SchemaService.class, schemas, getTestRootDisposable());

        Files.createDirectories(base.resolve("openspec/changes"));
        Files.writeString(base.resolve("openspec/config.yaml"), "schema: missing-flow\n");
        VfsUtil.markDirtyAndRefresh(false, true, true, LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base));
        resolveOffEdt();
        assertFalse(resolver.snapshot().resolution().storeBacked());

        com.johnnyblabs.openspec.util.CreationOptions.Built built = com.johnnyblabs.openspec.dialogs.SchemaChoice.gather(getProject());
        assertEquals("missing-flow (default)", built.items().get(0).label());
        assertNotNull("no store: the project's own list, so the CLI's refusal on " + before, built.notice());
    }

    /**
     * The other side of the store gate: where the config read is the project's own, an unlisted default is the CLI's
     * refusal on any release, before 1.9.0 too. Also while the resolver's snapshot still names a store the project's
     * new planning tree has replaced: the config read is then the project's, not the store's.
     */
    public void testOnTheProjectsOwnRootAnUnlistedDefaultIsCalledUnknownBefore190() throws Exception {
        List<String> captured = com.johnnyblabs.openspec.util.FixtureVersions.versionsWith(
                "new-change-schema/scenarios.json", List.of("1.8.0", "1.9.0"));
        String before = com.johnnyblabs.openspec.util.FixtureVersions.below(captured, "1.9.0").getLast();
        com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeAvailable(
                getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class), before);
        com.johnnyblabs.openspec.services.SchemaService schemas = new com.johnnyblabs.openspec.services.SchemaService(getProject());
        schemas.seedSchemaListForTest(listedBeside(before));
        com.intellij.testFramework.ServiceContainerUtil.replaceService(getProject(),
                com.johnnyblabs.openspec.services.SchemaService.class, schemas, getTestRootDisposable());

        // A store the project points to, resolved; then a planning tree appears beside the pointer, which makes the
        // project's own openspec/ the root, before the resolver has looked again.
        store("demo", "demo");
        Files.createDirectories(base.resolve("openspec"));
        Files.writeString(base.resolve("openspec/config.yaml"), "store: demo\nschema: missing-flow\n");
        resolveOffEdt();
        assertTrue(resolver.snapshot().resolution().storeBacked());
        Files.createDirectories(base.resolve("openspec/changes"));
        VfsUtil.markDirtyAndRefresh(false, true, true, LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base));

        com.johnnyblabs.openspec.util.CreationOptions.Built built = com.johnnyblabs.openspec.dialogs.SchemaChoice.gather(getProject());
        assertEquals("missing-flow (default)", built.items().get(0).label());
        assertNotNull("the project's own config, so its list: the CLI's refusal on " + before, built.notice());
        assertTrue(built.notice(), built.notice().contains("Unknown schema 'missing-flow'."));
    }

    /** The {@code schemas --json} list captured for {@code store-followed} on {@code version}. */
    private static String listedBeside(String version) throws Exception {
        com.google.gson.JsonObject capture = com.google.gson.JsonParser.parseString(Files.readString(
                com.johnnyblabs.openspec.util.FixtureVersions.CLI.resolve(version).resolve("new-change-schema/scenarios.json")))
                .getAsJsonObject();
        for (com.google.gson.JsonElement e : capture.getAsJsonArray("layouts")) {
            if (e.getAsJsonObject().get("name").getAsString().equals("store-followed")) {
                return e.getAsJsonObject().getAsJsonObject("schemas").get("stdout").getAsString();
            }
        }
        throw new AssertionError("no store-followed layout on " + version);
    }

    /** A healthy store at {@code <machine>/stores/<dir>}, registered as {@code id}, with one main spec. */
    private Path store(String id, String dir) throws Exception {
        Path store = machine.resolve("stores").resolve(dir);
        Files.createDirectories(store.resolve(".openspec-store"));
        Files.writeString(store.resolve(".openspec-store/store.yaml"), "version: 1\nid: " + id + "\n");
        Files.createDirectories(store.resolve("openspec/specs/cap-a"));
        Files.createDirectories(store.resolve("openspec/changes/archive"));
        Files.writeString(store.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(store.resolve("openspec/specs/cap-a/spec.md"), SPEC);
        Path registry = machine.resolve("data/openspec/stores/registry.yaml");
        Files.createDirectories(registry.getParent());
        String existing = Files.exists(registry) ? Files.readString(registry) : "version: 1\nstores:\n";
        Files.writeString(registry, existing + "  " + id + ":\n    backend:\n      type: git\n      local_path: "
                + store.toString().replace('\\', '/') + "\n");
        return store;
    }

    private void pointAt(String id) throws Exception {
        Files.createDirectories(base.resolve("openspec"));
        Files.writeString(base.resolve("openspec/config.yaml"), "store: " + id + "\n");
    }

    private void resolveOffEdt() throws Exception {
        var work = ApplicationManager.getApplication().executeOnPooledThread(resolver::resolveNow);
        waitFor(work::isDone);
        work.get();
    }

    private static void waitFor(BooleanSupplier condition) throws InterruptedException {
        long end = System.currentTimeMillis() + 10_000;
        while (!condition.getAsBoolean() && System.currentTimeMillis() < end) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(10);
        }
        assertTrue("timed out", condition.getAsBoolean());
    }

    private List<String> watched() {
        return resolver.watchRequests().stream().map(LocalFileSystem.WatchRequest::getRootPath).toList();
    }

    private static String sys(Path p) {
        return p.toString().replace('\\', '/');
    }
}
