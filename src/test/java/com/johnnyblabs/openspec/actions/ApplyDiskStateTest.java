package com.johnnyblabs.openspec.actions;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.ApplyState;
import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.util.OperationLifecycle;
import com.johnnyblabs.openspec.util.TaskFiles;
import com.johnnyblabs.openspec.util.TaskProgressCaptures;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Apply with no CLI ({@link OpenSpecApplyAction#diskState}), replayed on every captured release whose reading the
 * release decides: each preset project ({@code fixtures/cli/<v>/task-progress/preset*}) on the preset releases, and
 * {@code no-schema} on all. Where {@code instructions apply} answered, the state, total and complete are the CLI's;
 * where it exited non-zero or gave no progress, there is no state, never "ready with no tracking", which would let
 * Apply go ahead on a count the CLI never gives.
 * <p>
 * These captures hold no {@code blocked} answer, no missing artifact and no {@code taskTrackingConfigured: false}, so
 * those paths stay with {@code ApplyStateOnDiskTest} and {@code ApplyStateContractTest}.
 * <p>
 * The grammar trees aren't replayed per release: with no CLI the plugin counts with the target's grammar on every
 * release, and with one it reads the CLI's counts. {@code TaskProgressContractTest} replays both.
 */
@CliFixtureSuite
class ApplyDiskStateTest {

    @TempDir
    Path tmp;

    @Test
    void everyAnswerIsTheCLIsAndEveryRefusalIsNone() throws IOException {
        List<String> wrong = new ArrayList<>();
        int ready = 0, allDone = 0, none = 0, noSchemaNone = 0, differences = 0;
        for (String v : TaskProgressCaptures.RELEASES) {
            List<String> projects = new ArrayList<>();
            if (TaskProgressCaptures.PRESET_RELEASES.contains(v)) {
                projects.addAll(new TreeSet<>(TaskProgressCaptures.PRESET_PROJECTS));
                projects.remove(TaskProgressCaptures.SYMLINKED);
            }
            projects.add(TaskProgressCaptures.NO_SCHEMA);
            projects.add(TaskProgressCaptures.PATHS);
            for (String project : projects) {
                Path captured = TaskProgressCaptures.dir(v, project);
                Path root = TaskProgressCaptures.copyTree(captured, tmp.resolve(v).resolve(project));
                Path data = Files.createDirectories(tmp.resolve(v).resolve(project + "-data"));
                // A git collection's commit, where the CLI downloads it.
                if (Files.isDirectory(root.resolve("data"))) TaskProgressCaptures.copyTree(root.resolve("data"), data);
                TaskFiles.Reading reading = new TaskFiles.Reading(v, data);
                boolean stopped = !Files.readString(captured.resolve("list.exit")).strip().equals("0");
                boolean difference = TaskProgressCaptures.NOT_PORTED.contains(project) && stopped;
                if (difference) differences++;
                for (String change : TaskProgressCaptures.applyChanges(v, project)) {
                    String where = v + " " + project + "/" + change;
                    if (change.equals(TaskProgressCaptures.BACKSLASH) && java.io.File.separatorChar == '\\'
                            && !com.johnnyblabs.openspec.util.CliVersion.atLeast(v, "1.8.0")) {
                        continue; // captured on POSIX, where the backslash is a name of its own
                    }
                    ApplyState state = OpenSpecApplyAction.diskState(root.resolve("openspec/changes").resolve(change),
                            root.resolve("openspec"), reading);
                    if (difference) {
                        // Recorded in docs/cli-parity.md: the port counts where 2.4 stops. Agreeing means it's fixed.
                        if (state == null) wrong.add(where + ": a recorded difference now agrees; remove it");
                        continue;
                    }
                    int exit = Integer.parseInt(Files.readString(captured.resolve("apply").resolve(change + ".exit")).strip());
                    JsonElement parsed = JsonParser.parseString(Files.readString(captured.resolve("apply").resolve(change + ".json")));
                    // 1.4.0 refuses a change file in text, not JSON: no answer either way.
                    JsonObject oracle = parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
                    if (exit != 0 || !oracle.has("progress")) {
                        if (state != null) {
                            wrong.add(where + ": the CLI gives no state (exit " + exit + "), the port " + state.state()
                                    + " " + state.complete() + "/" + state.total());
                        } else {
                            none++;
                            if (project.equals(TaskProgressCaptures.NO_SCHEMA)) noSchemaNone++;
                        }
                        continue;
                    }
                    if (state == null) {
                        wrong.add(where + ": the CLI answers " + oracle.get("state").getAsString() + ", the port gives none");
                        continue;
                    }
                    JsonObject p = oracle.getAsJsonObject("progress");
                    String cliState = oracle.get("state").getAsString();
                    String portState = state.state().name().toLowerCase(Locale.ROOT);
                    if (!cliState.equals(portState) || p.get("total").getAsInt() != state.total()
                            || p.get("complete").getAsInt() != state.complete()) {
                        wrong.add(where + ": the CLI " + cliState + " " + p.get("complete") + "/" + p.get("total")
                                + ", the port " + portState + " " + state.complete() + "/" + state.total());
                    }
                    List<String> missing = new ArrayList<>();
                    if (oracle.has("missingArtifacts")) oracle.getAsJsonArray("missingArtifacts").forEach(m -> missing.add(m.getAsString()));
                    if (!missing.equals(state.missingArtifacts())) {
                        wrong.add(where + ": missing " + missing + " vs " + state.missingArtifacts());
                    }
                    // The port says false only for "ready with no tracking", and null otherwise.
                    if (oracle.has("taskTrackingConfigured") && oracle.get("taskTrackingConfigured").getAsBoolean()
                            != !Boolean.FALSE.equals(state.taskTrackingConfigured())) {
                        wrong.add(where + ": tracking " + oracle.get("taskTrackingConfigured") + " vs " + state.taskTrackingConfigured());
                    }
                    if (cliState.equals("all_done")) allDone++;
                    else ready++;
                }
            }
        }
        assertEquals(List.of(), wrong, String.join("\n", wrong));
        // The captured outcomes, exactly: a reader that always or never answers fails, and so does a lost capture.
        // Re-capturing changes them; update them from the run.
        // tracks-paths adds 55 answers (the backslash case's 5 before 1.8.0 are skipped on Windows) and 101 refusals.
        int backslashSkips = java.io.File.separatorChar == '\\' ? 5 : 0;
        assertEquals(143 + 55 - backslashSkips, ready, "ready and blocked answers compared");
        assertEquals(42, allDone, "all_done answers compared");
        assertEquals(192 + 101, none, "no-state answers compared");
        assertEquals(60, noSchemaNone, "no-schema refusals compared");
        assertEquals(2 * FixtureVersions.atLeast(TaskProgressCaptures.PRESET_RELEASES, OperationLifecycle.PRESET_FLOOR).size(),
                differences, "the recorded differences are the only projects the port answers where the CLI stops");
    }

    /**
     * The {@code lifecycle-apply} layouts on the newest release that captured them, rebuilt from each {@code layout.json}
     * and read through {@code diskState}: they hold the blocked answers the task-progress projects don't (a tracked file
     * with no task, a missing one, a glob that matches nothing).
     */
    @Test
    void theApplyLayoutsStateIsTheCLIs() throws IOException {
        String v = FixtureVersions.versionsWith("lifecycle-apply", List.of("2.3.0", "2.4.0", "2.4.1")).getLast();
        List<String> wrong = new ArrayList<>();
        List<String> states = new ArrayList<>();
        Path captures = FixtureVersions.CLI.resolve(v).resolve("lifecycle-apply");
        List<Path> layouts;
        try (java.util.stream.Stream<Path> d = Files.list(captures)) {
            layouts = d.filter(Files::isDirectory).sorted().toList();
        }
        for (Path layout : layouts) {
            String name = layout.getFileName().toString();
            JsonObject tree = JsonParser.parseString(Files.readString(layout.resolve("layout.json"))).getAsJsonObject();
            String cwd = tree.get("cwd").getAsString();
            Path root = tmp.resolve("layouts").resolve(name);
            for (JsonElement dir : tree.getAsJsonArray("dirs")) {
                Files.createDirectories(root.resolve(dir.getAsString().substring(cwd.length() + 1)));
            }
            for (var file : tree.getAsJsonObject("files").entrySet()) {
                Path target = root.resolve(file.getKey().substring(cwd.length() + 1));
                Files.createDirectories(target.getParent());
                Files.writeString(target, file.getValue().getAsString());
            }
            JsonObject oracle = JsonParser.parseString(Files.readString(layout.resolve("instructions-apply.json"))).getAsJsonObject();
            ApplyState state = OpenSpecApplyAction.diskState(root.resolve("openspec/changes/demo"), root.resolve("openspec"),
                    new TaskFiles.Reading(v, Files.createDirectories(tmp.resolve("layouts").resolve(name + "-data"))));
            String cliState = oracle.get("state").getAsString();
            JsonObject p = oracle.getAsJsonObject("progress");
            if (state == null) {
                wrong.add(name + ": the CLI answers " + cliState + ", the port gives none");
                continue;
            }
            String portState = state.state().name().toLowerCase(Locale.ROOT);
            if (!cliState.equals(portState) || p.get("total").getAsInt() != state.total()
                    || p.get("complete").getAsInt() != state.complete()) {
                wrong.add(name + ": the CLI " + cliState + " " + p.get("complete") + "/" + p.get("total") + ", the port "
                        + portState + " " + state.complete() + "/" + state.total());
            }
            states.add(cliState);
        }
        assertEquals(List.of(), wrong, String.join("\n", wrong));
        assertTrue(states.containsAll(List.of("blocked", "ready", "all_done")), states.toString());
    }

    /** Two refusals by name, on the newest preset release, so a re-capture that turns either into an answer shows. */
    @Test
    void theCliStopsOnTheseAndSoDoesThePort() throws IOException {
        String v = TaskProgressCaptures.PRESET_RELEASES.getLast();
        for (String[] pc : new String[][]{{"preset-no-file", "p-plain-schema"}, {"preset-not-linked", "p-not-linked"}}) {
            Path captured = TaskProgressCaptures.dir(v, pc[0]);
            assertNotEquals("0", Files.readString(captured.resolve("apply").resolve(pc[1] + ".exit")).strip(),
                    pc[0] + ": the CLI refuses");
            Path root = TaskProgressCaptures.copyTree(captured, tmp.resolve(pc[0]));
            Path data = Files.createDirectories(tmp.resolve(pc[0] + "-data"));
            assertNull(OpenSpecApplyAction.diskState(root.resolve("openspec/changes").resolve(pc[1]), root.resolve("openspec"),
                    new TaskFiles.Reading(v, data)), pc[0] + "/" + pc[1]);
        }
    }
}
