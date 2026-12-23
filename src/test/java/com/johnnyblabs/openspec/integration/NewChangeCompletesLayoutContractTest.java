package com.johnnyblabs.openspec.integration;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.command.CommandProcessor;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.VirtualFileManager;
import com.intellij.openapi.vfs.VirtualFileVisitor;
import com.intellij.openapi.vfs.newvfs.BulkFileListener;
import com.intellij.openapi.vfs.newvfs.events.VFileCreateEvent;
import com.intellij.openapi.vfs.newvfs.events.VFileEvent;
import com.johnnyblabs.openspec.scaffolding.ScaffoldingService;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;
import com.johnnyblabs.openspec.validation.ValidationRelease;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Without a CLI, {@link ScaffoldingService#createEmptyChange} leaves the tree {@code openspec new change} leaves. The
 * oracle is {@code fixtures/cli/<v>/new-change-layout/cases.json} ({@code scripts/capture-new-change-layout.py}): each
 * case's starting tree, the run, and the tree after it. From 1.5.0 the CLI completes the root ({@code specs/},
 * {@code changes/archive/}, a {@code config.yaml} when there is none); before, it writes only the change. The store
 * cases are replayed by {@code StoreRootPlatformTest}, which can set up a followed store.
 */
public class NewChangeCompletesLayoutContractTest extends OpenSpecIntegrationTestBase {

    /** The project cases; {@code store} and {@code store-config} need a registered store. */
    private static final Set<String> CASES = Set.of("no-config", "no-config-schema", "config-yml", "config-only",
            "exists", "refused-name");
    private static final Pattern SCHEMA = Pattern.compile("schema[: ']+'?([a-z0-9-]+)", Pattern.CASE_INSENSITIVE);
    private static final String FIXTURE_ROOT = "/fixture/demo-project/openspec";

    @Override
    protected void tearDown() throws Exception {
        try {
            // The light project is shared across test classes: leave no fake CLI behind.
            CliDetectionTestSupport.fakeUnavailable(detection());
        } finally {
            super.tearDown();
        }
    }

    private CliDetectionService detection() {
        return getProject().getService(CliDetectionService.class);
    }

    private static List<String> releases() {
        return FixtureVersions.versionsWith("new-change-layout/cases.json",
                List.of("1.3.0", "1.4.1", "1.5.0", "1.6.0", "2.0.0", "2.4.1"));
    }

    private static JsonObject cases(String release) throws IOException {
        return JsonParser.parseString(Files.readString(
                        FixtureVersions.CLI.resolve(release).resolve("new-change-layout/cases.json")))
                .getAsJsonObject().getAsJsonObject("cases");
    }

    public void testEveryCaseLeavesTheTreeTheReleaseLeaves() throws Exception {
        List<String> releases = releases();
        assertTrue("both sides of the 1.5.0 boundary are captured",
                releases.contains("1.4.1") && releases.contains("1.5.0"));
        int replayed = 0;
        for (String release : releases) {
            CliDetectionTestSupport.fakeAvailable(detection(), release);
            assertEquals(release, ValidationRelease.followed(getProject()));
            JsonObject cases = cases(release);
            Set<String> projectCases = new TreeSet<>(cases.keySet());
            projectCases.removeIf(name -> name.startsWith("store"));
            assertEquals(release + ": the captured project cases", new TreeSet<>(CASES), projectCases);
            for (String name : CASES) {
                replay(release + " " + name, cases.getAsJsonObject(name));
                replayed++;
            }
        }
        assertEquals(releases.size() * CASES.size(), replayed);
    }

    /** With no CLI at all the plugin follows its target release, and leaves what that release leaves. */
    public void testWithNoCliItFollowsTheTarget() throws Exception {
        CliDetectionTestSupport.fakeUnavailable(detection());
        String target = ValidationRelease.followed(getProject());
        assertTrue("the target is captured", releases().contains(target));
        replay("no CLI, no-config", cases(target).getAsJsonObject("no-config"));
        assertNotNull("the target completes the root", getOpenSpecRoot().findChild("specs"));
    }

