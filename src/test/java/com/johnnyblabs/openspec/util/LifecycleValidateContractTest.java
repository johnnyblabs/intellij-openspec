package com.johnnyblabs.openspec.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.validation.ValidationIssue;
import com.johnnyblabs.openspec.validation.ValidationResult;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * What the plugin's validate-output parser makes of the lifecycle captures of CLI 2.3.0 and later ({@code fixtures/cli/<v>/lifecycle/},
 * with 2.2.0 as the baseline): {@code validate --all} adds a {@code config} item with id {@code lifecycle} when the
 * config holds a {@code lifecycle:} block. Until the plugin gives that item a surface of its own, it reaches the user as
 * an ordinary issue at {@code config/lifecycle}; this pins that, and the config parse 2.3.0 relaxed.
 */
@CliFixtureSuite
class LifecycleValidateContractTest {

    /** Every captured release from the one the replayed behaviour arrived in. */
    static final java.util.List<String> LIFECYCLE = com.johnnyblabs.openspec.util.FixtureVersions.atLeast(com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("lifecycle", java.util.List.of("2.3.0", "2.4.0", "2.4.1")), "2.3.0");


    /** Every captured case: an exact guard, so a lost case can't shrink the replay. */
    private static final Set<String> CASES = Set.of("unconfigured", "ok", "empty-block", "actions-without-triggers",
            "unknown-key", "unknown-hook", "bad-custom-hook", "missing-action", "bad-mode", "policy-key",
            "empty-instructions", "bad-action-id", "duplicate-action-id", "duplicate-trigger", "duplicate-lifecycle-key",
            "not-a-mapping", "many-problems", "unresolved-alias", "duplicate-key-outside-block", "syntax-error-in-block",
            "duplicate-key-in-block",
            // One hook family each (LifecycleBypassContractTest reads which flows they reach).
            "create-only", "archive-only", "apply-completed-only", "custom-only",
            // The edge shapes of 2.3.0's config parse (LifecycleBlockConfigParseContractTest replays their parse).
            "alias-in-block-to-anchor-outside", "anchor-in-block-alias-outside", "merge-key-from-block",
            "alias-outside-block", "nested-lifecycle-key", "quoted-key", "tagged-key", "explicit-key",
            "complex-key-before-block", "unknown-tag-in-block", "two-blocks-one-broken", "tab-indent-in-block",
            "multiple-documents", "multiple-documents-clean", "value-named-lifecycle", "anchored-key-used-outside",
            "alias-key", "null-block", "doc-end", "alias-bomb-in-block", "local-tag-outside", "int-tag-outside",
            "merge-scalar-outside", "bom", "sequence-root", "flow-root", "anchored-root", "lifecycle-first",
            "alias-block-first", "alias-bomb-outside", "complex-key-holding-lifecycle", "complex-key-valued-lifecycle",
            "markup-instructions");
    /**
     * The configs that validate clean on 2.3.0: a valid block, a null one, or none. Every other case except the
     * unparseable and newly refused ones fails only through the config item.
     */
    private static final Set<String> VALID = Set.of("unconfigured", "ok", "empty-block", "actions-without-triggers",
            "null-block", "local-tag-outside", "int-tag-outside", "merge-scalar-outside", "markup-instructions",
            "create-only", "archive-only", "apply-completed-only", "custom-only");
    /** Still a broken config on 2.3.0, as on 2.2.0: the YAML errors 2.3.0 doesn't confine to the block. */
    private static final Set<String> UNPARSEABLE = Set.of("duplicate-key-outside-block", "syntax-error-in-block",
            "alias-outside-block", "nested-lifecycle-key", "tab-indent-in-block", "multiple-documents",
            "multiple-documents-clean", "alias-key", "sequence-root", "alias-bomb-outside", "complex-key-holding-lifecycle");
    /** Configs 2.2.0 parses and 2.3.0 refuses: an alias outside the block whose anchor is inside it. */
    private static final Set<String> NEWLY_REFUSED = Set.of("anchor-in-block-alias-outside", "merge-key-from-block",
            "anchored-key-used-outside");
    /** The errors 2.3.0 confines to the block, which make the whole file unparseable on 2.2.0. */
    private static final Set<String> RELAXED = Set.of("unresolved-alias", "duplicate-lifecycle-key", "duplicate-key-in-block",
            "duplicate-action-id", "quoted-key", "tagged-key", "explicit-key", "complex-key-before-block",
            "two-blocks-one-broken", "value-named-lifecycle", "doc-end", "alias-bomb-in-block", "bom", "flow-root",
            "anchored-root", "lifecycle-first", "alias-block-first", "complex-key-valued-lifecycle");

    private static CliRunner.CliResult run(String version, String name, String command) {
        String base = version + "/lifecycle/" + name + "/" + command;
        return new CliRunner.CliResult(Integer.parseInt(CliFixtures.text(base + ".exit").strip()),
                CliFixtures.text(base + ".json"), "");
    }

    /** The CLI's own issues on the config item, read from the capture rather than retyped. */
    private static List<String> configIssues(CliRunner.CliResult run) {
        for (JsonElement e : JsonParser.parseString(run.stdout()).getAsJsonObject().getAsJsonArray("items")) {
            JsonObject item = e.getAsJsonObject();
            if (item.get("type").getAsString().equals("config")) {
                JsonArray issues = item.getAsJsonArray("issues");
                return issues.asList().stream().map(i -> i.getAsJsonObject().get("message").getAsString()).toList();
            }
        }
        return null;
    }

