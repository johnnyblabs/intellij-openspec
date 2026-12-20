package com.johnnyblabs.openspec.services;

import com.google.gson.JsonObject;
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
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Contract test, on the real CLI: the plugin's CLI-computed merge ({@link CliArchiveMerge}) of a project that links
 * presets by folder gives what the release's archive gives in the project ({@code fixtures/cli/<v>/archive-presets/},
 * by {@code scripts/capture-archive-preset-links.py}). Each case's project is rebuilt as captured: the project at
 * {@code root/project/}, its collections beside it, linked as {@code ../../<name>}, and, for one case, reached
 * through a link at another depth. The expected side is the in-place run: the spec it wrote, or its refusal and
 * the folder it names.
 * <p>
 * Runs only as {@code ./gradlew cliMatrix} with the packages in {@code OSP_CAPTURE_CACHE}, as the release gate;
 * {@link CliArchiveMergePresetLinksReplayTest} replays the same cases in every build.
 */
@Tag("cli-matrix")
class CliArchiveMergePresetLinksContractTest {

    static final List<String> RELEASES = FixtureVersions.versionsWith("archive-presets", List.of("2.3.0", "2.4.0", "2.4.1"));
    static final Set<String> CASES = Set.of("relative-link", "relative-link-no-preset", "relative-link-via-symlink",
            "absolute-missing", "name-conflict");

    @TestFactory
    Stream<DynamicTest> theCopysLinksNameTheProjectsFolders() {
        boolean any = RELEASES.stream().anyMatch(v -> Files.isRegularFile(com.johnnyblabs.openspec.util.CliMatrixRealCliTestAccess.bin(v)));
        Assumptions.assumeTrue(any, "no CLI packages in the capture cache: run scripts/install-cli-matrix.py first");
        return RELEASES.stream().map(v -> DynamicTest.dynamicTest(v, () -> {
            assertTrue(Files.isRegularFile(com.johnnyblabs.openspec.util.CliMatrixRealCliTestAccess.bin(v)), v + " is not installed");
            assertNoDifferences(v, (c, project, home) -> (dir, args) -> CliArchiveMergeContractTest.run(v, dir, home, args));
        }));
    }

    /** Builds the CLI run for one case: the real release here, the captured runs in the replay. */
    interface Launchers {
        CliArchiveMerge.Launcher forCase(Path captureCase, Path root, Path home);
    }

    static Path dir(String v) {
        return FixtureVersions.CLI.resolve(v).resolve("archive-presets");
    }

    /** Every case of release {@code v}, merged through the plugin with {@code launchers}, matches its in-place run. */
    static void assertNoDifferences(String v, Launchers launchers) throws Exception {
        List<String> wrong = new ArrayList<>();
        Set<String> seen = new TreeSet<>();
        try (Stream<Path> cases = Files.list(dir(v))) {
            for (Path c : cases.filter(Files::isDirectory).sorted().toList()) {
                seen.add(c.getFileName().toString());
                String diff = check(v, c, launchers);
                if (diff != null) wrong.add(c.getFileName() + ": " + diff);
            }
        }
        assertEquals(new TreeSet<>(CASES), seen, v + ": the captured cases");
        assertEquals(List.of(), wrong, v + ": the plugin's CLI merge differs from the project's archive\n"
                + String.join("\n", wrong));
    }

    /** {@code null} when the plugin's merge of the case matches the in-place run, else what differs. */
    static String check(String v, Path c, Launchers launchers) throws Exception {
        Path tmp = Files.createTempDirectory("osp-preset-links-");
        try {
            Path root = Files.createDirectories(tmp.resolve("root"));
            Path project = Files.createDirectories(root.resolve("project"));
            Path home = Files.createDirectories(tmp.resolve("home"));
            String change = read(c.resolve("change.txt")).strip();
            Path os = Files.createDirectories(project.resolve("openspec"));
            Files.writeString(os.resolve("config.yaml"), read(c.resolve("config.yaml")));
            Files.createDirectories(os.resolve("specs/demo"));
            Files.copy(c.resolve("demo/main-before.md"), os.resolve("specs/demo/spec.md"));
            Path changeDir = Files.createDirectories(os.resolve("changes").resolve(change));
            Files.writeString(changeDir.resolve(".openspec.yaml"), read(c.resolve("change-meta.yaml")));
            Files.writeString(changeDir.resolve("proposal.md"), "## Why\n\nA preset-link archive capture.\n");
            Files.writeString(changeDir.resolve("tasks.md"), "## 1. Work\n\n- [x] 1.1 Done\n");
            Files.createDirectories(changeDir.resolve("specs/demo"));
            Files.copy(c.resolve("demo/delta.md"), changeDir.resolve("specs/demo/spec.md"));
            Path collections = c.resolve("collections");
            if (Files.isDirectory(collections)) copyTree(collections, root);
            Path opened = project;
            if (Files.isRegularFile(c.resolve("via-link.txt"))) {
                opened = root.resolve(read(c.resolve("via-link.txt")).strip());
                Files.createDirectories(opened.getParent());
                Files.createSymbolicLink(opened, project);
            }
            CliArchiveMerge.Outcome got;
            try {
                got = CliArchiveMerge.merge(opened.resolve("openspec"), change, List.of("demo"), v, Map.of(), false,
                        launchers.forCase(c, root, home));
            } catch (CliRunner.CliException e) {
                return "the CLI merge failed: " + e.getMessage();
            }
            return compare(c, got, opened);
        } finally {
            CliArchiveMerge.deleteTree(tmp);
        }
    }

    /** The plugin's outcome against the in-place run, its project path shown as the project the plugin opened. */
    static String compare(Path c, CliArchiveMerge.Outcome got, Path opened) throws IOException {
        JsonObject a = CliArchiveMergeContractTest.obj(c.resolve("in-place/archive.json"));
        if (a == null) return "no in-place capture";
        String project = opened.toString();
        if (a.has("archive") && a.get("archive").isJsonObject()) {
            if (got.refused()) return "refused: " + got.refusal();
            String expected = read(c.resolve("in-place/main-after.md"));
            if (!expected.equals(got.specs().get("demo"))) return "the merged spec differs";
            List<String> warnings = new ArrayList<>();
            JsonObject archive = a.getAsJsonObject("archive");
            if (archive.has("warnings")) {
                for (var w : archive.getAsJsonArray("warnings")) warnings.add(w.getAsString().replace("/fixture/demo-project", project));
            }
            if (!warnings.equals(got.warnings())) return "warnings: expected " + warnings + ", got " + got.warnings();
            return null;
        }
        String message = CliArchiveMergeContractTest.statusMessage(a);
        if (message == null) return "the in-place run neither archived nor refused";
        String expected = message.replace("/fixture/demo-project", project);
        return expected.equals(got.refusal()) ? null : "refusal: expected <" + expected + ">, got <" + got.refusal() + ">";
    }

    static String read(Path p) throws IOException {
        return Files.readString(p, StandardCharsets.UTF_8);
    }

    static void copyTree(Path from, Path to) throws IOException {
        try (Stream<Path> files = Files.walk(from)) {
            for (Path f : files.toList()) {
                Path target = to.resolve(from.relativize(f).toString());
                if (Files.isDirectory(f)) Files.createDirectories(target);
                else Files.copy(f, target);
            }
        }
    }
}
