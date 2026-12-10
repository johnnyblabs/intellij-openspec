package com.johnnyblabs.openspec.dialogs;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.model.ChangeArtifactDag;
import com.johnnyblabs.openspec.util.CliOutputParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Bulk Archive's readiness rule against captured CLI output: artifact status from {@code openspec status --json}, and
 * task counts read from the captured projects' real {@code tasks.md}, checked against the same capture's
 * {@code openspec list --json} counts. The warning line is checked against the bulk-archive template's own example.
 */
@CliFixtureSuite
class BulkArchiveReadinessTest {

    private static final Path CLI = Path.of("src/test/resources/fixtures/cli");

    private static ChangeArtifactDag status(String fixture) throws IOException {
        return CliOutputParser.parseChangeStatus(Files.readString(CLI.resolve(fixture)));
    }

    /** A captured change (its real folder), with the {@code [completedTasks, totalTasks]} its capture's list reports. */
    private record Captured(Change change, int done, int total) {
    }

    private static Captured captured(String project, String name) throws IOException {
        Path root = CLI.resolve(project);
        JsonObject entry = JsonParser.parseString(Files.readString(root.resolve("list.json"))).getAsJsonObject()
                .getAsJsonArray("changes").asList().stream().map(e -> e.getAsJsonObject())
                .filter(o -> o.get("name").getAsString().equals(name)).findFirst().orElseThrow();
        Change change = new Change(name, root.resolve("openspec/changes").resolve(name).toString());
        return new Captured(change, entry.get("completedTasks").getAsInt(), entry.get("totalTasks").getAsInt());
    }

    private static BulkArchiveDialog.ChangeRow row(Change change, ChangeArtifactDag dag) {
        BulkArchiveDialog.ChangeRow row = new BulkArchiveDialog.ChangeRow(change);
        BulkArchiveDialog.applyStatus(row, dag, BulkArchiveReadinessTest.portTasks(change));
        return row;
    }

    @Test
    void theTaskCountIsTheCapturedLists() throws IOException {
        for (String name : List.of("t-ordered", "t-links", "t-fenced", "t-crlf", "t-cr-only", "t-boxes", "t-bom")) {
            Captured c = captured("1.13.2/task-grammar", name);
            assertArrayEquals(new int[]{c.done(), c.total()}, BulkArchiveReadinessTest.portTasks(c.change()), name);
        }
    }

    @Test
    void readyIsDoneArtifactsAndDoneTasks() throws IOException {
        Captured allDone = captured("1.13.2/task-grammar", "t-cr-only");
        assertEquals(allDone.done(), allDone.total(), "the capture's change has every task done");
        BulkArchiveDialog.ChangeRow row = row(allDone.change(), status("1.6.0/status-complete.json"));

        assertTrue(BulkArchiveReadiness.ready(row));
        assertEquals("4/4", BulkArchiveReadiness.artifactsCell(row));
        assertEquals(allDone.done() + "/" + allDone.total(), BulkArchiveReadiness.tasksCell(row));
    }

    @Test
    void anOpenTaskIsIncomplete() throws IOException {
        Captured open = captured("1.13.2/task-markers", "c");
        BulkArchiveDialog.ChangeRow row = row(open.change(), status("1.6.0/status-complete.json"));

        assertFalse(BulkArchiveReadiness.ready(row));
        assertEquals((open.total() - open.done()) + " incomplete tasks", BulkArchiveReadiness.incompleteText(row));
    }

    @Test
    void anIncompleteOrBlockedArtifactIsIncomplete() throws IOException {
        Change noTasks = new Change("no-tasks", CLI.resolve("no-such-change").toString());
        BulkArchiveDialog.ChangeRow ready = row(noTasks, status("status.json")); // specs: ready
        BulkArchiveDialog.ChangeRow blocked = row(noTasks, status("2.2.0/new-change-past-apply/status-step3.json"));

        assertFalse(BulkArchiveReadiness.ready(ready));
        assertEquals("1 incomplete artifact", BulkArchiveReadiness.incompleteText(ready));
        assertEquals("3/4", BulkArchiveReadiness.artifactsCell(ready));
        assertFalse(BulkArchiveReadiness.ready(blocked));
        assertEquals("2 incomplete artifacts", BulkArchiveReadiness.incompleteText(blocked));
    }

