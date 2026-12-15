package com.johnnyblabs.openspec.util;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.services.SkillToolList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The plugin's view of linked preset downloads, held to the CLI's (captured {@code <v>/preset-download/scenarios.json},
 * offline: every link points at an address that refuses connections, so a download fails at once after the CLI has
 * made the collection folder). From 2.4.0 {@link PresetDownloads#collectionDir} must name the folder the CLI made for
 * each link and the path at which a pre-placed commit was used, {@link PresetDownloads#downloadLine} must be the line
 * the CLI prints, and {@link CliFlags#preparesPresets} must name exactly the catalog commands that download. 2.3.0
 * downloads nothing.
 */
@CliFixtureSuite
class PresetDownloadContractTest {

    private static final String FIXTURE = "preset-download/scenarios.json";
    private static final Path DATA = Path.of("data");

    @TempDir
    Path tmp;

    @Test
    void theFolderEachReleaseDownloadsToIsTheOneThePluginWatches() throws IOException {
        for (String version : FixtureVersions.atLeast(versions(), "2.4.0")) {
            int pinned = 0;
            int named = 0;
            for (JsonObject s : scenarios(version)) {
                String name = s.get("name").getAsString();
                JsonArray links = s.getAsJsonArray("links");
                JsonObject first = links.get(0).getAsJsonObject();
                Path expected = PresetDownloads.collectionDir(DATA, trimmed(first), first.get("sha").getAsString());
                Set<String> collections = collections(s);
                if (name.endsWith("-refused") || name.equals("store-root-pointer-too")) {
                    assertEquals(Set.of(), collections, version + " " + name + ": the CLI refuses before downloading");
                } else if (s.getAsJsonArray("preplaced").isEmpty()) {
                    // A refused download: the folder the CLI made for the first link, and only that one.
                    assertEquals(Set.of(expected.getParent().getFileName().toString()), collections, version + " " + name);
                    named++;
                } else {
                    // The CLI used the commit at this path without downloading: the whole path, sha included.
                    assertEquals(DATA.relativize(expected).toString().replace('\\', '/'),
                            s.getAsJsonArray("preplaced").get(0).getAsString(), version + " " + name);
                    pinned++;
                }
            }
            // Every URL form, each pinned by a refused download and by a pre-placed commit.
            assertTrue(named >= 14, version + " named " + named);
            assertTrue(pinned >= 12, version + " pinned " + pinned);
        }
    }

    @Test
    void aPreplacedCommitIsNotPendingAndAMissingOneIs() throws IOException {
        for (String version : FixtureVersions.atLeast(versions(), "2.4.0")) {
            for (JsonObject s : scenarios(version)) {
                if (s.getAsJsonArray("preplaced").isEmpty() || !"project".equals(s.get("where").getAsString())) continue;
                String name = s.get("name").getAsString();
                // With every link placed, the run downloads nothing and succeeds; a second, missing link still fails.
                boolean allPlaced = s.getAsJsonArray("links").size() == s.getAsJsonArray("preplaced").size();
                for (JsonObject run : runs(s)) {
                    if (!allPlaced) continue;
                    assertEquals(0, run.get("exit").getAsInt(), version + " " + name + " " + run.get("args"));
                    assertFalse(run.get("stderr").getAsString().contains("Downloading"), version + " " + name);
                }
                String config = config(s.getAsJsonArray("links"));
                Path data = tmp.resolve(version + "-" + name);
                List<String> pendingRepos = pendingRepos(config, data);
                assertEquals(repos(s.getAsJsonArray("links")), pendingRepos, version + " " + name + " before placing");
                for (JsonElement placed : s.getAsJsonArray("preplaced")) {
                    Files.createDirectories(data.resolve(placed.getAsString()).resolve("presets"));
                }
                List<String> stillPending = pendingRepos(config, data);
                assertEquals(repos(s.getAsJsonArray("links")).subList(1, repos(s.getAsJsonArray("links")).size()),
                        stillPending, version + " " + name + " after placing the first link's commit");
            }
        }
    }

    @Test
    void theDownloadLineIsTheCliLineAndJsonRunsPrintNone() throws IOException {
        for (String version : FixtureVersions.atLeast(versions(), "2.4.0")) {
            int seen = 0;
            for (JsonObject s : scenarios(version)) {
                if (collections(s).isEmpty() || !s.getAsJsonArray("preplaced").isEmpty()) continue;
                JsonObject first = s.getAsJsonArray("links").get(0).getAsJsonObject();
                for (JsonObject run : runs(s)) {
                    String stderr = run.get("stderr").getAsString();
                    if (run.getAsJsonArray("args").toString().contains("--json")) {
                        assertFalse(stderr.contains("Downloading"), version + " " + s.get("name") + ": " + stderr);
                    } else {
                        assertTrue(stderr.lines().anyMatch(PresetDownloads.downloadLine(trimmed(first))::equals),
                                version + " " + s.get("name") + ": " + stderr);
                        seen++;
                    }
                }
            }
            assertTrue(seen >= 14, version + " " + seen);
        }
    }

    @Test
    void theCatalogNamesExactlyTheCommandsThatDownload() throws IOException {
        for (String version : versions()) {
            JsonObject capture = capture(version);
            Set<String> captured = new TreeSet<>();
            Set<String> downloading = new TreeSet<>();
            for (JsonElement e : capture.getAsJsonArray("commands")) {
                JsonObject c = e.getAsJsonObject();
                String command = catalogCommand(c.getAsJsonArray("args"));
                captured.add(command);
                boolean downloads = c.get("downloads").getAsBoolean();
                if (downloads) downloading.add(command);
                assertEquals(downloads, CliFlags.preparesPresets(command, version), version + " " + c.get("args"));
                // The line is only ever printed by a command that downloads.
                assertTrue(downloads || !c.get("line").getAsBoolean(), version + " " + c.get("args"));
            }
            for (Map.Entry<String, CliFlags.Range> command : CliFlags.commands().entrySet()) {
                if (command.getValue().includes(version)) {
                    assertTrue(captured.contains(command.getKey()), version + ": no capture of " + command.getKey());
                }
            }
            if (FixtureVersions.compare(version, "2.4.0") >= 0) {
                assertEquals(new TreeSet<>(CliFlags.presetPreparingCommands().keySet()), downloading, version);
            } else {
                assertEquals(Set.of(), downloading, version);
            }
        }
    }

    @Test
    void aStoppedDownloadLeavesAPartialCloneFrom24AndNothingBefore() throws IOException {
        for (String version : versions()) {
            JsonObject stopped = capture(version).getAsJsonObject("stopped");
            boolean downloads = FixtureVersions.compare(version, "2.4.0") >= 0;
            assertEquals(downloads, stopped.get("connected").getAsBoolean(), version);
            List<String> left = new ArrayList<>();
            stopped.getAsJsonArray("left").forEach(e -> left.add(e.getAsJsonObject().get("name").getAsString()));
            assertEquals(downloads ? List.of(".tmp-<random>") : List.of(), left, version);
        }
    }

    @Test
    void release23DownloadsNothing() throws IOException {
        List<String> before = FixtureVersions.below(versions(), "2.4.0");
        assertTrue(before.contains("2.3.0"), versions().toString());
        for (String version : before) {
            for (JsonObject s : scenarios(version)) {
                assertEquals(Set.of(), collections(s), version + " " + s.get("name"));
                for (JsonObject run : runs(s)) {
                    assertFalse(run.get("stderr").getAsString().contains("Downloading"), version + " " + s.get("name"));
                }
            }
        }
    }

    @Test
    void noRunMakesAFolderBeforeResolvingARoot() throws IOException {
        for (String version : versions()) {
            for (JsonObject s : scenarios(version)) {
                assertEquals(0, s.getAsJsonArray("created_by_version").size(), version + " " + s.get("name"));
            }
        }
    }

    private static List<String> versions() {
        List<String> versions = FixtureVersions.versionsWith(FIXTURE);
        assertTrue(versions.containsAll(List.of("2.3.0", "2.4.0", "2.4.1")), versions.toString());
        return versions;
    }

    private static JsonObject capture(String version) throws IOException {
        return JsonParser.parseString(Files.readString(FixtureVersions.CLI.resolve(version).resolve(FIXTURE)))
                .getAsJsonObject();
    }

    private static List<JsonObject> scenarios(String version) throws IOException {
        List<JsonObject> out = new ArrayList<>();
        capture(version).getAsJsonArray("scenarios").forEach(e -> out.add(e.getAsJsonObject()));
        assertTrue(out.size() >= 31, version + " " + out.size());
        return out;
    }

    private static List<JsonObject> runs(JsonObject scenario) {
        List<JsonObject> out = new ArrayList<>();
        scenario.getAsJsonArray("runs").forEach(e -> out.add(e.getAsJsonObject()));
        return out;
    }

    /** The collection folders (directly under {@code presets/}) the runs left. */
    private static Set<String> collections(JsonObject scenario) {
        Set<String> out = new TreeSet<>();
        for (JsonElement e : scenario.getAsJsonArray("created")) {
            String[] parts = e.getAsString().split("/");
            if (parts.length == 2) out.add(parts[1]);
        }
        return out;
    }

    private static String trimmed(JsonObject link) {
        return SkillToolList.jsTrim(link.get("repo").getAsString());
    }

    private static List<String> repos(JsonArray links) {
        List<String> out = new ArrayList<>();
        links.forEach(l -> out.add(trimmed(l.getAsJsonObject())));
        return out;
    }

    private static List<String> pendingRepos(String config, Path data) {
        return PresetDownloads.pending(config, data).stream().map(PresetDownloads.Pending::repo).toList();
    }

    /** The config the capture wrote for {@code links} ({@code yaml_links} in the capture script). */
    private static String config(JsonArray links) {
        Gson gson = new com.google.gson.GsonBuilder().disableHtmlEscaping().create();
        StringBuilder out = new StringBuilder("schema: spec-driven\npresets:\n");
        for (JsonElement e : links) {
            JsonObject link = e.getAsJsonObject();
            out.append("  - repo: ").append(gson.toJson(link.get("repo").getAsString())).append('\n')
                    .append("    sha: ").append(gson.toJson(link.get("sha").getAsString())).append('\n')
                    .append("    use: [").append(link.getAsJsonArray("use").get(0).getAsString()).append("]\n");
        }
        return out.toString();
    }

    /** The catalog command a captured run invokes: its first two words when the catalog has them, else its first. */
    private static String catalogCommand(JsonArray args) {
        String one = args.get(0).getAsString();
        if (args.size() > 1) {
            String two = one + " " + args.get(1).getAsString();
            if (CliFlags.commands().containsKey(two)) return two;
        }
        assertTrue(CliFlags.commands().containsKey(one), "not in the catalog: " + args);
        return one;
    }
}
