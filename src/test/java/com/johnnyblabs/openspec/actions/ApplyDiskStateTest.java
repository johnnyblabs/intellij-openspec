package com.johnnyblabs.openspec.actions;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.ApplyState;
import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.util.TaskFiles;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Apply with no CLI, for preset changes ({@code fixtures/cli/<v>/task-progress/preset*}): the state the CLI gave, and
 * none where the CLI gives no answer, never "ready with no tracking", which would let Apply go ahead on a count the CLI
 * never gives.
 */
@CliFixtureSuite
class ApplyDiskStateTest {

    static final String PRESETS = FixtureVersions.atLeast(
            FixtureVersions.versionsWith("task-progress/presets", List.of("2.3.0", "2.4.0", "2.4.1")), "2.4.0").getLast();

    @TempDir
    Path tmp;

    private Path copy(String project) throws IOException {
        Path from = FixtureVersions.CLI.resolve(PRESETS).resolve("task-progress").resolve(project);
        Path to = tmp.resolve(project);
        try (Stream<Path> files = Files.walk(from)) {
            for (Path p : files.toList()) {
                Path target = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(target);
                else Files.copy(p, target);
            }
        }
        return to;
    }

    private ApplyState state(String project, String change) throws IOException {
        Path root = copy(project);
        Path data = tmp.resolve(project + "-data");
        Files.createDirectories(data);
        return OpenSpecApplyAction.diskState(root.resolve("openspec/changes").resolve(change), root.resolve("openspec"),
                new TaskFiles.Reading(PRESETS, data));
    }

    @Test
    void aPresetChangesStateIsTheCLIs() throws IOException {
        JsonObject oracle = JsonParser.parseString(Files.readString(FixtureVersions.CLI.resolve(PRESETS)
                .resolve("task-progress/presets/apply/p-collection-schema.json"))).getAsJsonObject();
        ApplyState state = state("presets", "p-collection-schema");
        assertNotNull(state);
        assertEquals(oracle.get("state").getAsString(), state.state().name().toLowerCase(java.util.Locale.ROOT));
        assertEquals(oracle.getAsJsonObject("progress").get("total").getAsInt(), state.total());
    }

    @Test
    void noAnswerIsNoStateNotReadyWithoutTracking() throws IOException {
        assertNull(state("preset-no-file", "p-plain-schema"), "the CLI stops on the links");
        assertNull(state("preset-not-linked", "p-not-linked"), "the CLI refuses the change");
    }
}
