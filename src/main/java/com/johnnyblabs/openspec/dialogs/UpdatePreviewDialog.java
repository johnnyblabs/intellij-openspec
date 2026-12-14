package com.johnnyblabs.openspec.dialogs;

import com.intellij.icons.AllIcons;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.ui.ColoredTreeCellRenderer;
import com.intellij.ui.JBColor;
import com.intellij.ui.SimpleTextAttributes;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.treeStructure.Tree;
import com.intellij.util.ui.JBUI;
import com.johnnyblabs.openspec.services.UpdatePreviewModel;
import com.johnnyblabs.openspec.services.UpdatePreviewService;
import com.johnnyblabs.openspec.util.UpdatePlanParser;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.TestOnly;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.*;

/**
 * Shows what {@code openspec update} will do before it does it (CLI 1.15.0+): upstream's notes, any per-tool failures,
 * and the planned changes grouped by tool, with changes outside the project in their own group. Apply runs the update;
 * Cancel changes nothing. Everything shown comes from {@link UpdatePreviewModel}.
 */
public class UpdatePreviewDialog extends DialogWrapper {

    public static final String TITLE = "OpenSpec Update Preview";
    /** The forced plan's title: a distinct name, so nothing mistakes it for the ordinary preview. */
    public static final String TITLE_FORCED = "OpenSpec Update Preview: Discard Edits";
    public static final String APPLY = "Apply";
    /** Apply's label in the forced plan: it names the consequence. */
    public static final String APPLY_FORCED = "Discard Edits and Update";
    public static final String UPDATE_IN_TERMINAL = "Update in Terminal";
    public static final String DISCARD_EDITS = "Discard Edits\u2026";
    /** Exit codes of the extra choices. */
    static final int TERMINAL_EXIT = NEXT_USER_EXIT_CODE;
    static final int DISCARD_EXIT = NEXT_USER_EXIT_CODE + 1;

    private final UpdatePreviewModel model;
    private Tree tree;
    private @Nullable com.intellij.ui.components.JBCheckBox backedUp;
    private @Nullable com.intellij.ui.components.JBCheckBox discard;
    private @Nullable JComponent center;

    public UpdatePreviewDialog(Project project, UpdatePreviewModel model) {
        super(project, true);
        this.model = model;
        setTitle(model.forced() ? TITLE_FORCED : TITLE);
        setOKButtonText(model.forced() ? APPLY_FORCED : APPLY);
        setOKActionEnabled(model.canApply(false, false));
        if (model.cancelIsDefault()) {
            getOKAction().putValue(DEFAULT_ACTION, null);
            getCancelAction().putValue(DEFAULT_ACTION, Boolean.TRUE);
        }
        init();
    }

    /** Shows the preview and answers what the user chose. */
    public static UpdatePreviewService.Choice choose(Project project, UpdatePreviewModel model) {
        UpdatePreviewDialog dialog = new UpdatePreviewDialog(project, model);
        dialog.show();
        return choiceFor(dialog.getExitCode());
    }

    /** The choice an exit code stands for. Package-private for tests. */
    static UpdatePreviewService.Choice choiceFor(int exitCode) {
        if (exitCode == OK_EXIT_CODE) return UpdatePreviewService.Choice.APPLY;
        if (exitCode == TERMINAL_EXIT) return UpdatePreviewService.Choice.TERMINAL;
        if (exitCode == DISCARD_EXIT) return UpdatePreviewService.Choice.DISCARD_EDITS;
        return UpdatePreviewService.Choice.CANCEL;
    }

    /**
     * A guarded plan offers Update in Terminal (the default), Discard Edits… and Cancel, and no Apply. A plan a terminal
     * run would ask about offers Update in Terminal beside Apply and Cancel.
     */
    @Override
    protected Action @NotNull [] createActions() {
        Action terminal = new DialogWrapperAction(UPDATE_IN_TERMINAL) {
            @Override
            protected void doAction(java.awt.event.ActionEvent e) {
                close(TERMINAL_EXIT);
            }
        };
        if (model.guarded()) {
            Action discardEdits = new DialogWrapperAction(DISCARD_EDITS) {
                @Override
                protected void doAction(java.awt.event.ActionEvent e) {
                    close(DISCARD_EXIT);
                }
            };
            getCancelAction().putValue(DEFAULT_ACTION, null);
            terminal.putValue(DEFAULT_ACTION, Boolean.TRUE);
            return new Action[]{terminal, discardEdits, getCancelAction()};
        }
        if (model.offersTerminal()) {
            return new Action[]{terminal, getOKAction(), getCancelAction()};
        }
        return super.createActions();
    }

