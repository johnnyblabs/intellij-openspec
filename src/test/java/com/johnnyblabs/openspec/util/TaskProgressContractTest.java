package com.johnnyblabs.openspec.util;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Contract test: a change's task counts against what each release's CLI reported for the same tree
 * ({@code fixtures/cli/<v>/task-progress/}, from {@code scripts/capture-task-progress.py}). With a CLI the plugin shows
 * the CLI's own counts, so its readers must read them on every release ({@link ChangeListCounts}, {@link ApplyState}).
 * With no CLI it counts as its target release does ({@link TaskFiles}), so that port must equal the target's counts.
 */
@CliFixtureSuite
class TaskProgressContractTest {

    static final List<String> RELEASES = TaskProgressCaptures.RELEASES;
    static final Set<String> PROJECTS = TaskProgressCaptures.PROJECTS;
    static final String NO_SCHEMA = TaskProgressCaptures.NO_SCHEMA;
    static final List<String> PRESET_RELEASES = TaskProgressCaptures.PRESET_RELEASES;
    static final Set<String> PRESET_PROJECTS = TaskProgressCaptures.PRESET_PROJECTS;
    /** The release from which {@code list} counts a schema's tracked files (before it, {@code tasks.md} only). */
    static final String TRACKED_LIST = "1.6.0";
    /**
     * Where 2.4 stops on what a preset or its schema sets, which the port doesn't check (recorded in
     * {@code docs/cli-parity.md}): the port still counts there.
     */
    static final Set<String> NOT_PORTED = TaskProgressCaptures.NOT_PORTED;
    /** Made unreadable only while the CLI ran: the captured tree holds its readable bytes, so the port can't replay it. */
    static final String UNREADABLE = "t-unreadable";

    /** The plugin's target release: the one its no-CLI counting follows. */
    static final String TARGET = CliFixtures.targetVersion();

    private static Path dir(String v, String project) {
        return FixtureVersions.CLI.resolve(v).resolve("task-progress").resolve(project);
    }

    private static CliRunner.CliResult result(Path json) throws IOException {
        Path exit = json.resolveSibling(json.getFileName().toString().replace(".json", ".exit"));
        return new CliRunner.CliResult(Integer.parseInt(Files.readString(exit).strip()), Files.readString(json), "");
    }

    /** Each change's {@code [completed, total]} straight from the captured JSON: the oracle. */
    private static Map<String, int[]> listed(String v, String project) throws IOException {
        Map<String, int[]> out = new TreeMap<>();
        for (var e : JsonParser.parseString(Files.readString(dir(v, project).resolve("list.json"))).getAsJsonObject()
                .getAsJsonArray("changes")) {
            JsonObject c = e.getAsJsonObject();
            out.put(c.get("name").getAsString(), new int[]{c.get("completedTasks").getAsInt(), c.get("totalTasks").getAsInt()});
        }
        return out;
    }