    private static List<ValidationIssue> lifecycleIssues(ValidationResult result) {
        return result.issues().stream().filter(i -> i.filePath().equals("config/lifecycle")).toList();
    }

    @Test
    void theCapturedCasesAreExactlyTheSet() throws IOException {
        for (String v : LIFECYCLE) {
            try (Stream<Path> dirs = Files.list(FixtureVersions.CLI.resolve(v).resolve("lifecycle"))) {
                Set<String> found = new TreeSet<>(dirs.filter(Files::isDirectory).map(d -> d.getFileName().toString()).toList());
                assertEquals(new TreeSet<>(CASES), found, v);
            }
        }
    }

    @Test
    void aBrokenBlockFailsValidateAllWithOneConfigErrorPerProblem() {
        for (String v : LIFECYCLE) {
            int checked = 0;
            for (String name : CASES) {
                if (VALID.contains(name) || UNPARSEABLE.contains(name) || NEWLY_REFUSED.contains(name)) continue;
                CliRunner.CliResult run = run(v, name, "validate-all");
                assertEquals(1, run.exitCode(), "capture precondition: " + name + " exits 1");
                List<String> cli = configIssues(run);
                assertNotNull(cli, name + ": the capture has a config item");
                ValidationResult result = CliOutputParser.parseJsonOutput(run);
                assertFalse(result.passed(), name);
                List<ValidationIssue> parsed = lifecycleIssues(result);
                assertEquals(cli, parsed.stream().map(ValidationIssue::message).toList(), name);
                assertTrue(parsed.stream().allMatch(i -> i.severity() == ValidationIssue.Severity.ERROR), name);
                checked++;
            }
            assertEquals(CASES.size() - VALID.size() - UNPARSEABLE.size() - NEWLY_REFUSED.size(), checked);
        }
    }

    @Test
    void aValidBlockPassesWithNoConfigIssue() {
        for (String v : LIFECYCLE) {
            for (String name : VALID) {
                ValidationResult result = CliOutputParser.parseJsonOutput(run(v, name, "validate-all"));
                assertTrue(result.passed(), name);
                assertEquals(List.of(), lifecycleIssues(result), name);
            }
            assertNull(configIssues(run(v, "unconfigured", "validate-all")), "no block, no config item");
            assertEquals(List.of(), configIssues(run(v, "ok", "validate-all")), "a valid block is a passing item");
        }
    }

    @Test
    void onlyValidateAllChecksTheBlock() {
        for (String v : LIFECYCLE) {
            for (String name : CASES) {
                if (UNPARSEABLE.contains(name) || NEWLY_REFUSED.contains(name)) continue;
                CliRunner.CliResult run = run(v, name, "validate-changes");
                assertEquals(0, run.exitCode(), name);
                assertNull(configIssues(run), name + ": --changes carries no config item");
                assertTrue(CliOutputParser.parseJsonOutput(run).passed(), name);
            }
        }
    }

    /** 2.2.0 has no lifecycle actions: every other case validates clean there, with no config item. */
    @Test
    void twoTwoIgnoresTheBlockWhenItParses() {
        int checked = 0;
        for (String name : CASES) {
            if (RELAXED.contains(name) || UNPARSEABLE.contains(name)) continue;
            CliRunner.CliResult run = run("2.2.0", name, "validate-all");
            assertEquals(0, run.exitCode(), "2.2.0 " + name);
            assertNull(configIssues(run), "2.2.0 " + name + ": no config item");
            assertTrue(CliOutputParser.parseJsonOutput(run).passed(), "2.2.0 " + name);
            checked++;
        }
        assertEquals(CASES.size() - RELAXED.size() - UNPARSEABLE.size(), checked);
    }

    @Test
    void twoThreeConfinesSomeYamlErrorsToTheBlockWhereTwoTwoRefusedTheFile() {
        for (String v : LIFECYCLE) {
            for (String name : RELAXED) {
                ValidationResult specs = CliOutputParser.parseJsonOutput(run(v, name, "validate-specs"));
                assertTrue(specs.passed(), v + " " + name + ": the rest of the config still parses");
                CliOutputParser.CliConfigErrorException e = assertThrows(CliOutputParser.CliConfigErrorException.class,
                        () -> CliOutputParser.parseJsonOutput(run("2.2.0", name, "validate-specs")), "2.2.0 " + name);
                assertEquals("unparseable_config", e.code(), "2.2.0 " + name);
            }
            for (String name : NEWLY_REFUSED) {
                assertTrue(CliOutputParser.parseJsonOutput(run("2.2.0", name, "validate-specs")).passed(), "2.2.0 " + name);
                CliOutputParser.CliConfigErrorException e = assertThrows(CliOutputParser.CliConfigErrorException.class,
                        () -> CliOutputParser.parseJsonOutput(run(v, name, "validate-specs")), v + " " + name);
                assertEquals("unparseable_config", e.code(), v + " " + name);
            }
            for (String name : UNPARSEABLE) {
                for (String version : FixtureVersions.versionsWith("lifecycle", List.of("2.2.0", v))) {
                    CliOutputParser.CliConfigErrorException e = assertThrows(CliOutputParser.CliConfigErrorException.class,
                            () -> CliOutputParser.parseJsonOutput(run(version, name, "validate-specs")), version + " " + name);
                    assertEquals("unparseable_config", e.code(), version + " " + name);
                }
            }
        }
    }
}
