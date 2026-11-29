package com.johnnyblabs.openspec.services;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.intellij.openapi.project.Project;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.CliRunner;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Contract test: the plugin's active workflows against what a real {@code openspec init} installed, for each captured
 * profile case on each side of every boundary ({@code fixtures/cli/<version>/config-list/}, by
 * {@code scripts/capture-profile-workflows.py}). Each case is replayed through the service: the captured
 * {@code config list --json} is what the service reads, with the captured release detected.
 */
@CliFixtureSuite
class ProfileWorkflowsContractTest {

    private static final Path CLI = Path.of("src/test/resources/fixtures/cli");

    /** Every captured case, by release; an exact guard, so a missing or extra capture fails instead of shifting the matrix. */
    static final Map<String, Set<String>> CASES = Map.of(
            "1.3.1", Set.of("fresh", "stale-core"),
            "1.4.0", Set.of("fresh"),
            "1.4.1", Set.of("fresh"),
            "1.5.0", Set.of("fresh", "custom-update-archive"),
            "1.6.0", Set.of("fresh", "custom-update-archive"),
            "1.9.0", Set.of("custom-archive-no-sync"),
            "1.10.0", Set.of("custom-archive-no-sync", "custom-bulk-archive-no-sync"),
            "1.15.0", Set.of("fresh", "stale-core", "custom-archive-no-sync", "custom-bulk-archive-no-sync", "unknown-profile",
                    "custom-misspelled-id"));

    /** The inputs each case set up, asserted against what {@code config list --json} reported. */
    private static final Map<String, String> PROFILE = Map.of(
            "fresh", "core", "stale-core", "core", "custom-archive-no-sync", "custom",
            "custom-bulk-archive-no-sync", "custom", "custom-update-archive", "custom", "unknown-profile", "team",
            "custom-misspelled-id", "custom");

    private static final Pattern CORE_LINE = Pattern.compile("(?m)^\\s*workflows: (.+) \\(from core profile\\)$");

    private static String read(String version, String file) throws IOException {
        return Files.readString(CLI.resolve(version).resolve("config-list").resolve(file)).replace("\r\n", "\n");
    }

    private static Set<String> installed(String version, String name) throws IOException {
        return new TreeSet<>(read(version, name + ".installed.txt").lines().map(String::strip).filter(l -> !l.isEmpty()).toList());
    }

    /** The service for the case: its captured config read, its captured release detected. */
    private static WorkflowProfileService service(String version, String name) throws IOException {
        Project project = mock(Project.class);
        CliDetectionService detection = mock(CliDetectionService.class);
        when(detection.isAvailable()).thenReturn(true);
        when(detection.getDetectedVersion()).thenReturn(version);
        when(project.getService(CliDetectionService.class)).thenReturn(detection);
        WorkflowProfileService service = new WorkflowProfileService(project);
        String json = read(version, name + ".json");
        service.setConfigListForTest(() -> new CliRunner.CliResult(0, json, ""));
        return service;
    }

    private static Set<String> resolved(String version, String name) throws IOException {
        return service(version, name).getActiveWorkflows();
    }

    static Stream<String[]> cases() {
        return CASES.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .flatMap(e -> e.getValue().stream().sorted().map(c -> new String[]{e.getKey(), c}));
    }

    @Test
    void theCapturedCasesAreExactlyTheMatrix() throws IOException {
        Map<String, Set<String>> found = new TreeMap<>();
        try (Stream<Path> dirs = Files.list(CLI)) {
            for (Path d : dirs.filter(p -> Files.isDirectory(p.resolve("config-list"))).toList()) {
                try (Stream<Path> files = Files.list(d.resolve("config-list"))) {
                    found.put(d.getFileName().toString(), new TreeSet<>(files.map(p -> p.getFileName().toString())
                            .filter(n -> n.endsWith(".installed.txt")).map(n -> n.substring(0, n.length() - ".installed.txt".length())).toList()));
                }
            }
        }
        Map<String, Set<String>> expected = new TreeMap<>();
        CASES.forEach((v, c) -> expected.put(v, new TreeSet<>(c)));
        assertEquals(expected, found);
        assertTrue(cases().count() >= 15);
    }

