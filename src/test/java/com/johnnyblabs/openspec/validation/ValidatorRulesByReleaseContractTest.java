package com.johnnyblabs.openspec.validation;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Contract test: the built-in validator's rules that arrived by release, held to each release's own {@code validate}
 * ({@code fixtures/cli/<v>/validator-rules/cases.json}, by {@code scripts/capture-validator-rules.py}). For every case
 * on every captured release, the plugin's delta rules (requirements outside delta sections, unpaired renames, the
 * entries a delta's bullets give) and main spec Purpose checks, following that release, report the issues the release
 * reported: the same level and message, and the line where the release gives one. One test per release, every
 * difference listed. The change-level {@code skip_specs} rules are held in {@code SkipSpecsByReleaseTest}.
 */
@CliFixtureSuite
class ValidatorRulesByReleaseContractTest {

    static final List<String> RELEASES = FixtureVersions.versionsWith("validator-rules/cases.json", List.of("1.6.0", "1.7.0",
            "1.8.0", "1.10.0", "1.11.0", "1.12.0", "1.13.0", "1.13.1", "1.13.2", "1.14.0", "1.16.0", "1.16.1", "2.1.1", "2.2.0",
            "2.3.0", "2.4.0", "2.4.1"));

    /** The delta issues this change ports, as OpenSpec words them. */
    static final Predicate<String> DELTA_RULE = m -> m.contains("which is not a delta section")
            || m.startsWith("RENAMED ") || m.startsWith("Delta sections ");
    static final Predicate<String> PURPOSE_RULE = m -> m.startsWith("Purpose section ")
            || m.startsWith("Spec must have a Purpose section");

    static JsonObject cases(String v) throws IOException {
        String text = Files.readString(FixtureVersions.CLI.resolve(v).resolve("validator-rules/cases.json"), StandardCharsets.UTF_8);
        JsonObject doc = JsonParser.parseString(text).getAsJsonObject();
        assertEquals(v, doc.get("cliVersion").getAsString());
        return doc.getAsJsonObject("cases");
    }

    @Test
    void everyBoundaryReleaseIsCapturedWithEveryCase() throws IOException {
        Set<String> names = cases("2.2.0").keySet();
        assertTrue(names.size() >= 54, "cases: " + names.size());
        for (String v : RELEASES) assertEquals(names, cases(v).keySet(), v + " has the same cases");
    }

    @TestFactory
    Stream<DynamicTest> eachReleasesRulesAreThePlugins() {
        return RELEASES.stream().map(v -> DynamicTest.dynamicTest(v, () -> {
            List<String> wrong = new ArrayList<>();
            for (Map.Entry<String, JsonElement> e : cases(v).entrySet()) {
                JsonObject c = e.getValue().getAsJsonObject();
                JsonObject files = c.getAsJsonObject("files");
                for (JsonElement item : c.getAsJsonObject("result").getAsJsonArray("items")) {
                    JsonObject it = item.getAsJsonObject();
                    boolean change = "change".equals(it.get("type").getAsString());
                    String file = change ? "openspec/changes/c1/specs/demo/spec.md" : "openspec/specs/demo/spec.md";
                    if (!files.has(file)) continue;
                    String raw = files.get(file).getAsString();
                    Predicate<String> rule = change ? DELTA_RULE : PURPOSE_RULE;
                    List<String> expected = new ArrayList<>();
                    for (JsonElement i : it.getAsJsonArray("issues")) {
                        JsonObject issue = i.getAsJsonObject();
                        String message = issue.get("message").getAsString();
                        if (!rule.test(message)) continue;
                        boolean lined = issue.has("line") && !issue.get("line").isJsonNull();
                        expected.add(issue.get("level").getAsString() + " " + (lined ? issue.get("line").getAsInt() + " " : "")
                                + message);
                    }
                    List<ValidationIssue> issues = new ArrayList<>();
                    if (change) {
                        BuiltInValidator.validateDeltaContent(raw, file, issues, v, files.get("openspec/specs/demo/spec.md").getAsString());
                    } else {
                        BuiltInValidator.validateSpecContent(raw, file, issues, v);
                    }
                    List<String> actual = new ArrayList<>();
                    for (ValidationIssue issue : issues) {
                        if (!rule.test(issue.message())) continue;
                        boolean lined = expected.stream().anyMatch(x -> x.matches("^\\w+ \\d+ .*") && x.endsWith(issue.message()));
                        actual.add(issue.severity().name() + " " + (lined ? issue.line() + " " : "") + issue.message());
                        // Where the release names no line, the plugin anchors the issue on the file's first line.
                        if (!lined && issue.line() != 1) wrong.add(e.getKey() + ": no line upstream, but line " + issue.line());
                    }
                    // --strict: the release fails a WARNING of these rules, so the plugin's strict run must flip on it.
                    JsonObject strictItem = null;
                    for (JsonElement si : c.getAsJsonObject("resultStrict").getAsJsonArray("items")) {
                        if (si.getAsJsonObject().get("id").getAsString().equals(it.get("id").getAsString())) strictItem = si.getAsJsonObject();
                    }
                    if (strictItem != null && !strictItem.get("valid").getAsBoolean()) {
                        for (ValidationIssue issue : issues) {
                            if (rule.test(issue.message()) && issue.severity() == ValidationIssue.Severity.WARNING
                                    && !com.johnnyblabs.openspec.actions.OpenSpecValidateAction.CLI_MIRRORING_STRICT_WARNINGS.contains(issue.rule())) {
                                wrong.add(e.getKey() + ": --strict fails on " + issue.rule() + ", which the plugin's strict run doesn't");
                            }
                        }
                    }
                    // A missing Purpose stops the spec at that one issue, as the release reports it alone.
                    if (!change && expected.size() == 1 && expected.get(0).contains("Spec must have a Purpose section")
                            && issues.size() != 1) {
                        wrong.add(e.getKey() + ": a missing Purpose is the only issue, got " + issues.size());
                    }
                    Collections.sort(expected);
                    Collections.sort(actual);
                    if (!expected.equals(actual)) {
                        wrong.add(e.getKey() + " (" + (change ? "delta" : "main spec") + "): expected " + expected
                                + "\n      got " + actual);
                    }
                }
            }
            assertEquals(List.of(), wrong, v + ": " + wrong.size() + " differences\n" + String.join("\n", wrong));
        }));
    }
}
