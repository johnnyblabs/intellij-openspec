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
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link ApplyInputs} on every captured {@code instructions apply --json} run in {@code <v>/apply-inputs/}. The
 * expectations are a hand-written table of what each release gives per case (the oracle), and every value is also
 * checked to be the capture's own, untrimmed and unfiltered.
 */
@CliFixtureSuite
class ApplyInputsContractTest {

    private static final List<String> RELEASES =
            FixtureVersions.versionsWith("apply-inputs", List.of("1.3.0", "1.6.0", "1.7.0", "1.14.0", "2.1.1", "2.3.0",
                    "2.4.0", "2.4.1"));
    private static final Set<String> PROJECT_CASES = Set.of("context-and-guidance", "guidance-only",
            "archive-guidance-only", "blank-context", "large-context", "guidance-string", "unknown-operation");
    private static final Set<String> PRESET_CASES = Set.of("preset-and-project", "preset-guidance-only",
            "preset-without-inputs");
    private static final String DEMO = "Demo project context.\n";
    private static final List<String> GUIDANCE = List.of("Run the linter before each commit.", "  ", "Keep commits small.");

    private static CliRunner.CliResult run(String version, String scenario, String stem) {
        String base = version + "/apply-inputs/" + scenario + "/" + stem;
        return new CliRunner.CliResult(Integer.parseInt(CliFixtures.text(base + ".exit").strip()),
                CliFixtures.text(base + ".json"), "");
    }

    private static ApplyInputs read(String version, String scenario, String stem) {
        return ApplyInputs.read(run(version, scenario, stem));
    }

    /** What each release's answer carries for each project case: nothing before 1.7.0, then the table. */
    @Test
    void eachReleaseGivesTheProjectCasesItsOwnInputs() {
        for (String v : RELEASES) {
            boolean inputs = CliVersion.atLeast(v, "1.7.0");
            String c = v + " ";
            assertEquals(inputs ? new ApplyInputs(DEMO, GUIDANCE) : empty(),
                    read(v, "context-and-guidance", "instructions-apply"), c + "context-and-guidance");
            assertEquals(inputs ? new ApplyInputs(null, GUIDANCE) : empty(),
                    read(v, "guidance-only", "instructions-apply"), c + "guidance-only");
            assertEquals(inputs ? new ApplyInputs(DEMO, List.of()) : empty(),
                    read(v, "archive-guidance-only", "instructions-apply"), c + "archive guidance isn't apply's");
            assertEquals(empty(), read(v, "blank-context", "instructions-apply"), c + "a blank context");
            assertEquals(empty(), read(v, "large-context", "instructions-apply"), c + "a context over the limit");
            assertEquals(inputs ? new ApplyInputs(DEMO, List.of()) : empty(),
                    read(v, "guidance-string", "instructions-apply"), c + "guidance that isn't a list");
            assertEquals(inputs ? new ApplyInputs(DEMO, List.of("Keep commits small.")) : empty(),
                    read(v, "unknown-operation", "instructions-apply"), c + "an unknown operation");
        }
    }

    /** From 2.4.0 a preset change's inputs are merged, the preset's first; 2.3.0 refuses a change without a schema. */
    @Test
    void aPresetChangesInputsAreTheClisMerge() {
        for (String v : RELEASES) {
            if (!CliVersion.atLeast(v, "2.3.0")) continue;
            if (!CliVersion.atLeast(v, "2.4.0")) {
                for (String scenario : PRESET_CASES) {
                    assertNull(read(v, scenario, "instructions-apply-preset"), v + " " + scenario + ": refused");
                }
                continue;
            }
            assertEquals(new ApplyInputs("Team context.\n\nProject context.", List.of("Follow the team style guide.",
                            "Keep commits small.", "Run the linter before each commit.", "  ", "Keep commits small.")),
                    read(v, "preset-and-project", "instructions-apply-preset"), v + ": no trim of entries, no dedupe");
            assertEquals(new ApplyInputs("Project context.", List.of("Follow the team style guide.")),
                    read(v, "preset-guidance-only", "instructions-apply-preset"), v);
            assertEquals(new ApplyInputs("Project context.", List.of()),
                    read(v, "preset-without-inputs", "instructions-apply-preset"), v + ": trimmed by the merge");
            assertEquals(new ApplyInputs("Project context.\n", GUIDANCE),
                    read(v, "preset-and-project", "instructions-apply"), v + ": the schema change has no preset");
        }
    }

    /** Every value is the capture's own: nothing trimmed, dropped, reordered or deduped. */
    @Test
    void everyValueIsTheCapturesOwn() throws IOException {
        int read = 0;
        for (String v : RELEASES) {
            Set<String> cases = new TreeSet<>();
            try (var dirs = Files.list(FixtureVersions.CLI.resolve(v).resolve("apply-inputs"))) {
                dirs.filter(Files::isDirectory).forEach(d -> cases.add(d.getFileName().toString()));
            }
            Set<String> expected = new TreeSet<>(PROJECT_CASES);
            if (CliVersion.atLeast(v, "2.3.0")) expected.addAll(PRESET_CASES);
            assertEquals(expected, cases, v);
            for (String scenario : cases) {
                for (String stem : List.of("instructions-apply", "instructions-apply-preset")) {
                    if (!CliFixtures.exists(v + "/apply-inputs/" + scenario + "/" + stem + ".json")) continue;
                    ApplyInputs inputs = read(v, scenario, stem);
                    if (inputs == null) continue;
                    JsonObject raw = JsonParser.parseString(
                            CliFixtures.text(v + "/apply-inputs/" + scenario + "/" + stem + ".json")).getAsJsonObject();
                    assertEquals(raw.has("context") ? raw.get("context").getAsString() : null, inputs.context(), v + scenario);
                    List<String> guidance = new ArrayList<>();
                    if (raw.get("operationGuidance") instanceof JsonArray a) for (JsonElement e : a) guidance.add(e.getAsString());
                    assertEquals(guidance, inputs.guidance(), v + scenario);
                    read++;
                }
            }
        }
        assertTrue(read >= 50, "captures read: " + read);
    }

    private static ApplyInputs empty() {
        return new ApplyInputs(null, List.of());
    }
}
