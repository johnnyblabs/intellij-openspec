package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.CliFixtureSuite;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Contract test, replayed: the plugin's CLI-computed merge of a project that links presets by folder
 * ({@code fixtures/cli/<v>/archive-presets/}). The stand-in CLI answers with the run the release gave on the config
 * the copy holds: the config as written ({@code on-copy-verbatim/}), or, where the case captured it, the config with
 * each {@code ../../<name>} link as the folder's absolute path, double-quoted ({@code on-copy-absolute/}). Any other
 * config fails. The outcome must be the in-place run's, so a copy left as written on 2.4 gets the captured
 * {@code preset_collection_missing} refusal and fails. The same cases run on the real CLIs in
 * {@link CliArchiveMergePresetLinksContractTest} ({@code ./gradlew cliMatrix}).
 */
@CliFixtureSuite
class CliArchiveMergePresetLinksReplayTest {

    private static final Pattern LINK = Pattern.compile("path: \\.\\./\\.\\./([a-z-]+)\n");

    @TestFactory
    Stream<DynamicTest> theCopysLinksNameTheProjectsFolders() {
        return CliArchiveMergePresetLinksContractTest.RELEASES.stream().map(v -> DynamicTest.dynamicTest(v, () ->
                CliArchiveMergePresetLinksContractTest.assertNoDifferences(v, (c, root, home) -> replaying(v, c, root))));
    }

    /** The case's config with each {@code ../../<name>} link as that folder's absolute path, double-quoted. */
    static String absoluteConfig(String config, Path root) throws IOException {
        Path real = root.toRealPath();
        Matcher m = LINK.matcher(config);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String folder = real.resolve(m.group(1)).toString().replace("\\", "\\\\").replace("\"", "\\\"");
            m.appendReplacement(out, Matcher.quoteReplacement("path: \"" + folder + "\"\n"));
        }
        m.appendTail(out);
        return out.toString();
    }

    /** The captured run on the copy's config, its sanitized paths read as this run's folders. */
    static CliArchiveMerge.Launcher replaying(String v, Path c, Path root) {
        return (dir, args) -> {
            try {
                String config = CliArchiveMergePresetLinksContractTest.read(c.resolve("config.yaml"));
                String got = CliArchiveMergePresetLinksContractTest.read(dir.resolve("openspec/config.yaml"));
                // The run captured on the config the plugin wrote: as written, or with absolute links where the case
                // captured that; any other config has no captured answer.
                Path run;
                if (got.equals(config)) {
                    run = c.resolve("on-copy-verbatim");
                } else if (Files.isDirectory(c.resolve("on-copy-absolute")) && got.equals(absoluteConfig(config, root))) {
                    run = c.resolve("on-copy-absolute");
                } else {
                    throw new CliRunner.CliException("no captured run for the copy's config on " + v + ":\n" + got);
                }
                String out = CliArchiveMergePresetLinksContractTest.read(run.resolve("archive.json"))
                        .replace("/fixture/copy", dir.toString())
                        .replace("/fixture/tmp", dir.getParent().toString())
                        .replace("/fixture/root", root.toRealPath().toString());
                int exit = Integer.parseInt(CliArchiveMergePresetLinksContractTest.read(run.resolve("exit.txt")).strip());
                if (exit == 0) {
                    Files.write(dir.resolve("openspec/specs/demo/spec.md"), Files.readAllBytes(run.resolve("main-after.md")));
                    String change = CliArchiveMergePresetLinksContractTest.read(c.resolve("change.txt")).strip();
                    Path archive = Files.createDirectories(dir.resolve("openspec/changes/archive"));
                    Files.move(dir.resolve("openspec/changes").resolve(change), archive.resolve("archived-" + change));
                }
                return new CliRunner.CliResult(exit, out, "");
            } catch (IOException e) {
                throw new CliRunner.CliException(e.getMessage(), e);
            }
        };
    }
}
