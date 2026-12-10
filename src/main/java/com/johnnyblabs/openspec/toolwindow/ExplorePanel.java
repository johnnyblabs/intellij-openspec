package com.johnnyblabs.openspec.toolwindow;

import com.intellij.icons.AllIcons;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.SystemInfo;
import com.intellij.ui.JBColor;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTextArea;
import com.intellij.util.ui.JBUI;
import com.johnnyblabs.openspec.actions.ExploreContextAction;
import com.johnnyblabs.openspec.services.ExplorePromptService.Instructions;
import com.johnnyblabs.openspec.services.WorkflowProfileService;
import com.johnnyblabs.openspec.util.MarkdownHtmlRenderer;
import com.johnnyblabs.openspec.util.OpenSpecNotifier;
import org.jetbrains.annotations.TestOnly;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;

/**
 * Thinking-space panel for explore results: inline topic input at the bottom,
 * markdown-rendered AI response in the center, and a topic header at the top.
 * <p>
 * Embodies the explore stance: the input area is always visible, inviting
 * the user to think. Responses render as styled HTML so diagrams, tables,
 * and emphasis display properly.
 */
public class ExplorePanel extends JPanel implements Disposable {

    private static final String BUILT_IN_DEFAULT_USED = "No generated explore instructions were found, so the plugin's "
            + "built-in default was used. ";

    /** Said wherever Explore had to use the plugin's own instructions, when no other cause is known. */
    public static final String BUILT_IN_DEFAULT_NOTE = BUILT_IN_DEFAULT_USED
            + "Update OpenSpec\u2026 generates them for your AI tool.";

    /**
     * Said wherever Explore had to use the plugin's own instructions instead of the project's generated ones: how to get
     * the generated ones, for the cause the instructions carry. With no profile saved, Update alone would save one
     * without explore (upstream's migration), so the profile comes first.
     */
    public static String builtInDefaultNote(Instructions instructions) {
        com.johnnyblabs.openspec.services.MissingWorkflow.Cause cause = instructions.missingCause();
        if (cause == null) return BUILT_IN_DEFAULT_NOTE;
        String settings = com.johnnyblabs.openspec.services.MissingWorkflow.PROFILE_SETTINGS;
        return switch (cause) {
            case NO_CLI -> BUILT_IN_DEFAULT_USED + "Generating them needs the OpenSpec CLI.";
            case NO_PROFILE -> BUILT_IN_DEFAULT_USED + "No OpenSpec profile is saved, so choose your workflows first in "
                    + settings + ", then update.";
            case PROFILE_LACKS -> BUILT_IN_DEFAULT_USED + "To generate them, add explore in " + settings + ", then update.";
            case OTHER_TOOL, NOT_GENERATED -> BUILT_IN_DEFAULT_NOTE;
        };
    }
    static final String EXPLORE_DISABLED_NOTICE = "Explore isn't in your workflow profile. Change it in Settings "
            + "\u2192 Tools \u2192 OpenSpec \u2192 Config Profile.";

    private final Project project;
    private final JEditorPane responsePane;
    private final JBLabel topicLabel;
    private final JBLabel sourceLabel;
    private final JBTextArea inputArea;
    private final JButton sendButton;
    private final JButton copyButton;
    private final JButton clearButton;

    private String lastTopic;
    private String lastResponse;

    public ExplorePanel(Project project) {
        super(new BorderLayout());
        this.project = project;

        // --- Toolbar (NORTH of top panel) ---
        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        toolbar.setOpaque(false);

        copyButton = new JButton("Copy Response", AllIcons.Actions.Copy);
        copyButton.setEnabled(false);
        copyButton.addActionListener(e -> copyResponse());
        toolbar.add(copyButton);

        clearButton = new JButton("Clear", AllIcons.Actions.GC);
        clearButton.addActionListener(e -> clearPanel());
        toolbar.add(clearButton);

        // --- Topic header ---
        topicLabel = new JBLabel();
        topicLabel.setFont(JBUI.Fonts.label().asBold());
        topicLabel.setBorder(JBUI.Borders.empty(6, 4, 4, 4));
        topicLabel.setVisible(false);

        // --- Instructions source (muted, under the topic) ---
        sourceLabel = new JBLabel();
        sourceLabel.setForeground(JBColor.GRAY);
        sourceLabel.setBorder(JBUI.Borders.empty(0, 4, 4, 4));
        sourceLabel.setVisible(false);

        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.add(topicLabel, BorderLayout.NORTH);
        headerPanel.add(sourceLabel, BorderLayout.SOUTH);

        JPanel topPanel = new JPanel(new BorderLayout());
        topPanel.add(toolbar, BorderLayout.NORTH);
        topPanel.add(headerPanel, BorderLayout.SOUTH);

        // --- Response area (CENTER) ---
        responsePane = new JEditorPane();
        responsePane.setEditorKit(new javax.swing.text.html.HTMLEditorKit());
        responsePane.setEditable(false);
        responsePane.setContentType("text/html");
        responsePane.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);

