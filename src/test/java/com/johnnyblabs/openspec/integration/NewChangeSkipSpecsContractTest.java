package com.johnnyblabs.openspec.integration;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.johnnyblabs.openspec.coordination.CoordinationPaths;
import com.johnnyblabs.openspec.root.OpenSpecRootResolver;
import com.johnnyblabs.openspec.root.RootResolver;
import com.johnnyblabs.openspec.scaffolding.ScaffoldingService;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;
import com.johnnyblabs.openspec.validation.ValidationRelease;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Without a CLI, {@link ScaffoldingService#createEmptyChange} writes the {@code .openspec.yaml} {@code openspec new
 * change} writes: from 1.10.0 {@code skip_specs: true} after {@code created:} when the change's schema (the project's,
 * else the user's) has no artifact that generates specs. The oracle is {@code fixtures/cli/<v>/new-change-skip-specs/
 * cases.json} ({@code scripts/capture-new-change-skip-specs.py}): each case's schemas, byte for byte, its config, the
 * run, and the metadata written. The cases the CLI refuses the plugin creates, as it has no schema list; they get no
 * marker.
 */
public class NewChangeSkipSpecsContractTest extends OpenSpecIntegrationTestBase {

    private static final Set<String> CASES = Set.of("no-specs", "dot-specs", "backslash", "up-dir", "absolute", "bare-specs",
            "nested", "config", "config-yaml-suffix", "yaml-suffix", "user", "shadowed", "broken-shadow", "linked-out",
            "linked-in", "built-in", "unknown");
    /** Cases that need a symbolic link, which the in-memory file system can't hold: StoreRootPlatformTest replays them. */
    private static final Set<String> LINKED = Set.of("linked-out", "linked-in");
    /** Cases the CLI refuses on some release, where the plugin creates the change with no marker. */
    private static final Set<String> REFUSED_BY_THE_CLI = Set.of("up-dir", "absolute", "config-yaml-suffix", "yaml-suffix",
            "broken-shadow", "unknown");

