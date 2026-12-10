package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * With a CLI detected, every count comes from the CLI's own answer, replayed here from the captures
 * ({@code fixtures/cli/<v>/task-progress/}), and the plugin's own reading is never used: a 1.5.0 CLI counts a custom
 * schema's {@code todo.md} as no tasks, where the plugin's target counts it. An answer that can't be read gives no count.
 */
@CliFixtureSuite
class TaskProgressTest {

    @AfterEach
    void restore() {
        TaskProgress.setForTest(null, null);
    }

    private static CliRunner.CliResult captured(String path) throws IOException {
        Path json = FixtureVersions.CLI.resolve(path);
        Path exit = json.resolveSibling(json.getFileName().toString().replace(".json", ".exit"));
        return new CliRunner.CliResult(Integer.parseInt(Files.readString(exit).strip()), Files.readString(json), "");
    }

    @Test
    void theChangeNodeAndBulkArchiveShowListsCountFromTheCli() throws IOException {
        CliRunner.CliResult list = captured("1.5.0/task-progress/tracks/list.json");
        TaskProgress.setForTest((project, args) -> list, true);
        Map<String, int[]> counts = TaskProgress.listCounts(null, List.of(new Change("t-todo-file", "/nowhere")));
        assertArrayEquals(new int[]{0, 0}, counts.get("t-todo-file"), "1.5.0 counts only tasks.md");
    }

    @Test
    void thePanelApplyAndVerifyShowApplysProgressFromTheCli() throws IOException {
        CliRunner.CliResult apply = captured("1.13.1/task-progress/tracks/apply/t-nested-glob.json");
        TaskProgress.setForTest((project, args) -> apply, true);
        TaskProgress.ApplyCounts c = TaskProgress.applyCounts(null, "t-nested-glob", "/nowhere");
        assertNotNull(c);
        assertEquals(0, c.total(), "1.13.1's apply reads no glob");
        assertTrue(c.trackingConfigured(), "before 1.13.2 the CLI says nothing about tracking: it is configured");

        CliRunner.CliResult untracked = captured("2.3.0/task-progress/tracks/apply/t-no-apply-block.json");
        TaskProgress.setForTest((project, args) -> untracked, true);
        assertFalse(TaskProgress.applyCounts(null, "t-no-apply-block", "/nowhere").trackingConfigured());
    }

    @Test
    void anAnswerThatCantBeReadGivesNoCount() {
        TaskProgress.setForTest((project, args) -> new CliRunner.CliResult(1, "", "boom"), true);
        assertEquals(Map.of(), TaskProgress.listCounts(null, List.of(new Change("a", "/nowhere"))));
        assertNull(TaskProgress.applyCounts(null, "a", "/nowhere"));
        TaskProgress.setForTest((project, args) -> {
            throw new CliRunner.CliException("no run");
        }, true);
        assertEquals(Map.of(), TaskProgress.listCounts(null, List.of(new Change("a", "/nowhere"))));
        assertNull(TaskProgress.applyCounts(null, "a", "/nowhere"));
    }
}