    @TestFactory
    Stream<DynamicTest> eachCaseIsWhatItSaysAndWhatInitInstalledIsWhatThePluginActivates() {
        return cases().map(c -> DynamicTest.dynamicTest(c[0] + "/" + c[1], () -> {
            String version = c[0], name = c[1];
            assertEquals(version, read(version, name + ".version").strip(), "captured from its release");
            JsonObject stored = JsonParser.parseString(read(version, name + ".json")).getAsJsonObject();
            assertEquals(PROFILE.get(name), stored.get("profile").getAsString(), "the case's input");
            Set<String> installed = installed(version, name);
            assertFalse(installed.isEmpty(), "init installed nothing: a broken capture");
            WorkflowProfileService service = service(version, name);
            assertEquals(installed, new TreeSet<>(service.getActiveWorkflows()));
            assertEquals(PROFILE.get(name), service.getActiveProfileName(), "the profile name the status bar shows");
            if (name.equals("stale-core")) {
                assertTrue(stored.has("workflows"), "precondition: a stored list for core to ignore");
            }
        }));
    }

    @Test
    void aCoreProfileIgnoresItsStoredListWhereTheyDiffer() throws IOException {
        // 1.3.1's leftover list equals its core set, so only 1.15.0 tells "ignored" apart from "used".
        JsonObject stored = JsonParser.parseString(read("1.15.0", "stale-core.json")).getAsJsonObject();
        Set<String> storedList = new TreeSet<>();
        stored.getAsJsonArray("workflows").forEach(e -> storedList.add(e.getAsString()));
        assertNotEquals(storedList, installed("1.15.0", "stale-core"), "precondition: the stored list differs from core");
        assertEquals(installed("1.15.0", "stale-core"), new TreeSet<>(resolved("1.15.0", "stale-core")));
    }

    @TestFactory
    Stream<DynamicTest> theCoreOrderIsTheOrderTheCliPrints() {
        return cases().map(c -> DynamicTest.dynamicTest(c[0] + "/" + c[1], () -> {
            Matcher m = CORE_LINE.matcher(read(c[0], c[1] + ".txt"));
            if (!m.find()) return; // only a core profile prints its workflows in order (theOrderLineIsWhereItShouldBe)
            assertEquals(List.of(m.group(1).split(", ")), List.copyOf(resolved(c[0], c[1])), c[0] + "/" + c[1]);
        }));
    }

    @Test
    void theOrderLineIsWhereItShouldBe() throws IOException {
        // fresh (6 releases) and stale-core (2) print "(from core profile)"; an unknown name prints "(none)".
        long withLine = 0;
        for (String[] c : cases().toList()) {
            if (CORE_LINE.matcher(read(c[0], c[1] + ".txt")).find()) withLine++;
        }
        assertEquals(8, withLine, "a re-capture that lost the order line would skip the order check");
    }

    @Test
    void eachBoundaryIsCapturedOnBothSides() throws IOException {
        assertNotEquals(installed("1.3.1", "fresh"), installed("1.4.0", "fresh"), "1.4.0 adds sync to the core set");
        assertEquals(installed("1.4.0", "fresh"), installed("1.4.1", "fresh"));
        assertNotEquals(installed("1.5.0", "fresh"), installed("1.6.0", "fresh"), "1.6.0 adds update to the core set");
        assertNotEquals(installed("1.5.0", "custom-update-archive"), installed("1.6.0", "custom-update-archive"),
                "update has no template before 1.6.0");
        assertNotEquals(installed("1.9.0", "custom-archive-no-sync"), installed("1.10.0", "custom-archive-no-sync"),
                "1.10.0 adds sync to a custom profile that archives");
        assertTrue(installed("1.10.0", "custom-bulk-archive-no-sync").contains("sync"), "bulk-archive pulls in sync too");
    }
}
