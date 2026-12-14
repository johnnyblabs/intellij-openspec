package com.johnnyblabs.openspec.integration;

import com.johnnyblabs.openspec.util.FixtureVersions;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.johnnyblabs.openspec.validation.BuiltInValidator;
import com.johnnyblabs.openspec.validation.ValidationIssue;
import com.johnnyblabs.openspec.validation.ValidationResult;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * {@code skip_specs} by release, against each release's captured {@code validate}
 * ({@code fixtures/cli/<v>/validator-rules/cases.json}): before 1.7.0 the key means nothing and a change with no delta
 * is an error; from 1.7.0 it suppresses that error, an honored marker beside a file under {@code specs/} is a conflict
 * ERROR, and a marker in metadata that isn't valid is an ERROR (with the no-deltas error, since it isn't honored).
 */
public class SkipSpecsByReleaseTest extends BasePlatformTestCase {

    private static final List<String> CASES = List.of("skip-specs-no-delta", "skip-specs-with-a-delta",
            "skip-specs-unknown-schema", "no-delta", "skip-specs-string", "skip-specs-empty-schema",
            "skip-specs-retire-not-boolean", "skip-specs-bad-yaml", "skip-specs-false-bad-schema", "skip-specs-bad-date",
            "skip-specs-empty-dirs");

    private static JsonObject capture(String v, String name) throws Exception {
        String text = Files.readString(Path.of("src/test/resources/fixtures/cli/" + v + "/validator-rules/cases.json"),
                StandardCharsets.UTF_8);
        return JsonParser.parseString(text).getAsJsonObject().getAsJsonObject("cases").getAsJsonObject(name);
    }

    /** The change-level verdict facts the CLI reports: its skip_specs errors word for word, and the no-deltas error. */
    private static List<String> cliFacts(JsonObject c) {
        List<String> out = new ArrayList<>();
        for (JsonElement item : c.getAsJsonObject("result").getAsJsonArray("items")) {
            JsonObject it = item.getAsJsonObject();
            if (!"change".equals(it.get("type").getAsString())) continue;
            for (JsonElement i : it.getAsJsonArray("issues")) {
                JsonObject issue = i.getAsJsonObject();
                String m = issue.get("message").getAsString();
                if (!"ERROR".equals(issue.get("level").getAsString())) continue;
                if (m.startsWith("skip_specs")) out.add(m);
                if (m.startsWith("Change must have at least one delta")) out.add("no deltas");
            }
        }
        return out;
    }

    private List<String> pluginFacts(ValidationResult r) {
        List<String> out = new ArrayList<>();
        for (ValidationIssue i : r.issues()) {
            if (i.severity() != ValidationIssue.Severity.ERROR) continue;
            if (i.message().startsWith("skip_specs")) out.add(i.message());
            if ("delta-none-found".equals(i.rule())) out.add("no deltas");
        }
        return out;
    }

    public void testEachReleasesSkipSpecsVerdictIsThePlugins() throws Exception {
        List<String> wrong = new ArrayList<>();
        int run = 0;
        // skip_specs arrived in 1.6.0: every capture from there replays.
        for (String v : FixtureVersions.atLeast(FixtureVersions.versionsWith("validator-rules/cases.json",
                List.of("1.6.0", "1.7.0", "1.8.0", "2.2.0")), "1.6.0")) {
            for (String name : CASES) {
                JsonObject c = capture(v, name);
                String dir = "case" + (run++);
                for (Map.Entry<String, JsonElement> f : c.getAsJsonObject("files").entrySet()) {
                    // The config and main spec are the same in every case: written once.
                    if (!f.getKey().startsWith("openspec/changes/") && run > 1) continue;
                    String path = f.getKey().replace("openspec/changes/c1/", "openspec/changes/" + dir + "/");
                    if (path.endsWith("/")) {
                        // An empty directory, as the capture made it.
                        myFixture.getTempDirFixture().findOrCreateDir(path.substring(0, path.length() - 1));
                        continue;
                    }
                    myFixture.addFileToProject(f.getKey().replace("openspec/changes/c1/", "openspec/changes/" + dir + "/"),
                            f.getValue().getAsString());
                }
                BuiltInValidator validator = getProject().getService(BuiltInValidator.class);
                validator.followReleaseForTest(v);
                try {
                    List<String> expected = cliFacts(c);
                    List<String> actual = pluginFacts(validator.validateChange(dir));
                    if (!expected.equals(actual)) wrong.add(v + " " + name + ": expected " + expected + ", got " + actual);
                } finally {
                    validator.followReleaseForTest(null);
                }
            }
        }
        assertEquals(String.join("\n", wrong), List.of(), wrong);
    }
}
