package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.FixtureVersions;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Contract test: the plugin's merge against real {@code openspec archive} runs captured from CLI 1.14.3, 2.1.0 and
 * 2.1.1 ({@code fixtures/cli/archive-<version>/}, re-captured by {@code scripts/capture-archive-fixtures.py}), each
 * merged as that release merges. For every case the plugin must write the main spec byte for byte as upstream did, or
 * refuse with upstream's message, and report the same warnings. Each case also runs with CRLF input.
 */
@CliFixtureSuite
class ArchiveMergeContractTest {

    private static final Path CLI = Paths.get("src/test/resources/fixtures/cli");

    /** The captured releases (not the 1.4.1/1.5.0 delegation-floor captures, which have another shape). */
    /**
     * The plugin's own merge is the target release's: it runs only with no CLI. 2.1.1 and 2.2.0 share its merge files.
     * Every other release's merge is the CLI's own, run on a copy (CliArchiveMerge), checked by
     * CliArchiveMergeContractTest on the real CLI of each.
     */
    /** From 2.1.1, whose archive reads front matter; 2.1.0's archive capture holds other cases. */
    static final List<String> RELEASES = FixtureVersions.atLeast(
            FixtureVersions.versionsUnder(FixtureVersions.CLI, "archive-", List.of("2.1.1", "2.2.0", "2.3.0")), "2.1.1");

    /** Cases each release must hold, so a partial re-capture can't quietly shrink the replay. */
    static final List<String> REQUIRED = List.of("new-cap", "new-cap-purpose", "new-cap-short-purpose",
            "new-cap-purpose-bom", "new-cap-purpose-front-matter", "delta-purpose-existing", "modified-ok");

    private static Path root(String release) {
        return CLI.resolve("archive-" + release);
    }

    /**
     * Every captured case except runs with extra flags (e.g. --skip-specs), whose merge isn't the default archive's, and
     * the {@code existing-target-*} cases, which {@link ArchiveRulesContractTest} replays on every release.
     */
    static Stream<org.junit.jupiter.params.provider.Arguments> cases() throws IOException {
        List<org.junit.jupiter.params.provider.Arguments> all = new ArrayList<>();
        for (String release : RELEASES) {
            try (Stream<Path> dirs = Files.list(root(release))) {
                dirs.filter(Files::isDirectory).filter(p -> !Files.exists(p.resolve("args.txt")))
                        .filter(p -> !p.getFileName().toString().startsWith("existing-target-"))
                        .map(p -> p.getFileName().toString()).sorted()
                        .forEach(c -> all.add(org.junit.jupiter.params.provider.Arguments.of(release, c)));
            }
        }
        return all.stream();
    }

    @org.junit.jupiter.api.Test
    void everyReleaseHoldsTheRequiredCasesAndSaysWhichReleaseItIs() throws IOException {
        for (String release : RELEASES) {
            assertEquals(release, Files.readString(root(release).resolve("version.txt")).strip(), "archive-" + release);
            for (String c : REQUIRED) assertTrue(Files.isDirectory(root(release).resolve(c)), release + "/" + c);
        }
    }

    private record Merged(Map<String, SpecMerge.Result> byCap, Map<String, String> expectedAfter) {
        List<String> refusals() {
            return byCap.values().stream().map(SpecMerge.Result::refusal).filter(Objects::nonNull).toList();
        }

        List<String> warnings() {
            return byCap.values().stream().flatMap(r -> r.warnings().stream()).toList();
        }
    }

    private static Merged merge(String release, String name, boolean crlf) throws IOException {
        Path dir = root(release).resolve(name);
        String change = Files.readString(dir.resolve("change.txt")).strip();
        // The change's own metadata when the case sets more than the default (retire_capabilities).
        Path meta = dir.resolve("change-meta.yaml");
        SpecMerge.RetirementMarker marker = Files.exists(meta) ? RetirementMarkers.parse(Files.readString(meta),
                n -> RetirementMarkers.SchemaVerdict.LOADS, RetirementMarkers.KEY, release) : SpecMerge.RetirementMarker.NONE;
        Map<String, SpecMerge.Result> byCap = new TreeMap<>();
        Map<String, String> expected = new TreeMap<>();
        try (Stream<Path> caps = Files.list(dir)) {
            for (Path cap : caps.filter(Files::isDirectory).sorted().toList()) {
                String delta = read(cap.resolve("delta.md"), crlf);
                Path before = cap.resolve("main-before.md");
                String main = Files.exists(before) ? read(before, crlf) : null;
                String capName = cap.getFileName().toString();
                byCap.put(capName, SpecMerge.merge(capName, change, delta, main, "/fixture/openspec/specs/" + capName + "/spec.md",
                        release, marker));
                Path after = cap.resolve("main-after.md");
                if (Files.exists(after)) expected.put(capName, lf(Files.readString(after)));
            }
        }
        return new Merged(byCap, expected);
    }

