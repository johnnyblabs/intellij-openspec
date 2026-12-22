package com.johnnyblabs.openspec.actions;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFileManager;
import java.util.List;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.project.ProjectUtil;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowManager;
import com.intellij.ui.content.Content;
import com.johnnyblabs.openspec.toolwindow.OpenSpecToolWindowPanel;
import com.johnnyblabs.openspec.services.WorkflowProfileService;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.*;

/**
 * Base class for all OpenSpec actions.
 *
 * <h3>CLI / Built-in Strategy</h3>
 * <p>The plugin uses a hybrid approach to ensure predictable results whether or
 * not the OpenSpec CLI ({@code @fission-ai/openspec}) is installed:</p>
 * <ul>
 *   <li><b>Write operations</b> (Init, Apply, Archive) — <b>Always built-in.</b>
 *       These create/move/update files on disk. The built-in implementation guarantees
 *       a consistent directory layout, artifact set, and metadata format. This avoids
 *       divergence when the CLI version differs from what the plugin expects.</li>
 *   <li><b>Creating a change</b> (Propose with Direct API, New Change) — <b>the CLI's {@code new change}</b>,
 *       or, without the CLI, the same scaffold ({@code .openspec.yaml} only). Propose in a handoff creates nothing;
 *       the AI tool's own propose workflow does.</li>
 *   <li><b>Read operations</b> (Validate, List) — <b>Built-in + CLI enhancement.</b>
 *       The built-in implementation handles the baseline. When the CLI is available,
 *       its output is merged or preferred — the CLI may provide richer information
 *       (custom rule validation, DAG status, cross-reference analysis) that the
 *       plugin's built-in logic doesn't cover.</li>
 * </ul>
 *
 * @see OpenSpecCliAction for actions that delegate to CLI for read operations
 */
public abstract class OpenSpecBaseAction extends AnAction
        implements com.intellij.openapi.actionSystem.ex.TooltipDescriptionProvider {

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    /**
     * Returns the workflow ID this action maps to (e.g., "propose", "ff", "verify"),
     * or {@code null} if this is a utility action that is always enabled.
     */
    @Nullable
    protected String getWorkflowId() {
        return null;
    }

    /**
     * Suffix appended to action text when the action is disabled because its workflow
     * is not in the active profile. Mirrors JetBrains' "(Ultimate)" convention for
     * IDE-edition-gated features. Telegraphs the gating reason without requiring a
     * tooltip hover.
     */
    static final String CUSTOM_PROFILE_SUFFIX = " (custom)";

    @Override
    public void update(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null || !OpenSpecFileUtil.isOpenSpecProject(project)) {
            e.getPresentation().setEnabledAndVisible(false);
            // Strip the suffix so it does not linger if the project changes.
            e.getPresentation().setText(stripCustomProfileSuffix(e.getPresentation().getText()));
            return;
        }

        e.getPresentation().setVisible(true);
        // The description is the toolbar tooltip too: a reason set while gated mustn't outlive the gate.
        e.getPresentation().setDescription(getTemplatePresentation().getDescription());

        String workflowId = getWorkflowId();
        if (workflowId != null) {
            WorkflowProfileService profileService = project.getService(WorkflowProfileService.class);
            if (profileService != null && profileService.releaseLacksWorkflow(workflowId)) {
                // The detected release has no such workflow (update before 1.6.0): no profile setting would enable it.
                e.getPresentation().setEnabledAndVisible(false);
                e.getPresentation().setText(stripCustomProfileSuffix(e.getPresentation().getText()));
                return;
            }
            if (profileService != null && !profileService.isWorkflowEnabled(workflowId)) {
                boolean onCustomProfile = "custom".equals(profileService.getActiveProfileName());
                e.getPresentation().setEnabled(false);
                // On the custom profile the workflow is simply not in the list, so the "(custom)" suffix would wrongly
                // say a custom profile is what's missing.
                e.getPresentation().setText(applyCustomProfileSuffix(e.getPresentation().getText(), !onCustomProfile));
                e.getPresentation().setDescription(profileDisabledDescription(onCustomProfile));
                return;
            }
        }

        e.getPresentation().setText(applyCustomProfileSuffix(e.getPresentation().getText(), false));
        e.getPresentation().setEnabled(true);
    }

    /**
     * The tooltip for a gated action that is disabled. Either way the route is Customize workflows… in Settings, which runs
     * OpenSpec's workflow picker: Settings offers no custom profile to choose, since a profile whose workflows differ from
     * core's is what OpenSpec calls custom. On the core profile, adding a workflow therefore makes the profile custom.
     */
    static String disabledDescription(boolean onCustomProfile) {
        return onCustomProfile
                ? "Not in your custom profile: add it with Customize workflows\u2026 in OpenSpec \u2192 " + SETTINGS_ACTION_TEXT
                : "Not in your OpenSpec profile: add it with Customize workflows\u2026 in OpenSpec \u2192 "
                        + SETTINGS_ACTION_TEXT + " (your profile becomes custom)";
    }

    /** The text of the Settings action ({@code OpenSpec.Settings} in plugin.xml) the disabled reason points to. */
    static final String SETTINGS_ACTION_TEXT = "Settings\u2026";

    /** The description of this action when its workflow isn't in the profile; an action may add to the reason. */
    protected String profileDisabledDescription(boolean onCustomProfile) {
        return disabledDescription(onCustomProfile);
    }

    /**
     * Returns {@code text} with the {@code (custom)} suffix appended when
     * {@code profileGatedDisabled} is true, or stripped when false. Idempotent \u2014
     * safe to call repeatedly across {@link #update(AnActionEvent)} invocations.
     */
    static String applyCustomProfileSuffix(String text, boolean profileGatedDisabled) {
        if (text == null) return null;
        String stripped = stripCustomProfileSuffix(text);
        return profileGatedDisabled ? stripped + CUSTOM_PROFILE_SUFFIX : stripped;
    }

    static String stripCustomProfileSuffix(String text) {
        if (text == null) return null;
        return text.endsWith(CUSTOM_PROFILE_SUFFIX)
                ? text.substring(0, text.length() - CUSTOM_PROFILE_SUFFIX.length())
                : text;
    }

    /**
     * Refreshes the VFS and then rebuilds the OpenSpec tool window tree, so the tree sees newly created files (e.g.,
     * after propose). Safe from any thread. On the UI thread it refreshes synchronously, as before. From a background
     * task (Sync applies specs in one) the synchronous refresh isn't allowed and would freeze the UI if hopped there,
     * so it refreshes the project directory asynchronously and rebuilds the tree when that finishes.
     */
    protected static void refreshToolWindow(Project project) {
        Runnable rebuild = () -> {
            if (project.isDisposed()) return;
            ToolWindow toolWindow = ToolWindowManager.getInstance(project).getToolWindow("OpenSpec");
            if (toolWindow == null) return;
            for (Content content : toolWindow.getContentManager().getContents()) {
                Component component = content.getComponent();
                if (component instanceof OpenSpecToolWindowPanel panel) {
                    panel.refresh();
                    break;
                }
            }
        };
        if (ApplicationManager.getApplication().isDispatchThread()) {
            VirtualFileManager.getInstance().syncRefresh();
            rebuild.run();
            return;
        }
        VirtualFile projectDir = ProjectUtil.guessProjectDir(project);
        if (projectDir == null) {
            ApplicationManager.getApplication().invokeLater(rebuild, project.getDisposed());
            return;
        }
        LocalFileSystem.getInstance().refreshFiles(List.of(projectDir), true, true,
                () -> ApplicationManager.getApplication().invokeLater(rebuild, project.getDisposed()));
    }
}
