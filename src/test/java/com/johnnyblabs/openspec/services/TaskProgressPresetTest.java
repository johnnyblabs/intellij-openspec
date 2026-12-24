package com.johnnyblabs.openspec.services;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.util.TaskFiles;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * With no CLI, what the change node, Bulk Archive and the workflow panel show for a preset change, replayed from the
 * captured projects ({@code fixtures/cli/<v>/task-progress/preset*}): the counts the CLI gave, and no count where it gave
 * none. Expected values come from the captures.
 */
@CliFixtureSuite
class TaskProgressPresetTest {

    static final List<String> RELEASES = FixtureVersions.versionsWith("task-progress/presets", List.of("2.3.0", "2.4.0", "2.4.1"));
    static final String PRESETS = FixtureVersions.atLeast(RELEASES, "2.4.0").getLast();
    static final String BEFORE = FixtureVersions.below(RELEASES, "2.4.0").getLast();

    @TempDir
    Path tmp;

    private static Path captured(String v, String project) {
        return FixtureVersions.CLI.resolve(v).resolve("task-progress").resolve(project);
    }

    /** The project's tree and collections, copied, with its downloaded commit (if any) under a data folder. */
    private record Copy(Path openspec, TaskFiles.Reading reading, List<Change> changes) {
    }

    private Copy copy(String v, String project) throws IOException {
        Path root = tmp.resolve(v).resolve(project);
        copyTree(captured(v, project), root);
        Path data = tmp.resolve(v).resolve(project + "-data");
        Files.createDirectories(data);
        if (Files.isDirectory(root.resolve("data"))) copyTree(root.resolve("data"), data);
        Path openspec = root.resolve("openspec");
        List<Change> changes = new ArrayList<>();
        try (Stream<Path> dirs = Files.list(openspec.resolve("changes"))) {
            dirs.filter(Files::isDirectory).sorted().forEach(d -> changes.add(new Change(d.getFileName().toString(), d.toString())));
        }
        return new Copy(openspec, new TaskFiles.Reading(v, data), changes);
    }

    private static Map<String, int[]> listed(String v, String project) throws IOException {
        Map<String, int[]> out = new TreeMap<>();
        for (var e : JsonParser.parseString(Files.readString(captured(v, project).resolve("list.json"))).getAsJsonObject()
                .getAsJsonArray("changes")) {
            JsonObject c = e.getAsJsonObject();
            out.put(c.get("name").getAsString(), new int[]{c.get("completedTasks").getAsInt(), c.get("totalTasks").getAsInt()});
        }
        return out;
    }

    private static JsonObject applied(String v, String project, String change) throws IOException {
        return JsonParser.parseString(Files.readString(captured(v, project).resolve("apply").resolve(change + ".json")))
                .getAsJsonObject();
    }

    private static void assertCounts(Map<String, int[]> expected, Map<String, int[]> actual, String where) {
        assertEquals(expected.keySet(), actual.keySet(), where);
        expected.forEach((name, c) -> assertArrayEquals(c, actual.get(name), where + "/" + name));
    }

    @Test
    void aPresetChangeIsCountedWithItsPresetsSchema() throws IOException {
        Copy c = copy(PRESETS, "presets");
        assertCounts(listed(PRESETS, "presets"), TaskProgress.diskListCounts(c.openspec, c.changes, c.reading), PRESETS);
        for (Change change : c.changes) {
            JsonObject p = applied(PRESETS, "presets", change.getName()).getAsJsonObject("progress");
            TaskProgress.ApplyCounts counts = TaskProgress.diskApplyCounts(Path.of(change.getPath()), c.openspec, c.reading);
            assertNotNull(counts, change.getName());
            assertEquals(p.get("complete").getAsInt(), counts.complete(), change.getName());
            assertEquals(p.get("total").getAsInt(), counts.total(), change.getName());
        }
    }

