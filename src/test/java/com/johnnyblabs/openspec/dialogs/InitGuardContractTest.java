package com.johnnyblabs.openspec.dialogs;

import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.util.UpdateGuardCases;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Manage AI Tools recognizes the global-skill guard in a failed {@code init} or {@code update}: exactly the captured
 * runs that stopped at it ({@code fixtures/cli/<v>/update-guard/}), never another failure or a success.
 */
@CliFixtureSuite
class InitGuardContractTest {

    @TestFactory
    Stream<DynamicTest> theGuardIsRecognizedExactlyWhereTheCliStoppedAtIt() {
        List<DynamicTest> tests = new ArrayList<>();
        Set<String> recognized = new TreeSet<>();
        for (String v : FixtureVersions.versionsWith("update-guard", Set.of("2.4.0", "2.4.1"))) {
            for (String c : UpdateGuardCases.NAMES) {
                CliRunner.CliResult run = UpdateGuardCases.run(v, c);
                boolean guard = ManageAiToolsDialog.isGlobalSkillGuard(run.stderr());
                if (guard) recognized.add(v + "/" + c);
                tests.add(DynamicTest.dynamicTest(v + "/" + c, () -> assertEquals(
                        !run.isSuccess() && !UpdateGuardCases.globalChanged(v, c), guard,
                        "recognized iff the run stopped at the guard")));
            }
        }
        assertEquals(new TreeSet<>(List.of("2.4.1/added-file", "2.4.1/edited", "2.4.1/init-machine",
                "2.4.1/init-machine-eve", "2.4.1/init-terminal-global", "2.4.1/init-terminal-global-eve",
                "2.4.1/unverified")), recognized);
        return tests.stream();
    }

    /**
     * The guard's terminal hand-off aims where the plugin's failed run aimed: the captured case that ran the hand-off's
     * command ends as the plugin's {@code init --tools claude} does in the same project, with or without a detected tool
     * that has no machine-wide skills (Eve). In a terminal it asks about the edited skill. A bare {@code init} with Eve
     * detected doesn't: it succeeds without touching the machine's skills, and in a terminal opens the tool picker.
     */
    @org.junit.jupiter.api.Test
    void theTerminalHandOffGoesWhereThePluginsRunWent() {
        List<String> handOff = new ArrayList<>(List.of(com.johnnyblabs.openspec.util.CliCommands.initInTerminal()));
        handOff.add(".");
        List<String> versions = FixtureVersions.versionsWith("update-guard", Set.of("2.4.0", "2.4.1"));
        for (String v : versions) {
            List<String> ran = UpdateGuardCases.NAMES.stream().filter(c -> UpdateGuardCases.args(v, c).equals(handOff)).toList();
            assertEquals(List.of("init-terminal-global", "init-terminal-global-eve"), ran, v + ": the cases that ran " + handOff);
            assertEquals(List.of("init", "--tools", "claude", "."), UpdateGuardCases.args(v, "init-machine-eve"), v);
            assertEquals(List.of("init", "."), UpdateGuardCases.args(v, "init-terminal-eve"), v);
            for (String[] pair : new String[][]{{"init-machine", "init-terminal-global"}, {"init-machine-eve", "init-terminal-global-eve"}}) {
                assertEquals(outcome(v, pair[0]), outcome(v, pair[1]), v + ": " + pair[1] + " ends as " + pair[0]);
            }
            assertEquals(java.util.Map.of("exit", 0, "global", false), outcome(v, "init-terminal-eve"),
                    v + ": a bare init with Eve detected succeeds without touching the machine's skills");
            if (v.equals("2.4.1")) {
                org.junit.jupiter.api.Assertions.assertTrue(ManageAiToolsDialog.isGlobalSkillGuard(
                        UpdateGuardCases.run(v, "init-machine-eve").stderr()), "capture precondition: the plugin's run stopped at the guard");
                String asks = UpdateGuardCases.terminalScreen(v, "init-terminal-global-eve");
                org.junit.jupiter.api.Assertions.assertTrue(asks.contains("openspec-propose/SKILL.md")
                        && asks.strip().endsWith("? Discard these changes and update the global skills? (y/N)"), asks);
                String picker = UpdateGuardCases.terminalScreen(v, "init-terminal-eve");
                org.junit.jupiter.api.Assertions.assertTrue(picker.contains("? Select tools to set up")
                        && !picker.contains("SKILL.md"), picker);
            }
        }
    }

    private static java.util.Map<String, Object> outcome(String v, String c) {
        CliRunner.CliResult run = UpdateGuardCases.run(v, c);
        return java.util.Map.of("exit", run.exitCode(), "global", UpdateGuardCases.globalChanged(v, c));
    }
}
