package com.johnnyblabs.openspec.services;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.util.CliArgs;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Contract test, on the real CLI: the plugin's CLI-computed merge ({@link CliArchiveMerge}) with each captured release,
 * against what that release's archive did ({@code fixtures/cli/archive-<v>/}, by
 * {@code scripts/capture-archive-fixtures.py}). Each case's project is rebuilt from the capture and merged through the
 * plugin's path. The expected side is the capture's: the bytes written or the spec deleted, and the refusal (from 1.5
 * its JSON message exactly; before, a reason the human output holds); for a change the release refused in validation,
 * its {@code --no-validate} run. One test per release lists every difference.
 * <p>
 * Runs only as {@code ./gradlew cliMatrix} with the packages in {@code OSP_CAPTURE_CACHE}, as the release gate.
 */
@Tag("cli-matrix")
class CliArchiveMergeContractTest {

    static final List<String> RELEASES = FixtureVersions.versionsUnder(FixtureVersions.CLI, "archive-", List.of("1.3.0", "1.3.1",
            "1.4.0", "1.4.1", "1.5.0", "1.6.0", "1.7.0", "1.8.0", "1.9.0", "1.11.0", "1.12.0", "1.13.0", "1.13.1", "1.13.2",
            "1.14.0", "1.14.2", "1.14.3", "1.16.0", "1.16.1", "2.1.0", "2.1.1", "2.2.0", "2.3.0"));
    /** Cases outside the merge: the archive folder's naming (the copy has no archive folder), and --skip-specs. */
    static final Set<String> NOT_MERGE = Set.of("already-dated-name", "existing-target-already-applied",
            "existing-target-local", "existing-target-no-delta", "existing-target-skip-specs", "existing-target-utc",
            "skip-specs-ok",
            // 1.4.1's rejection of --json, ArchiveJsonContractTest's: no change to merge.
            "unknown-json");

    static Path dir(String v) {
        return FixtureVersions.CLI.resolve("archive-" + v);
    }

    static String read(Path p) throws IOException {
        return Files.readString(p, StandardCharsets.UTF_8);
    }

    @TestFactory
    Stream<DynamicTest> theCliMergeIsEachReleasesArchive() {
        boolean any = RELEASES.stream().anyMatch(v -> Files.isRegularFile(com.johnnyblabs.openspec.util.CliMatrixRealCliTestAccess.bin(v)));
        Assumptions.assumeTrue(any, "no CLI packages in the capture cache: run scripts/install-cli-matrix.py first");
        return RELEASES.stream().map(v -> DynamicTest.dynamicTest(v, () -> {
            assertTrue(Files.isRegularFile(com.johnnyblabs.openspec.util.CliMatrixRealCliTestAccess.bin(v)), v + " is not installed");
            assertNoDifferences(v, (c, home) -> (dir, args) -> run(v, dir, home, args));
        }));
    }

    /** Builds the CLI run for one case: the real release here, the captured output in the replay. */
    interface Launchers {
        CliArchiveMerge.Launcher forCase(Path captureCase, Path home);
    }

    /** Every merge case of release {@code v}, through the plugin's CLI merge with {@code launchers}, matches its capture. */
    static void assertNoDifferences(String v, Launchers launchers) throws Exception {
        List<String> wrong = new ArrayList<>();
        int checked = 0;
        try (Stream<Path> cases = Files.list(dir(v))) {
            for (Path c : cases.filter(Files::isDirectory).sorted().toList()) {
                if (NOT_MERGE.contains(c.getFileName().toString())) continue;
                String diff = check(v, c, launchers);
                checked++;
                if (diff != null) wrong.add(c.getFileName() + ": " + diff);
            }
        }
        assertTrue(checked >= 50, v + ": cases checked " + checked);
        assertEquals(List.of(), wrong, v + ": the plugin's CLI merge differs from the release's archive\n"
                + String.join("\n", wrong));
    }

