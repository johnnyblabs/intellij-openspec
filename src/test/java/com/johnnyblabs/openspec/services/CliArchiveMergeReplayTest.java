package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/**
 * Contract test, replayed: the plugin's CLI-computed merge ({@link CliArchiveMerge}) reads each release's captured
 * archive run ({@code fixtures/cli/archive-<v>/}) as that release printed it. A stand-in CLI answers each run with the
 * capture: its output and exit code, the main specs it wrote or deleted, and the change moved only when it archived.
 * What the plugin then reports (the specs, the refusal, whether validation was skipped) must be the capture's. The
 * same comparison runs on the real CLIs in {@link CliArchiveMergeContractTest} ({@code ./gradlew cliMatrix}).
 */
@CliFixtureSuite
class CliArchiveMergeReplayTest {

    @TestFactory
    Stream<DynamicTest> eachReleasesCapturedArchiveIsReadAsItsCli() {
        return CliArchiveMergeContractTest.RELEASES.stream().map(v -> DynamicTest.dynamicTest(v, () ->
                CliArchiveMergeContractTest.assertNoDifferences(v, (c, home) -> replaying(v, c))));
    }

    /** The release's captured answer to the run it is given: validated, or with {@code --no-validate}. */
    static CliArchiveMerge.Launcher replaying(String v, Path c) {
        boolean json = FixtureVersions.compare(v, CliArchiveMerge.JSON_FROM) >= 0;
        return (dir, args) -> {
            try {
                boolean novalidate = args.resolve(v).argv().contains("--no-validate");
                String out = read(c.resolve(json ? (novalidate ? "archive-novalidate.json" : "archive.json")
                        : (novalidate ? "archive-novalidate-human.txt" : "archive-human.txt")));
                int exit = Integer.parseInt(read(c.resolve(novalidate ? "exit-novalidate.txt" : "exit.txt")).strip());
                boolean archived = json ? exit == 0
                        : exit == 0 && !out.contains("Aborted. No files were changed.")
                        && !out.contains("Validation failed. Please fix the errors before archiving.");
                if (archived) write(c, dir.resolve("openspec"), read(c.resolve("change.txt")).strip(), novalidate);
                return new CliRunner.CliResult(exit, out, "");
            } catch (IOException e) {
                throw new CliRunner.CliException(e.getMessage(), e);
            }
        };
    }

    /** What the release left: each spec written (bytes) or deleted, and the change moved into the archive. */
    private static void write(Path c, Path os, String change, boolean novalidate) throws IOException {
        try (Stream<Path> files = Files.walk(c)) {
            for (Path delta : files.filter(p -> p.getFileName().toString().equals("delta.md")).toList()) {
                String cap = c.relativize(delta.getParent()).toString().replace('\\', '/');
                Path after = delta.resolveSibling(novalidate ? "main-after-novalidate.md" : "main-after.md");
                Path spec = os.resolve("specs").resolve(cap).resolve("spec.md");
                if (Files.isRegularFile(after)) {
                    Files.createDirectories(spec.getParent());
                    Files.write(spec, Files.readAllBytes(after));
                } else {
                    Files.deleteIfExists(spec);
                }
            }
        }
        Path archive = Files.createDirectories(os.resolve("changes/archive"));
        Files.move(os.resolve("changes").resolve(change), archive.resolve("archived-" + change));
    }

    private static String read(Path p) throws IOException {
        return Files.readString(p, StandardCharsets.UTF_8);
    }

}
