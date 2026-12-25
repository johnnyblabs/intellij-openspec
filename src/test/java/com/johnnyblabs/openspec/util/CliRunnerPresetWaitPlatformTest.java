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
            // The light project is shared by later tests: leave no openspec/ at its base path, on disk or in the VFS.
            com.johnnyblabs.openspec.LightProjectDisk.delete(getProject(), "openspec");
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

    private List<PresetDownloads.Pending> pending(String release, CliArgs args, Path dir) throws Exception {
        CliDetectionTestSupport.fakeAvailable(detection, release);
        return offEdt(() -> CliRunner.pendingDownloads(detection, args, command(), dir.toString()));
    }

    /** CLI runs happen off the UI thread; on it, a run never waits. */
    private static <T> T offEdt(java.util.concurrent.Callable<T> work) throws Exception {
        return com.intellij.openapi.application.ApplicationManager.getApplication().executeOnPooledThread(work).get();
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
        // On the UI thread, or with no CLI detected, never: not even for a release and command that download.
        CliDetectionTestSupport.fakeAvailable(detection, "2.4.1");
        assertEquals(List.of(), CliRunner.pendingDownloads(detection, CliArgs.command("list").flag("--json"), command(),
                project.toString()));
        CliDetectionTestSupport.fakeUnavailable(detection);
        assertEquals(List.of(), offEdt(() -> CliRunner.pendingDownloads(detection,
                CliArgs.command("list").flag("--json"), command(), project.toString())));
        assertEquals(List.of(), pending("2.3.0", CliArgs.command("list").flag("--json"), project));
        assertEquals(List.of(), pending("2.4.1", CliArgs.command("doctor").flag("--json"), project));
        assertEquals(List.of(), pending("2.4.1", CliArgs.command("templates").flag("--json"), project));
        assertEquals(1, pending("2.4.1", CliArgs.command("lifecycle actions").flag("--json"), project).size());
    }

    public void testWithoutXdgDataHomeTheDataFolderIsUnderTheRunsHome() throws Exception {
        if (com.intellij.openapi.util.SystemInfo.isWindows) return;
        Path project = project("schema: spec-driven\n" + LINKS);
        Path home = tmp.resolve("home");
        CliDetectionTestSupport.fakeAvailable(detection, "2.4.0");
        // An empty XDG_DATA_HOME is unset to the CLI (global-config.js), which then uses ~/.local/share/openspec.
        GeneralCommandLine cmd = new GeneralCommandLine("openspec").withEnvironment("XDG_DATA_HOME", "")
                .withEnvironment("HOME", home.toString());
        List<PresetDownloads.Pending> pending = offEdt(() -> CliRunner.pendingDownloads(detection,
                CliArgs.command("list").flag("--json"), cmd, project.toString()));
        assertEquals(List.of(PresetDownloads.collectionDir(home.resolve(".local/share/openspec"), REPO, SHA)),
                pending.stream().map(PresetDownloads.Pending::folder).toList());
    }

    /** A relative XDG_DATA_HOME is the CLI's folder in the directory it runs in, here the project. */
    public void testARelativeXdgDataHomeIsUnderTheRunsDirectory() throws Exception {
        Path project = project("schema: spec-driven\n" + LINKS);
        CliDetectionTestSupport.fakeAvailable(detection, "2.4.0");
        GeneralCommandLine cmd = new GeneralCommandLine("openspec").withEnvironment("XDG_DATA_HOME", "rel/data");
        List<PresetDownloads.Pending> pending = offEdt(() -> CliRunner.pendingDownloads(detection,
                CliArgs.command("list").flag("--json"), cmd, project.toString()));
        assertEquals(List.of(PresetDownloads.collectionDir(project.resolve("rel/data/openspec"), REPO, SHA)),
                pending.stream().map(PresetDownloads.Pending::folder).toList());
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

    /**
     * A shell script standing in for the CLI: it takes 2.5 s, past the 1 s timeout, then makes the commit folder and
     * prints ok. Unix only: the runner starts the detected path directly.
     */
    private String slowCli() throws Exception {
        Path script = tmp.resolve("fake-openspec");
        Files.writeString(script, "#!/bin/sh\nsleep 2.5\nmkdir -p '" + expectedFolder() + "'\necho ok\n");
        assertTrue(script.toFile().setExecutable(true));
        return script.toString();
    }

    public void testAProjectRunWaitsForTheDownloadOfTheProjectsRoot() throws Exception {
        if (com.intellij.openapi.util.SystemInfo.isWindows) return;
        Path base = Path.of(getProject().getBasePath());
        assertFalse("no openspec/ of another test's at the base path", Files.exists(base.resolve("openspec")));
        Files.createDirectories(base.resolve("openspec/specs"));
        Files.writeString(base.resolve("openspec/config.yaml"), "schema: spec-driven\n" + LINKS);
        CliDetectionTestSupport.fakeAvailableAt(detection, "2.4.0", slowCli());
        CliRunner.CliResult result = offEdt(() -> CliRunner.run(getProject(), 1_000,
                CliArgs.command("list").flag("--json").env("XDG_DATA_HOME", data.toString())));
        assertEquals("ok", result.stdout().strip());
    }

    public void testARunInACopyWaitsForTheCopysDownloadNotTheProjects() throws Exception {
        if (com.intellij.openapi.util.SystemInfo.isWindows) return;
        Path base = Path.of(getProject().getBasePath());
        Files.createDirectories(base.resolve("openspec/specs"));
        Files.writeString(base.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Path copy = tmp.resolve("copy");
        Files.createDirectories(copy.resolve("openspec/specs"));
        Files.writeString(copy.resolve("openspec/config.yaml"), "schema: spec-driven\n" + LINKS);
        CliDetectionTestSupport.fakeAvailableAt(detection, "2.4.0", slowCli());
        CliRunner.CliResult result = offEdt(() -> CliRunner.run(getProject(), 1_000, copy,
                CliArgs.command("archive").flag("--yes").env("XDG_DATA_HOME", data.toString())));
        assertEquals("ok", result.stdout().strip());
    }

    public void testTheProgressLineIsShownWhileWaitingAndTheEarlierTextIsBack() throws Exception {
        Path stub = tmp.resolve("Stub.java");
        Path folder = expectedFolder();
        // The download ends at 1.5 s; the command's own work takes 1.5 s more.
        Files.writeString(stub, "public class Stub { public static void main(String[] a) throws Exception {"
                + " Thread.sleep(1500); java.nio.file.Files.createDirectories(java.nio.file.Path.of(a[0]));"
                + " Thread.sleep(a.length > 1 ? 60000 : 1500); System.out.print(\"ok\"); } }");
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        GeneralCommandLine cmd = new GeneralCommandLine(java, stub.toString(), folder.toString());
        List<String> shown = new ArrayList<>();
        long[] restoredAt = {0};
        ProgressIndicatorBase indicator = new ProgressIndicatorBase() {
            @Override
            public void setText2(String text) {
                shown.add(text);
                if ("Listing changes".equals(text)) restoredAt[0] = System.nanoTime();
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
                        List.of(new PresetDownloads.Pending(REPO, folder, 60_000)), () -> false);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }, indicator);
        long returnedAt = System.nanoTime();
        assertEquals("ok", result[0].stdout().strip());
        assertEquals(List.of("Downloading the preset collection " + REPO + "...", "Listing changes"), shown);
        assertEquals("Listing changes", indicator.getText2());
        // Restored when the download ended, not when the command did, 1.5 s later.
        assertTrue((returnedAt - restoredAt[0]) / 1e9 > 0.8);
    }

    public void testTheEarlierTextIsBackWhenAWaitingRunIsStopped() throws Exception {
        Path stub = tmp.resolve("Stub.java");
        Files.writeString(stub, "public class Stub { public static void main(String[] a) throws Exception {"
                + " Thread.sleep(60000); } }");
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        GeneralCommandLine cmd = new GeneralCommandLine(java, stub.toString());
        ProgressIndicatorBase indicator = new ProgressIndicatorBase();
        Exception[] thrown = new Exception[1];
        ProgressManager.getInstance().runProcess(() -> {
            indicator.setText2("Listing changes");
            try {
                CliRunner.runProcess(cmd, 1_000, List.of(new PresetDownloads.Pending(REPO, expectedFolder(), 500)),
                        () -> false);
            } catch (Exception e) {
                thrown[0] = e;
            }
        }, indicator);
        assertTrue(thrown[0] instanceof CliRunner.CliException c && c.timedOut());
        assertEquals("Listing changes", indicator.getText2());
    }
}
