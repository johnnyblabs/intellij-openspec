package com.johnnyblabs.openspec.util;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link ApplyState} on every captured {@code instructions apply --change X --json} run, and the no-CLI fallback
 * ({@link ApplyState#fromTasks}) against the CLI's own state for the spec-driven layouts in {@code lifecycle-apply/}.
 * Every expectation is read from the capture.
 */
@CliFixtureSuite
class ApplyStateContractTest {

    /** The newest release that captured lifecycle-apply/: a re-capture of a newer release moves the replay to it. */
    private static final String NEWEST_APPLY = com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("lifecycle-apply", java.util.List.of("2.3.0", "2.4.0", "2.4.1")).getLast();

    private static List<Path> captures() throws IOException {
        try (Stream<Path> files = Files.walk(FixtureVersions.CLI)) {
            return files.filter(f -> f.getFileName().toString().equals("instructions-apply.json")).sorted().toList();
        }
    }

    private static CliRunner.CliResult run(Path json) throws IOException {
        Path exit = json.resolveSibling("instructions-apply.exit");
        int code = Files.exists(exit) ? Integer.parseInt(Files.readString(exit).strip()) : 0;
        return new CliRunner.CliResult(code, Files.readString(json), "");
    }

    @Test
    void everyCapturedStateIsReadAsTheCaptureCarriesIt() throws IOException {
        int read = 0;
        List<String> states = new ArrayList<>();
        for (Path json : captures()) {
            JsonObject raw;
            try {
                raw = JsonParser.parseString(Files.readString(json)).getAsJsonObject();
            } catch (RuntimeException notAnObject) {
                assertNull(ApplyState.read(run(json)), json.toString());
                continue;
            }
            ApplyState state = ApplyState.read(run(json));
            if (!raw.has("state")) {
                assertNull(state, json + ": no state, nothing read");
                continue;
            }
            assertNotNull(state, json.toString());
            assertEquals(raw.get("state").getAsString().toUpperCase(), state.state().name(), json.toString());
            JsonObject progress = raw.getAsJsonObject("progress");
            assertEquals(progress.get("total").getAsInt(), state.total(), json.toString());
            assertEquals(progress.get("complete").getAsInt(), state.complete(), json.toString());
            List<String> missing = new ArrayList<>();
            if (raw.has("missingArtifacts")) raw.getAsJsonArray("missingArtifacts").forEach(e -> missing.add(e.getAsString()));
            assertEquals(missing, state.missingArtifacts(), json.toString());
            states.add(state.state().name());
            read++;
        }
        assertTrue(read >= 40, "apply states read: " + read);
        assertTrue(states.containsAll(List.of("BLOCKED", "READY", "ALL_DONE")), states.toString());
    }

    @Test
    void theNoCliFallbackAgreesWithTheCliOnSpecDriven() {
        for (String version : FixtureVersions.versionsWith("lifecycle-apply/ready",
                List.of("1.3.0", "1.8.0", "1.14.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1"))) {
            for (String name : List.of("ready", "all-done", "requires-missing", "tasks-no-checkbox")) {
                String dir = version + "/lifecycle-apply/" + name + "/";
                JsonObject layout = JsonParser.parseString(CliFixtures.text(dir + "layout.json")).getAsJsonObject();
                JsonObject files = layout.getAsJsonObject("files");
                String key = "/fixture/demo-project/openspec/changes/demo/tasks.md";
                String tasks = files.has(key) ? files.get(key).getAsString() : null;
                JsonObject cli = JsonParser.parseString(CliFixtures.text(dir + "instructions-apply.json")).getAsJsonObject();
                ApplyState fallback = ApplyState.fromTasks(tasks);
                assertEquals(cli.get("state").getAsString().toUpperCase(), fallback.state().name(), version + " " + name);
                assertEquals(cli.getAsJsonObject("progress").get("total").getAsInt(), fallback.total(), version + " " + name);
            }
        }
    }

    @Test
    void aGlobOfTrackedFilesIsReadFrom1140() {
        // Before 1.14.0 the CLI reads `tracks` as one path, so a glob matches no file and the change is blocked.
        List<String> captured = FixtureVersions.versionsWith("lifecycle-apply/tracks-glob-all-done",
                List.of("1.3.0", "1.8.0", "1.14.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1"));
        for (String version : FixtureVersions.below(captured, "1.14.0")) {
            assertEquals(ApplyState.State.BLOCKED, state(version, "tracks-glob-all-done"), version);
        }
        for (String version : FixtureVersions.atLeast(captured, "1.14.0")) {
            assertEquals(ApplyState.State.ALL_DONE, state(version, "tracks-glob-all-done"), version);
        }
    }

    private static ApplyState.State state(String version, String name) {
        String base = version + "/lifecycle-apply/" + name + "/instructions-apply";
        return ApplyState.read(new CliRunner.CliResult(0, CliFixtures.text(base + ".json"), "")).state();
    }

    @Test
    void aSchemaTrackingAnotherFileOrNothingIsTheClisCall() {
        // The plugin reads these states from the CLI; it doesn't look for tasks.md by name.
        assertEquals(ApplyState.State.READY, state("custom-tracks-file"));
        assertEquals(ApplyState.State.ALL_DONE, state("custom-tracks-all-done"));
        assertEquals(ApplyState.State.BLOCKED, state("tracks-missing"));
        assertEquals(ApplyState.State.READY, state("tracks-glob"));
        assertEquals(ApplyState.State.ALL_DONE, state("tracks-glob-all-done"));
        assertEquals(ApplyState.State.READY, state("no-tracks"));
    }

    private static ApplyState.State state(String name) {
        String base = NEWEST_APPLY + "/lifecycle-apply/" + name + "/instructions-apply";
        return ApplyState.read(new CliRunner.CliResult(0, CliFixtures.text(base + ".json"), "")).state();
    }
}
