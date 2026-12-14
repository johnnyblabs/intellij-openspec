package com.johnnyblabs.openspec.services;

import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The setup note the plugin passes on is the one {@code init} printed, read from its captured output on every release:
 * including where a plain init stays in the project (the project already has skills, or a saved scope says project) and
 * so prints the note, which the flags alone couldn't tell.
 */
@CliFixtureSuite
class SetupNoteReaderContractTest {

    @Test
    void theNoteIsTheOneInitPrinted() throws IOException {
        List<String> wrong = new ArrayList<>();
        int checked = 0, printed = 0;
        for (String v : FixtureVersions.versionsWith("setup-notes.json", List.of("1.17.0", "2.0.0", "2.1.0", "2.1.1", "2.2.0", "2.3.0"))) {
            Path dir = FixtureVersions.CLI.resolve(v);
            var notes = JsonParser.parseString(Files.readString(dir.resolve("setup-notes.json"))).getAsJsonObject();
            for (var e : notes.entrySet()) {
                var lines = e.getValue().getAsJsonArray();
                String expected = lines.isEmpty() ? null : lines.get(0).getAsString();
                String out = Files.readString(dir.resolve("setup-notes").resolve(e.getKey().replace(" ", "-") + ".out"));
                String actual = AiToolRegistry.setupLineFrom(out);
                if (!java.util.Objects.equals(expected, actual)) wrong.add(v + " " + e.getKey() + ": init " + expected + ", plugin " + actual);
                if (expected != null) printed++;
                checked++;
            }
        }
        assertEquals(List.of(), wrong);
        assertTrue(checked >= 18 && printed >= 12, "sanity: " + checked + " runs, " + printed + " notes");
    }

    /** The case behind the fix: a plain init in a project that already has skills prints Hermes's note. */
    @Test
    void aPlainInitThatStaysInTheProjectPassesTheNoteOn() throws IOException {
        // The hermes keep-existing/saved-project setups were captured from 2.1.0, when init gained a scope.
        for (String v : FixtureVersions.atLeast(FixtureVersions.versionsWith("setup-notes",
                List.of("2.1.0", "2.1.1", "2.2.0", "2.3.0")), "2.1.0")) {
            Path out = FixtureVersions.CLI.resolve(v).resolve("setup-notes");
            assertNotNull(AiToolRegistry.setupLineFrom(Files.readString(out.resolve("hermes-default-keep-existing.out"))), v);
            assertNotNull(AiToolRegistry.setupLineFrom(Files.readString(out.resolve("hermes-default-saved-project.out"))), v);
            assertNull(AiToolRegistry.setupLineFrom(Files.readString(out.resolve("hermes-default.out"))), v + ": kept on the machine");
        }
    }
}
