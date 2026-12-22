package com.johnnyblabs.openspec.dialogs;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.ui.DocumentAdapter;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.ui.FormBuilder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import javax.swing.event.DocumentEvent;

/**
 * One line of request for OpenSpec's router skill (CLI 2.2). The text is handed over as typed; the router decides what
 * it means. OK is enabled only once something is typed: upstream defines no empty request.
 */
public class AskAgentDialog extends DialogWrapper {

    /** Upstream's own examples (the 2.2.0 release notes). */
    static final String PLACEHOLDER = "e.g. where does add-auth stand?  ·  verify add-auth, then archive it";

    /** What the router does with a request. */
    static final String HINT = "OpenSpec's router skill works out what you mean: it answers, or runs the right OpenSpec "
            + "skill (or several in order), and asks when your request is unclear.";
    /** From 2.4.1 a lasting project rule needs no further approval ({@code project-config.js}). */
    static final String SAVES_RULES = "If you ask for a lasting project rule, it saves it as project guidance in "
            + "openspec/config.yaml without asking again (for a store, it asks first unless you said the rule is for the "
            + "whole store).";

    private final JBTextField requestField;
    private final JLabel hint;

    /** @param savesRulesUnasked whether the router saves a lasting project rule without asking again */
    public AskAgentDialog(Project project, boolean savesRulesUnasked) {
        super(project, false);
        setTitle("Ask the Agent");
        requestField = new JBTextField("", 48);
        hint = new JLabel("<html><small>" + HINT + (savesRulesUnasked ? "<br>" + SAVES_RULES : "") + "</small></html>");
        requestField.getEmptyText().setText(PLACEHOLDER);
        requestField.getDocument().addDocumentListener(new DocumentAdapter() {
            @Override
            protected void textChanged(@NotNull DocumentEvent e) {
                setOKActionEnabled(!getRequest().isEmpty());
            }
        });
        init();
        setOKActionEnabled(false);
    }

    @Override
    protected @Nullable JComponent createCenterPanel() {
        return FormBuilder.createFormBuilder()
                .addLabeledComponent("Request:", requestField)
                .addComponent(hint)
                .getPanel();
    }

    @Override
    public @Nullable JComponent getPreferredFocusedComponent() {
        return requestField;
    }

    @org.jetbrains.annotations.TestOnly
    public void setRequestForTest(String text) {
        requestField.setText(text);
    }

    /** The text of every label in the dialog's form, as shown, without its markup. */
    @org.jetbrains.annotations.TestOnly
    public String shownTextForTest() {
        StringBuilder text = new StringBuilder();
        JComponent panel = (JComponent) requestField.getParent();
        for (JLabel label : com.intellij.util.ui.UIUtil.findComponentsOfType(panel, JLabel.class)) {
            text.append(label.getText().replaceAll("<br>", " ").replaceAll("<[^>]+>", "")).append('\n');
        }
        return text.toString();
    }

    @org.jetbrains.annotations.TestOnly
    boolean okEnabledForTest() {
        return isOKActionEnabled();
    }

    /** The request as typed, trimmed; empty when blank. */
    public String getRequest() {
        String text = requestField.getText();
        return text == null ? "" : text.strip();
    }
}