    private void updateApply() {
        setOKActionEnabled(model.canApply(backedUp != null && backedUp.isSelected(),
                discard != null && discard.isSelected()));
    }

    @Override
    protected @Nullable JComponent createCenterPanel() {
        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.add(left(new JBLabel("<html><b>" + StringUtil.escapeXmlEntities(model.summary()) + "</b></html>")));
        if (model.migration()) {
            JBLabel banner = new JBLabel("<html>" + StringUtil.escapeXmlEntities(UpdatePreviewModel.MIGRATION_BANNER)
                    + "</html>", AllIcons.General.Information, SwingConstants.LEFT);
            banner.getAccessibleContext().setAccessibleName("OpenSpec 2 migration");
            top.add(left(banner));
        }
        if (!model.atRisk().isEmpty()) {
            JBLabel warning = new JBLabel("<html><b>" + StringUtil.escapeXmlEntities(UpdatePreviewModel.AT_RISK_WARNING)
                    + "</b></html>", AllIcons.General.Error, SwingConstants.LEFT);
            warning.setForeground(JBColor.RED);
            warning.getAccessibleContext().setAccessibleName("Files at risk");
            top.add(left(warning));
            for (var risk : model.atRisk()) {
                JBLabel row = new JBLabel(risk.path() + "  (" + risk.action() + ")");
                row.setForeground(JBColor.RED);
                top.add(indented(row));
            }
            backedUp = new com.intellij.ui.components.JBCheckBox(UpdatePreviewModel.BACKED_UP);
            backedUp.addItemListener(e -> updateApply());
            top.add(left(backedUp));
        }
        if (model.guarded()) {
            top.add(left(warning(UpdatePreviewModel.GUARD_WARNING, "Edited machine-wide skills")));
        }
        if (model.forced()) {
            top.add(left(warning(UpdatePreviewModel.FORCED_WARNING, "Discarding machine-wide edits")));
            for (UpdatePlanParser.GlobalChange c : model.lostEdits()) {
                JBLabel row = new JBLabel(c.path() + "  (" + c.action() + ", " + UpdatePreviewModel.editLabel(c) + ")");
                row.setForeground(JBColor.RED);
                top.add(indented(row));
            }
            discard = new com.intellij.ui.components.JBCheckBox(UpdatePreviewModel.DISCARD_CONFIRM);
            discard.getAccessibleContext().setAccessibleName(UpdatePreviewModel.DISCARD_CONFIRM);
            discard.addItemListener(e -> updateApply());
            top.add(left(discard));
        }
        if (model.global() != null && !model.guarded()) {
            JBLabel global = new JBLabel("<html>" + StringUtil.escapeXmlEntities(model.global().wording()) + "</html>",
                    AllIcons.General.Information, SwingConstants.LEFT);
            global.getAccessibleContext().setAccessibleName("Machine-wide skills");
            top.add(left(global));
        }
        if (model.asksLine() != null) {
            JBLabel asks = new JBLabel("<html>" + StringUtil.escapeXmlEntities(model.asksLine()) + "</html>",
                    AllIcons.General.Information, SwingConstants.LEFT);
            asks.getAccessibleContext().setAccessibleName("Terminal would ask");
            top.add(left(asks));
        }
        for (UpdatePreviewModel.NoteRow note : model.notes()) {
            JBLabel label = new JBLabel("<html>" + (note.warning() ? "<b>" : "")
                    + StringUtil.escapeXmlEntities(note.message()) + (note.warning() ? "</b>" : "") + "</html>",
                    note.warning() ? AllIcons.General.Warning : AllIcons.General.Information, SwingConstants.LEFT);
            label.getAccessibleContext().setAccessibleName("Update note " + note.code());
            top.add(left(label));
        }
        if (!model.failures().isEmpty()) {
            for (UpdatePlanParser.Failure f : model.failures()) {
                JBLabel label = new JBLabel("<html>" + StringUtil.escapeXmlEntities(f.tool() + ": " + f.error()) + "</html>",
                        AllIcons.General.Error, SwingConstants.LEFT);
                label.setForeground(JBColor.RED);
                top.add(left(label));
            }
            top.add(left(new JBLabel(UpdatePreviewModel.FAILURES_EXPLANATION)));
        }

        tree = new Tree(new DefaultTreeModel(treeRoot(model)));
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.setCellRenderer(new Renderer());
        tree.getAccessibleContext().setAccessibleName("Planned update changes");
        expandGroups();

        JPanel panel = new JPanel(new BorderLayout(0, JBUI.scale(8)));
        panel.add(top, BorderLayout.NORTH);
        if (!model.groups().isEmpty() || model.global() != null) {
            JBScrollPane scroll = new JBScrollPane(tree);
            scroll.setPreferredSize(JBUI.size(560, 320));
            panel.add(scroll, BorderLayout.CENTER);
        }
        panel.add(new JBLabel("<html><small>" + footer(model) + "</small></html>"), BorderLayout.SOUTH);
        center = panel;
        return panel;
    }