    private static List<String> applyChanges(String v, String project) throws IOException {
        try (Stream<Path> files = Files.list(dir(v, project).resolve("apply"))) {
            return files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".json"))
                    .map(n -> n.substring(0, n.length() - 5)).sorted().toList();
        }
    }

    @Test
    void everyReleaseCapturedEveryProject() throws IOException {
        for (String v : RELEASES) {
            assertEquals(v, Files.readString(FixtureVersions.CLI.resolve(v).resolve("task-progress/version.txt")).strip());
            Set<String> expected = new TreeSet<>(PROJECTS);
            expected.add(NO_SCHEMA);
            expected.add(TaskProgressCaptures.PATHS);
            if (PRESET_RELEASES.contains(v)) expected.addAll(PRESET_PROJECTS);
            try (Stream<Path> d = Files.list(FixtureVersions.CLI.resolve(v).resolve("task-progress"))) {
                assertEquals(expected, new TreeSet<>(d.filter(Files::isDirectory)
                        .map(p -> p.getFileName().toString()).toList()), v);
            }
            assertTrue(listed(v, "edges").size() >= 11 && listed(v, "tracks").size() >= 5, v + ": every case captured");
        }
    }

    /** With a CLI: {@code list --json}'s counts, read as each release wrote them. */
    @Test
    void theListReaderReadsEveryRelease() throws IOException {
        for (String v : RELEASES) {
            for (String project : PROJECTS) {
                Map<String, int[]> read = ChangeListCounts.read(result(dir(v, project).resolve("list.json")));
                assertNotNull(read, v + "/" + project);
                Map<String, int[]> oracle = listed(v, project);
                assertEquals(oracle.keySet(), read.keySet(), v + "/" + project);
                oracle.forEach((name, c) -> assertArrayEquals(c, read.get(name), v + "/" + project + "/" + name));
            }
        }
    }

    /** With a CLI: {@code instructions apply --json}'s progress and, from 1.13.2, whether tasks are tracked. */
    @Test
    void theApplyReaderReadsEveryRelease() throws IOException {
        int read = 0;
        for (String v : RELEASES) {
            for (String project : PROJECTS) {
                for (String change : applyChanges(v, project)) {
                    Path json = dir(v, project).resolve("apply").resolve(change + ".json");
                    var parsed = JsonParser.parseString(Files.readString(json));
                    if (!parsed.isJsonObject()) {
                        // The release failed the run (an unreadable tracked file before 1.13.2): no answer to read.
                        assertNull(ApplyState.read(result(json)), v + "/" + change);
                        continue;
                    }
                    JsonObject oracle = parsed.getAsJsonObject();
                    if (!oracle.has("progress")) continue;
                    ApplyState state = ApplyState.read(result(json));
                    assertNotNull(state, v + "/" + project + "/" + change);
                    JsonObject p = oracle.getAsJsonObject("progress");
                    assertEquals(p.get("total").getAsInt(), state.total(), v + "/" + change);
                    assertEquals(p.get("complete").getAsInt(), state.complete(), v + "/" + change);
                    Boolean tracking = oracle.has("taskTrackingConfigured") ? oracle.get("taskTrackingConfigured").getAsBoolean() : null;
                    assertEquals(tracking, state.taskTrackingConfigured(), v + "/" + change);
                    read++;
                }
            }
        }
        assertTrue(read >= 200, "apply answers read: " + read);
    }

    /** With no CLI: the target release's counts, from the same trees, byte for byte. */
    @Test
    void theNoCliPortCountsAsTheTargetRelease(@TempDir Path tmp) throws IOException {
        List<String> wrong = new ArrayList<>();
        for (String project : PROJECTS) {
            Path openspec = copyTree(dir(TARGET, project).resolve("openspec"), tmp.resolve(project).resolve("openspec"));
            for (Map.Entry<String, int[]> e : listed(TARGET, project).entrySet()) {
                if (e.getKey().equals(UNREADABLE)) continue;
                Path change = openspec.resolve("changes").resolve(e.getKey());
                int[] port = TaskFiles.count(TaskFiles.listSide(change, openspec));
                if (!java.util.Arrays.equals(e.getValue(), port)) {
                    wrong.add("list " + project + "/" + e.getKey() + ": " + java.util.Arrays.toString(e.getValue())
                            + " vs " + java.util.Arrays.toString(port));
                }
            }
            for (String name : applyChanges(TARGET, project)) {
                if (name.equals(UNREADABLE)) continue;
                JsonObject oracle = JsonParser.parseString(Files.readString(dir(TARGET, project).resolve("apply")
                        .resolve(name + ".json"))).getAsJsonObject();
                JsonObject p = oracle.getAsJsonObject("progress");
                ApplyState port = ApplyState.fromTrackedFiles(TaskFiles.applySide(openspec.resolve("changes").resolve(name), openspec).files());
                if (p.get("total").getAsInt() != port.total() || p.get("complete").getAsInt() != port.complete()) {
                    wrong.add("apply " + project + "/" + name + ": " + p + " vs " + port.complete() + "/" + port.total());
                }
                String state = oracle.get("state").getAsString();
                if (!state.equals(port.state().name().toLowerCase(java.util.Locale.ROOT))) {
                    wrong.add("apply " + project + "/" + name + ": state " + state + " vs " + port.state());
                }
                List<String> missing = new ArrayList<>();
                if (oracle.has("missingArtifacts")) oracle.getAsJsonArray("missingArtifacts").forEach(m -> missing.add(m.getAsString()));
                if (!missing.equals(port.missingArtifacts())) {
                    wrong.add("apply " + project + "/" + name + ": missing " + missing + " vs " + port.missingArtifacts());
                }
                boolean tracked = oracle.get("taskTrackingConfigured").getAsBoolean();
                if (tracked == Boolean.FALSE.equals(port.taskTrackingConfigured())) {
                    wrong.add("apply " + project + "/" + name + ": tracking " + tracked);
                }
            }
        }
        assertEquals(List.of(), wrong, String.join("\n", wrong));
    }

    /**
     * With no CLI, at each captured release (the {@code no-schema} project on all, the preset projects from 2.3.0): a change's preset decides its schema from 2.4.0, links the CLI stops on
     * give no count for any change, and a change file or preset the CLI can't read counts {@code tasks.md} for the list
     * and has no apply count. Each project is replayed with its collections, and a git collection's commit at
     * {@link PresetDownloads#collectionDir} under a data folder of the test's own.
     */
    @Test
    void theNoCliPortFollowsEachReleasesPresets(@TempDir Path tmp) throws IOException {
        List<String> wrong = new ArrayList<>();
        int counted = 0, listNoAnswer = 0, applyNoAnswer = 0, notPorted = 0;
        for (String v : RELEASES) {
            List<String> projects = new ArrayList<>();
            if (PRESET_RELEASES.contains(v)) projects.addAll(new TreeSet<>(PRESET_PROJECTS));
            // Its link climbs out of the project and needs the symbolic link the CLI ran from, which this copy can't
            // rebuild: TaskProgressPresetTest replays it through one.
            projects.remove(TaskProgressCaptures.SYMLINKED);
            projects.add(NO_SCHEMA);
            for (String project : projects) {
                Path root = copyTree(dir(v, project), tmp.resolve(v).resolve(project));
                Path openspec = root.resolve("openspec");
                Path data = tmp.resolve(v).resolve(project + "-data");
                Files.createDirectories(data);
                if (Files.isDirectory(root.resolve("data"))) copyTree(root.resolve("data"), data);
                TaskFiles.Reading reading = new TaskFiles.Reading(v, data);
                boolean stopped = !Files.readString(dir(v, project).resolve("list.exit")).strip().equals("0");
                Map<String, int[]> listed = listed(v, project);
                boolean difference = NOT_PORTED.contains(project) && stopped;
                if (difference) notPorted++;
                for (String change : applyChanges(v, project)) {
                    String where = v + " " + project + "/" + change;
                    Path changeDir = openspec.resolve("changes").resolve(change);
                    List<Path> listFiles = TaskFiles.listSide(changeDir, openspec, reading);
                    TaskFiles.ApplySide apply = TaskFiles.applySide(changeDir, openspec, reading);
                    if (difference) {
                        if (listFiles == null || !apply.answered()) wrong.add(where + ": a recorded difference now agrees");
                        continue;
                    }
                    if (stopped) {
                        if (listFiles != null) wrong.add("list " + where + ": the CLI stops, the port counts");
                        else listNoAnswer++;
                    } else if (CliVersion.atLeast(v, TRACKED_LIST) // before it, list counted only tasks.md: not ported
                            && !java.util.Arrays.equals(listed.get(change), TaskFiles.count(listFiles))) {
                        wrong.add("list " + where + ": " + java.util.Arrays.toString(listed.get(change)) + " vs "
                                + java.util.Arrays.toString(TaskFiles.count(listFiles)));
                    }
                    var parsed = JsonParser.parseString(Files.readString(dir(v, project).resolve("apply")
                            .resolve(change + ".json")));
                    // 1.4.0 refuses a change file in text, not JSON: no answer either way.
                    JsonObject oracle = parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
                    if (!oracle.has("progress")) {
                        if (apply.answered()) wrong.add("apply " + where + ": the CLI refuses, the port counts");
                        else applyNoAnswer++;
                        continue;
                    }
                    if (!apply.answered()) {
                        wrong.add("apply " + where + ": the CLI counts, the port has no answer");
                        continue;
                    }
                    JsonObject p = oracle.getAsJsonObject("progress");
                    ApplyState port = ApplyState.fromTrackedFiles(apply.files());
                    if (p.get("total").getAsInt() != port.total() || p.get("complete").getAsInt() != port.complete()) {
                        wrong.add("apply " + where + ": " + p + " vs " + port.complete() + "/" + port.total());
                    }
                    counted++;
                }
            }
        }
        assertEquals(List.of(), wrong, String.join("\n", wrong));
        // Neither a port that always counts nor one that never does passes.
        assertTrue(counted >= 40, "apply counts compared: " + counted);
        assertTrue(listNoAnswer >= 30, "list no-answers: " + listNoAnswer);
        assertTrue(applyNoAnswer >= 40, "apply no-answers: " + applyNoAnswer);
        assertEquals(2 * FixtureVersions.atLeast(PRESET_RELEASES, OperationLifecycle.PRESET_FLOOR).size(), notPorted,
                "the recorded differences are the only projects the port counts where the CLI stops");
    }

    /** With a CLI, a run the CLI stopped on its links reads as no counts. */
    @Test
    void aStoppedRunReadsAsNoCounts() throws IOException {
        int stopped = 0;
        for (String v : PRESET_RELEASES) {
            for (String project : PRESET_PROJECTS) {
                Path list = dir(v, project).resolve("list.json");
                if (Files.readString(dir(v, project).resolve("list.exit")).strip().equals("0")) continue;
                Map<String, int[]> read = ChangeListCounts.read(result(list));
                assertTrue(read == null || read.isEmpty(), v + "/" + project);
                for (String change : applyChanges(v, project)) {
                    assertNull(ApplyState.read(result(dir(v, project).resolve("apply").resolve(change + ".json"))),
                            v + "/" + project + "/" + change);
                }
                stopped++;
            }
        }
        assertTrue(stopped >= 30, "stopped projects: " + stopped);
    }

    /** A tracked file the CLI couldn't read (1.13.2+): its path and reason reach the reader, as Verify reports them. */
    @Test
    void anUnreadableTrackedFileIsReadWithItsReason() throws IOException {
        for (String v : FixtureVersions.atLeast(FixtureVersions.versionsWith("task-progress/tracks", List.of("1.13.2", "1.14.0", "2.3.0", "2.4.0", "2.4.1")), "1.13.2")) {
            ApplyState state = ApplyState.read(result(dir(v, "tracks").resolve("apply/t-unreadable.json")));
            assertNotNull(state, v);
            assertEquals(1, state.unavailableTrackingFiles().size(), v);
            String file = state.unavailableTrackingFiles().getFirst();
            assertTrue(file.startsWith("/fixture/demo-project/openspec/changes/t-unreadable/todo.md: EACCES"), v + ": " + file);
        }
    }

    /**
     * The files the plugin says each release's {@code instructions apply} reads (Apply's prompt and the panel's watched
     * file, at the detected release) against what that release read from the same tree: its tasks, in order, its
     * progress, and from 1.14.0 each task's {@code sourcePath}. Before 1.13.2 a glob {@code apply.tracks} is one path,
     * so it tracks nothing; from 1.13.2 it tracks every file it matches.
     */
    @Test
    void theApplySideReadsTracksAsEachReleaseDoes(@TempDir Path tmp) throws IOException {
        List<String> releases = FixtureVersions.versionsWith("task-progress/tracks", RELEASES);
        assertEquals(RELEASES, releases, "every release captured the tracks project");
        Set<String> globs = Set.of("t-nested-glob", "t-glob-tracks-unmatched", "t-glob-matches-nothing");
        List<String> wrong = new ArrayList<>();
        int globsBefore = 0;
        int globsFrom = 0;
        for (String v : releases) {
            Path openspec = copyTree(dir(v, "tracks").resolve("openspec"), tmp.resolve(v).resolve("openspec"));
            List<String> changes = applyChanges(v, "tracks");
            assertTrue(changes.containsAll(globs) && changes.size() >= 7, v + ": " + changes);
            for (String name : changes) {
                if (name.equals(UNREADABLE)) continue;
                JsonObject oracle = JsonParser.parseString(Files.readString(dir(v, "tracks").resolve("apply")
                        .resolve(name + ".json"))).getAsJsonObject();
                Path change = openspec.resolve("changes").resolve(name);
                TaskFiles.Reading reading = new TaskFiles.Reading(v, tmp.resolve("no-data"));
                TaskFiles.ApplySide side = TaskFiles.applySide(change, openspec, reading);
                String at = v + "/" + name;
                if (!side.answered()) {
                    wrong.add(at + ": no answer");
                    continue;
                }
                List<String> descriptions = new ArrayList<>();
                oracle.getAsJsonArray("tasks").forEach(t -> descriptions.add(t.getAsJsonObject().get("description").getAsString()));
                if (side.files() == null) {
                    if (!descriptions.isEmpty()) wrong.add(at + ": no tracking, but the release read " + descriptions);
                    if (!TaskFiles.trackedTaskFiles(change, openspec, reading).isEmpty()) wrong.add(at + ": names a file");
                    continue;
                }
                List<String> port = new ArrayList<>();
                for (Path f : side.files()) {
                    for (String line : Files.readString(f).split("\n")) {
                        java.util.regex.Matcher m = TASK.matcher(line);
                        if (m.matches()) port.add(m.group(1));
                    }
                }
                if (!descriptions.equals(port)) wrong.add(at + ": tasks " + descriptions + " vs " + port);
                JsonObject p = oracle.getAsJsonObject("progress");
                int[] counted = TaskFiles.count(side.files());
                if (counted[0] != p.get("complete").getAsInt() || counted[1] != p.get("total").getAsInt()) {
                    wrong.add(at + ": progress " + p + " vs " + java.util.Arrays.toString(counted));
                }
                List<String> sources = new ArrayList<>();
                oracle.getAsJsonArray("tasks").forEach(t -> {
                    JsonObject o = t.getAsJsonObject();
                    if (o.has("sourcePath")) {
                        String rel = change.getFileName() + "/";
                        String path = o.get("sourcePath").getAsString();
                        String file = path.substring(path.indexOf(rel) + rel.length());
                        if (!sources.contains(file)) sources.add(file);
                    }
                });
                List<String> named = side.files().stream()
                        .map(f -> change.relativize(f).toString().replace('\\', '/')).toList();
                if (CliVersion.atLeast(v, "1.14.0") && !sources.equals(named)) {
                    wrong.add(at + ": sourcePath " + sources + " vs " + named);
                }
                if (!named.equals(TaskFiles.trackedTaskFiles(change, openspec, reading))) {
                    wrong.add(at + ": a handoff names " + TaskFiles.trackedTaskFiles(change, openspec, reading) + " vs " + named);
                }
                String watched = TaskFiles.trackedTaskFile(change, openspec, reading);
                String expected = named.isEmpty() ? "tasks.md" : named.getFirst();
                if (!expected.equals(watched)) wrong.add(at + ": watched " + watched + " vs " + expected);
                if (globs.contains(name) && !name.equals("t-glob-matches-nothing")) {
                    if (CliVersion.atLeast(v, TaskFiles.GLOB_TRACKS_FLOOR)) globsFrom++;
                    else globsBefore++;
                }
            }
        }
        assertEquals(List.of(), wrong, String.join("\n", wrong));
        assertTrue(globsBefore >= 14 && globsFrom >= 10, globsBefore + " before, " + globsFrom + " from 1.13.2");
    }

    /** The {@code tracks-paths} cases, captured on every release. */
    private static final Set<String> PATH_CASES = Set.of("p-tracks-abs", "p-tracks-outside", "p-tracks-outside-absent",
            "p-tracks-outside-folder", "p-tracks-dotdot-inside", "p-tracks-nul", "p-tracks-empty", "p-tracks-dot",
            "p-tracks-backslash", "p-tracks-folder", "p-generates-abs", "p-template-outside");

    /**
     * A schema's path fields as each release reads them, with no CLI and at a detected release: from 1.8.0 a field that
     * isn't a relative path inside its folder refuses the schema (no apply answer, list counts tasks.md); before it the
     * value is joined as {@code path.join} joins it; before 1.13.2 a folder at the tracked path fails the run. Each
     * release's list count, apply answer, its tasks and the files a handoff names are compared with the capture.
     */
    @Test
    void theNoCliPortFollowsEachReleasesPathRules(@TempDir Path tmp) throws IOException {
        List<String> wrong = new ArrayList<>();
        int counted = 0, refusedFrom = 0, foldersBefore = 0, listed = 0;
        boolean windows = java.io.File.separatorChar == '\\';
        for (String v : RELEASES) {
            Path captured = dir(v, TaskProgressCaptures.PATHS);
            assertEquals(PATH_CASES, new TreeSet<>(applyChanges(v, TaskProgressCaptures.PATHS)), v);
            Path openspec = copyTree(captured.resolve("openspec"), tmp.resolve(v).resolve("openspec"));
            TaskFiles.Reading reading = new TaskFiles.Reading(v, tmp.resolve("no-data"));
            assertEquals("0", Files.readString(captured.resolve("list.exit")).strip(), v + ": list answers");
            Map<String, int[]> list = listed(v, TaskProgressCaptures.PATHS);
            for (String name : new TreeSet<>(PATH_CASES)) {
                if (windows && name.equals(TaskProgressCaptures.BACKSLASH) && !CliVersion.atLeast(v, "1.8.0")) continue;
                String at = v + "/" + name;
                Path change = openspec.resolve("changes").resolve(name);
                if (CliVersion.atLeast(v, TRACKED_LIST)) { // before it, list counted only tasks.md: not ported
                    int[] port = TaskFiles.count(TaskFiles.listSide(change, openspec, reading));
                    if (!java.util.Arrays.equals(list.get(name), port)) {
                        wrong.add("list " + at + ": " + java.util.Arrays.toString(list.get(name)) + " vs "
                                + java.util.Arrays.toString(port));
                    }
                    listed++;
                }
                var parsed = JsonParser.parseString(Files.readString(captured.resolve("apply").resolve(name + ".json")));
                JsonObject oracle = parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
                boolean failed = !Files.readString(captured.resolve("apply").resolve(name + ".exit")).strip().equals("0");
                TaskFiles.ApplySide side = TaskFiles.applySide(change, openspec, reading);
                if (failed || !oracle.has("progress")) {
                    if (side.answered()) wrong.add("apply " + at + ": the CLI fails, the port answers " + side.files());
                    else if (CliVersion.atLeast(v, TaskFiles.PATH_RULE_FLOOR)
                            && !name.equals("p-tracks-dot") && !name.equals("p-tracks-folder")) refusedFrom++;
                    else foldersBefore++;
                    // A handoff names nothing the CLI doesn't track.
                    if (!TaskFiles.trackedTaskFiles(change, openspec, reading).isEmpty()) {
                        wrong.add("apply " + at + ": a handoff names " + TaskFiles.trackedTaskFiles(change, openspec, reading));
                    }
                    continue;
                }
                if (!side.answered()) {
                    wrong.add("apply " + at + ": the CLI answers " + oracle.get("state") + ", the port none");
                    continue;
                }
                List<String> descriptions = new ArrayList<>();
                oracle.getAsJsonArray("tasks").forEach(o -> descriptions.add(o.getAsJsonObject().get("description").getAsString()));
                List<String> port = new ArrayList<>();
                for (Path f : side.files() == null ? List.<Path>of() : side.files()) {
                    for (String line : Files.readString(f).split("\n")) {
                        java.util.regex.Matcher m = TASK.matcher(line);
                        if (m.matches()) port.add(m.group(1));
                    }
                }
                if (!descriptions.equals(port)) wrong.add("apply " + at + ": tasks " + descriptions + " vs " + port);
                JsonObject p = oracle.getAsJsonObject("progress");
                ApplyState state = ApplyState.fromTrackedFiles(side.files());
                if (!oracle.get("state").getAsString().equals(state.state().name().toLowerCase(java.util.Locale.ROOT))
                        || p.get("total").getAsInt() != state.total() || p.get("complete").getAsInt() != state.complete()) {
                    wrong.add("apply " + at + ": " + oracle.get("state") + " " + p + " vs " + state.state() + " "
                            + state.complete() + "/" + state.total());
                }
                List<String> named = side.files() == null ? List.of() : side.files().stream()
                        .map(f -> change.relativize(f).toString().replace('\\', '/')).toList();
                if (!named.equals(TaskFiles.trackedTaskFiles(change, openspec, reading))) {
                    wrong.add("apply " + at + ": a handoff names " + TaskFiles.trackedTaskFiles(change, openspec, reading));
                }
                counted++;
            }
        }
        assertEquals(List.of(), wrong, String.join("\n", wrong));
        // The captured outcomes, exactly (a release added to RELEASES changes them). From 1.8.0 (8 releases) the 10
        // cases that aren't a folder inside the change are refused. A folder fails the run: the 3 folders (., todo.md/,
        // ../p-tracks-abs) on the 5 releases before 1.8.0, and the 2 inside the change on 1.8.0, 1.13.0 and 1.13.1.
        int windowsSkips = windows ? 5 : 0;
        assertEquals(10 * 8, refusedFrom, "refused from 1.8.0");
        assertEquals(3 * 5 + 2 * 3, foldersBefore, "a folder at the tracked path before 1.13.2");
        assertEquals(13 * 12 - 80 - 21 - windowsSkips, counted, "apply answers compared");
        // List is compared from 1.6.0 (10 releases); the backslash case is skipped on Windows on 1.6.0 and 1.7.0.
        assertEquals(10 * 12 - (windows ? 2 : 0), listed, "list counts compared");
    }

    /** A task line as the tracks project writes them: one marker, one box, its text. */
    private static final java.util.regex.Pattern TASK = java.util.regex.Pattern.compile("^- \\[.\\] (.+)$");

    /** The boundaries the plugin no longer ports, captured on both sides, so the readers above see each one. */
    @Test
    void theBoundariesAreCapturedOnBothSides() throws IOException {
        assertBoundary("edges", "e-indented", "1.7.0", "1.8.0");
        assertBoundary("edges", "e-tilde", "1.13.0", "1.13.1");
        assertBoundary("edges", "e-link-after-box", "1.13.0", "1.13.1");
        assertBoundary("tracks", "t-todo-file", "1.5.0", "1.6.0");
        // A path field the CLI refuses from 1.8.0: apply answers before and fails from it, and list's count changes.
        for (String change : List.of("p-tracks-abs", "p-tracks-outside", "p-tracks-dotdot-inside", "p-tracks-empty",
                "p-generates-abs", "p-template-outside")) {
            assertEquals("0", applyExit("1.7.0", change), change + " at 1.7.0");
            assertEquals("1", applyExit("1.8.0", change), change + " at 1.8.0");
        }
        assertBoundary(TaskProgressCaptures.PATHS, "p-tracks-abs", "1.7.0", "1.8.0");
        // A folder at the tracked path fails the run before 1.13.2 and is a missing file from it.
        for (String change : List.of("p-tracks-folder", "p-tracks-dot")) {
            assertEquals("1", applyExit("1.13.1", change), change + " at 1.13.1");
            assertEquals("0", applyExit("1.13.2", change), change + " at 1.13.2");
        }
        // apply reads a glob's files from 1.13.2
        for (String change : List.of("t-nested-glob", "t-glob-tracks-unmatched")) {
            int[] before = applyProgress("1.13.1", "tracks", change);
            int[] after = applyProgress("1.13.2", "tracks", change);
            assertFalse(java.util.Arrays.equals(before, after), change + ": 1.13.1 vs 1.13.2");
        }
    }

    private static void assertBoundary(String project, String change, String before, String after) throws IOException {
        assertFalse(java.util.Arrays.equals(listed(before, project).get(change), listed(after, project).get(change)),
                change + ": " + before + " vs " + after);
    }

    private static String applyExit(String v, String change) throws IOException {
        return Files.readString(dir(v, TaskProgressCaptures.PATHS).resolve("apply").resolve(change + ".exit")).strip();
    }

    private static int[] applyProgress(String v, String project, String change) throws IOException {
        JsonObject p = JsonParser.parseString(Files.readString(dir(v, project).resolve("apply").resolve(change + ".json")))
                .getAsJsonObject().getAsJsonObject("progress");
        return new int[]{p.get("complete").getAsInt(), p.get("total").getAsInt()};
    }

    /** Copies a captured tree byte for byte (CRLF, BOM and lone-CR lines are the input under test). */
    private static Path copyTree(Path from, Path to) throws IOException {
        try (Stream<Path> files = Files.walk(from)) {
            for (Path p : files.toList()) {
                Path target = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(target);
                else Files.copy(p, target);
            }
        }
        return to;
    }
}
