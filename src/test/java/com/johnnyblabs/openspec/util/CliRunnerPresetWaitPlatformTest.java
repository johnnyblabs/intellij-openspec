package com.johnnyblabs.openspec.util;

import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.util.ProgressIndicatorBase;
import com.intellij.testFramework.ServiceContainerUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Which runs wait for a linked preset download ({@link CliRunner#pendingDownloads}): only a command that downloads
 * first, only from 2.4.0, reading the links of the root the CLI resolves from the run's directory (a store's own config
 * for a store root), under the data folder of the run's environment. And what a waiting run shows: the CLI's download
 * line on the progress indicator, with the earlier text back afterwards.
 */
public class CliRunnerPresetWaitPlatformTest extends BasePlatformTestCase {

    private static final String SHA = "0123456789abcdef0123456789abcdef01234567";
    private static final String REPO = "https://example.com/acme/team-presets.git";
    private static final String LINKS = "presets:\n  - repo: \"  " + REPO + "  \"\n    sha: \"" + SHA + "\"\n    use: [team]\n";

    private Path tmp;
    private Path data;
    private CliDetectionService detection;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        tmp = Files.createTempDirectory("preset-wait");
        data = tmp.resolve("xdg-data");
        detection = new CliDetectionService(getProject());
        ServiceContainerUtil.replaceService(getProject(), CliDetectionService.class, detection, getTestRootDisposable());
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            com.intellij.openapi.util.io.FileUtil.delete(tmp);
        } finally {
            super.tearDown();
        }
    }

    private GeneralCommandLine command() {
        return new GeneralCommandLine("openspec").withEnvironment("XDG_DATA_HOME", data.toString());
    }

    private Path project(String config) throws Exception {
        Path project = tmp.resolve("project");
        Files.createDirectories(project.resolve("openspec/specs"));
        Files.writeString(project.resolve("openspec/config.yaml"), config);
        return project;
    }

    private List<PresetDownloads.Pending> pending(String release, CliArgs args, Path dir) {
        CliDetectionTestSupport.fakeAvailable(detection, release);
        return CliRunner.pendingDownloads(detection, args, command(), dir.toString());
    }

    private Path expectedFolder() {
        return PresetDownloads.collectionDir(data.resolve("openspec"), REPO, SHA);
    }

    public void testA24ListWaitsForTheTrimmedRepoUnderTheRunsDataFolder() throws Exception {
        Path project = project("schema: spec-driven\n" + LINKS);
        List<PresetDownloads.Pending> pending = pending("2.4.0", CliArgs.command("list").flag("--json"), project);
        assertEquals(1, pending.size());
        assertEquals(REPO, pending.get(0).repo());
        assertEquals(expectedFolder(), pending.get(0).folder());
        assertEquals(5 * 120_000L, pending.get(0).limitMs());
    }

    public void testOlderReleasesAndCommandsThatDownloadNothingDoNotWait() throws Exception {
        Path project = project("schema: spec-driven\n" + LINKS);
        assertEquals(List.of(), pending("2.3.0", CliArgs.command("list").flag("--json"), project));
        assertEquals(List.of(), pending("2.4.1", CliArgs.command("doctor").flag("--json"), project));
        assertEquals(List.of(), pending("2.4.1", CliArgs.command("templates").flag("--json"), project));
        assertEquals(1, pending("2.4.1", CliArgs.command("lifecycle actions").flag("--json"), project).size());
    }

    public void testADownloadedCommitIsNotWaitedFor() throws Exception {
        Path project = project("schema: spec-driven\n" + LINKS);
        Files.createDirectories(expectedFolder());
        assertEquals(List.of(), pending("2.4.0", CliArgs.command("status").flag("--json"), project));
    }

    public void testAStoreRootsOwnLinksAreRead() throws Exception {
        Path store = tmp.resolve("stores/demo");
        Files.createDirectories(store.resolve(".openspec-store"));
        Files.writeString(store.resolve(".openspec-store/store.yaml"), "version: 1\nid: demo\n");
        Files.createDirectories(store.resolve("openspec/specs"));
        Files.writeString(store.resolve("openspec/config.yaml"), "schema: spec-driven\n" + LINKS);
        Files.createDirectories(data.resolve("openspec/stores"));
        Files.writeString(data.resolve("openspec/stores/registry.yaml"), "version: 1\nstores:\n  demo:\n    backend:\n"
                + "      type: git\n      local_path: " + store + "\n");
        Path pointer = tmp.resolve("pointer");
        Files.createDirectories(pointer.resolve("openspec"));
        Files.writeString(pointer.resolve("openspec/config.yaml"), "store: demo\n");

        List<PresetDownloads.Pending> pending = pending("2.4.0", CliArgs.command("list").flag("--json"), pointer);
        assertEquals(List.of(expectedFolder()), pending.stream().map(PresetDownloads.Pending::folder).toList());
    }

    public void testARunInAnotherDirectoryReadsThatDirectorysRoot() throws Exception {
        project("schema: spec-driven\n");
        Path copy = tmp.resolve("copy");
        Files.createDirectories(copy.resolve("openspec/specs"));
        Files.writeString(copy.resolve("openspec/config.yaml"), "schema: spec-driven\n" + LINKS);
        assertEquals(1, pending("2.4.0", CliArgs.command("archive").flag("--yes"), copy).size());
        assertEquals(0, pending("2.4.0", CliArgs.command("archive").flag("--yes"), tmp.resolve("project")).size());
    }

    public void testTheProgressLineIsShownWhileWaitingAndTheEarlierTextIsBack() throws Exception {
        Path stub = tmp.resolve("Stub.java");
        Path folder = expectedFolder();
        Files.writeString(stub, "public class Stub { public static void main(String[] a) throws Exception {"
                + " Thread.sleep(1500); java.nio.file.Files.createDirectories(java.nio.file.Path.of(a[0]));"
                + " System.out.print(\"ok\"); } }");
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        GeneralCommandLine cmd = new GeneralCommandLine(java, stub.toString(), folder.toString());
        List<String> shown = new ArrayList<>();
        ProgressIndicatorBase indicator = new ProgressIndicatorBase() {
            @Override
            public void setText2(String text) {
                shown.add(text);
                super.setText2(text);
            }
        };
        CliRunner.CliResult[] result = new CliRunner.CliResult[1];
        ProgressManager.getInstance().runProcess(() -> {
            // Set inside the task: starting the indicator clears its text.
            indicator.setText2("Listing changes");
            shown.clear();
            try {
                result[0] = CliRunner.runProcess(cmd, 10_000,
                        List.of(new PresetDownloads.Pending(REPO, folder, 60_000)));
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }, indicator);
        assertEquals("ok", result[0].stdout().strip());
        assertEquals(List.of("Downloading the preset collection " + REPO + "...", "Listing changes"), shown);
        assertEquals("Listing changes", indicator.getText2());
    }
}
