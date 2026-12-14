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
                "2.4.1/unverified")), recognized);
        return tests.stream();
    }
}
