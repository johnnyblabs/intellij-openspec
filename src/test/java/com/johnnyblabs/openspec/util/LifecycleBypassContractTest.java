package com.johnnyblabs.openspec.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link LifecycleBypass#select} on every captured {@code lifecycle actions --json} run: the notice each bypassing
 * flow (create, apply, archive) would give. Expectations are read from the capture's own JSON, never retyped, apart
 * from the per-family cases whose point is which flows they reach.
 */
@CliFixtureSuite
class LifecycleBypassContractTest {

    /** Every captured release from the one the replayed behaviour arrived in. */
    static final java.util.List<String> LIFECYCLE = com.johnnyblabs.openspec.util.FixtureVersions.atLeast(com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("lifecycle", java.util.List.of("2.3.0", "2.4.0", "2.4.1")), "2.3.0");

    private static final List<String> PREFIXES =
            List.of(LifecycleBypass.CREATE, LifecycleBypass.APPLY, LifecycleBypass.ARCHIVE);

    private static CliRunner.CliResult run(String version, String folder, String name) {
        String base = version + "/" + folder + "/" + name + "/lifecycle-actions";
        String stderr = Files.exists(FixtureVersions.CLI.resolve(base + ".stderr")) ? CliFixtures.text(base + ".stderr") : "";
        return new CliRunner.CliResult(Integer.parseInt(CliFixtures.text(base + ".exit").strip()),
                CliFixtures.text(base + ".json"), stderr);
    }

    private static LifecycleBypass.Notice notice(String version, String folder, String name, String prefix) {
        return LifecycleBypass.select(LifecycleActions.read(run(version, folder, name)), prefix);
    }

    private static List<String> cases(String version, String folder) throws IOException {
        try (Stream<Path> dirs = Files.list(FixtureVersions.CLI.resolve(version).resolve(folder))) {
            return dirs.filter(Files::isDirectory).map(d -> d.getFileName().toString()).sorted().toList();
        }
    }

    /** The (hook, action id) pairs the capture lists on hooks starting with {@code prefix}, in order. */
    private static List<String> capturedPairs(String version, String folder, String name, String prefix) {
        JsonObject report = JsonParser.parseString(
                CliFixtures.text(version + "/" + folder + "/" + name + "/lifecycle-actions.json")).getAsJsonObject();
        List<String> pairs = new ArrayList<>();
        for (JsonElement h : report.getAsJsonArray("hooks")) {
            String hook = h.getAsJsonObject().get("hook").getAsString();
            if (!hook.startsWith(prefix)) continue;
            JsonArray actions = h.getAsJsonObject().getAsJsonArray("actions");
            for (JsonElement a : actions) pairs.add(hook + " " + a.getAsJsonObject().get("id").getAsString());
        }
        return pairs;
    }

    private static List<String> pairs(LifecycleBypass.Notice notice) {
        if (!(notice instanceof LifecycleBypass.Skipped skipped)) return List.of();
        return skipped.entries().stream().map(e -> e.hook() + " " + e.action().id()).toList();
    }

    @Test
    void theCasesThisSuiteNamesAreCaptured() throws IOException {
        for (String v : LIFECYCLE) {
            List<String> project = cases(v, "lifecycle");
            assertTrue(project.size() >= 58, v + " project cases: " + project.size());
            assertTrue(project.containsAll(List.of("ok", "markup-instructions", "unconfigured", "empty-block", "null-block",
                    "actions-without-triggers", "create-only", "archive-only", "apply-completed-only", "custom-only",
                    "bad-mode", "bad-custom-hook", "many-problems")), project.toString());
            assertTrue(cases(v, "lifecycle-store").contains("unknown-store"));
        }
    }

    @Test
    void everyListedRunNamesExactlyTheCapturedActionsOnTheBypassedHooks() throws IOException {
        for (String v : LIFECYCLE) {
            int skipped = 0;
            for (String folder : List.of("lifecycle", "lifecycle-store")) {
                for (String name : cases(v, folder)) {
                    if (!(LifecycleActions.read(run(v, folder, name)) instanceof LifecycleActions.Listed)) continue;
                    for (String prefix : PREFIXES) {
                        List<String> expected = capturedPairs(v, folder, name, prefix);
                        LifecycleBypass.Notice notice = notice(v, folder, name, prefix);
                        assertEquals(expected, pairs(notice), v + " " + folder + "/" + name + " " + prefix);
                        if (expected.isEmpty()) assertInstanceOf(LifecycleBypass.None.class, notice, name + " " + prefix);
                        else skipped++;
                    }
                }
            }
            assertTrue(skipped >= 8, "notices with actions: " + skipped);
        }
    }

