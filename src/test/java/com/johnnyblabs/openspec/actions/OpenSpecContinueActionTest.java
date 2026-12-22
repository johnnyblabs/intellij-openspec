package com.johnnyblabs.openspec.actions;

import com.johnnyblabs.openspec.ai.AiApiException;
import com.johnnyblabs.openspec.ai.DeliveryMode;
import com.johnnyblabs.openspec.ai.DirectApiService;
import com.johnnyblabs.openspec.services.WorkflowInvocation;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Continue's delivery routing. Direct API generates in the IDE; the clipboard and editor tab hand the continue workflow
 * to the user's AI tool, naming the change.
 */
class OpenSpecContinueActionTest {

    @Test
    void onlyDirectApiGeneratesInTheIde() {
        assertTrue(OpenSpecContinueAction.routesToDirectApi(DeliveryMode.DIRECT_API));
        assertFalse(OpenSpecContinueAction.routesToDirectApi(DeliveryMode.CLIPBOARD));
        assertFalse(OpenSpecContinueAction.routesToDirectApi(DeliveryMode.EDITOR_TAB));
    }

    @Test
    void continueHasItsOwnUpstreamSkill() {
        assertEquals("continue", WorkflowInvocation.CONTINUE);
        assertEquals("openspec-continue-change", WorkflowInvocation.CONTINUE_SKILL);
    }

    @Test
    void theHandoffIsTheToolsContinueInvocationForTheChange() {
        WorkflowInvocation.Found found = new WorkflowInvocation.Found(null, "/opsx:continue");
        assertEquals("/opsx:continue alpha", OpenSpecContinueAction.handoff(found, "alpha"));
    }

    @Test
    void directApiGeneratesOnlyWithAProviderAndKey() {
        DirectApiService unset = mock(DirectApiService.class);
        when(unset.isConfigured()).thenReturn(false);
        DirectApiService set = mock(DirectApiService.class);
        when(set.isConfigured()).thenReturn(true);

        assertFalse(OpenSpecContinueAction.canGenerate(null));
        assertFalse(OpenSpecContinueAction.canGenerate(unset), "a saved Direct API choice outlives its provider or key");
        assertTrue(OpenSpecContinueAction.canGenerate(set));
    }

    @Test
    void aProviderFailureKeepsItsSuggestion() {
        AiApiException rejected = new AiApiException("Invalid API key", 401, "Claude", "Check your API key");

        assertEquals("Failed to generate design: Invalid API key \u2014 Check your API key",
                OpenSpecContinueAction.failureMessage("design", rejected));
        assertEquals("Failed to generate design: disk full",
                OpenSpecContinueAction.failureMessage("design", new java.io.IOException("disk full")));
    }
}