    /** Every check runs before the first write: a refused schema leaves an empty openspec/ empty. */
    public void testARefusedSchemaWritesNothing() throws Exception {
        CliDetectionTestSupport.fakeUnavailable(detection());
        VirtualFile root = emptyRoot();
        try {
            getProject().getService(ScaffoldingService.class).createEmptyChange("demo", " alt");
            fail("an unwritable schema was accepted");
        } catch (IOException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("' alt'"));
        }
        assertEquals("nothing written, changes/ included", 0, root.getChildren().length);
    }

    /** As {@code new change} checks the schema before it finds the change exists, the schema's problem is reported. */
    public void testASchemaProblemIsReportedBeforeAnExistingChange() throws Exception {
        CliDetectionTestSupport.fakeUnavailable(detection());
        VirtualFile root = emptyRoot();
        WriteAction.runAndWait(() -> mkdirs(root, "changes/demo"));
        try {
            getProject().getService(ScaffoldingService.class).createEmptyChange("demo", " alt");
            fail("an unwritable schema was accepted");
        } catch (IOException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("' alt'"));
        }
        assertEquals("nothing written", List.of("changes"), List.of(root.getChildren()).stream().map(VirtualFile::getName).toList());
    }

    /** A file where the layout needs a folder is refused before anything is written, the change included. */
    public void testAFileWhereAFolderGoesIsRefusedFirst() throws Exception {
        CliDetectionTestSupport.fakeUnavailable(detection());
        VirtualFile root = emptyRoot();
        WriteAction.runAndWait(() -> {
            mkdirs(root, "changes");
            root.createChildData(this, "specs");
        });
        try {
            getProject().getService(ScaffoldingService.class).createEmptyChange("demo", null);
            fail("created with a file at specs");
        } catch (IOException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("specs is a file, not a folder"));
        }
        assertNull("no change written", root.findChild("changes").findChild("demo"));
        assertNull("no config written", root.findChild("config.yaml"));
    }

    /** The change and the completed layout are one command, so one undo removes them together. */
    public void testTheLayoutIsWrittenInTheChangesCommand() throws Exception {
        CliDetectionTestSupport.fakeUnavailable(detection());
        emptyRoot();
        List<String> outside = new ArrayList<>();
        List<String> created = new ArrayList<>();
        getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(VirtualFileManager.VFS_CHANGES,
                new BulkFileListener() {
                    @Override
                    public void before(@NotNull List<? extends @NotNull VFileEvent> events) {
                        for (VFileEvent event : events) {
                            if (!(event instanceof VFileCreateEvent create)) continue;
                            created.add(create.getChildName());
                            if (!"Create Change demo".equals(CommandProcessor.getInstance().getCurrentCommandName())) {
                                outside.add(create.getChildName());
                            }
                        }
                    }
                });
        getProject().getService(ScaffoldingService.class).createEmptyChange("demo", null);
        assertTrue(created.toString(), created.containsAll(List.of("changes", "demo", ".openspec.yaml", "specs",
                "archive", "config.yaml")));
        assertEquals("written outside the command", List.of(), outside);
    }

    // ---- Replay ----------------------------------------------------------------------------------------------------

    private void replay(String label, JsonObject c) throws Exception {
        VirtualFile root = emptyRoot();
        JsonArray argv = c.getAsJsonArray("argv");
        WriteAction.runAndWait(() -> {
            for (JsonElement folder : c.getAsJsonArray("folders")) mkdirs(root, relative(folder.getAsString()));
            if (c.has("projectSchema")) {
                mkdirs(root, "schemas/" + c.get("projectSchema").getAsString());
            }
            for (Map.Entry<String, JsonElement> file : c.getAsJsonObject("files").entrySet()) {
                String rel = relative(file.getKey());
                int slash = rel.lastIndexOf('/');
                VirtualFile dir = slash < 0 ? root : mkdirs(root, rel.substring(0, slash));
                VirtualFile f = dir.createChildData(this, rel.substring(slash + 1));
                f.setBinaryContent(file.getValue().getAsString().getBytes(StandardCharsets.UTF_8));
            }
        });
        String name = argv.get(2).getAsString();
        String schema = null;
        for (int i = 3; i + 1 < argv.size(); i++) {
            if ("--schema".equals(argv.get(i).getAsString())) schema = argv.get(i + 1).getAsString();
        }
        JsonObject run = c.getAsJsonObject("run");
        ScaffoldingService scaffolding = getProject().getService(ScaffoldingService.class);
        if (run.get("exit").getAsInt() == 0) {
            VirtualFile change = scaffolding.createEmptyChange(name, schema);
            Matcher m = SCHEMA.matcher(run.get("stdout").getAsString() + run.get("stderr").getAsString());
            assertTrue(label + ": the capture names the schema", m.find());
            String yaml = VfsUtilCore.loadText(change.findChild(".openspec.yaml"));
            assertTrue(label + ": " + yaml, yaml.contains("schema: " + m.group(1) + "\n"));
        } else {
            String stderr = run.get("stderr").getAsString();
            String message = stderr.substring(stderr.indexOf("✖ Error: ") + "✖ Error: ".length()).lines()
                    .findFirst().orElseThrow();
            try {
                scaffolding.createEmptyChange(name, schema);
                fail(label + ": created");
            } catch (IOException ex) {
                assertEquals(label, message, ex.getMessage().replace(root.getPath(), FIXTURE_ROOT));
            }
        }
        JsonObject after = c.getAsJsonObject("after");
        Map<String, String> expectedFiles = new TreeMap<>();
        for (Map.Entry<String, JsonElement> e : after.getAsJsonObject("files").entrySet()) {
            expectedFiles.put(e.getKey(), e.getValue().getAsString());
        }
        Set<String> expectedFolders = new TreeSet<>();
        for (JsonElement e : after.getAsJsonArray("folders")) expectedFolders.add(e.getAsString());
        Map<String, String> files = new TreeMap<>();
        Set<String> folders = new TreeSet<>();
        walk(root, files, folders);
        assertEquals(label + ": folders", expectedFolders, folders);
        assertEquals(label + ": files", expectedFiles, files);
    }

    /** The tree as the capture records it: under openspec/, a copied schema's own files left out, and a change's
     *  {@code .openspec.yaml} as its sorted keys ({@code created} is a date). */
    private static void walk(VirtualFile root, Map<String, String> files, Set<String> folders) {
        VfsUtilCore.visitChildrenRecursively(root, new VirtualFileVisitor<Void>() {
            @Override
            public boolean visitFile(@NotNull VirtualFile file) {
                if (file.equals(root)) return true;
                String rel = "openspec/" + VfsUtilCore.getRelativePath(file, root, '/');
                if (rel.startsWith("openspec/schemas/")) return false;
                if (file.isDirectory()) {
                    folders.add(rel);
                    return true;
                }
                try {
                    String text = VfsUtilCore.loadText(file);
                    if (file.getName().equals(".openspec.yaml")) {
                        Set<String> keys = new TreeSet<>();
                        text.lines().filter(l -> !l.isEmpty()).forEach(l -> keys.add(l.split(":")[0] + ":\n"));
                        text = String.join("", keys);
                    }
                    files.put(rel, text);
                } catch (IOException e) {
                    throw new AssertionError(rel, e);
                }
                return true;
            }
        });
    }

    /** The fixture's openspec/ with every child removed; it stays the resolved root. */
    private VirtualFile emptyRoot() throws Exception {
        VirtualFile root = getOpenSpecRoot();
        WriteAction.runAndWait(() -> {
            for (VirtualFile child : root.getChildren()) child.delete(this);
        });
        assertEquals(root, OpenSpecFileUtil.getOpenSpecRoot(getProject()));
        return root;
    }

    private static String relative(String path) {
        assertTrue(path, path.equals("openspec") || path.startsWith("openspec/"));
        return path.equals("openspec") ? "" : path.substring("openspec/".length());
    }

    private VirtualFile mkdirs(VirtualFile root, String rel) throws IOException {
        VirtualFile dir = root;
        if (rel.isEmpty()) return dir;
        for (String part : rel.split("/")) {
            VirtualFile child = dir.findChild(part);
            dir = child != null ? child : dir.createChildDirectory(this, part);
        }
        return dir;
    }
}