    @Test
    void noTasksCountsAsDone() throws IOException {
        Change noTasks = new Change("no-tasks", CLI.resolve("no-such-change").toString());
        BulkArchiveDialog.ChangeRow row = row(noTasks, status("1.6.0/status-complete.json"));

        assertTrue(BulkArchiveReadiness.ready(row));
        assertEquals("No tasks", BulkArchiveReadiness.tasksCell(row));
    }

    @Test
    void anUnreadableOrLoadingStatusIsIncomplete() {
        Change change = new Change("x", CLI.resolve("no-such-change").toString());
        BulkArchiveDialog.ChangeRow loading = new BulkArchiveDialog.ChangeRow(change);
        BulkArchiveDialog.ChangeRow unreadable = new BulkArchiveDialog.ChangeRow(change);
        BulkArchiveDialog.applyStatus(unreadable, null, new int[]{0, 0});
        BulkArchiveDialog.ChangeRow tasksUnreadable = new BulkArchiveDialog.ChangeRow(change);
        BulkArchiveDialog.applyStatus(tasksUnreadable, null, null);

        assertFalse(BulkArchiveReadiness.ready(loading));
        assertEquals("loading...", BulkArchiveReadiness.tasksCell(loading));
        assertEquals("status still loading", BulkArchiveReadiness.incompleteText(loading));
        assertFalse(BulkArchiveReadiness.ready(unreadable));
        assertEquals("?", BulkArchiveReadiness.artifactsCell(unreadable));
        assertEquals("status couldn't be read", BulkArchiveReadiness.incompleteText(unreadable));
        assertFalse(BulkArchiveReadiness.ready(tasksUnreadable));
        assertEquals("?", BulkArchiveReadiness.tasksCell(tasksUnreadable));
    }

    @Test
    void theWarningLineIsTheTemplates() throws IOException {
        // The template's example: "- add-verify-skill: 1 incomplete artifact, 3 incomplete tasks".
        String line = Files.readAllLines(CLI.resolve("bulk-archive-template/2.2.0/selection.txt")).stream()
                .filter(l -> l.contains("add-verify-skill: ")).findFirst().orElseThrow().replaceFirst("^- ", "");
        BulkArchiveDialog.ChangeRow row = new BulkArchiveDialog.ChangeRow(new Change("add-verify-skill", "/x"));
        row.loaded = true;
        row.artifactsDone = 3;
        row.artifactsTotal = 4;
        row.tasksDone = 2;
        row.tasksTotal = 5;

        assertEquals(line, BulkArchiveReadiness.warningLine("add-verify-skill", row));
    }

    @Test
    void theOptionsOmitReadyOnlyWhenNoneIsReady() {
        assertArrayEquals(new String[]{"Archive All 3", "Archive 2 Ready (Skip Incomplete)", "Cancel"},
                BulkArchiveReadiness.options(3, 2));
        assertArrayEquals(new String[]{"Archive All 3", "Cancel"}, BulkArchiveReadiness.options(3, 0));
        assertEquals(BulkArchiveReadiness.Choice.ALL, BulkArchiveReadiness.choice(0, 2));
        assertEquals(BulkArchiveReadiness.Choice.READY_ONLY, BulkArchiveReadiness.choice(1, 2));
        assertEquals(BulkArchiveReadiness.Choice.CANCEL, BulkArchiveReadiness.choice(2, 2));
        assertEquals(BulkArchiveReadiness.Choice.CANCEL, BulkArchiveReadiness.choice(1, 0), "Cancel when no Ready button");
        assertEquals(BulkArchiveReadiness.Choice.CANCEL, BulkArchiveReadiness.choice(-1, 2), "Esc");
    }

    /** A tasks file that can't be read counts nothing, as upstream's countTaskFile records it and reads on. */
    @Test
    void anUnreadableTasksFileCountsNothing(@TempDir Path dir) throws IOException {
        Path change = Files.createDirectories(dir.resolve("openspec/changes/x"));
        Files.write(change.resolve("tasks.md"), new byte[]{(byte) 0xFF, (byte) 0xFE, (byte) 0xC3}); // not UTF-8
        assertArrayEquals(new int[]{0, 0}, BulkArchiveReadinessTest.portTasks(new Change("x", change.toString())));
    }

