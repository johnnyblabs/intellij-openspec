package com.johnnyblabs.openspec.scaffolding;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Initialising with the CLI passes the detected tools, or {@code none}, so {@code init} never prompts, and gives the
 * project scope through the environment only, so CLI 2.4.1 records nothing in the config (init-records/env-project).
 */
class ScaffoldingInitArgsTest {

    @Test
    void theDetectedToolsArePassedAsOneCommaList() {
        assertEquals(List.of("init", "--tools", "claude,cursor"),
                ScaffoldingService.initArgs(List.of("claude", "cursor")).requested());
        assertEquals(java.util.Map.of("OPENSPEC_SKILLS_SCOPE", "project"),
                ScaffoldingService.initArgs(List.of("claude", "cursor")).env());
    }

    @Test
    void noDetectedToolsPassesNone() {
        assertEquals(List.of("init", "--tools", "none"), ScaffoldingService.initArgs(List.of()).requested());
        assertEquals(java.util.Map.of("OPENSPEC_SKILLS_SCOPE", "project"), ScaffoldingService.initArgs(List.of()).env());
    }
}