    /** The fixture as LF (whatever git did on checkout), then as CRLF for the CRLF pass. */
    private static String read(Path p, boolean crlf) throws IOException {
        String s = lf(Files.readString(p));
        return crlf ? s.replace("\n", "\r\n") : s;
    }

    private static String lf(String s) {
        return s.replace("\r\n", "\n");
    }

    /** The archive run's JSON: the no-validate run when validation refused, since that carries the merge's own wording. */
    private static JsonObject archiveJson(String release, String name) throws IOException {
        Path novalidate = root(release).resolve(name).resolve("archive-novalidate.json");
        Path json = Files.exists(novalidate) ? novalidate : root(release).resolve(name).resolve("archive.json");
        return JsonParser.parseString(Files.readString(json)).getAsJsonObject();
    }

    private static Optional<JsonObject> status(JsonObject json) {
        JsonArray status = json.has("status") ? json.getAsJsonArray("status") : new JsonArray();
        return status.isEmpty() ? Optional.empty() : Optional.of(status.get(0).getAsJsonObject());
    }

    @ParameterizedTest(name = "{0}/{1}")
    @MethodSource("cases")
    void mergesOrRefusesLikeTheCli(String release, String name) throws IOException {
        JsonObject json = archiveJson(release, name);
        Optional<JsonObject> status = status(json);
        String code = status.map(st -> st.get("code").getAsString()).orElse("");
        // The merge's own refusal, or the rebuilt spec's validation (a new spec left with no requirement), whose
        // message and fix the plugin reports as one.
        boolean mergeRefused = "archive_spec_update_failed".equals(code) || "archive_spec_validation_failed".equals(code);

        for (boolean crlf : new boolean[]{false, true}) {
            Merged merged = merge(release, name, crlf);
            String mode = crlf ? " (CRLF input)" : "";
            if (mergeRefused) {
                String captured = status.get().get("message").getAsString()
                        + ("archive_spec_validation_failed".equals(code) ? " " + status.get().get("fix").getAsString() : "");
                // Exactly OpenSpec's one refusal: a stray refusal on another capability is a divergence too.
                assertEquals(List.of(captured), merged.refusals(), name + mode);
                continue;
            }
            assertEquals(List.of(), merged.refusals(), name + mode + ": the CLI applied this change");
            for (Map.Entry<String, String> e : merged.expectedAfter().entrySet()) {
                String projected = merged.byCap().get(e.getKey()).projected();
                assertNotNull(projected, name + "/" + e.getKey() + mode);
                assertEquals(e.getValue(), projected.replace("\r\n", "\n"), name + "/" + e.getKey() + mode + ": merged spec differs from the CLI's");
            }
            if (status.isEmpty()) {
                List<String> cliWarnings = new ArrayList<>();
                JsonObject archive = json.getAsJsonObject("archive");
                if (archive != null && archive.has("warnings")) {
                    for (JsonElement w : archive.getAsJsonArray("warnings")) cliWarnings.add(w.getAsString());
                }
                assertEquals(cliWarnings, merged.warnings(), name + mode + ": warnings differ from the CLI's");
            }
        }
    }

    /** The archive folder: the plugin names it as the CLI did, refuses an existing one with its words, never makes openspec/archive. */
    @ParameterizedTest(name = "{0}/{1}")
    @MethodSource("cases")
    void archiveFolderMatchesTheCli(String release, String name) throws IOException {
        Path dir = root(release).resolve(name);
        String change = Files.readString(dir.resolve("change.txt")).strip();
        List<String> layout = Files.readAllLines(dir.resolve("layout.txt"));
        assertEquals("openspec/archive exists: False", layout.get(1), name);
        // These releases date the folder in local time (<LOCAL_DATE> in the capture); name with a sentinel date and swap it in.
        String target = ChangeService.archiveTargetName(change, java.time.LocalDate.of(2000, 1, 1), release)
                .replace("2000-01-01", "<LOCAL_DATE>");
        Optional<JsonObject> status = status(JsonParser.parseString(Files.readString(dir.resolve("archive.json"))).getAsJsonObject());
        if (status.isEmpty()) {
            assertEquals("changes/archive: " + target, layout.get(0), name + ": archived under a different name");
        } else if ("archive_target_exists".equals(status.get().get("code").getAsString())) {
            assertEquals(status.get().get("message").getAsString(), ChangeService.archiveExistsMessage(target), name);
        }
    }

    @ParameterizedTest(name = "{0}/{1}")
    @MethodSource("cases")
    void fixtureIsSelfConsistent(String release, String name) throws IOException {
        String exit = Files.readString(root(release).resolve(name).resolve("exit.txt")).strip();
        boolean refused = status(JsonParser.parseString(Files.readString(root(release).resolve(name).resolve("archive.json")))
                .getAsJsonObject()).isPresent();
        assertEquals(refused ? "1" : "0", exit, name + ": exit code and status disagree");
    }
}