    @Test
    void eachHookFamilyReachesOnlyItsOwnFlow() {
        for (String v : LIFECYCLE) {
            assertEquals(List.of("Check overlap", "b"), titles(v, "create-only", LifecycleBypass.CREATE));
            assertInstanceOf(LifecycleBypass.None.class, notice(v, "lifecycle", "create-only", LifecycleBypass.ARCHIVE));
            assertInstanceOf(LifecycleBypass.None.class, notice(v, "lifecycle", "create-only", LifecycleBypass.APPLY));

            assertEquals(List.of("Validate strictly", "Draft release notes"), titles(v, "archive-only", LifecycleBypass.ARCHIVE));
            assertInstanceOf(LifecycleBypass.None.class, notice(v, "lifecycle", "archive-only", LifecycleBypass.CREATE));

            assertEquals(List.of("Run the PR review"), titles(v, "apply-completed-only", LifecycleBypass.APPLY));
            assertInstanceOf(LifecycleBypass.None.class,
                    notice(v, "lifecycle", "apply-completed-only", LifecycleBypass.ARCHIVE));

            // Apply-only actions elsewhere don't make the create or archive flows ask.
            assertInstanceOf(LifecycleBypass.Skipped.class, notice(v, "lifecycle", "markup-instructions", LifecycleBypass.APPLY));
            assertInstanceOf(LifecycleBypass.None.class, notice(v, "lifecycle", "markup-instructions", LifecycleBypass.CREATE));
            assertInstanceOf(LifecycleBypass.None.class, notice(v, "lifecycle", "markup-instructions", LifecycleBypass.ARCHIVE));
        }
    }

    @Test
    void customHooksAndEmptyBlocksGiveNoNotice() {
        for (String v : LIFECYCLE) {
            for (String name : List.of("custom-only", "unconfigured", "empty-block", "null-block", "actions-without-triggers")) {
                for (String prefix : PREFIXES) {
                    assertInstanceOf(LifecycleBypass.None.class, notice(v, "lifecycle", name, prefix), name + " " + prefix);
                }
            }
        }
    }

    @Test
    void anInvalidConfigIsReportedToEveryFlow() {
        for (String v : LIFECYCLE) {
            for (String name : List.of("bad-mode", "bad-custom-hook", "many-problems")) {
                JsonObject envelope = JsonParser.parseString(
                        CliFixtures.text(v + "/lifecycle/" + name + "/lifecycle-actions.json")).getAsJsonObject();
                JsonArray status = envelope.getAsJsonArray("status");
                for (String prefix : PREFIXES) {
                    LifecycleBypass.InvalidConfig invalid = assertInstanceOf(LifecycleBypass.InvalidConfig.class,
                            notice(v, "lifecycle", name, prefix), name + " " + prefix);
                    assertEquals(status.size(), invalid.messages().size(), name);
                    assertEquals(status.get(0).getAsJsonObject().get("message").getAsString(), invalid.messages().getFirst());
                    assertEquals(status.get(0).getAsJsonObject().get("fix").getAsString(), invalid.fix());
                }
            }
        }
    }

    @Test
    void anAnswerThatCantBeReadGivesNoNotice() throws IOException {
        for (String v : LIFECYCLE) {
            for (String prefix : PREFIXES) {
                assertInstanceOf(LifecycleBypass.None.class, notice(v, "lifecycle-store", "unknown-store", prefix));
                assertInstanceOf(LifecycleBypass.None.class, LifecycleBypass.select(null, prefix));
                for (String name : cases("2.2.0", "lifecycle")) {
                    assertInstanceOf(LifecycleBypass.None.class, notice("2.2.0", "lifecycle", name, prefix), "2.2.0 " + name);
                }
            }
        }
    }

    private static List<String> titles(String version, String name, String prefix) {
        return assertInstanceOf(LifecycleBypass.Skipped.class, notice(version, "lifecycle", name, prefix)).titles();
    }
}
