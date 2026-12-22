package com.johnnyblabs.openspec.actions;

import com.intellij.notification.Notification;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.actionSystem.ActionManager;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.actionSystem.Presentation;
import com.intellij.openapi.actionSystem.ex.TooltipDescriptionProvider;
import com.intellij.openapi.actionSystem.impl.SimpleDataContext;
import com.intellij.openapi.project.Project;
import com.intellij.testFramework.ServiceContainerUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.johnnyblabs.openspec.services.WorkflowProfileService;
import com.johnnyblabs.openspec.util.OpenSpecNotifier;

import java.util.ArrayList;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A workflow action the profile disables stays disabled and says how to enable it, naming the Settings action;
 * on the toolbar that reason is the button's tooltip, and it goes away once the action is enabled again.
 */
public class ProfileGatedPresentationTest extends BasePlatformTestCase {

    private WorkflowProfileService profile;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.addFileToProject("openspec/config.yaml", "schema: spec-driven\n");
        profile = mock(WorkflowProfileService.class);
        ServiceContainerUtil.replaceService(getProject(), WorkflowProfileService.class, profile, getTestRootDisposable());
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            OpenSpecOpenSettingsAction.setOpenerForTest(null);
        } catch (Throwable e) {
            addSuppressedException(e);
        } finally {
            super.tearDown();
        }
    }

    private void onProfile(String name, boolean workflowEnabled) {
        when(profile.getActiveProfileName()).thenReturn(name);
        when(profile.isWorkflowEnabled(anyString())).thenReturn(workflowEnabled);
    }

    private static AnAction action(String id) {
        return ActionManager.getInstance().getAction(id);
    }

    /**
     * An event over a presentation the test keeps, so two updates can be compared on one presentation. On 2024.2,
     * {@code TestActionEvent} has no overload that takes a presentation, hence {@code createFromDataContext}.
     */
    private AnActionEvent event(AnAction action, Presentation presentation) {
        return AnActionEvent.createFromDataContext("OpenSpecToolWindow", presentation,
                SimpleDataContext.getSimpleContext(CommonDataKeys.PROJECT, getProject()));
    }

    private Presentation updated(String id) {
        AnAction action = action(id);
        Presentation presentation = action.getTemplatePresentation().clone();
        action.update(event(action, presentation));
        return presentation;
    }

    public void testOnTheCoreProfileVerifyStaysDisabledAndSaysHowToEnableIt() {
        onProfile("core", false);
        Presentation p = updated("OpenSpec.Verify");

        assertTrue(p.isVisible());
        assertFalse(p.isEnabled());
        assertTrue(p.getText(), p.getText().endsWith(OpenSpecBaseAction.CUSTOM_PROFILE_SUFFIX));
        assertEquals(OpenSpecBaseAction.disabledDescription(false) + " " + OpenSpecVerifyAction.PANEL_STILL_RUNS,
                p.getDescription());
    }

    public void testOnTheCustomProfileVerifySaysToAddItWithCustomizeWorkflows() {
        onProfile("custom", false);
        Presentation p = updated("OpenSpec.Verify");

        assertFalse(p.isEnabled());
        assertFalse(p.getText(), p.getText().endsWith(OpenSpecBaseAction.CUSTOM_PROFILE_SUFFIX));
        assertEquals(OpenSpecBaseAction.disabledDescription(true) + " " + OpenSpecVerifyAction.PANEL_STILL_RUNS,
                p.getDescription());
    }

    public void testOnlyVerifyAddsThePanelNote() {
        onProfile("core", false);
        Presentation p = updated("OpenSpec.Ff");

        assertFalse(p.isEnabled());
        assertEquals(OpenSpecBaseAction.disabledDescription(false), p.getDescription());
    }

    public void testTheReasonGoesOnceTheWorkflowIsEnabled() {
        AnAction verify = action("OpenSpec.Verify");
        Presentation p = verify.getTemplatePresentation().clone();
        onProfile("core", false);
        verify.update(event(verify, p));
        onProfile("core", true);
        verify.update(event(verify, p));

        assertTrue(p.isEnabled());
        assertEquals(verify.getTemplatePresentation().getDescription(), p.getDescription());
    }

    public void testTheReasonNamesTheSettingsActionByItsText() {
        String settings = "OpenSpec \u2192 " + action("OpenSpec.Settings").getTemplatePresentation().getText();
        assertTrue(OpenSpecBaseAction.disabledDescription(false).contains(settings));
        assertTrue(OpenSpecBaseAction.disabledDescription(true).contains(settings));
    }

    public void testGatedToolbarActionsShowTheirReasonAsATooltip() {
        assertTrue(action("OpenSpec.Verify") instanceof TooltipDescriptionProvider);
        assertTrue(action("OpenSpec.Ff") instanceof TooltipDescriptionProvider);
        assertTrue(action("OpenSpec.BulkArchive") instanceof TooltipDescriptionProvider);
    }

    public void testTheNoticesOpenSettingsUsesTheSettingsActionsOpener() {
        List<Project> opened = new ArrayList<>();
        OpenSpecOpenSettingsAction.setOpenerForTest(opened::add);
        Notification notification = new Notification("OpenSpec.Workflow", "t", "c", NotificationType.WARNING);
        com.intellij.notification.NotificationAction open = OpenSpecNotifier.openSettingsAction();

        open.actionPerformed(event(open, open.getTemplatePresentation().clone()), notification);

        assertEquals(List.of(getProject()), opened);
        assertTrue(notification.isExpired());
    }
}
