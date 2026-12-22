package com.johnnyblabs.openspec.actions;

import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.Presentation;
import com.intellij.openapi.project.Project;
import com.johnnyblabs.openspec.ai.DirectApiService;
import com.johnnyblabs.openspec.services.WorkflowProfileService;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OpenSpecFfActionTest {

    @Mock Project project;
    @Mock AnActionEvent event;
    @Mock DirectApiService apiService;
    @Mock WorkflowProfileService profileService;
    @Mock com.johnnyblabs.openspec.services.DeliveryMethodResolver resolver;

    private OpenSpecFfAction action;
    private Presentation presentation;

    @BeforeEach
    void setUp() {
        action = new OpenSpecFfAction();
        presentation = new Presentation();
        presentation.setEnabled(true);
        presentation.setVisible(true);
        lenient().when(event.getPresentation()).thenReturn(presentation);
        lenient().when(event.getProject()).thenReturn(project);
        // These cases are Direct API delivery, where Fast-Forward's run needs a provider. A handoff needs none
        // (FastForwardActionTest).
        lenient().when(project.getService(com.johnnyblabs.openspec.services.DeliveryMethodResolver.class)).thenReturn(resolver);
        lenient().when(resolver.resolve()).thenReturn(new com.johnnyblabs.openspec.services.DeliveryMethodResolver.ResolvedMethod(
                com.johnnyblabs.openspec.ai.DeliveryMode.DIRECT_API, "Direct API"));
    }

    @Nested
    class UpdateEnablement {

        @Test
        void disabled_whenDirectApiNotConfigured() {
            try (MockedStatic<OpenSpecFileUtil> fileUtil = mockStatic(OpenSpecFileUtil.class)) {
                fileUtil.when(() -> OpenSpecFileUtil.isOpenSpecProject(project)).thenReturn(true);
                when(project.getService(WorkflowProfileService.class)).thenReturn(profileService);
                when(profileService.isWorkflowEnabled("ff")).thenReturn(true);
                when(project.getService(DirectApiService.class)).thenReturn(apiService);
                when(apiService.isConfigured()).thenReturn(false);

                action.update(event);

                assertTrue(presentation.isVisible());
                assertFalse(presentation.isEnabled());
                assertEquals("Needs a Direct API provider and API key: set them in OpenSpec \u2192 Settings\u2026",
                        presentation.getDescription());
            }
        }

        @Test
        void theReasonClearsOnceAProviderIsSet() {
            try (MockedStatic<OpenSpecFileUtil> fileUtil = mockStatic(OpenSpecFileUtil.class)) {
                fileUtil.when(() -> OpenSpecFileUtil.isOpenSpecProject(project)).thenReturn(true);
                when(project.getService(WorkflowProfileService.class)).thenReturn(profileService);
                when(profileService.isWorkflowEnabled("ff")).thenReturn(true);
                when(project.getService(DirectApiService.class)).thenReturn(apiService);
                when(apiService.isConfigured()).thenReturn(false);
                action.update(event);
                assertFalse(presentation.isEnabled());

                when(apiService.isConfigured()).thenReturn(true);
                action.update(event); // the same presentation, as the toolbar keeps it

                assertTrue(presentation.isEnabled());
                assertEquals(action.getTemplatePresentation().getDescription(), presentation.getDescription());
                assertNotEquals("Needs a Direct API provider and API key: set them in OpenSpec \u2192 Settings\u2026",
                        presentation.getDescription());
            }
        }

        @Test
        void disabled_whenDirectApiServiceIsNull() {
            try (MockedStatic<OpenSpecFileUtil> fileUtil = mockStatic(OpenSpecFileUtil.class)) {
                fileUtil.when(() -> OpenSpecFileUtil.isOpenSpecProject(project)).thenReturn(true);
                when(project.getService(WorkflowProfileService.class)).thenReturn(profileService);
                when(profileService.isWorkflowEnabled("ff")).thenReturn(true);
                when(project.getService(DirectApiService.class)).thenReturn(null);

                action.update(event);

                assertTrue(presentation.isVisible());
                assertFalse(presentation.isEnabled());
            }
        }

        @Test
        void enabled_whenDirectApiConfigured() {
            try (MockedStatic<OpenSpecFileUtil> fileUtil = mockStatic(OpenSpecFileUtil.class)) {
                fileUtil.when(() -> OpenSpecFileUtil.isOpenSpecProject(project)).thenReturn(true);
                when(project.getService(WorkflowProfileService.class)).thenReturn(profileService);
                when(profileService.isWorkflowEnabled("ff")).thenReturn(true);
                when(project.getService(DirectApiService.class)).thenReturn(apiService);
                when(apiService.isConfigured()).thenReturn(true);

                action.update(event);

                assertTrue(presentation.isVisible());
                assertTrue(presentation.isEnabled());
            }
        }

        @Test
        void disabled_whenProfileDisablesFF() {
            try (MockedStatic<OpenSpecFileUtil> fileUtil = mockStatic(OpenSpecFileUtil.class)) {
                fileUtil.when(() -> OpenSpecFileUtil.isOpenSpecProject(project)).thenReturn(true);
                when(project.getService(WorkflowProfileService.class)).thenReturn(profileService);
                when(profileService.isWorkflowEnabled("ff")).thenReturn(false);

                action.update(event);

                assertTrue(presentation.isVisible());
                assertFalse(presentation.isEnabled());
            }
        }
    }
}