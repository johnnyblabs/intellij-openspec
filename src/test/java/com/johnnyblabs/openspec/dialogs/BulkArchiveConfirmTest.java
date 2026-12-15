package com.johnnyblabs.openspec.dialogs;

import com.intellij.openapi.ui.TestDialog;
import com.intellij.openapi.ui.TestDialogManager;
import com.intellij.openapi.util.Disposer;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.ServiceContainerUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.model.ChangeArtifactDag;
import com.johnnyblabs.openspec.services.ArtifactOrchestrationService;
import com.johnnyblabs.openspec.util.CliOutputParser;

import javax.swing.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The Bulk Archive dialog's selection and its question before archiving incomplete changes, as the bulk-archive
 * workflow has them: nothing selected at first, Select all, and "Archive all N" / "Archive only N ready (skip
 * incomplete)" / "Cancel". The question is answered through the platform's test dialog, so the production
 * {@code Messages} call runs.
 */
public class BulkArchiveConfirmTest extends BasePlatformTestCase {

    private final List<String> archived = new ArrayList<>();
    private final AtomicReference<String> asked = new AtomicReference<>();

    @Override
    protected void tearDown() throws Exception {
        try {
            TestDialogManager.setTestDialog(TestDialog.DEFAULT);
            com.johnnyblabs.openspec.services.LifecycleGate.setRunnerForTest(null);
            com.johnnyblabs.openspec.services.LifecycleGate.setChooserForTest(null);
            com.johnnyblabs.openspec.services.LifecycleGate.setHandoffForTest(null);
            com.johnnyblabs.openspec.services.LifecycleGate.setFinderForTest(null);
        } finally {
            super.tearDown();
        }
    }

    private static ChangeArtifactDag status(String fixture) throws Exception {
        return CliOutputParser.parseChangeStatus(Files.readString(Path.of("src/test/resources/fixtures/cli", fixture)));
    }

