package com.johnnyblabs.openspec.services;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.FixtureLayout;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * "Install into this project"'s tool list ({@link InstallToolTicks#rows}) against the CLI's own {@code init} picker,
 * captured through a pseudo-terminal by {@code scripts/capture-install-picker.py}: on each captured layout and release,
 * the ticked tools are the picker's selection, the first page is the picker's first page (each row's name, tick and
 * "(detected)" mark), and the list is as long as the picker's.
 */
@CliFixtureSuite
class InstallPickerContractTest {

    static final List<String> RELEASES = FixtureVersions.versionsWith("install-picker", List.of("2.1.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1"));
    static final List<String> CASES = List.of("extend-alias-pair", "extend-commands-only", "extend-configured",
            "extend-listed-only", "extend-machine-wide", "extend-project-markers", "extend-router-lock", "first-time",
            "first-time-configured", "first-time-project-markers");

    @TempDir
    Path tmp;

    @Test
    void everyReleaseHasEveryCase() throws IOException {
        for (String v : RELEASES) {
            try (Stream<Path> dirs = Files.list(FixtureVersions.CLI.resolve(v).resolve("install-picker"))) {
                assertEquals(CASES, dirs.map(d -> d.getFileName().toString()).sorted().toList(), v);
            }
        }
    }

    @TestFactory
    List<DynamicTest> theListIsThePickers() {
        List<DynamicTest> tests = new ArrayList<>();
        for (String v : RELEASES) {
            for (String name : CASES) {
                tests.add(DynamicTest.dynamicTest(v + "/" + name, () -> check(v, name)));
            }
        }
        return tests;
    }

    /** The absolute markers (/etc/codex, /Applications/ZCode.app) are read from this machine's own disk. */
    static boolean anAbsoluteMarkerIsHere() {
        return MachineToolMarkers.all().stream().anyMatch(m -> m.base().equals("absolute")
                && Files.exists(Path.of(m.path())));
    }

    private void check(String v, String name) throws IOException {
        org.junit.jupiter.api.Assumptions.assumeFalse(anAbsoluteMarkerIsHere(),
                "a tool this machine has installed outside the home folder would be detected in every case");
        Path dir = FixtureVersions.CLI.resolve(v).resolve("install-picker").resolve(name);
        JsonObject picker = JsonParser.parseString(Files.readString(dir.resolve("picker.json"))).getAsJsonObject();
        assertEquals(v, picker.get("cliVersion").getAsString());
        Path project = Files.createDirectories(tmp.resolve(v).resolve(name).resolve("project"));
        Path home = Files.createDirectories(tmp.resolve(v).resolve(name).resolve("home"));
        FixtureLayout.materialize(JsonParser.parseString(Files.readString(dir.resolve("layout.json"))).getAsJsonObject(),
                project, home, FixtureLayout.LinkMode.SYMLINK_OR_COPY);
        if (picker.get("openspecDir").getAsBoolean()) Files.createDirectories(project.resolve("openspec"));
        CliMachineEnvironment machine = new CliMachineEnvironment(Map.of("HOME", home.toString()), false,
                home.toString(), project);

        List<InstallToolTicks.Row> rows = InstallToolTicks.rows(project, machine, v);

        List<String> selected = new ArrayList<>();
        picker.getAsJsonArray("selected").forEach(e -> selected.add(e.getAsString()));
        assertEquals(selected, rows.stream().filter(InstallToolTicks.Row::ticked).map(r -> r.tool().name()).toList(),
                "the picker's selection");
        List<String> expected = new ArrayList<>(), actual = new ArrayList<>();
        List<JsonElement> page = new ArrayList<>();
        picker.getAsJsonArray("rows").forEach(page::add);
        for (int i = 0; i < page.size(); i++) {
            JsonObject r = page.get(i).getAsJsonObject();
            String label = r.get("label").isJsonNull() ? "" : r.get("label").getAsString();
            expected.add(r.get("name").getAsString() + (r.get("ticked").getAsBoolean() ? " [x]" : " [ ]")
                    + (label.equals("detected") ? " detected" : ""));
            InstallToolTicks.Row row = rows.get(i);
            actual.add(row.tool().name() + (row.ticked() ? " [x]" : " [ ]")
                    + (row.detected() && !row.ticked() ? " detected" : ""));
        }
        assertEquals(expected, actual, "the picker's first page");
        assertEquals(picker.get("available").getAsInt(), rows.size(), "the picker's tool count");
    }
}
