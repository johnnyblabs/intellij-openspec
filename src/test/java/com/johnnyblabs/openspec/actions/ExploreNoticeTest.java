package com.johnnyblabs.openspec.actions;

import com.johnnyblabs.openspec.services.AiToolRegistry;
import com.johnnyblabs.openspec.services.ExplorePromptService.Instructions;
import com.johnnyblabs.openspec.services.ExplorePromptService.Prompt;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Explore's notices name what was copied: quoted; escaped for a notification; plain for the panel, which escapes itself. */
class ExploreNoticeTest {

    private static Prompt handedOff(String handoff) {
        Instructions instructions = new Instructions("text", ".claude/commands/opsx/explore.md",
                AiToolRegistry.byId("claude"), true, false);
        return new Prompt(handoff, instructions, handoff);
    }

    @Test
    void theCopiedNotificationQuotesAndEscapes() {
        assertTrue(ExploreContextAction.copiedNote(handedOff("/opsx:explore a <b> & c"))
                .startsWith("Copied “/opsx:explore a &lt;b&gt; &amp; c” for Claude Code."));
    }

    @Test
    void theNoProviderNotificationEscapesAndThePanelVersionDoesNot() {
        Prompt prompt = handedOff("/opsx:explore a <b>");
        assertTrue(ExploreContextAction.noProviderNote(prompt).contains("Copied: “/opsx:explore a &lt;b&gt;”"));
        assertTrue(ExploreContextAction.noProviderNote(prompt, false).contains("Copied: “/opsx:explore a <b>”"),
                "the panel escapes its own text; escaping here would show &lt; to the user");
    }

    @Test
    void theNoProviderNoticeNamesTheSettingsAction() {
        assertEquals("No Direct API provider is configured, so the prompt was copied to the clipboard. Paste it into "
                + "your AI tool, or set a provider and API key in OpenSpec \u2192 Settings\u2026 to send it from the IDE.",
                ExploreContextAction.NO_PROVIDER_NOTICE);
    }
}