    /** The line under the tree: what each button does. Package-private for tests. */
    static String footer(UpdatePreviewModel model) {
        if (model.guarded()) {
            return "Nothing changes until you choose. Discard Edits\u2026 shows the full forced plan first.";
        }
        if (model.forced()) {
            return APPLY_FORCED + " runs <code>openspec update --force</code> once. Cancel changes nothing.";
        }
        return "Apply runs <code>openspec update</code> once. Cancel changes nothing.";
    }

    private static JBLabel warning(String text, String accessibleName) {
        JBLabel label = new JBLabel("<html><b>" + StringUtil.escapeXmlEntities(text) + "</b></html>",
                AllIcons.General.Warning, SwingConstants.LEFT);
        label.getAccessibleContext().setAccessibleName(accessibleName);
        return label;
    }

    /**
     * A root holding one node per group, each holding its changes, and last the machine-wide skills group, holding its
     * {@link UpdatePlanParser.GlobalChange}s. Package-private for tests.
     */
    static DefaultMutableTreeNode treeRoot(UpdatePreviewModel model) {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode();
        for (UpdatePreviewModel.Group group : model.groups()) {
            DefaultMutableTreeNode node = new DefaultMutableTreeNode(group);
            group.changes().forEach(c -> node.add(new DefaultMutableTreeNode(c)));
            root.add(node);
        }
        if (model.global() != null) {
            DefaultMutableTreeNode node = new DefaultMutableTreeNode(model.global());
            model.global().changes().forEach(c -> node.add(new DefaultMutableTreeNode(c)));
            root.add(node);
        }
        return root;
    }