    @Test
    void beforePresetsTheChangesOwnSchemaCounts() throws IOException {
        Copy c = copy(BEFORE, "presets");
        assertCounts(listed(BEFORE, "presets"), TaskProgress.diskListCounts(c.openspec, c.changes, c.reading), BEFORE);
    }

    /** One linked preset the CLI can't load stops every command: no change has a count, the plain one included. */
    @Test
    void whereTheCliStopsNoChangeHasACount() throws IOException {
        for (String project : List.of("preset-no-file", "preset-repo-missing", "preset-bad-repo-url")) {
            assertNotEquals("0", Files.readString(captured(PRESETS, project).resolve("list.exit")).strip(), project);
            Copy c = copy(PRESETS, project);
            assertEquals(Map.of(), TaskProgress.diskListCounts(c.openspec, c.changes, c.reading), project);
            for (Change change : c.changes) {
                assertNull(TaskProgress.diskApplyCounts(Path.of(change.getPath()), c.openspec, c.reading),
                        project + "/" + change.getName());
            }
        }
    }

    /** A preset no link uses: list counts tasks.md, apply refuses that change alone. */
    @Test
    void aChangeTheCliRefusesHasAListCountButNoApplyCount() throws IOException {
        Copy c = copy(PRESETS, "preset-not-linked");
        assertCounts(listed(PRESETS, "preset-not-linked"), TaskProgress.diskListCounts(c.openspec, c.changes, c.reading),
                "preset-not-linked");
        for (Change change : c.changes) {
            boolean refused = !applied(PRESETS, "preset-not-linked", change.getName()).has("progress");
            assertEquals(refused, TaskProgress.diskApplyCounts(Path.of(change.getPath()), c.openspec, c.reading) == null,
                    change.getName());
        }
        assertTrue(c.changes.stream().anyMatch(ch -> ch.getName().equals("p-not-linked")));
    }

    /** The workflow panel's link: the preset's tracked file from 2.4.0, the change's own before it. */
    @Test
    void thePanelLinksThePresetsTrackedFile() throws IOException {
        Copy at = copy(PRESETS, "presets");
        Path change = at.openspec.resolve("changes/p-collection-schema");
        assertEquals("todo.md", TaskFiles.trackedTaskFile(change, at.openspec, at.reading));
        Copy before = copy(BEFORE, "presets");
        assertEquals("tasks.md", TaskFiles.trackedTaskFile(before.openspec.resolve("changes/p-collection-schema"),
                before.openspec, before.reading));
        Copy stopped = copy(PRESETS, "preset-repo-missing");
        assertEquals("tasks.md", TaskFiles.trackedTaskFile(stopped.openspec.resolve("changes/p-collection-schema"),
                stopped.openspec, stopped.reading), "no answer: tasks.md, as before");
    }

    /** The panel reads at the detected CLI's release, else the target: a detected 2.3 CLI links tasks.md, 2.4 the preset's. */
    @Test
    void thePanelsReleaseIsTheDetectedCLIs() throws IOException {
        Copy at = copy(PRESETS, "presets");
        Path change = at.openspec.resolve("changes/p-collection-schema");
        assertEquals(PRESETS, TaskFiles.Reading.detected(detected(true, PRESETS)).release());
        assertEquals(BEFORE, TaskFiles.Reading.detected(detected(true, BEFORE)).release());
        String target = com.johnnyblabs.openspec.util.PluginVersions.targetCliVersion();
        assertEquals(target, TaskFiles.Reading.detected(detected(false, PRESETS)).release(), "no CLI: the target");
        assertEquals(target, TaskFiles.Reading.detected(null).release());
        assertEquals("todo.md", TaskFiles.trackedTaskFile(change, at.openspec,
                new TaskFiles.Reading(TaskFiles.Reading.detected(detected(true, PRESETS)).release(), at.reading.dataDir())));
        assertEquals("tasks.md", TaskFiles.trackedTaskFile(change, at.openspec,
                new TaskFiles.Reading(TaskFiles.Reading.detected(detected(true, BEFORE)).release(), at.reading.dataDir())));
    }

