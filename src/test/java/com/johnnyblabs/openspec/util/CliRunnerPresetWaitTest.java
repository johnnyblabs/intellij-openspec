package com.johnnyblabs.openspec.util;

import com.intellij.execution.configurations.GeneralCommandLine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link CliRunner#runProcess(GeneralCommandLine, int, List)} with pending preset downloads, against a stub child that
 * plays the CLI: it sleeps, makes commit folders when its "download" ends, and prints {@code ok} when it finishes. Each
 * test's 2 s timeout is shorter than the stub's run, so a runner that ignored the downloads would time out; the first
 * test proves that against the same stub.
 */
class CliRunnerPresetWaitTest {

    private static final int TIMEOUT_MS = 2_000;
    private static final String REPO_A = "https://example.com/acme/presets";
    private static final String REPO_B = "git@example.com:acme/other.git";

    @TempDir
    Path tmp;
    private Path stub;
    private Path a;
    private Path b;

    @BeforeEach
    void writeStub() throws Exception {
        stub = tmp.resolve("Stub.java");
        // Args: steps of "sleep:<ms>" and "mkdir:<path>", then prints ok.
        Files.writeString(stub, "public class Stub { public static void main(String[] args) throws Exception {"
                + " for (String s : args) { String[] p = s.split(\":\", 2);"
                + " if (p[0].equals(\"sleep\")) Thread.sleep(Long.parseLong(p[1]));"
                + " else java.nio.file.Files.createDirectories(java.nio.file.Path.of(p[1])); }"
                + " System.out.print(\"ok\"); } }");
        a = tmp.resolve("data/presets/presets-aaaaaaaaaaaa/0123456789abcdef0123456789abcdef01234567");
        b = tmp.resolve("data/presets/other-bbbbbbbbbbbb/0123456789abcdef0123456789abcdef01234567");
    }

    private GeneralCommandLine stub(String... steps) {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        GeneralCommandLine cmd = new GeneralCommandLine(java, stub.toString());
        cmd.addParameters(steps);
        return cmd;
    }

    private static CliRunner.CliResult run(GeneralCommandLine cmd, int timeoutMs, List<PresetDownloads.Pending> downloads)
            throws Exception {
        return CliRunner.runProcess(cmd, timeoutMs, downloads, () -> false);
    }

    private static PresetDownloads.Pending pending(String repo, Path folder, long limitMs) {
        return new PresetDownloads.Pending(repo, folder, limitMs);
    }

    @Test
    void aDownloadLongerThanTheTimeoutCompletes() throws Exception {
        String[] steps = {"sleep:4000", "mkdir:" + a};
        CliRunner.CliResult result = run(stub(steps), TIMEOUT_MS, List.of(pending(REPO_A, a, 60_000)));
        assertEquals("ok", result.stdout().strip(), result.stderr());

        // The same run with no pending download is stopped: the stub does outlast the timeout.
        Files.delete(a);
        CliRunner.CliException e = assertThrows(CliRunner.CliException.class,
                () -> run(stub(steps), TIMEOUT_MS, List.of()));
        assertTrue(e.timedOut());
    }

    @Test
    void theTimeoutCountsFromTheMomentTheFolderAppears() {
        long start = System.nanoTime();
        CliRunner.CliException e = assertThrows(CliRunner.CliException.class, () -> run(
                stub("sleep:3000", "mkdir:" + a, "sleep:60000"), TIMEOUT_MS, List.of(pending(REPO_A, a, 60_000))));
        double seconds = (System.nanoTime() - start) / 1e9;
        assertTrue(e.timedOut());
        assertEquals("OpenSpec CLI command timed out after 2s", e.getMessage(), "a plain timeout once downloaded");
        // At least the 3 s download plus the 2 s timeout; well short of the 60 s download limit.
        assertTrue(seconds > 4.5 && seconds < 15, seconds + "s");
    }

