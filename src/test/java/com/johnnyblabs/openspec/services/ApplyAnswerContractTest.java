package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.util.TaskFiles;
import com.johnnyblabs.openspec.util.TaskProgressCaptures;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The panel's apply read against each release's captured {@code instructions apply} runs on the {@code tracks-paths}
 * project: with a CLI, a refusal or a readable state as that run gave; with none, the target release's own reading
 * gives no state exactly where that release's run failed.
 */
@CliFixtureSuite
class ApplyAnswerContractTest {

    static final List<String> RELEASES = FixtureVersions.versionsWith("task-progress/" + TaskProgressCaptures.PATHS + "/apply",
            List.of("1.4.0", "1.7.0", "1.8.0", "1.13.1", "1.13.2", "2.4.1"));

    private static CliRunner.CliResult run(String v, String change) throws IOException {
        Path apply = TaskProgressCaptures.dir(v, TaskProgressCaptures.PATHS).resolve("apply");
        Path stderr = apply.resolve(change + ".stderr");
        return new CliRunner.CliResult(Integer.parseInt(Files.readString(apply.resolve(change + ".exit")).strip()),
                Files.readString(apply.resolve(change + ".json")), Files.exists(stderr) ? Files.readString(stderr) : "");
    }

    @Test
    void everyCapturedRunIsAStateOrARefusal() throws IOException {
        int cases = 0;
        for (String v : RELEASES) {
            for (String change : TaskProgressCaptures.applyChanges(v, TaskProgressCaptures.PATHS)) {
                CliRunner.CliResult run = run(v, change);
                TaskProgress.ApplyAnswer a = TaskProgress.answerFrom(run);
                String what = v + " " + change;
                assertTrue(a.cliDetected(), what);
                assertEquals(run.exitCode() != 0, a.stateMissing(), what);
                assertEquals(run.exitCode() != 0, a.refusal() != null, what + " " + a);
                assertEquals(run.exitCode() == 0, a.counts() != null, what);
                if (a.refusal() != null) assertNull(a.error(), what);
                cases++;
            }
        }
        assertTrue(cases >= RELEASES.size() * 10, "cases: " + cases);
    }

    @Test
    void theBoundariesAreTheReleasesOwn() throws IOException {
        // 1.4.0 refuses a folder at the tracked path on stderr (before the envelope), 1.13.2 reads it.
        assertEquals("EISDIR: illegal operation on a directory, read", TaskProgress.answerFrom(run("1.4.0", "p-tracks-folder")).refusal());
        assertTrue(TaskProgress.answerFrom(run("1.13.1", "p-tracks-folder")).stateMissing());
        assertFalse(TaskProgress.answerFrom(run("1.13.2", "p-tracks-folder")).stateMissing());
        // A tracked path outside the change: read through 1.7.0, refused in the envelope from 1.8.0.
        assertFalse(TaskProgress.answerFrom(run("1.7.0", "p-tracks-outside")).stateMissing());
        String refusal = TaskProgress.answerFrom(run("1.8.0", "p-tracks-outside")).refusal();
        assertNotNull(refusal);
        assertTrue(refusal.startsWith("Invalid schema at "), refusal);
    }

    /** With no CLI, the release's own reading gives no state where its captured run failed. */
    @Test
    void withNoCliTheReadingHasNoStateWhereTheRunFailed(@TempDir Path tmp) throws IOException {
        for (String v : RELEASES) {
            Path root = tmp.resolve(v);
            copy(TaskProgressCaptures.dir(v, TaskProgressCaptures.PATHS).resolve("openspec"), root.resolve("openspec"));
            for (String change : TaskProgressCaptures.applyChanges(v, TaskProgressCaptures.PATHS)) {
                TaskProgress.ApplyAnswer a = TaskProgress.diskApplyAnswer(root.resolve("openspec/changes").resolve(change),
                        root.resolve("openspec"), TaskFiles.Reading.at(v, null));
                assertFalse(a.cliDetected());
                assertNull(a.refusal());
                assertEquals(run(v, change).exitCode() != 0, a.stateMissing(), v + " " + change);
            }
        }
    }

    private static void copy(Path from, Path to) throws IOException {
        try (Stream<Path> files = Files.walk(from)) {
            for (Path p : files.toList()) {
                Path target = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(target);
                else Files.copy(p, target);
            }
        }
    }
}
