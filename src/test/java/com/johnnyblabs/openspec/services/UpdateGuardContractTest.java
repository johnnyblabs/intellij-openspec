package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.util.UpdateGuardCases;
import com.johnnyblabs.openspec.util.UpdatePlanParser;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The update preview's global-skill guard against what the real runs did ({@code fixtures/cli/<v>/update-guard/},
 * {@code scripts/capture-update-guard.py}): each case's plan, then the real non-interactive command in the same project
 * and HOME. The oracle is the CLI's own outcome, never a hand-written expectation of it.
 */
@CliFixtureSuite
class UpdateGuardContractTest {

    /** Releases with a captured update-guard family; each must be present. */
    static final Set<String> RELEASES = Set.of("2.4.0", "2.4.1");

    private static List<String> releases() {
        return FixtureVersions.versionsWith("update-guard", RELEASES);
    }

    private static UpdatePreviewModel model(String v, String c) {
        UpdatePlanParser.Plan plan = assertInstanceOf(UpdatePlanParser.Plan.class,
                UpdatePlanParser.parse(UpdateGuardCases.plan(v, c)), v + "/" + c + " parses as a plan");
        return UpdatePreviewModel.of(plan, null, v, List.of(), UpdateGuardCases.isForced(c));
    }

    @Test
    void everyReleaseHoldsEveryCase() {
        for (String v : releases()) {
            for (String c : UpdateGuardCases.NAMES) {
                assertNotNull(UpdateGuardCases.run(v, c), v + "/" + c);
            }
        }
    }

    /**
     * Apply is refused exactly when the real update would exit non-zero and leave the machine's skills unchanged: the
     * guard. Every other plan's update succeeds.
     */
    @TestFactory
    Stream<DynamicTest> applyIsRefusedExactlyWhenTheRealUpdateRefuses() {
        List<DynamicTest> tests = new ArrayList<>();
        Set<String> guarded = new TreeSet<>();
        for (String v : releases()) {
            for (String c : UpdateGuardCases.NAMES) {
                if (UpdateGuardCases.isInit(c) || UpdateGuardCases.isForced(c)) continue;
                UpdatePreviewModel m = model(v, c);
                if (m.guarded()) guarded.add(v + "/" + c);
                tests.add(DynamicTest.dynamicTest(v + "/" + c, () -> {
                    CliRunner.CliResult run = UpdateGuardCases.run(v, c);
                    boolean refused = !run.isSuccess() && !UpdateGuardCases.globalChanged(v, c);
                    assertEquals(refused, m.guarded(), "guarded iff the real update refused (exit "
                            + run.exitCode() + ")");
                    assertEquals(!refused, m.canApply(true, false), "Apply offered iff the update would run");
                    assertEquals(refused, m.offersTerminal() && m.guarded());
                }));
            }
        }
        // Exact: the release that guards, and the cases it guards.
        assertEquals(new TreeSet<>(List.of("2.4.1/added-file", "2.4.1/edited", "2.4.1/unverified")), guarded);
        return tests.stream();
    }

    /** What the preview says Apply does with the machine-wide skills matches whether the real update changed them. */
    @TestFactory
    Stream<DynamicTest> theWordingMatchesWhatTheRealUpdateDid() {
        List<DynamicTest> tests = new ArrayList<>();
        for (String v : releases()) {
            for (String c : UpdateGuardCases.NAMES) {
                if (UpdateGuardCases.isInit(c) || UpdateGuardCases.isForced(c)) continue;
                UpdatePreviewModel m = model(v, c);
                if (m.global() == null || m.guarded()) continue;
                tests.add(DynamicTest.dynamicTest(v + "/" + c, () -> {
                    boolean writes = UpdatePreviewModel.GLOBAL_APPLY_WRITES.equals(m.global().wording());
                    assertEquals(UpdateGuardCases.globalChanged(v, c), writes,
                            "\"" + m.global().wording() + "\" against the real run");
                }));
            }
        }
        assertEquals(3, tests.size(), "sanity: definite-clean, possible-clean and switch-edited on 2.4.1");
        return tests.stream();
    }

    /** The forced plan names the files whose changes the real {@code update --force} then discarded. */
    @Test
    void theForcedPlanNamesWhatTheForcedUpdateDiscards() {
        UpdatePreviewModel forced = model("2.4.1", "edited-force");
        assertTrue(forced.forced());
        assertEquals(List.of("~/.agents/skills/openspec-propose/SKILL.md"),
                forced.lostEdits().stream().map(UpdatePlanParser.GlobalChange::path).toList());
        assertTrue(UpdateGuardCases.run("2.4.1", "edited-force").isSuccess());
        assertTrue(UpdateGuardCases.globalChanged("2.4.1", "edited-force"), "the edit was discarded");
        assertFalse(forced.canApply(false, false), "not without the confirmation");
        assertTrue(forced.canApply(false, true));
        assertTrue(forced.cancelIsDefault());
    }

    /** 2.4.0 has no globalSkills: nothing is guarded, and its update overwrites the edit (the CLI's own behaviour). */
    @Test
    void before241NothingIsGuarded() {
        for (String c : UpdateGuardCases.NAMES) {
            assertNull(model("2.4.0", c).global(), c);
        }
        assertTrue(UpdateGuardCases.run("2.4.0", "edited").isSuccess());
        assertTrue(UpdateGuardCases.globalChanged("2.4.0", "edited"));
    }
}
