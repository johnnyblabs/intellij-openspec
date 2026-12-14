package com.johnnyblabs.openspec.dialogs;

import com.intellij.openapi.util.Disposer;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.johnnyblabs.openspec.services.UpdatePreviewModel;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.UpdatePlanParser;

import com.intellij.ui.ColoredTreeCellRenderer;

import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** The real preview dialog built from captured plans: Apply gating, the default button, and the visible groups. */
public class UpdatePreviewDialogTest extends BasePlatformTestCase {

    private static UpdatePlanParser.Plan plan(String name) {
        return plan("1.15.0", name);
    }

    private static UpdatePlanParser.Plan plan(String version, String name) {
        String base = "/fixtures/cli/" + version + "/update-dry-run/" + name;
        return (UpdatePlanParser.Plan) UpdatePlanParser.parse(new CliRunner.CliResult(
                Integer.parseInt(read(base + ".exit").strip()), read(base + ".json"), ""));
    }

    private static String read(String path) {
        try (InputStream is = UpdatePreviewDialogTest.class.getResourceAsStream(path)) {
            assertNotNull(path, is);
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private UpdatePreviewDialog dialog(UpdatePreviewModel model) {
        UpdatePreviewDialog dialog = new UpdatePreviewDialog(getProject(), model);
        Disposer.register(getTestRootDisposable(), dialog.getDisposable());
        return dialog;
    }

    /** Each group row's text as the tree's own renderer draws it, so a renderer that stops using the label fails. */
    private static List<String> groupLabels(UpdatePreviewDialog dialog) {
        JTree tree = dialog.treeForTest();
        DefaultMutableTreeNode root = (DefaultMutableTreeNode) tree.getModel().getRoot();
        List<String> labels = new ArrayList<>();
        for (int i = 0; i < root.getChildCount(); i++) {
            Object node = root.getChildAt(i);
            ColoredTreeCellRenderer rendered = (ColoredTreeCellRenderer) tree.getCellRenderer()
                    .getTreeCellRendererComponent(tree, node, false, false, false, i, false);
            labels.add(rendered.getCharSequence(false).toString());
        }
        return labels;
    }

    public void testAPlanThatDeletesMakesCancelTheDefaultAndCanBeApplied() {
        UpdatePreviewDialog d = dialog(UpdatePreviewModel.of(plan("windsurf-move"), null));
        assertTrue(d.isApplyEnabledForTest());
        assertTrue("deletes make Cancel the default", d.isCancelDefaultForTest());
        assertEquals(List.of("devin (24)"), groupLabels(d));
        assertEquals(UpdatePreviewDialog.TITLE, d.getTitle());
    }

    public void testFailuresDisableApply() {
        UpdatePreviewDialog d = dialog(UpdatePreviewModel.of(plan("read-only-failure"), null));
        assertFalse(d.isApplyEnabledForTest());
        assertFalse("nothing is deleted", d.isCancelDefaultForTest());
        assertEquals(List.of("claude (5)"), groupLabels(d));
    }

    public void testTheGlobalConfigShowsInTheOutsideGroup() {
        UpdatePreviewDialog d = dialog(UpdatePreviewModel.of(plan("first-run-global-config"), null));
        assertEquals(List.of(UpdatePreviewModel.OUTSIDE_PROJECT + " (1)"), groupLabels(d));
        assertTrue(d.isApplyEnabledForTest());
    }

    public void testTheEarlierReleaseGroupIsNamedInWords() {
        UpdatePreviewDialog d = dialog(UpdatePreviewModel.of(plan("1.17.0", "earlier-release"), null));
        assertEquals(List.of("antigravity (13)", UpdatePreviewModel.EARLIER_RELEASE_LABEL + " (6)"), groupLabels(d));
        assertTrue("its deletes make Cancel the default", d.isCancelDefaultForTest());
    }

    // ---------- The move to OpenSpec 2 ----------

    private static UpdatePlanParser.Plan migrationPlan(String version, String name) {
        String base = "/fixtures/cli/" + version + "/update-migration/" + name + "/plan";
        return (UpdatePlanParser.Plan) UpdatePlanParser.parse(new CliRunner.CliResult(
                Integer.parseInt(read(base + ".exit").strip()), read(base + ".json"), ""));
    }

    /** Every label's text in the dialog's content, as shown. */
    private static List<String> labels(UpdatePreviewDialog dialog) {
        List<String> texts = new ArrayList<>();
        collect(dialog.centerForTest(), texts);
        return texts;
    }

    private static void collect(java.awt.Component c, List<String> texts) {
        if (c instanceof javax.swing.JLabel l && l.getText() != null) {
            texts.add(l.getText().replaceAll("<[^>]+>", ""));
        }
        if (c instanceof java.awt.Container container) {
            for (java.awt.Component child : container.getComponents()) collect(child, texts);
        }
    }

    public void testFilesAtRiskAreListedAndApplyFollowsTheBackupCheckbox() {
        var risk = List.of(
                new com.johnnyblabs.openspec.services.UpdateMigration.AtRisk(".claude/skills/openspec-explore/SKILL.md", "delete"),
                new com.johnnyblabs.openspec.services.UpdateMigration.AtRisk(".cursor/skills/openspec-explore/SKILL.md", "delete"));
        UpdatePreviewDialog d = dialog(UpdatePreviewModel.of(migrationPlan("2.1.1", "edited"), null, "2.1.1", risk));
        List<String> shown = labels(d);
        assertTrue(shown.toString(), shown.contains(com.intellij.openapi.util.text.StringUtil.escapeXmlEntities(UpdatePreviewModel.AT_RISK_WARNING)));
        assertTrue(shown.toString(), shown.contains(".claude/skills/openspec-explore/SKILL.md  (delete)"));
        assertTrue(shown.toString(), shown.contains(".cursor/skills/openspec-explore/SKILL.md  (delete)"));
        assertTrue("the migration banner", shown.contains(com.intellij.openapi.util.text.StringUtil.escapeXmlEntities(UpdatePreviewModel.MIGRATION_BANNER)));

        var box = d.backedUpForTest();
        assertNotNull(box);
        assertEquals(UpdatePreviewModel.BACKED_UP, box.getText());
        assertFalse("Apply waits for the confirmation", d.isApplyEnabledForTest());
        box.setSelected(true);
        assertTrue(d.isApplyEnabledForTest());
        box.setSelected(false);
        assertFalse(d.isApplyEnabledForTest());
        assertTrue(d.isCancelDefaultForTest());
    }

    public void testNothingAtRiskMeansNoCheckboxAndApplyAtOnce() {
        UpdatePreviewDialog d = dialog(UpdatePreviewModel.of(migrationPlan("2.0.0", "edited"), null, "2.0.0", List.of()));
        assertNull(d.backedUpForTest());
        assertTrue(d.isApplyEnabledForTest());
        assertFalse(labels(d).contains(com.intellij.openapi.util.text.StringUtil.escapeXmlEntities(UpdatePreviewModel.AT_RISK_WARNING)));
    }

    public void testALinkRowReadsAsALinkToItsSharedSkill() {
        UpdatePreviewDialog d = dialog(UpdatePreviewModel.of(migrationPlan("2.1.1", "unedited"), null, "2.1.1"));
        JTree tree = d.treeForTest();
        DefaultMutableTreeNode root = (DefaultMutableTreeNode) tree.getModel().getRoot();
        List<String> rows = new ArrayList<>();
        for (int i = 0; i < root.getChildCount(); i++) {
            DefaultMutableTreeNode group = (DefaultMutableTreeNode) root.getChildAt(i);
            for (int j = 0; j < group.getChildCount(); j++) {
                ColoredTreeCellRenderer r = (ColoredTreeCellRenderer) tree.getCellRenderer()
                        .getTreeCellRendererComponent(tree, group.getChildAt(j), false, false, true, 0, false);
                rows.add(r.getCharSequence(false).toString());
            }
        }
        assertTrue(rows.toString(), rows.contains(
                ".claude/skills/openspec-explore \u2192 .agents/skills/openspec-explore  link"));
    }

    public void testNotesThatReachTheMachineAreWarningsQuotedAsTheCliPrintedThem() {
        UpdatePlanParser.Plan p = plan("2.1.1", "global-skills-removed");
        UpdatePreviewModel m = UpdatePreviewModel.of(p, null, "2.1.1");
        UpdatePreviewDialog d = dialog(m);
        assertEquals(2, p.notes().size());
        for (UpdatePlanParser.Note note : p.notes()) {
            assertTrue(note.code(), m.notes().stream().anyMatch(n -> n.code().equals(note.code()) && n.warning()));
            assertTrue(note.message(), labels(d).contains(com.intellij.openapi.util.text.StringUtil.escapeXmlEntities(note.message())));
        }
    }

    // ---------- The machine-wide skills and the global-skill guard (2.4.1) ----------

    private static UpdatePreviewModel guard(String name) {
        var p = (UpdatePlanParser.Plan) UpdatePlanParser.parse(
                com.johnnyblabs.openspec.util.UpdateGuardCases.plan("2.4.1", name));
        return UpdatePreviewModel.of(p, null, "2.4.1", List.of(), name.endsWith("-force"));
    }

    private static List<String> actionNames(UpdatePreviewDialog d) {
        return java.util.Arrays.stream(d.actionsForTest()).map(a -> String.valueOf(a.getValue(javax.swing.Action.NAME))).toList();
    }

    private static javax.swing.Action defaultAction(UpdatePreviewDialog d) {
        return java.util.Arrays.stream(d.actionsForTest())
                .filter(a -> Boolean.TRUE.equals(a.getValue(com.intellij.openapi.ui.DialogWrapper.DEFAULT_ACTION)))
                .findFirst().orElse(null);
    }

    public void testAGuardedPlanOffersTheTerminalDiscardAndCancelButNoApply() {
        UpdatePreviewDialog d = dialog(guard("edited"));
        assertEquals(List.of(UpdatePreviewDialog.UPDATE_IN_TERMINAL, UpdatePreviewDialog.DISCARD_EDITS, "Cancel"),
                actionNames(d));
        assertEquals(UpdatePreviewDialog.UPDATE_IN_TERMINAL, defaultAction(d).getValue(javax.swing.Action.NAME));
        assertFalse(d.isApplyEnabledForTest());
        assertNull("no consent box outside the forced plan", d.discardForTest());
        List<String> labels = groupLabels(d);
        assertTrue(labels.toString(), labels.get(labels.size() - 1).startsWith(UpdatePreviewModel.GLOBAL_GROUP));
        assertTrue(UpdatePreviewDialog.footer(guard("edited")).startsWith("Nothing changes until you choose"));
        List<String> shown = labels(d);
        assertTrue(shown.toString(), shown.contains(com.intellij.openapi.util.text.StringUtil.escapeXmlEntities(
                UpdatePreviewModel.GUARD_WARNING)));
    }

    public void testTheForcedPlanAppliesOnlyOnceTheUserConfirms() {
        UpdatePreviewDialog d = dialog(guard("edited-force"));
        assertEquals(UpdatePreviewDialog.TITLE_FORCED, d.getTitle());
        assertEquals(List.of(UpdatePreviewDialog.APPLY_FORCED, "Cancel"), actionNames(d));
        assertTrue("Cancel is the default", d.isCancelDefaultForTest());
        assertFalse("not before the confirmation", d.isApplyEnabledForTest());
        assertNotNull(d.discardForTest());
        assertEquals(UpdatePreviewModel.DISCARD_CONFIRM, d.discardForTest().getText());
        assertEquals(UpdatePreviewModel.DISCARD_CONFIRM, d.discardForTest().getAccessibleContext().getAccessibleName());
        List<String> shown = labels(d);
        assertTrue(shown.toString(), shown.contains(com.intellij.openapi.util.text.StringUtil.escapeXmlEntities(
                UpdatePreviewModel.FORCED_WARNING)));
        assertTrue("the file whose edit is lost is named beside the box: " + shown,
                shown.contains("~/.agents/skills/openspec-propose/SKILL.md  (update, contains edits)"));
        assertTrue(shown.contains(UpdatePreviewModel.GLOBAL_FORCED_WRITES));
        d.discardForTest().setSelected(true);
        assertTrue(d.isApplyEnabledForTest());
        d.discardForTest().setSelected(false);
        assertFalse(d.isApplyEnabledForTest());
    }

    public void testAPlanATerminalWouldAskAboutOffersTheTerminalBesideApply() {
        UpdatePreviewDialog d = dialog(guard("switch-edited"));
        assertEquals(List.of(UpdatePreviewDialog.UPDATE_IN_TERMINAL, UpdatePreviewDialog.APPLY, "Cancel"), actionNames(d));
        assertTrue(d.isApplyEnabledForTest());
        List<String> shown = labels(d);
        assertTrue(shown.toString(), shown.contains(UpdatePreviewModel.GLOBAL_IF_SWITCHED));
        assertTrue(shown.toString(), shown.contains(UpdatePreviewModel.ASKS_LINE));
    }

    public void testAMachineWideRowShowsItsEditState() {
        UpdatePreviewDialog d = dialog(guard("added-file"));
        JTree tree = d.treeForTest();
        DefaultMutableTreeNode root = (DefaultMutableTreeNode) tree.getModel().getRoot();
        DefaultMutableTreeNode global = (DefaultMutableTreeNode) root.getChildAt(root.getChildCount() - 1);
        List<String> rows = new ArrayList<>();
        for (int i = 0; i < global.getChildCount(); i++) {
            ColoredTreeCellRenderer rendered = (ColoredTreeCellRenderer) tree.getCellRenderer()
                    .getTreeCellRendererComponent(tree, global.getChildAt(i), false, false, true, i, false);
            rows.add(rendered.getCharSequence(false).toString());
        }
        assertTrue(rows.toString(), rows.contains("~/.agents/skills/openspec-propose/notes.md  delete  could not be verified"));
    }

    public void testExitCodesMapToChoices() {
        assertEquals(com.johnnyblabs.openspec.services.UpdatePreviewService.Choice.APPLY,
                UpdatePreviewDialog.choiceFor(com.intellij.openapi.ui.DialogWrapper.OK_EXIT_CODE));
        assertEquals(com.johnnyblabs.openspec.services.UpdatePreviewService.Choice.TERMINAL,
                UpdatePreviewDialog.choiceFor(UpdatePreviewDialog.TERMINAL_EXIT));
        assertEquals(com.johnnyblabs.openspec.services.UpdatePreviewService.Choice.DISCARD_EDITS,
                UpdatePreviewDialog.choiceFor(UpdatePreviewDialog.DISCARD_EXIT));
        assertEquals(com.johnnyblabs.openspec.services.UpdatePreviewService.Choice.CANCEL,
                UpdatePreviewDialog.choiceFor(com.intellij.openapi.ui.DialogWrapper.CANCEL_EXIT_CODE));
    }
}