    /** A dialog over {@code names}, its status pass settled, then each row given {@code [done, total]} tasks. */
    private BulkArchiveDialog dialog(String[] names, int[][] tasks, ChangeArtifactDag dag) throws Exception {
        ServiceContainerUtil.replaceService(getProject(), ArtifactOrchestrationService.class,
                org.mockito.Mockito.mock(ArtifactOrchestrationService.class), getTestRootDisposable());
        List<Change> changes = new ArrayList<>();
        for (String name : names) changes.add(new Change(name, "/fixture/openspec/changes/" + name));
        BulkArchiveDialog dialog = new BulkArchiveDialog(getProject(), changes);
        Disposer.register(getTestRootDisposable(), dialog.getDisposable());
        long end = System.currentTimeMillis() + 5_000;
        while (System.currentTimeMillis() < end && !dialog.rowsForTest().stream().allMatch(r -> r.loaded)) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(20);
        }
        for (int i = 0; i < names.length; i++) {
            BulkArchiveDialog.applyStatus(dialog.rowsForTest().get(i), dag, tasks[i]);
        }
        return dialog;
    }

    private BulkArchiveDialog.Archiver recording() {
        return new BulkArchiveDialog.Archiver() {
            @Override
            public List<String> check(String changeName) {
                return List.of();
            }

            @Override
            public void sync(String changeName) {
            }

            @Override
            public void archive(Change change) {
                archived.add(change.getName());
            }
        };
    }

    private String askedTitle;
    private String[] askedOptions;
    private int askedDefault = -2;

    /** A question that records what it was asked and answers {@code button}. */
    private BulkArchiveDialog.Question answer(int button) {
        return (title, message, options, defaultOption) -> {
            askedTitle = title;
            asked.set(message);
            askedOptions = options;
            askedDefault = defaultOption;
            return button;
        };
    }

    private static void tickAll(BulkArchiveDialog dialog) {
        dialog.selectAllForTest().doClick();
    }

    public void testNothingIsSelectedAtFirstAndSelectAllFollowsTheRows() throws Exception {
        BulkArchiveDialog dialog = dialog(new String[]{"a", "b"}, new int[][]{{0, 0}, {0, 0}},
                status("1.6.0/status-complete.json"));
        BulkArchiveDialog.ChangeTableModel model = dialog.tableModelForTest();

        assertTrue(dialog.rowsForTest().stream().noneMatch(r -> r.selected));
        assertFalse("Archive Selected waits for a selection", dialog.isOKActionEnabled());

        tickAll(dialog);
        assertTrue(dialog.rowsForTest().stream().allMatch(r -> r.selected));
        assertTrue(dialog.isOKActionEnabled());

        model.setValueAt(false, 1, 0);
        assertFalse("one row unticked", dialog.selectAllForTest().isSelected());
        assertTrue(dialog.isOKActionEnabled());
        model.setValueAt(true, 1, 0);
        assertTrue("every row ticked by hand", dialog.selectAllForTest().isSelected());

        dialog.selectAllForTest().doClick();
        assertTrue(dialog.rowsForTest().stream().noneMatch(r -> r.selected));
        assertFalse(dialog.isOKActionEnabled());
    }

    public void testAnAllReadySelectionArchivesWithoutAsking() throws Exception {
        BulkArchiveDialog dialog = dialog(new String[]{"a", "b"}, new int[][]{{2, 2}, {0, 0}},
                status("1.6.0/status-complete.json"));
        tickAll(dialog);

        dialog.archiveSelected(recording(), (t, message, o, d) -> {
            throw new AssertionError("an all-ready selection must not be asked about: " + message);
        });
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();

        assertEquals(List.of("a", "b"), archived);
    }

    public void testArchiveAllArchivesEverySelectedChangeAndSaysWhatThatMeans() throws Exception {
        BulkArchiveDialog dialog = dialog(new String[]{"done", "open"}, new int[][]{{2, 2}, {1, 4}},
                status("1.6.0/status-complete.json"));
        tickAll(dialog);

        dialog.archiveSelected(recording(), answer(0));
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();

        assertEquals(List.of("done", "open"), archived);
        assertEquals("Archive 2 Changes?", askedTitle);
        assertEquals(List.of("Archive All 2", "Archive 1 Ready (Skip Incomplete)", "Cancel"), List.of(askedOptions));
        assertEquals("Cancel is the default, so Enter archives nothing", 2, askedDefault);
        assertTrue(asked.get(), asked.get().contains("open: 3 incomplete tasks"));
        assertFalse(asked.get(), asked.get().contains("done:"));
        assertTrue(asked.get(), asked.get().contains("OpenSpec would otherwise stop and ask"));
    }

    public void testArchiveReadyOnlySkipsTheIncompleteOnes() throws Exception {
        BulkArchiveDialog dialog = dialog(new String[]{"done", "open"}, new int[][]{{2, 2}, {1, 4}},
                status("1.6.0/status-complete.json"));
        tickAll(dialog);

        dialog.archiveSelected(recording(), answer(1));
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();

        assertEquals(List.of("done"), archived);
        assertEquals("Skipped: incomplete", dialog.tableModelForTest().getValueAt(1, 4));
        assertFalse(dialog.rowsForTest().get(1).selected);
    }

    public void testCancelArchivesNothing() throws Exception {
        BulkArchiveDialog dialog = dialog(new String[]{"done", "open"}, new int[][]{{2, 2}, {1, 4}},
                status("1.6.0/status-complete.json"));
        tickAll(dialog);

        dialog.archiveSelected(recording(), answer(2));
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();

        assertEquals(List.of(), archived);
        assertEquals("", dialog.tableModelForTest().getValueAt(1, 4));
        assertTrue("the dialog is as it was", dialog.isOKActionEnabled());
    }

    private final List<String> events = new ArrayList<>();

    /** A 2.3 CLI whose lifecycle actions are the capture's, the bulk-archive workflow found, and {@code choice} answered. */
    private void archiveActionsConfigured(String capture, com.johnnyblabs.openspec.services.LifecycleGate.Choice choice) {
        com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeAvailable(
                getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class), "2.3.0");
        com.johnnyblabs.openspec.services.CapturedLifecycleCli cli =
                new com.johnnyblabs.openspec.services.CapturedLifecycleCli("2.3.0/lifecycle/" + capture);
        com.johnnyblabs.openspec.services.LifecycleGate.setRunnerForTest((p, args) -> {
            events.add("read");
            return cli.run(p, args);
        });
        com.johnnyblabs.openspec.services.LifecycleGate.setFinderForTest((p, flow) ->
                new com.johnnyblabs.openspec.services.WorkflowInvocation.Found(
                        com.johnnyblabs.openspec.services.AiToolRegistry.byName("Claude Code"), "/" + flow.skill()));
        com.johnnyblabs.openspec.services.LifecycleGate.setChooserForTest((p, parent, prepared) -> {
            events.add("notice " + prepared.flow());
            return choice;
        });
        com.johnnyblabs.openspec.services.LifecycleGate.setHandoffForTest((p, prepared, args) ->
                events.add("handoff " + prepared.flow().skill() + " " + args));
    }

    /** A question that records it was asked, after the notice, and answers {@code button}. */
    private BulkArchiveDialog.Question recordedAnswer(int button) {
        return (title, message, options, defaultOption) -> {
            events.add("question");
            return button;
        };
    }

    /** From 2.4.0 the batch reads one change's archive answer, the first selected, as upstream's bulk-archive does. */
    public void testOnAPresetReleaseTheFirstSelectedChangesReadSpeaksForTheBatch() throws Exception {
        List<String> releases = com.johnnyblabs.openspec.util.FixtureVersions.atLeast(
                com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("lifecycle-presets", List.of("2.4.0", "2.4.1")),
                com.johnnyblabs.openspec.util.OperationLifecycle.PRESET_FLOOR);
        for (String version : releases) {
            for (String[] order : List.of(new String[]{"demo-preset", "demo"}, new String[]{"demo", "demo-preset"})) {
                com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeAvailable(
                        getProject().getService(com.johnnyblabs.openspec.services.CliDetectionService.class), version);
                com.johnnyblabs.openspec.services.CapturedLifecycleCli cli = new com.johnnyblabs.openspec.services
                        .CapturedLifecycleCli(version + "/lifecycle-presets/preset-with-actions");
                com.johnnyblabs.openspec.services.LifecycleGate.setRunnerForTest(cli);
                List<List<String>> shown = new ArrayList<>();
                com.johnnyblabs.openspec.services.LifecycleGate.setFinderForTest((p, flow) -> null);
                com.johnnyblabs.openspec.services.LifecycleGate.setChooserForTest((p, parent, prepared) -> {
                    shown.add(((com.johnnyblabs.openspec.util.LifecycleBypass.Skipped) prepared.notice()).titles());
                    return com.johnnyblabs.openspec.services.LifecycleGate.Choice.CANCEL;
                });
                BulkArchiveDialog dialog = dialog(order, new int[][]{{1, 1}, {1, 1}}, status("1.6.0/status-complete.json"));
                tickAll(dialog);
                dialog.archiveSelected(recording(), answer(0));
                String where = version + " " + String.join(",", order);
                assertEquals(where, "openspec instructions archive --change " + order[0] + " --json", cli.commands().get(0));
                // What the first change's own archive read lists, computed from its capture.
                List<String> expected = com.johnnyblabs.openspec.services.CapturedLifecycleCli.expectedTitles(
                        version + "/lifecycle-presets/preset-with-actions",
                        order[0].equals("demo") ? "instructions-archive" : "instructions-archive-preset",
                        com.johnnyblabs.openspec.util.LifecycleBypass.ARCHIVE);
                assertEquals(where, List.of(expected), shown);
                assertTrue(where, archived.isEmpty());
            }
        }
    }

    public void testTheLifecycleNoticeComesFirstAndContinueArchivesAsBefore() throws Exception {
        archiveActionsConfigured("archive-only", com.johnnyblabs.openspec.services.LifecycleGate.Choice.CONTINUE);
        BulkArchiveDialog dialog = dialog(new String[]{"done", "open"}, new int[][]{{2, 2}, {1, 4}},
                status("1.6.0/status-complete.json"));
        tickAll(dialog);

        dialog.archiveSelected(recording(), recordedAnswer(0));
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();

        assertEquals(List.of("read", "notice BULK_ARCHIVE", "question"), events);
        assertEquals(List.of("done", "open"), archived);
    }

    public void testCancellingTheLifecycleNoticeChangesNothing() throws Exception {
        archiveActionsConfigured("archive-only", com.johnnyblabs.openspec.services.LifecycleGate.Choice.CANCEL);
        BulkArchiveDialog dialog = dialog(new String[]{"done", "open"}, new int[][]{{2, 2}, {1, 4}},
                status("1.6.0/status-complete.json"));
        tickAll(dialog);

        dialog.archiveSelected(recording(), recordedAnswer(1));
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();

        assertEquals("the incomplete-changes question is never asked", List.of("read", "notice BULK_ARCHIVE"), events);
        assertEquals(List.of(), archived);
        assertTrue(dialog.rowsForTest().stream().allMatch(r -> r.selected));
        assertEquals("", dialog.tableModelForTest().getValueAt(1, 4));
        assertTrue("the dialog stays open as it was", dialog.isOKActionEnabled());
        assertFalse(dialog.isDisposed());
    }

    public void testHandingTheBatchToTheAgentArchivesNothingAndClosesTheDialog() throws Exception {
        archiveActionsConfigured("archive-only", com.johnnyblabs.openspec.services.LifecycleGate.Choice.HANDOFF);
        BulkArchiveDialog dialog = dialog(new String[]{"done", "open"}, new int[][]{{2, 2}, {1, 4}},
                status("1.6.0/status-complete.json"));
        tickAll(dialog);

        dialog.archiveSelected(recording(), recordedAnswer(0));
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();

        assertEquals(List.of("read", "notice BULK_ARCHIVE", "handoff openspec-bulk-archive-change done open"), events);
        assertEquals(List.of(), archived);
        assertTrue("the dialog closes", dialog.isDisposed());
    }

    public void testNoArchiveActionsMeansNoNotice() throws Exception {
        archiveActionsConfigured("create-only", com.johnnyblabs.openspec.services.LifecycleGate.Choice.CANCEL);
        BulkArchiveDialog dialog = dialog(new String[]{"a"}, new int[][]{{2, 2}}, status("1.6.0/status-complete.json"));
        tickAll(dialog);

        dialog.archiveSelected(recording(), recordedAnswer(2));
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();

        assertEquals(List.of("read"), events);
        assertEquals(List.of("a"), archived);
    }

    public void testWithNoReadyChangeTheSecondButtonIsCancel() throws Exception {
        BulkArchiveDialog dialog = dialog(new String[]{"open"}, new int[][]{{1, 4}},
                status("1.6.0/status-complete.json"));
        tickAll(dialog);

        dialog.archiveSelected(recording(), answer(1));
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();

        assertEquals(List.of(), archived);
        assertEquals(List.of("Archive All 1", "Cancel"), List.of(askedOptions));
        assertEquals(1, askedDefault);
    }

    public void testAnIncompleteRowCarriesAWarningIconSayingWhatIsIncomplete() throws Exception {
        BulkArchiveDialog dialog = dialog(new String[]{"done", "open"}, new int[][]{{2, 2}, {1, 4}},
                status("1.6.0/status-complete.json"));
        JTable table = new JTable(dialog.tableModelForTest());
        BulkArchiveDialog.TasksRenderer renderer = dialog.new TasksRenderer();

        JLabel open = (JLabel) renderer.getTableCellRendererComponent(table, "1/4", false, false, 1, 3);
        assertEquals(com.intellij.icons.AllIcons.General.Warning, open.getIcon());
        assertEquals("Incomplete: 3 incomplete tasks", open.getToolTipText());
        assertEquals("1/4. Incomplete: 3 incomplete tasks", open.getAccessibleContext().getAccessibleName());
        JLabel done = (JLabel) renderer.getTableCellRendererComponent(table, "2/2", false, false, 0, 3);
        assertNull(done.getIcon());
        assertNull(done.getToolTipText());
    }

    public void testTheRealQuestionIsAskedThroughMessages() throws Exception {
        BulkArchiveDialog dialog = dialog(new String[]{"done", "open"}, new int[][]{{2, 2}, {1, 4}},
                status("1.6.0/status-complete.json"));
        TestDialogManager.setTestDialog(message -> {
            asked.set(message);
            return 2; // Cancel
        });
        tickAll(dialog);

        dialog.archiveSelected(recording());

        assertEquals(List.of(), archived);
        assertTrue(asked.get(), asked.get().contains("open: 3 incomplete tasks"));
    }

    public void testArchiveSelectedWaitsForEveryStatus() throws Exception {
        BulkArchiveDialog dialog = dialog(new String[]{"a", "b"}, new int[][]{{0, 0}, {0, 0}},
                status("1.6.0/status-complete.json"));
        dialog.rowsForTest().get(1).loaded = false;
        dialog.tableModelForTest().setValueAt(true, 0, 0);

        assertFalse("a row still loading keeps Archive Selected off", dialog.isOKActionEnabled());
        dialog.rowsForTest().get(1).loaded = true;
        dialog.tableModelForTest().setValueAt(true, 1, 0);
        assertTrue(dialog.isOKActionEnabled());
    }

    public void testOnceTheRunStartsTheSelectionIsFixed() throws Exception {
        BulkArchiveDialog dialog = dialog(new String[]{"a", "b"}, new int[][]{{0, 0}, {0, 0}},
                status("1.6.0/status-complete.json"));
        tickAll(dialog);
        dialog.archiveSelected(recording(), answer(0));
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
        assertTrue("Close is enabled after the run", dialog.isOKActionEnabled());

        assertFalse("Select all is off once the run starts", dialog.selectAllForTest().isEnabled());
        dialog.tableModelForTest().setValueAt(false, 0, 0);
        dialog.tableModelForTest().setValueAt(false, 1, 0);
        assertTrue("unticking every row after the run doesn't disable Close", dialog.isOKActionEnabled());
    }

    public void testTheNotificationCountsSkippedChanges() throws Exception {
        BulkArchiveDialog dialog = dialog(new String[]{"done", "open"}, new int[][]{{2, 2}, {1, 4}},
                status("1.6.0/status-complete.json"));
        tickAll(dialog);
        dialog.archiveSelected(recording(), answer(1));
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();

        List<BulkArchiveDialog.ChangeRow> rows = dialog.rowsForTest();
        assertEquals("1/2 changes archived, 1 skipped (incomplete)",
                BulkArchiveDialog.finishedText(List.of(rows.get(0)), rows));
    }

    public void testSelectAllHasAMnemonicAndAName() throws Exception {
        BulkArchiveDialog dialog = dialog(new String[]{"a"}, new int[][]{{0, 0}}, status("1.6.0/status-complete.json"));
        assertEquals('A', dialog.selectAllForTest().getMnemonic());
        assertEquals("Select all changes", dialog.selectAllForTest().getAccessibleContext().getAccessibleName());
    }

    public void testTheResultIsColouredByItsLeadingWord() {
        JTable table = new JTable(1, 1);
        BulkArchiveDialog.ResultRenderer renderer = new BulkArchiveDialog.ResultRenderer();
        java.util.function.Function<String, java.awt.Color> colour = text ->
                renderer.getTableCellRendererComponent(table, text, false, false, 0, 0).getForeground();

        assertEquals(com.intellij.ui.JBColor.ORANGE, colour.apply("Skipped: incomplete"));
        assertEquals(com.intellij.ui.JBColor.ORANGE, colour.apply("Blocked: x"));
        assertEquals(com.intellij.ui.JBColor.GREEN.darker(), colour.apply("Done"));
        assertEquals("only the exact result is green", table.getForeground(), colour.apply("tasks done"));
        assertEquals(com.intellij.ui.JBColor.RED, colour.apply("Failed: x"));
        assertEquals("the full result is in the tooltip", "Failed: x", renderer.getToolTipText());
    }
}