    /** Apply's prompt and the panel's watched file read at the detected CLI's release: a 1.13.1 CLI reads a glob literally. */
    @Test
    void theTrackedFilesAreReadAtTheProjectsDetectedRelease() {
        com.intellij.openapi.project.Project project = org.mockito.Mockito.mock(com.intellij.openapi.project.Project.class);
        CliDetectionService detection = detected(true, "1.13.1");
        org.mockito.Mockito.when(project.getService(CliDetectionService.class)).thenReturn(detection);
        assertEquals("1.13.1", TaskProgress.reading(project).release());
        CliDetectionService none = detected(false, "1.13.1");
        org.mockito.Mockito.when(project.getService(CliDetectionService.class)).thenReturn(none);
        assertEquals(com.johnnyblabs.openspec.util.PluginVersions.targetCliVersion(), TaskProgress.reading(project).release(), "no CLI: the target");
    }

    private static CliDetectionService detected(boolean available, String version) {
        CliDetectionService d = org.mockito.Mockito.mock(CliDetectionService.class);
        org.mockito.Mockito.when(d.isAvailable()).thenReturn(available);
        org.mockito.Mockito.when(d.getDetectedVersion()).thenReturn(available ? version : null);
        return d;
    }

    /**
     * A project opened through a symbolic link at another depth, as captured ({@code preset-symlinked-project}): its
     * {@code ../../team-presets} link names the collection beside the real project, as the CLI resolves it from the
     * root's real path, not the decoy beside the link. On every captured release, including 2.3.0 (presets ignored).
     */
    @Test
    void aProjectOpenedThroughALinkResolvesItsPresetsFromTheRealProject() throws IOException {
        for (String v : FixtureVersions.versionsWith("task-progress/preset-symlinked-project", RELEASES)) {
            Path captured = captured(v, "preset-symlinked-project");
            Path real = tmp.resolve(v).resolve("real").resolve("demo-project");
            copyTree(captured.resolve("openspec"), real.resolve("openspec"));
            copyTree(captured.resolve("team-presets"), real.getParent().resolve("team-presets"));
            Path via = Files.createDirectories(tmp.resolve(v).resolve("via").resolve("nested"));
            copyTree(captured.resolve("via-team-presets"), via.resolve("team-presets"));
            com.johnnyblabs.openspec.util.SymlinkProbe.requireLinks(tmp);
            Files.createSymbolicLink(via.resolve("demo-project"), real);
            Path openspec = via.resolve("demo-project").resolve("openspec");
            List<Change> changes = new ArrayList<>();
            try (Stream<Path> dirs = Files.list(openspec.resolve("changes"))) {
                dirs.filter(Files::isDirectory).sorted().forEach(d -> changes.add(new Change(d.getFileName().toString(), d.toString())));
            }
            TaskFiles.Reading reading = new TaskFiles.Reading(v, Files.createDirectories(tmp.resolve(v).resolve("data")));
            assertCounts(listed(v, "preset-symlinked-project"), TaskProgress.diskListCounts(openspec, changes, reading), v);
            for (Change change : changes) {
                JsonObject p = applied(v, "preset-symlinked-project", change.getName()).getAsJsonObject("progress");
                TaskProgress.ApplyCounts counts = TaskProgress.diskApplyCounts(Path.of(change.getPath()), openspec, reading);
                assertNotNull(counts, v + " " + change.getName());
                assertEquals(p.get("total").getAsInt(), counts.total(), v + " " + change.getName());
                assertEquals(p.get("complete").getAsInt(), counts.complete(), v + " " + change.getName());
            }
        }
    }

    private static void copyTree(Path from, Path to) throws IOException {
        try (Stream<Path> files = Files.walk(from)) {
            for (Path p : files.toList()) {
                Path target = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(target);
                else Files.copy(p, target);
            }
        }
    }
}