    /** {@code null} when the plugin's CLI merge of the case matches the capture, else what differs. */
    static String check(String v, Path c, Launchers launchers) throws Exception {
        Path root = Files.createTempDirectory("osp-merge-contract-");
        try {
            Path project = Files.createDirectories(root.resolve("project"));
            Path home = Files.createDirectories(root.resolve("home"));
            String change = read(c.resolve("change.txt")).strip();
            Path os = Files.createDirectories(project.resolve("openspec"));
            Files.writeString(os.resolve("config.yaml"), "schema: spec-driven\n");
            Path changeDir = Files.createDirectories(os.resolve("changes").resolve(change));
            // The capture's change metadata when the case set more than the default (e.g. retire_capabilities).
            Path meta = c.resolve("change-meta.yaml");
            Files.writeString(changeDir.resolve(".openspec.yaml"),
                    Files.exists(meta) ? read(meta) : "schema: spec-driven\ncreated: 2026-10-17\n");
            Files.writeString(changeDir.resolve("proposal.md"), "## Why\n\nA capture case.\n");
            Files.writeString(changeDir.resolve("tasks.md"), "## 1. Work\n\n- [x] 1.1 Done\n");
            List<String> caps = new ArrayList<>();
            try (Stream<Path> files = Files.walk(c)) {
                for (Path delta : files.filter(p -> p.getFileName().toString().equals("delta.md")).toList()) {
                    String cap = c.relativize(delta.getParent()).toString().replace('\\', '/');
                    caps.add(cap);
                    Path before = delta.resolveSibling("main-before.md");
                    if (Files.isRegularFile(before)) {
                        Files.createDirectories(os.resolve("specs").resolve(cap));
                        Files.copy(before, os.resolve("specs").resolve(cap).resolve("spec.md"));
                    }
                    if (!read(delta).isEmpty()) {
                        Files.createDirectories(changeDir.resolve("specs").resolve(cap));
                        Files.copy(delta, changeDir.resolve("specs").resolve(cap).resolve("spec.md"));
                    }
                }
            }
            CliArchiveMerge.Launcher launcher = launchers.forCase(c, home);
            CliArchiveMerge.Outcome got;
            try {
                got = CliArchiveMerge.merge(os, change, caps, v, Map.of(), false, launcher);
            } catch (CliRunner.CliException e) {
                return "the CLI merge failed: " + e.getMessage();
            }
            return compare(v, c, caps, got, project);
        } finally {
            CliArchiveMerge.deleteTree(root);
        }
    }

    static String compare(String v, Path c, List<String> caps, CliArchiveMerge.Outcome got, Path project) throws IOException {
        boolean json = FixtureVersions.compare(v, CliArchiveMerge.JSON_FROM) >= 0;
        boolean validationRefused;
        if (json) {
            JsonObject a = obj(c.resolve("archive.json"));
            validationRefused = a != null && CliArchiveMerge.VALIDATION_FAILED_CODE.equals(statusCode(a));
        } else {
            validationRefused = read(c.resolve("archive-human.txt")).contains("Validation failed. Please fix the errors before archiving.");
        }
        if (validationRefused != got.validationSkipped()) return "validation skipped: expected " + validationRefused;
        String exitFile = validationRefused ? "exit-novalidate.txt" : "exit.txt";
        int exit = Integer.parseInt(read(c.resolve(exitFile)).strip());
        String human = validationRefused ? (json ? null : read(c.resolve("archive-novalidate-human.txt")))
                : read(c.resolve("archive-human.txt"));
        JsonObject result = json ? obj(c.resolve(validationRefused ? "archive-novalidate.json" : "archive.json")) : null;
        boolean refused = json ? exit != 0 : human.contains("Aborted. No files were changed.") || exit != 0;
        if (refused != got.refused()) return "refused: expected " + refused + ", got " + got.refusal();
        if (refused) {
            String reason = got.refusal().replace(project.toString(), "/fixture");
            if (json) {
                String expected = result == null ? null : statusMessage(result);
                if (expected != null && !expected.equals(reason)) return "reason: expected <" + expected + "> got <" + reason + ">";
            } else if (!human.contains(reason.lines().findFirst().orElse(""))) {
                return "reason not in the human output: <" + reason + ">";
            }
            return null;
        }
        for (String cap : caps) {
            Path capDir = c.resolve(cap);
            Path after = capDir.resolve(validationRefused ? "main-after-novalidate.md" : "main-after.md");
            String expected = Files.isRegularFile(after) ? read(after) : null;
            String actual = got.specs().get(cap);
            if (!Objects.equals(expected, actual)) {
                return cap + ": expected " + (expected == null ? "no spec" : expected.length() + " chars")
                        + ", got " + (actual == null ? "no spec" : actual.length() + " chars") + firstDiff(expected, actual);
            }
        }
        return null;
    }