    @Test
    void aFolderAlreadyThereKeepsThePlainTimeout() throws Exception {
        Files.createDirectories(a);
        long start = System.nanoTime();
        CliRunner.CliException e = assertThrows(CliRunner.CliException.class, () -> run(
                stub("sleep:60000"), TIMEOUT_MS, List.of(pending(REPO_A, a, 60_000))));
        double seconds = (System.nanoTime() - start) / 1e9;
        assertEquals("OpenSpec CLI command timed out after 2s", e.getMessage());
        assertTrue(seconds < 5, seconds + "s");
    }

    @Test
    void twoDownloadsAreBothWaitedFor() throws Exception {
        // A lands at 3 s, B at 6 s: waiting only for A would stop the run at 5 s.
        CliRunner.CliResult result = run(
                stub("sleep:3000", "mkdir:" + a, "sleep:3000", "mkdir:" + b), TIMEOUT_MS,
                List.of(pending(REPO_A, a, 60_000), pending(REPO_B, b, 60_000)));
        assertEquals("ok", result.stdout().strip(), result.stderr());
    }

    @Test
    void theWaitEndsAtTheGitLimitsAndNamesTheDownloadStillGoing() {
        // A lands at once; B never does. The limits add up to 3 s, and the 2 s timeout is the margin: 5 s.
        long start = System.nanoTime();
        CliRunner.CliException e = assertThrows(CliRunner.CliException.class, () -> run(
                stub("mkdir:" + a, "sleep:60000"), TIMEOUT_MS,
                List.of(pending(REPO_A, a, 1_500), pending(REPO_B, b, 1_500))));
        double seconds = (System.nanoTime() - start) / 1e9;
        assertTrue(e.timedOut());
        assertTrue(seconds > 4.8 && seconds < 10, seconds + "s");
        assertEquals("OpenSpec CLI command timed out after 5s while downloading the preset collection " + REPO_B
                + ". The next run starts the download again, and this one may have left a partial download in"
                + " OpenSpec's data folder. Run openspec list somewhere with internet access, such as your own"
                + " terminal. Or clone the repo yourself, and in openspec/config.yaml replace repo and sha with path.",
                e.getMessage());
    }

    @Test
    void theTimeoutIsTheMarginPastTheGitLimits() {
        // Limits far under the timeout: the run still gets its full timeout on top of them.
        long start = System.nanoTime();
        CliRunner.CliException e = assertThrows(CliRunner.CliException.class, () -> run(
                stub("sleep:60000"), TIMEOUT_MS, List.of(pending(REPO_A, a, 1_000))));
        double seconds = (System.nanoTime() - start) / 1e9;
        assertTrue(seconds > 2.8 && seconds < 8, seconds + "s");
        assertTrue(e.getMessage().startsWith("OpenSpec CLI command timed out after 3s while downloading the preset"
                + " collection " + REPO_A + "."), e.getMessage());
    }

    @Test
    void aGoneProjectEndsTheWaitAndStopsTheRun() {
        // A run without a progress indicator can't be cancelled: the project closing ends it instead.
        boolean[] gone = {false};
        long start = System.nanoTime();
        new Thread(() -> {
            try {
                Thread.sleep(1_000);
            } catch (InterruptedException ignored) {
            }
            gone[0] = true;
        }).start();
        assertThrows(com.intellij.openapi.progress.ProcessCanceledException.class, () -> CliRunner.runProcess(
                stub("sleep:60000"), TIMEOUT_MS, List.of(pending(REPO_A, a, 60_000)), () -> gone[0]));
        assertTrue((System.nanoTime() - start) / 1e9 < 5);
    }

    @Test
    void aRunThatEndsDuringTheDownloadReturnsAtOnce() throws Exception {
        // The CLI stops on a failed download or a refused link; its exit ends the wait.
        long start = System.nanoTime();
        CliRunner.CliResult result = run(stub("sleep:200"), TIMEOUT_MS,
                List.of(pending(REPO_A, a, 60_000)));
        assertEquals("ok", result.stdout().strip());
        assertTrue((System.nanoTime() - start) / 1e9 < 10);
    }
}
