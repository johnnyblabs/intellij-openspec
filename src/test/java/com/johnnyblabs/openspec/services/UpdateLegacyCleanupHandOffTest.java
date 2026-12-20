package com.johnnyblabs.openspec.services;

import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.johnnyblabs.openspec.dialogs.LegacyCleanupDialog;
import com.johnnyblabs.openspec.util.TerminalHandOffTestSupport;

import java.util.List;

/** The legacy cleanup's Run in Terminal runs the CLI the plugin runs, not whatever `openspec` the shell finds. */
public class UpdateLegacyCleanupHandOffTest extends BasePlatformTestCase {

    public void testRunInTerminalRunsTheConfiguredCli() {
        List<String> lines = TerminalHandOffTestSupport.handOffs(getProject(), getTestRootDisposable(),
                TerminalHandOffTestSupport.CONFIGURED, true);

        getProject().getService(UpdateLegacyCleanupService.class).onOutcome(LegacyCleanupDialog.Outcome.RUN_IN_TERMINAL,
                List.of(".claude/commands/openspec/proposal.md"), () -> {
                    throw new AssertionError("Run in Terminal removes nothing");
                });

        assertEquals(List.of(TerminalHandOffTestSupport.CONFIGURED_UPDATE), lines);
        assertEquals(List.of("openspec update"), TerminalHandOffTestSupport.tabs());
    }
}