    private static BulkArchiveDialog.ChangeRow incomplete(String name, int openTasks) {
        BulkArchiveDialog.ChangeRow row = new BulkArchiveDialog.ChangeRow(new Change(name, "/x"));
        row.loaded = true;
        row.artifactsDone = 4;
        row.artifactsTotal = 4;
        row.allComplete = openTasks != 0; // with no open tasks, an incomplete status is what's left
        row.tasksDone = 0;
        row.tasksTotal = openTasks;
        return row;
    }

    @Test
    void aStatusSayingIncompleteWithNoOpenArtifactSaysSo() {
        BulkArchiveDialog.ChangeRow row = incomplete("x", 0);
        assertEquals("artifacts not complete", BulkArchiveReadiness.incompleteText(row));
    }

    @Test
    void theQuestionListsAtMostEightAndCountsTheRest() {
        List<BulkArchiveDialog.ChangeRow> rows = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) rows.add(incomplete("c" + i, 2));
        String message = BulkArchiveReadiness.message(rows, 12);

        assertTrue(message.startsWith("10 of the 12 selected changes are incomplete:"), message);
        assertTrue(message.contains("c7: 2 incomplete tasks"), message);
        assertFalse(message.contains("c8:"), message);
        assertTrue(message.contains("and 2 more"), message);
        assertTrue(message.contains("OpenSpec would otherwise stop and ask"), message);
    }

    @Test
    void oneIncompleteChangeIsSingularAndOnlyOpenTasksMentionOpenSpecsStop() {
        String message = BulkArchiveReadiness.message(List.of(incomplete("x", 0)), 1);

        assertTrue(message.startsWith("1 of the 1 selected change is incomplete:"), message);
        assertFalse(message.contains("stop and ask"), "no open tasks, so OpenSpec's task stop doesn't apply");
        assertEquals("Archive 1 Change?", BulkArchiveReadiness.title(1));
        assertEquals("Archive 3 Changes?", BulkArchiveReadiness.title(3));
    }

    /** A change's tasks as the no-CLI port counts them (list side), as the dialog shows them with no CLI. */
    static int[] portTasks(Change change) {
        java.nio.file.Path dir = java.nio.file.Path.of(change.getPath());
        return com.johnnyblabs.openspec.util.TaskFiles.count(
                com.johnnyblabs.openspec.util.TaskFiles.listSide(dir, dir.getParent().getParent()));
    }

    /** Every row's count comes from one load, made on the first row asked for. */
    @Test
    void theCountsAreLoadedOnceForEveryRow() {
        java.util.concurrent.atomic.AtomicInteger loads = new java.util.concurrent.atomic.AtomicInteger();
        var tasksOf = BulkArchiveDialog.oneShot(() -> {
            loads.incrementAndGet();
            return java.util.Map.of("a", new int[]{1, 2}, "b", new int[]{3, 3});
        });
        assertArrayEquals(new int[]{1, 2}, tasksOf.apply(new Change("a", "/x")));
        assertArrayEquals(new int[]{3, 3}, tasksOf.apply(new Change("b", "/x")));
        assertNull(tasksOf.apply(new Change("unlisted", "/x")));
        assertEquals(1, loads.get());
    }

    /** A load that fails counts nothing for any row, and isn't run again per row. */
    @Test
    void aFailedLoadIsNotRetriedPerRow() {
        java.util.concurrent.atomic.AtomicInteger loads = new java.util.concurrent.atomic.AtomicInteger();
        var tasksOf = BulkArchiveDialog.oneShot(() -> {
            loads.incrementAndGet();
            throw new IllegalStateException("no list");
        });
        assertNull(tasksOf.apply(new Change("a", "/x")));
        assertNull(tasksOf.apply(new Change("b", "/x")));
        assertEquals(1, loads.get());
    }

    /** A cancel isn't swallowed as a failed load. */
    @Test
    void aCancelPropagates() {
        var tasksOf = BulkArchiveDialog.oneShot(() -> {
            throw new com.intellij.openapi.progress.ProcessCanceledException();
        });
        assertThrows(com.intellij.openapi.progress.ProcessCanceledException.class, () -> tasksOf.apply(new Change("a", "/x")));
    }
}