    /** Expands the focus tool's group, or every group when there's no focus or only a few changes. */
    private void expandGroups() {
        DefaultMutableTreeNode root = (DefaultMutableTreeNode) tree.getModel().getRoot();
        int total = model.groups().stream().mapToInt(g -> g.changes().size()).sum();
        for (int i = 0; i < root.getChildCount(); i++) {
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) root.getChildAt(i);
            if (node.getUserObject() instanceof UpdatePreviewModel.Global) {
                tree.expandPath(new TreePath(node.getPath()));
                continue;
            }
            UpdatePreviewModel.Group group = (UpdatePreviewModel.Group) node.getUserObject();
            boolean focus = group.tool().equals(model.focusTool());
            if (focus || model.focusTool() == null && total <= 30 || group.outsideProject()) {
                tree.expandPath(new TreePath(node.getPath()));
            }
        }
    }

    /** As {@link #left}, indented under the heading above it. */
    private static JComponent indented(JComponent c) {
        left(c);
        c.setBorder(JBUI.Borders.empty(0, 20, 4, 0));
        return c;
    }

    private static JComponent left(JComponent c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        c.setBorder(JBUI.Borders.emptyBottom(4));
        return c;
    }

    private static final class Renderer extends ColoredTreeCellRenderer {
        @Override
        public void customizeCellRenderer(@NotNull JTree tree, Object value, boolean selected, boolean expanded,
                                          boolean leaf, int row, boolean hasFocus) {
            Object o = ((DefaultMutableTreeNode) value).getUserObject();
            if (o instanceof UpdatePreviewModel.Global g) {
                setIcon(AllIcons.Nodes.HomeFolder);
                append(g.label(), SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES);
            } else if (o instanceof UpdatePlanParser.GlobalChange c) {
                String edit = UpdatePreviewModel.editLabel(c);
                setIcon(edit != null ? AllIcons.General.Warning : actionIcon(c.action()));
                append(c.path(), "delete".equals(c.action())
                        ? new SimpleTextAttributes(SimpleTextAttributes.STYLE_PLAIN, JBColor.RED)
                        : SimpleTextAttributes.REGULAR_ATTRIBUTES);
                append("  " + c.action(), SimpleTextAttributes.GRAYED_ATTRIBUTES);
                if (edit != null) {
                    append("  " + edit, new SimpleTextAttributes(SimpleTextAttributes.STYLE_BOLD, JBColor.ORANGE));
                }
            } else if (o instanceof UpdatePreviewModel.Group g) {
                setIcon(g.outsideProject() ? AllIcons.Nodes.HomeFolder : AllIcons.Nodes.Folder);
                append(g.label(), SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES);
            } else if (o instanceof UpdatePlanParser.Change c && UpdatePreviewModel.linkRow(c) != null) {
                setIcon(AllIcons.Nodes.Folder);
                append(UpdatePreviewModel.linkRow(c));
                append("  link", SimpleTextAttributes.GRAYED_ATTRIBUTES);
            } else if (o instanceof UpdatePlanParser.Change c) {
                switch (c.action()) {
                    case "delete" -> {
                        setIcon(AllIcons.General.Remove);
                        append(c.path(), new SimpleTextAttributes(SimpleTextAttributes.STYLE_PLAIN, JBColor.RED));
                    }
                    case "add" -> {
                        setIcon(AllIcons.General.Add);
                        append(c.path());
                    }
                    case "update" -> {
                        setIcon(AllIcons.Actions.Edit);
                        append(c.path());
                    }
                    default -> {
                        setIcon(AllIcons.Nodes.Unknown);
                        append(c.path());
                    }
                }
                append("  " + c.action(), SimpleTextAttributes.GRAYED_ATTRIBUTES);
                if (c.outsideProject()) {
                    append("  (" + c.tool() + ", outside project)", SimpleTextAttributes.GRAYED_SMALL_ATTRIBUTES);
                }
            }
        }
    }

    private static Icon actionIcon(String action) {
        return switch (action) {
            case "delete" -> AllIcons.General.Remove;
            case "add" -> AllIcons.General.Add;
            case "update" -> AllIcons.Actions.Edit;
            default -> AllIcons.Nodes.Unknown;
        };
    }

    @TestOnly
    public @Nullable com.intellij.ui.components.JBCheckBox discardForTest() {
        return discard;
    }

    @TestOnly
    public Action[] actionsForTest() {
        return createActions();
    }

    @TestOnly
    public boolean isApplyEnabledForTest() {
        return isOKActionEnabled();
    }

    @TestOnly
    public @Nullable JComponent centerForTest() {
        return center;
    }

    @TestOnly
    public @Nullable com.intellij.ui.components.JBCheckBox backedUpForTest() {
        return backedUp;
    }

    @TestOnly
    public boolean isCancelDefaultForTest() {
        return Boolean.TRUE.equals(getCancelAction().getValue(DEFAULT_ACTION))
                && getOKAction().getValue(DEFAULT_ACTION) == null;
    }

    @TestOnly
    public Tree treeForTest() {
        return tree;
    }
}
