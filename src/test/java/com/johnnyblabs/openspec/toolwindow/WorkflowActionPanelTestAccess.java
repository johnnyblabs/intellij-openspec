package com.johnnyblabs.openspec.toolwindow;

import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.Nullable;

/** Test access to the panel's package-private handoff helpers from other packages. */
public final class WorkflowActionPanelTestAccess {
    private WorkflowActionPanelTestAccess() {
    }

    public static @Nullable String applyHandoff(Project project, String toolName, String changeName) {
        return WorkflowActionPanel.applyHandoff(project, toolName, changeName);
    }
}
