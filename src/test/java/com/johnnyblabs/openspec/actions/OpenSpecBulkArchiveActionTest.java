package com.johnnyblabs.openspec.actions;

import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.Presentation;
import com.intellij.openapi.project.Project;
import com.johnnyblabs.openspec.services.ChangeService;
import com.johnnyblabs.openspec.services.WorkflowProfileService;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Bulk Archive's enablement: the bulk-archive workflow accepts one or more changes ("1+ works"). */
@ExtendWith(MockitoExtension.class)
class OpenSpecBulkArchiveActionTest {

    @Mock Project project;
    @Mock AnActionEvent event;
    @Mock WorkflowProfileService profileService;
    @Mock ChangeService changeService;

    private final OpenSpecBulkArchiveAction action = new OpenSpecBulkArchiveAction();
    private final Presentation presentation = new Presentation("Bulk Archive...");

    @BeforeEach
    void setUp() {
        presentation.setEnabledAndVisible(true);
        lenient().when(event.getPresentation()).thenReturn(presentation);
        lenient().when(event.getProject()).thenReturn(project);
        lenient().when(project.getService(WorkflowProfileService.class)).thenReturn(profileService);
        lenient().when(project.getService(ChangeService.class)).thenReturn(changeService);
    }

    private boolean enabledWith(boolean workflowEnabled, int activeChanges) {
        try (MockedStatic<OpenSpecFileUtil> fileUtil = mockStatic(OpenSpecFileUtil.class)) {
            fileUtil.when(() -> OpenSpecFileUtil.isOpenSpecProject(project)).thenReturn(true);
            lenient().when(profileService.isWorkflowEnabled("bulk-archive")).thenReturn(workflowEnabled);
            lenient().when(changeService.hasActiveChanges()).thenReturn(activeChanges > 0);

            action.update(event);
            assertTrue(presentation.isVisible());
            verify(changeService, never()).getActiveChanges();
            return presentation.isEnabled();
        }
    }

    @Test
    void enabledWithOneActiveChange() {
        assertTrue(enabledWith(true, 1));
    }

    @Test
    void enabledWithTwoActiveChanges() {
        assertTrue(enabledWith(true, 2));
    }

    @Test
    void disabledWithNoActiveChange() {
        assertFalse(enabledWith(true, 0));
    }

    @Test
    void disabledWhenTheWorkflowIsOutsideTheProfile() {
        assertFalse(enabledWith(false, 1));
    }
}
