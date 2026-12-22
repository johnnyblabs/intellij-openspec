package com.johnnyblabs.openspec.dialogs;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.ui.ValidationInfo;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.ui.FormBuilder;
import com.intellij.util.ui.JBUI;
import com.johnnyblabs.openspec.services.LifecycleGate;
import com.johnnyblabs.openspec.util.ChangeCreation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;

/**
 * Asks for what OpenSpec's {@code new} workflow needs: a change name and, when there is more than one way to create
 * it, a linked preset or a schema ({@link SchemaChoice}). The change is created without any artifact.
 */
public class NewChangeDialog extends DialogWrapper {

    static final String HINT = "Creates the change without any artifact. Then create its artifacts one at a time, "
            + "starting with the first, from the workflow panel or with Continue.";

    private final Project project;
    private final JBTextField nameField;
    private final SchemaChoice schema;
    private @Nullable JBLabel noticeRow;

    /** Gathers the schema inputs here, which may run the CLI: tests only; the action gathers off the EDT. */
    @org.jetbrains.annotations.TestOnly
    public NewChangeDialog(@NotNull Project project) {
        this(project, SchemaChoice.gather(project));
    }

    /** With the schema inputs {@link SchemaChoice#gatherWithProgress} gathered: no CLI run on the EDT. */
    public NewChangeDialog(@NotNull Project project, @NotNull com.johnnyblabs.openspec.util.CreationOptions.Built schemas) {
        super(project, false);
        this.project = project;
        setTitle("New Change");
        nameField = new JBTextField();
        nameField.getEmptyText().setText("e.g., add-user-auth");
        nameField.getAccessibleContext().setAccessibleName("Change name");
        schema = SchemaChoice.of(schemas);
        init();
    }

    @Override
    protected @Nullable JComponent createCenterPanel() {
        FormBuilder builder = FormBuilder.createFormBuilder()
                .addLabeledComponent(new JBLabel("Change name:"), nameField);
        if (schema.visible()) builder.addLabeledComponent(new JBLabel(schema.label()), schema.combo());
        if (schema.notice() != null) builder.addComponent(noticeRow = comment(schema.notice()));
        JBLabel hint = new JBLabel("<html><body style='width:" + JBUI.scale(340) + "px'>" + HINT + "</body></html>");
        hint.setForeground(JBUI.CurrentTheme.ContextHelp.FOREGROUND);
        builder.addComponent(hint);
        return builder.getPanel();
    }

    @Override
    protected @Nullable ValidationInfo doValidate() {
        if (nameField.getText().isBlank()) return new ValidationInfo("Change name is required", nameField);
        // OpenSpec's new change refuses the name in these words before creating anything; so does the plugin.
        String problem = com.johnnyblabs.openspec.util.ChangeNames.problem(getChangeName(),
                com.johnnyblabs.openspec.validation.ValidationRelease.followed(project));
        return problem == null ? null : new ValidationInfo(problem, nameField);
    }

    /**
     * Before the change is created: creating it here runs OpenSpec directly, which runs no lifecycle actions, so with
     * create actions configured (or an invalid config) the notice asks first, over this dialog. Cancel keeps the dialog
     * open with what was typed; a handoff closes it without creating anything.
     */
    @Override
    protected void doOKAction() {
        if (!getOKAction().isEnabled()) return;
        // Read with the flags the change will be created with: a preset, a schema (no preset), or neither (the default).
        LifecycleGate.Prepared lifecycle = LifecycleGate.prepareCreateWithProgress(project, LifecycleGate.Flow.NEW_CHANGE,
                getCreation());
        switch (LifecycleGate.ask(project, lifecycle, LifecycleGate.createInput(getChangeName(), null, getCreation()),
                getContentPanel())) {
            case CONTINUE -> super.doOKAction();
            case HANDOFF -> close(CANCEL_EXIT_CODE);
            case CANCEL -> { }
        }
    }

    /** Presses OK as a user would, for tests that can't show the dialog. */
    public void clickOkForTest() {
        doOKAction();
    }

    /** {@link #doValidate()}, for tests. */
    public @Nullable ValidationInfo validateForTest() {
        return doValidate();
    }

    public String getChangeName() {
        return nameField.getText().trim();
    }

    /** How the change is created: the selected preset or schema, or the CLI's default. */
    public ChangeCreation getCreation() {
        return schema.selected();
    }

    public boolean isSchemaComboVisible() {
        return schema.visible();
    }

    /** The selector's label, its items' labels and the notice, for tests. */
    public String schemaLabelForTest() {
        return schema.label();
    }

    public java.util.List<String> schemaItemsForTest() {
        java.util.List<String> items = new java.util.ArrayList<>();
        for (int i = 0; i < schema.combo().getItemCount(); i++) items.add(schema.combo().getItemAt(i).label());
        return items;
    }

    public @Nullable String noticeForTest() {
        return schema.notice();
    }

    /** The notice row the form shows, as shown (HTML), or null when it has none. */
    public @Nullable String noticeShownForTest() {
        return noticeRow == null ? null : noticeRow.getText();
    }

    /** Selects the item labelled {@code label}, as a user would. */
    public void selectForTest(String label) {
        schema.selectForTest(label);
    }

    /** A comment row, wrapped, in the context-help colour, as the hint below the form is. */
    public static JBLabel comment(String text) {
        JBLabel label = new JBLabel("<html><body style='width:" + JBUI.scale(340) + "px'>"
                + com.intellij.openapi.util.text.StringUtil.escapeXmlEntities(text) + "</body></html>");
        label.setForeground(JBUI.CurrentTheme.ContextHelp.FOREGROUND);
        return label;
    }

    /** Fills the name as a user would, for tests that can't show the dialog. */
    public void fillForTest(String name) {
        nameField.setText(name);
    }

    @Override
    public @Nullable JComponent getPreferredFocusedComponent() {
        return nameField;
    }
}
