package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Contract test: the sync state the archive question follows ({@link SyncAssessment}) agrees with what each release's
 * own {@code openspec archive} did with the same change, for every captured archive case
 * ({@code fixtures/cli/archive-<v>/}). Both merges are checked: the plugin's own for the release (no CLI), and the
 * CLI's, replayed from the capture ({@link CliArchiveMergeReplayTest#replaying}).
 * <ul>
 *   <li>Blocked exactly when the CLI refused a capability with no main spec, in its new-spec words
 *       ({@link #NEW_SPEC_REFUSALS}).</li>
 *   <li>Already synced exactly when the CLI reported "Specs already in sync" (from 1.7, when an applied merge became a
 *       no-op; earlier releases refuse such a change, so it reads as needing a sync).</li>
 *   <li>Needs sync otherwise.</li>
 * </ul>
 */
@CliFixtureSuite
class ArchiveSyncAssessmentContractTest {

    /** The CLI's refusals of a capability with no main spec (`specs-apply.js`): the workflow's sync-blocked cases. */
    static final List<String> NEW_SPEC_REFUSALS = List.of("only ADDED requirements are allowed for new specs",
            "Spec must have at least one requirement");
    static final String IN_SYNC = "Specs already in sync";

    private static Path dir(String v) {
        return FixtureVersions.CLI.resolve("archive-" + v);
    }

    @TestFactory
    Stream<DynamicTest> theAssessmentMatchesEachReleasesArchive() {
        return CliArchiveMergeContractTest.RELEASES.stream().map(v -> DynamicTest.dynamicTest(v, () -> {
            List<String> wrong = new ArrayList<>();
            int checked = 0;
            try (Stream<Path> cases = Files.list(dir(v))) {
                for (Path c : cases.filter(Files::isDirectory).sorted().toList()) {
                    String name = c.getFileName().toString();
                    if (CliArchiveMergeContractTest.NOT_MERGE.contains(name) || Files.exists(c.resolve("args.txt"))) continue;
                    SyncAssessment.State expected = expected(v, c);
                    List<com.johnnyblabs.openspec.model.SpecSyncResult> pluginResults = pluginResults(v, c);
                    List<com.johnnyblabs.openspec.model.SpecSyncResult> cliResults = cliResults(v, c);
                    SyncAssessment pluginAssessment = SyncAssessment.of(pluginResults, v);
                    SyncAssessment cliAssessment = SyncAssessment.of(cliResults, v);
                    SyncAssessment.State plugin = pluginAssessment.state();
                    SyncAssessment.State cli = cliAssessment.state();
                    // The reasons and the specs a sync deletes, from the capture, through both merges.
                    List<SyncAssessment.Blocked> reasons = expectedReasons(v, c);
                    if (expected == SyncAssessment.State.BLOCKED) {
                        if (!pluginAssessment.blocked().equals(reasons)) wrong.add(name + ": plugin reasons " + pluginAssessment.blocked());
                        if (!cliAssessment.blocked().equals(reasons)) wrong.add(name + ": CLI reasons " + cliAssessment.blocked());
                    }
                    List<String> retired = expectedRetired(c);
                    if (!cliAssessment.retiring().equals(retired)) wrong.add(name + ": CLI retiring " + cliAssessment.retiring() + ", the CLI deleted " + retired);
                    checked++;
                    if (plugin != expected) wrong.add(name + ": plugin merge " + plugin + ", the CLI did " + expected);
                    if (cli != expected) wrong.add(name + ": CLI merge " + cli + ", the CLI did " + expected);
                    if (expected == SyncAssessment.State.ALREADY_SYNCED) {
                        // Nothing to apply means nothing for Sync Specs to write either, through either merge.
                        for (var r : pluginResults) if (r.hasChanges()) wrong.add(name + ": plugin preview changes " + r.capabilityName());
                        for (var r : cliResults) if (r.hasChanges()) wrong.add(name + ": CLI preview changes " + r.capabilityName());
                    }
                }
            }
            assertTrue(checked >= 50, v + ": cases checked " + checked);
            assertEquals(List.of(), wrong, v + "\n" + String.join("\n", wrong));
        }));
    }

    /** The two boundaries, each captured on both sides: "already in sync" from 1.7, retirement from 1.8. */
    @Test
    void theBoundariesAreCapturedOnBothSides() throws IOException {
        assertEquals(SyncAssessment.State.NEEDS_SYNC, expected("1.6.0", dir("1.6.0").resolve("added-exists-identical")));
        assertEquals(SyncAssessment.State.ALREADY_SYNCED, expected("1.7.0", dir("1.7.0").resolve("added-exists-identical")));
        // A MODIFIED delta already in the main spec: 1.6 re-applies it, 1.7 reports it in sync.
        assertEquals(SyncAssessment.State.NEEDS_SYNC, expected("1.6.0", dir("1.6.0").resolve("modified-already-applied")));
        assertEquals(SyncAssessment.State.ALREADY_SYNCED, expected("1.7.0", dir("1.7.0").resolve("modified-already-applied")));
        assertEquals(SyncAssessment.State.BLOCKED, expected("1.7.0", dir("1.7.0").resolve("new-cap-removed-only-retiring")));
        assertEquals(SyncAssessment.State.ALREADY_SYNCED, expected("1.8.0", dir("1.8.0").resolve("new-cap-removed-only-retiring")));
        for (String v : CliArchiveMergeContractTest.RELEASES) {
            for (String blocked : List.of("new-cap-modified", "new-cap-renamed", "new-cap-removed-only")) {
                assertEquals(SyncAssessment.State.BLOCKED, expected(v, dir(v).resolve(blocked)), v + " " + blocked);
            }
        }
    }

    /** The capability the release's new-spec refusal names, with the workflow's reason for its words. */
    static List<SyncAssessment.Blocked> expectedReasons(String v, Path c) throws IOException {
        String out = output(v, c);
        List<SyncAssessment.Blocked> reasons = new ArrayList<>();
        for (String cap : deltas(c).keySet()) {
            if (Files.isRegularFile(c.resolve(cap).resolve("main-before.md"))) continue;
            if (out.contains(cap + ": target spec does not exist; only ADDED requirements are allowed")) {
                reasons.add(new SyncAssessment.Blocked(cap, SyncAssessment.ONLY_ADDED));
            } else if (out.contains("Validation errors in rebuilt spec for " + cap)
                    && out.contains("Spec must have at least one requirement")) {
                reasons.add(new SyncAssessment.Blocked(cap, SyncAssessment.NOTHING_TO_REMOVE_FROM));
            }
        }
        return reasons;
    }

    /** The specs the release's archive deleted: a main spec before, none after a successful run. */
    static List<String> expectedRetired(Path c) throws IOException {
        if (!read(c.resolve("exit.txt")).strip().equals("0")) return List.of();
        List<String> deleted = new ArrayList<>();
        for (String cap : deltas(c).keySet()) {
            if (Files.isRegularFile(c.resolve(cap).resolve("main-before.md"))
                    && !Files.isRegularFile(c.resolve(cap).resolve("main-after.md"))) deleted.add(cap);
        }
        return deleted;
    }

    /** What the release's archive did with the case. */
    static SyncAssessment.State expected(String v, Path c) throws IOException {
        String out = output(v, c);
        boolean newSpec = deltas(c).keySet().stream().anyMatch(cap -> !Files.isRegularFile(c.resolve(cap).resolve("main-before.md")));
        if (newSpec && NEW_SPEC_REFUSALS.stream().anyMatch(out::contains)) return SyncAssessment.State.BLOCKED;
        if (out.contains(IN_SYNC)) return SyncAssessment.State.ALREADY_SYNCED;
        return SyncAssessment.State.NEEDS_SYNC;
    }

    private static String output(String v, Path c) throws IOException {
        Path json = c.resolve("archive.json");
        return read(c.resolve("archive-human.txt")) + (Files.isRegularFile(json) ? read(json) : "");
    }

    /** Each capability's delta text, by capability path. */
    private static Map<String, String> deltas(Path c) throws IOException {
        Map<String, String> deltas = new TreeMap<>();
        try (Stream<Path> files = Files.walk(c)) {
            for (Path delta : files.filter(p -> p.getFileName().toString().equals("delta.md")).toList()) {
                deltas.put(c.relativize(delta.getParent()).toString().replace('\\', '/'), read(delta));
            }
        }
        return deltas;
    }

    private static @Nullable String main(Path c, String cap) {
        Path before = c.resolve(cap).resolve("main-before.md");
        try {
            return Files.isRegularFile(before) ? read(before) : null;
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** The change's metadata as captured: the default, or the case's own ({@code change-meta.yaml}). */
    private static String meta(Path c) throws IOException {
        Path meta = c.resolve("change-meta.yaml");
        return Files.isRegularFile(meta) ? read(meta) : "schema: spec-driven\ncreated: 2026-10-17\n";
    }

    private static SpecMerge.RetirementMarker marker(String v, Path c) throws IOException {
        return RetirementMarkers.parse(meta(c), name -> RetirementMarkers.SchemaVerdict.LOADS, RetirementMarkers.KEY, v);
    }

    /** The preview with no CLI: the plugin's merge for the release. */
    static List<com.johnnyblabs.openspec.model.SpecSyncResult> pluginResults(String v, Path c) throws IOException {
        Map<String, String> deltas = nonEmpty(deltas(c));
        return SpecSyncService.results(change(c), deltas, cap -> main(c, cap), cap -> "openspec/specs/" + cap + "/spec.md",
                v, marker(v, c), null);
    }

    /** The preview with the release's CLI, its archive replayed from the capture. */
    static List<com.johnnyblabs.openspec.model.SpecSyncResult> cliResults(String v, Path c) throws Exception {
        Path root = Files.createTempDirectory("osp-assess-contract-");
        try {
            String change = change(c);
            Path os = Files.createDirectories(root.resolve("project/openspec"));
            Files.writeString(os.resolve("config.yaml"), "schema: spec-driven\n");
            Path changeDir = Files.createDirectories(os.resolve("changes").resolve(change));
            Files.writeString(changeDir.resolve(".openspec.yaml"), meta(c));
            Files.writeString(changeDir.resolve("proposal.md"), "## Why\n\nA capture case.\n");
            Files.writeString(changeDir.resolve("tasks.md"), "## 1. Work\n\n- [x] 1.1 Done\n");
            Map<String, String> deltas = deltas(c);
            for (Map.Entry<String, String> d : deltas.entrySet()) {
                String before = main(c, d.getKey());
                if (before != null) {
                    Files.createDirectories(os.resolve("specs").resolve(d.getKey()));
                    Files.writeString(os.resolve("specs").resolve(d.getKey()).resolve("spec.md"), before);
                }
                if (!d.getValue().isEmpty()) {
                    Files.createDirectories(changeDir.resolve("specs").resolve(d.getKey()));
                    Files.writeString(changeDir.resolve("specs").resolve(d.getKey()).resolve("spec.md"), d.getValue());
                }
            }
            CliArchiveMerge.Outcome outcome = CliArchiveMerge.merge(os, change, new ArrayList<>(deltas.keySet()), v, Map.of(),
                    false, CliArchiveMergeReplayTest.replaying(v, c));
            return SpecSyncService.results(change, nonEmpty(deltas), cap -> main(c, cap),
                    cap -> "openspec/specs/" + cap + "/spec.md", v, marker(v, c), outcome);
        } finally {
            CliArchiveMerge.deleteTree(root);
        }
    }

    /** The deltas the plugin reads: a capability folder with an empty delta has no spec file in the change. */
    private static Map<String, String> nonEmpty(Map<String, String> deltas) {
        Map<String, String> out = new LinkedHashMap<>();
        deltas.forEach((cap, text) -> {
            if (!text.isEmpty()) out.put(cap, text);
        });
        return out;
    }

    private static String change(Path c) throws IOException {
        return read(c.resolve("change.txt")).strip();
    }

    private static String read(Path p) throws IOException {
        return Files.readString(p, StandardCharsets.UTF_8);
    }
}