        JBScrollPane responseScroll = new JBScrollPane(responsePane);
        responseScroll.setBorder(JBUI.Borders.empty());

        // --- Input area (SOUTH) ---
        inputArea = new JBTextArea(3, 40);
        inputArea.setLineWrap(true);
        inputArea.setWrapStyleWord(true);
        inputArea.getEmptyText().setText("What would you like to explore?");

        // Ctrl+Enter / Cmd+Enter submits
        // Cmd on macOS, Ctrl elsewhere. Not Toolkit.getMenuShortcutKeyMaskEx(), which throws in a headless JVM.
        KeyStroke submitKey = KeyStroke.getKeyStroke(KeyEvent.VK_ENTER,
                SystemInfo.isMac ? InputEvent.META_DOWN_MASK : InputEvent.CTRL_DOWN_MASK);
        inputArea.getInputMap(JComponent.WHEN_FOCUSED)
                .put(submitKey, "submitExplore");
        inputArea.getActionMap().put("submitExplore", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                submitTopic();
            }
        });

        JBScrollPane inputScroll = new JBScrollPane(inputArea);
        inputScroll.setMinimumSize(new Dimension(0, 60));

        sendButton = new JButton("Send", AllIcons.Actions.Execute);
        sendButton.addActionListener(e -> submitTopic());

        JPanel inputPanel = new JPanel(new BorderLayout(4, 0));
        inputPanel.setBorder(JBUI.Borders.empty(4));
        inputPanel.add(inputScroll, BorderLayout.CENTER);
        inputPanel.add(sendButton, BorderLayout.EAST);

        // --- Assemble ---
        add(topPanel, BorderLayout.NORTH);
        add(responseScroll, BorderLayout.CENTER);
        add(inputPanel, BorderLayout.SOUTH);

        // Show invitation
        showInvitation();
    }

    /**
     * Displays the invitation empty state in the response pane.
     */
    private void showInvitation() {
        String css = MarkdownHtmlRenderer.buildThemeStylesheet();
        String muted = colorToHex(JBColor.GRAY);
        String html = "<div style='text-align:center; padding-top:40px; color:" + muted + ";'>"
                + "<p style='font-size:14pt;'>Explore</p>"
                + "<p>Ask a question, describe a problem, or just think out loud.</p>"
                + "<p style='font-size:9pt; margin-top:16px;'>Ctrl+Enter to send</p>"
                + "</div>";
        responsePane.setText(MarkdownHtmlRenderer.wrapInHtml(css, html));
    }

    /**
     * Submits the current input text as an explore topic.
     */
    private void submitTopic() {
        String topic = inputArea.getText() == null ? "" : inputArea.getText().trim();
        WorkflowProfileService profile = project.getService(WorkflowProfileService.class);
        if (profile != null && !profile.isWorkflowEnabled("explore")) {
            // The menu action is disabled for this profile; the tab's Send follows the same rule.
            showNotice(topic, EXPLORE_DISABLED_NOTICE);
            return;
        }
        setInputEnabled(false);
        ExploreContextAction.runExploreDirect(project, topic);
    }

    /**
     * Displays a successful explore result with markdown rendering.
     */
    public void showResult(String topic, String response) {
        this.lastTopic = topic;
        this.lastResponse = response;

        SwingUtilities.invokeLater(() -> {
            setTopicHeader(topic);
            topicLabel.setForeground(JBColor.foreground());

            String css = MarkdownHtmlRenderer.buildThemeStylesheet();
            String htmlFragment = MarkdownHtmlRenderer.render(response);
            responsePane.setText(MarkdownHtmlRenderer.wrapInHtml(css, htmlFragment));
            responsePane.setCaretPosition(0);

            copyButton.setEnabled(true);
            setInputEnabled(true);
        });
    }

    /**
     * Displays an error from the explore API call.
     */
    public void showError(String topic, String error) {
        this.lastTopic = topic;
        this.lastResponse = null;

        SwingUtilities.invokeLater(() -> {
            setTopicHeader(topic);
            topicLabel.setForeground(JBColor.RED);

            String css = MarkdownHtmlRenderer.buildThemeStylesheet();
            String html = "<div style='color:red; padding:8px;'>"
                    + "<b>Error:</b> " + escapeHtml(error) + "</div>";
            responsePane.setText(MarkdownHtmlRenderer.wrapInHtml(css, html));
            responsePane.setCaretPosition(0);

            copyButton.setEnabled(false);
            setInputEnabled(true);
        });
    }

    /**
     * Shows a loading state while the API call is in progress.
     */
    public void showLoading(String topic) {
        this.lastTopic = topic;

        SwingUtilities.invokeLater(() -> {
            setTopicHeader(topic);
            topicLabel.setForeground(JBColor.foreground());

            String css = MarkdownHtmlRenderer.buildThemeStylesheet();
            String muted = colorToHex(JBColor.GRAY);
            String html = "<div style='text-align:center; padding-top:40px; color:" + muted + ";'>"
                    + "<p>Thinking...</p></div>";
            responsePane.setText(MarkdownHtmlRenderer.wrapInHtml(css, html));

            copyButton.setEnabled(false);
            setInputEnabled(false);
        });
    }

    /**
     * Shows a non-error message for {@code topic}, such as the clipboard fallback or a cancelled request, and
     * re-enables the input.
     */
    public void showNotice(String topic, String message) {
        this.lastTopic = topic;
        this.lastResponse = null;

        SwingUtilities.invokeLater(() -> {
            setTopicHeader(topic);
            topicLabel.setForeground(JBColor.foreground());

            String css = MarkdownHtmlRenderer.buildThemeStylesheet();
            String muted = colorToHex(JBColor.GRAY);
            String html = "<div style='padding:8px; color:" + muted + ";'>" + escapeHtml(message) + "</div>";
            responsePane.setText(MarkdownHtmlRenderer.wrapInHtml(css, html));
            responsePane.setCaretPosition(0);

            copyButton.setEnabled(false);
            setInputEnabled(true);
        });
    }

    /**
     * Names where the explore instructions came from, under the topic: the generated file, or the built-in default
     * with how to get the generated ones.
     */
    public void setInstructionsSource(Instructions instructions) {
        String text = instructions.isBuiltInDefault()
                ? "Instructions: built-in default. " + builtInDefaultNote(instructions)
                : "Instructions: " + instructions.sourcePath();
        SwingUtilities.invokeLater(() -> {
            sourceLabel.setText(text);
            sourceLabel.setToolTipText(text);
            sourceLabel.setVisible(true);
        });
    }

    /** Re-enables the input once a request has ended, whatever the outcome. Call on the EDT. */
    public void restoreInput() {
        setInputEnabled(true);
    }

    /** Puts {@code text} in the input without sending it, so the user can add to it first. Call on the EDT. */
    public void setInput(String text) {
        inputArea.setText(text == null ? "" : text);
    }

    /**
     * Focuses the inline input area. Called when Direct API mode activates the panel.
     */
    public void focusInput() {
        SwingUtilities.invokeLater(() -> inputArea.requestFocusInWindow());
    }

    private void copyResponse() {
        if (lastResponse != null && !lastResponse.isBlank()) {
            CopyPasteManager.getInstance().setContents(new StringSelection(lastResponse));
            OpenSpecNotifier.info(project, "Explore", "Response copied to clipboard.");
        }
    }

    private void clearPanel() {
        lastTopic = null;
        lastResponse = null;
        inputArea.setText("");
        topicLabel.setVisible(false);
        sourceLabel.setVisible(false);
        copyButton.setEnabled(false);
        showInvitation();
        setInputEnabled(true);
    }

    private void setTopicHeader(String topic) {
        String display = (topic == null || topic.isBlank()) ? "Open exploration" : topic;
        // Truncate long topics for the header
        if (display.length() > 80) {
            display = display.substring(0, 77) + "...";
        }
        topicLabel.setText("Explore: " + display);
        topicLabel.setVisible(true);
    }

    private void setInputEnabled(boolean enabled) {
        inputArea.setEnabled(enabled);
        sendButton.setEnabled(enabled);
    }

    private static String escapeHtml(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String colorToHex(Color color) {
        return String.format("#%02x%02x%02x", color.getRed(), color.getGreen(), color.getBlue());
    }

    @TestOnly
    public JButton sendButtonForTest() {
        return sendButton;
    }

    @TestOnly
    public boolean isInputEnabledForTest() {
        return inputArea.isEnabled() && sendButton.isEnabled();
    }

    @TestOnly
    public String responseTextForTest() {
        return responsePane.getText();
    }

    @TestOnly
    public String sourceTextForTest() {
        return sourceLabel.isVisible() ? sourceLabel.getText() : "";
    }

    @TestOnly
    public String inputTextForTest() {
        return inputArea.getText();
    }

    @TestOnly
    public void setInputTextForTest(String text) {
        inputArea.setText(text);
    }

    @Override
    public void dispose() {
        // No resources to clean up
    }
}