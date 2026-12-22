package com.johnnyblabs.openspec.actions;

import com.intellij.notification.Notification;
import com.intellij.notification.NotificationType;
import com.intellij.notification.Notifications;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.ServiceContainerUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.johnnyblabs.openspec.ai.AiApiException;
import com.johnnyblabs.openspec.ai.DirectApiService;
import com.johnnyblabs.openspec.model.ArtifactInfo;
import com.johnnyblabs.openspec.model.ArtifactInstruction;
import com.johnnyblabs.openspec.model.ArtifactStatus;
import com.johnnyblabs.openspec.services.ArtifactOrchestrationService;
import org.jetbrains.annotations.NotNull;
import org.mockito.ArgumentMatchers;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.mockito.Mockito.*;

/**
 * Continue with Direct API, run as a task: without a provider or key it says how to set one up and sends nothing; a
 * provider's failure keeps the error's suggestion.
 */
public class ContinueDirectApiTaskTest extends BasePlatformTestCase {

    private final List<Notification> raised = new CopyOnWriteArrayList<>();
    private DirectApiService api;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(Notifications.TOPIC, new Notifications() {
            @Override
            public void notify(@NotNull Notification notification) {
                raised.add(notification);
            }
        });
        ArtifactOrchestrationService orchestration = mock(ArtifactOrchestrationService.class);
        when(orchestration.getNextReadyArtifact("alpha"))
                .thenReturn(new ArtifactInfo("design", "design.md", ArtifactStatus.READY, List.of()));
        ServiceContainerUtil.replaceService(getProject(), ArtifactOrchestrationService.class, orchestration,
                getTestRootDisposable());
        api = mock(DirectApiService.class);
        ServiceContainerUtil.replaceService(getProject(), DirectApiService.class, api, getTestRootDisposable());
    }

    private Notification awaitNotification() {
        long deadline = System.currentTimeMillis() + 10_000;
        while (raised.isEmpty() && System.currentTimeMillis() < deadline) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
        }
        assertEquals(raised.toString(), 1, raised.size());
        return raised.get(0);
    }

    public void testWithoutAProviderOrKeyItSaysWhereToSetThemAndSendsNothing() throws Exception {
        when(api.isConfigured()).thenReturn(false);

        OpenSpecContinueAction.generateNextArtifact(getProject(), "alpha");
        Notification notice = awaitNotification();

        assertEquals(OpenSpecFfAction.NEEDS_PROVIDER, notice.getContent());
        assertEquals(NotificationType.WARNING, notice.getType());
        List<String> actions = notice.getActions().stream().map(AnAction::getTemplateText).toList();
        assertEquals(List.of("Open Settings"), actions);
        verify(api, never()).generate(ArgumentMatchers.<ArtifactInstruction>any());
    }

    public void testAProviderFailureKeepsTheErrorsSuggestion() throws Exception {
        when(api.isConfigured()).thenReturn(true);
        when(api.generate(ArgumentMatchers.<ArtifactInstruction>any()))
                .thenThrow(new AiApiException("invalid x-api-key", 401, "Claude", "Check your API key (OpenSpec \u2192 Settings\u2026)"));

        OpenSpecContinueAction.generateNextArtifact(getProject(), "alpha");
        Notification notice = awaitNotification();

        assertEquals("Failed to generate design: invalid x-api-key \u2014 Check your API key (OpenSpec \u2192 Settings\u2026)",
                notice.getContent());
        assertEquals(NotificationType.ERROR, notice.getType());
    }
}