    private Path data;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        data = Files.createTempDirectory("skip-specs-data");
        OpenSpecRootResolver.getInstance(getProject()).setInputsForTests(release -> new RootResolver.Inputs(
                data.resolve("config/openspec/config.json"),
                CoordinationPaths.resolve(Map.of("XDG_DATA_HOME", data.toString())::get, false, null), release));
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            // The light project is shared across test classes: leave no fake CLI or data folder behind.
            CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
            OpenSpecRootResolver.getInstance(getProject()).resetInputsForTests();
            com.intellij.openapi.util.io.FileUtil.delete(data);
        } finally {
            super.tearDown();
        }
    }

    private static List<String> releases() {
        return FixtureVersions.versionsWith("new-change-skip-specs/cases.json",
                List.of("1.3.0", "1.9.0", "1.10.0", "2.0.0", "2.4.1"));
    }

    private static JsonObject cases(String release) throws IOException {
        return JsonParser.parseString(Files.readString(
                        FixtureVersions.CLI.resolve(release).resolve("new-change-skip-specs/cases.json")))
                .getAsJsonObject().getAsJsonObject("cases");
    }

    public void testEveryCaseWritesTheMetadataTheReleaseWrites() throws Exception {
        int replayed = 0;
        Set<String> refused = new TreeSet<>();
        for (String release : releases()) {
            CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), release);
            assertEquals(release, ValidationRelease.followed(getProject()));
            JsonObject cases = cases(release);
            assertEquals(release + ": the captured cases", new TreeSet<>(CASES), new TreeSet<>(cases.keySet()));
            for (String name : CASES) {
                JsonObject c = cases.getAsJsonObject(name);
                String label = release + " " + name;
                assertEquals(label + ": linked", LINKED.contains(name), c.has("link") && !c.get("link").isJsonNull());
                if (LINKED.contains(name)) continue;
                String written = replay(c);
                if (c.getAsJsonObject("run").get("exit").getAsInt() == 0) {
                    assertEquals(label, c.get("metadata").getAsString(), written);
                } else {
                    refused.add(name);
                    assertFalse(label + ": refused by the CLI, so no marker: " + written, written.contains("skip_specs"));
                }
                replayed++;
            }
        }
        assertEquals(releases().size() * (CASES.size() - LINKED.size()), replayed);
        assertEquals("the cases the CLI refuses on some release", REFUSED_BY_THE_CLI, refused);
    }

    /** The boundary is the first captured release that marks a schema with no specs artifact, and the one below doesn't. */
    public void testTheBoundaryIsTheCapturedOne() throws Exception {
        List<String> releases = releases();
        String first = null;
        for (String release : releases) {
            if (cases(release).getAsJsonObject("no-specs").get("metadata").getAsString().contains("skip_specs: true")) {
                first = release;
                break;
            }
        }
        assertEquals(ValidationRelease.NEW_CHANGE_SKIPS_SPECS, first);
        int at = releases.indexOf(first);
        assertTrue("the release below the boundary is captured", at > 0);
        assertEquals("1.9.0", releases.get(at - 1));
    }

    /** With no CLI the plugin follows its target release, which marks the change. */
    public void testWithNoCliItFollowsTheTarget() throws Exception {
        CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        String target = ValidationRelease.followed(getProject());
        assertTrue("the target is captured", releases().contains(target));
        JsonObject c = cases(target).getAsJsonObject("no-specs");
        assertEquals(c.get("metadata").getAsString(), replay(c));
        assertTrue(c.get("metadata").getAsString().contains("skip_specs: true"));
    }

    /** A project {@code schema.yaml} that is a folder decides, unread, so the user's schema of the name gives no marker. */
    public void testAProjectSchemaYamlThatIsAFolderGivesNoMarker() throws Exception {
        CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        JsonObject c = cases(ValidationRelease.followed(getProject())).getAsJsonObject("user");
        VirtualFile root = getOpenSpecRoot();
        WriteAction.runAndWait(() -> mkdirs(root, "schemas/nospecs/schema.yaml"));
        String written = replayKeeping(c, "schemas");
        assertFalse(written, written.contains("skip_specs"));
    }

    /** Builds the case's project and user schemas and config, creates {@code demo}, and returns its metadata. */
    private String replay(JsonObject c) throws Exception {
        return replayKeeping(c, null);
    }

    /** {@link #replay}, keeping the root's child {@code kept} as it is. */
    private String replayKeeping(JsonObject c, String kept) throws Exception {
        VirtualFile root = getOpenSpecRoot();
        com.intellij.openapi.util.io.FileUtil.delete(data.resolve("openspec"));
        JsonObject texts = c.getAsJsonObject("schemaTexts");
        WriteAction.runAndWait(() -> {
            for (VirtualFile child : root.getChildren()) {
                if (!child.getName().equals(kept)) child.delete(this);
            }
            write(root, "config.yaml", c.get("config").getAsString());
            mkdirs(root, "changes/archive");
            mkdirs(root, "specs");
            for (Map.Entry<String, JsonElement> e : texts.entrySet()) {
                String[] where = e.getKey().split("/", 2);
                if (where[0].equals("project")) {
                    write(mkdirs(root, "schemas/" + where[1]), "schema.yaml", e.getValue().getAsString());
                }
            }
        });
        for (Map.Entry<String, JsonElement> e : texts.entrySet()) {
            String[] where = e.getKey().split("/", 2);
            if (where[0].equals("user")) {
                Path dir = data.resolve("openspec/schemas").resolve(where[1]);
                Files.createDirectories(dir);
                Files.writeString(dir.resolve("schema.yaml"), e.getValue().getAsString(), StandardCharsets.UTF_8);
            }
        }
        assertEquals(root, OpenSpecFileUtil.getOpenSpecRoot(getProject()));
        JsonArray argv = c.getAsJsonArray("argv");
        String schema = null;
        for (int i = 3; i + 1 < argv.size(); i++) {
            if ("--schema".equals(argv.get(i).getAsString())) schema = argv.get(i + 1).getAsString();
        }
        VirtualFile change = getProject().getService(ScaffoldingService.class).createEmptyChange("demo", schema);
        return VfsUtilCore.loadText(change.findChild(".openspec.yaml")).replaceAll("(?m)^created: .*$", "created: <date>");
    }

    private void write(VirtualFile dir, String name, String text) throws IOException {
        dir.createChildData(this, name).setBinaryContent(text.getBytes(StandardCharsets.UTF_8));
    }

    private VirtualFile mkdirs(VirtualFile root, String rel) throws IOException {
        VirtualFile dir = root;
        for (String part : rel.split("/")) {
            VirtualFile child = dir.findChild(part);
            dir = child != null ? child : dir.createChildDirectory(this, part);
        }
        return dir;
    }
}