    static String firstDiff(String a, String b) {
        if (a == null || b == null) return "";
        String[] x = a.split("\n", -1), y = b.split("\n", -1);
        for (int i = 0; i < Math.min(x.length, y.length); i++) {
            if (!x[i].equals(y[i])) return " (line " + (i + 1) + ": <" + x[i] + "> vs <" + y[i] + ">)";
        }
        return " (lengths " + x.length + " vs " + y.length + " lines)";
    }

    static JsonObject obj(Path p) throws IOException {
        if (!Files.isRegularFile(p)) return null;
        try {
            String s = read(p);
            int at = s.indexOf('{');
            return at < 0 ? null : JsonParser.parseString(s.substring(at)).getAsJsonObject();
        } catch (RuntimeException e) {
            return null;
        }
    }

    static String statusCode(JsonObject o) {
        return o.has("status") && o.getAsJsonArray("status").size() > 0
                ? o.getAsJsonArray("status").get(0).getAsJsonObject().get("code").getAsString() : null;
    }

    static String statusMessage(JsonObject o) {
        return o.has("status") && o.getAsJsonArray("status").size() > 0
                ? o.getAsJsonArray("status").get(0).getAsJsonObject().get("message").getAsString() : null;
    }

    /** The release's real CLI, in {@code dir}, as the plugin runs it: plain output, no prompts, isolated HOME. */
    static CliRunner.CliResult run(String v, Path dir, Path home, CliArgs args) throws CliRunner.CliException {
        List<String> command = new ArrayList<>(List.of("node", com.johnnyblabs.openspec.util.CliMatrixRealCliTestAccess.bin(v).toString()));
        command.addAll(args.resolve(v).argv());
        ProcessBuilder pb = new ProcessBuilder(command).directory(dir.toFile());
        Map<String, String> env = pb.environment();
        env.put("HOME", home.toString());
        for (String x : List.of("XDG_CONFIG_HOME", "XDG_DATA_HOME", "XDG_STATE_HOME", "XDG_CACHE_HOME")) env.remove(x);
        env.put("OPENSPEC_TELEMETRY", "0");
        env.put("OPENSPEC_NO_UPDATE_CHECK", "1");
        env.put("NO_COLOR", "1");
        env.put("CI", "1");
        try {
            Process p = pb.start();
            p.getOutputStream().close();
            var out = java.util.concurrent.CompletableFuture.supplyAsync(() -> slurp(p.getInputStream()));
            var err = java.util.concurrent.CompletableFuture.supplyAsync(() -> slurp(p.getErrorStream()));
            if (!p.waitFor(120, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                throw new CliRunner.CliException("timed out");
            }
            return new CliRunner.CliResult(p.exitValue(), out.join(), err.join());
        } catch (IOException | InterruptedException e) {
            throw new CliRunner.CliException(e.getMessage(), e);
        }
    }

    private static String slurp(java.io.InputStream in) {
        try {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }
}
