package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.CliFixtureSuite;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link ReleasedSkillFingerprints} agrees with upstream's {@code generated-fingerprint.js}, for every 2.x release that
 * has vectors ({@code fixtures/cli/<version>/fingerprints/vectors.json}, computed by upstream's own functions on real
 * generated skills and on a BOM, CRLF, {@code generatedBy} and one-character edits of them). The shipped set must equal
 * each release's set, by count and digest.
 */
@CliFixtureSuite
class ReleasedSkillFingerprintsContractTest {

    /** Releases whose vectors must exist, so deleting a capture can't shrink the check. */
    static final Set<String> REQUIRED = Set.of("2.0.0", "2.1.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1");

    @TestFactory
    Stream<DynamicTest> matchesUpstreamOnEveryVector() throws IOException {
        List<DynamicTest> tests = new ArrayList<>();
        for (String v : FixtureVersions.versionsWith("fingerprints/vectors.json", REQUIRED)) {
            JsonObject root = vectors(v);
            int released = 0, notReleased = 0;
            for (JsonElement e : root.getAsJsonArray("cases")) {
                JsonObject c = e.getAsJsonObject();
                if (c.get("released").getAsBoolean()) released++; else notReleased++;
                String name = c.get("name").getAsString();
                tests.add(DynamicTest.dynamicTest(v + "/" + name, () -> {
                    String content = c.get("content").getAsString();
                    assertEquals(c.get("normalized").getAsString(), ReleasedSkillFingerprints.normalize(content), "normalized");
                    assertEquals(c.get("fingerprint").getAsString(), ReleasedSkillFingerprints.fingerprint(content), "fingerprint");
                    assertEquals(c.get("released").getAsBoolean(), ReleasedSkillFingerprints.isReleased(content), "released");
                }));
            }
            // Both verdicts must be exercised, or a gate stuck at one answer would pass.
            int r = released, n = notReleased;
            tests.add(DynamicTest.dynamicTest(v + "/both-verdicts", () -> {
                assertTrue(r >= 2, "released vectors in " + v);
                assertTrue(n >= 2, "non-released vectors in " + v);
            }));
        }
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> shippedSetEqualsEachReleasesSet() throws Exception {
        List<String> lines = shippedFingerprints();
        String digest = sha256(String.join("\n", lines) + "\n");
        List<DynamicTest> tests = new ArrayList<>();
        for (String v : FixtureVersions.versionsWith("fingerprints/vectors.json", REQUIRED)) {
            JsonObject set = vectors(v).getAsJsonObject("set");
            tests.add(DynamicTest.dynamicTest(v, () -> {
                assertEquals(set.get("count").getAsInt(), lines.size(), "fingerprint count");
                assertEquals(set.get("count").getAsInt(), ReleasedSkillFingerprints.size(), "loaded count");
                assertEquals(set.get("sha256").getAsString(), digest,
                        "shipped set differs from CLI " + v + "'s; rerun scripts/capture-released-fingerprints.py");
            }));
        }
        return tests.stream();
    }

    /** A shared skill file: {@code .agents/skills/openspec*}/{@code SKILL.md}, the router's included. */
    private static boolean sharedSkill(String path) {
        return path.startsWith(".agents/skills/openspec") && path.endsWith("/SKILL.md")
                && path.chars().filter(ch -> ch == '/').count() == 3;
    }

    /**
     * The independent check of the 2.x set: every shared skill a 2.x release's own {@code update} left in a captured
     * project ({@code update-migration/<case>/after.json}, from another script than the set's renderer) is a released
     * file, unless it is an edit the case seeded and the release kept. At least six per release are 2.x texts.
     */
    @TestFactory
    Stream<DynamicTest> every2xSharedSkillAReleaseWroteIsKnown() throws IOException {
        List<DynamicTest> tests = new ArrayList<>();
        for (String v : UpdateMigrationTest.RELEASES_2X) {
            tests.add(DynamicTest.dynamicTest(v, () -> {
                List<String> unknown = new ArrayList<>();
                Set<String> twoX = new java.util.TreeSet<>();
                for (UpdateMigrationAtRiskContractTest.Case c : UpdateMigrationAtRiskContractTest.cases()) {
                    if (!c.version().equals(v)) continue;
                    JsonObject texts = UpdateMigrationAtRiskContractTest.json(c.dir().getParent().resolve("texts.json"));
                    JsonObject before = UpdateMigrationAtRiskContractTest.json(c.dir().resolve("before.json")).getAsJsonObject("project");
                    JsonObject after = UpdateMigrationAtRiskContractTest.json(c.dir().resolve("after.json")).getAsJsonObject("project");
                    Set<String> seeded = UpdateMigrationAtRiskContractTest.SEEDED.getOrDefault(c.name(), Set.of());
                    for (String path : after.keySet()) {
                        if (!sharedSkill(path)) continue;
                        if (seeded.contains(path) && after.get(path).equals(before.get(path))) continue; // kept edit
                        String text = texts.get(after.get(path).getAsString().substring(1)).getAsString();
                        if (ReleasedSkillFingerprints.isReleased2xSkill(text)) twoX.add(ReleasedSkillFingerprints.fingerprint(text));
                        else if (!ReleasedSkillFingerprints.isReleased(text)) unknown.add(c.id() + " " + path);
                    }
                }
                assertEquals(List.of(), unknown, "shared skills " + v + "'s update wrote that no set holds");
                assertTrue(twoX.size() >= 6, "sanity: distinct 2.x texts checked on " + v + ": " + twoX.size());
            }));
        }
        return tests.stream();
    }

    /** Each seeded edit of a shared skill is in neither set, so the at-risk check can tell it from the release's text. */
    @org.junit.jupiter.api.Test
    void aSeededEditOfASharedSkillIsInNeitherSet() throws IOException {
        int checked = 0;
        for (UpdateMigrationAtRiskContractTest.Case c : UpdateMigrationAtRiskContractTest.cases()) {
            JsonObject texts = UpdateMigrationAtRiskContractTest.json(c.dir().getParent().resolve("texts.json"));
            JsonObject before = UpdateMigrationAtRiskContractTest.json(c.dir().resolve("before.json")).getAsJsonObject("project");
            for (String path : UpdateMigrationAtRiskContractTest.SEEDED.getOrDefault(c.name(), Set.of())) {
                if (!sharedSkill(path) || !before.has(path)) continue;
                String text = texts.get(before.get(path).getAsString().substring(1)).getAsString();
                assertFalse(ReleasedSkillFingerprints.isReleased2xSkill(text), c.id() + " " + path + " in the 2.x set");
                assertFalse(ReleasedSkillFingerprints.isReleased(text), c.id() + " " + path + " in upstream's set");
                checked++;
            }
        }
        assertTrue(checked >= 15, "sanity: seeded shared edits checked " + checked);
    }

    /**
     * The plugin's normalization and the shipped set against each release's real {@code init}
     * ({@code skill-2x/init-texts.json}, fingerprinted there by the release's own function).
     */
    @TestFactory
    Stream<DynamicTest> eachReleasesInitTextsAreInThe2xSet() throws IOException {
        List<DynamicTest> tests = new ArrayList<>();
        for (String v : FixtureVersions.versionsWith("skill-2x/init-texts.json", REQUIRED)) {
            JsonObject cases = JsonParser.parseString(Files.readString(FixtureVersions.CLI.resolve(v)
                    .resolve("skill-2x/init-texts.json"), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("cases");
            for (String profile : cases.keySet()) {
                JsonObject skills = cases.getAsJsonObject(profile);
                tests.add(DynamicTest.dynamicTest(v + "/" + profile, () -> {
                    assertTrue(skills.size() >= (profile.equals("core") ? 6 : 2), "sanity: skills in " + v + "/" + profile);
                    for (String skill : skills.keySet()) {
                        JsonObject s = skills.getAsJsonObject(skill);
                        String text = s.get("text").getAsString();
                        assertEquals(s.get("fingerprint").getAsString(), ReleasedSkillFingerprints.fingerprint(text), skill);
                        assertTrue(ReleasedSkillFingerprints.isReleased2xSkill(text), skill);
                        assertFalse(ReleasedSkillFingerprints.isReleased2xSkill(text + "\nAn edit.\n"), skill + " edited");
                    }
                }));
            }
        }
        tests.add(DynamicTest.dynamicTest("loaded", () -> assertTrue(ReleasedSkillFingerprints.size2x() >= 300,
                "sanity: 2.x fingerprints loaded " + ReleasedSkillFingerprints.size2x())));
        return tests.stream();
    }

    /**
     * The 2.x set covers the target release and every 2.x release with a capture, so a CLI bump that skips
     * {@code scripts/capture-2x-skill-fingerprints.py} fails here instead of warning on every unedited project.
     */
    @org.junit.jupiter.api.Test
    void the2xSetCoversTheTargetAndEveryCaptured2xRelease() throws IOException {
        String header;
        try (InputStream in = ReleasedSkillFingerprints.class.getResourceAsStream(ReleasedSkillFingerprints.RELEASED_2X_SKILLS)) {
            assertNotNull(in, "resource " + ReleasedSkillFingerprints.RELEASED_2X_SKILLS);
            header = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().findFirst().orElse("");
        }
        Set<String> covered = new java.util.TreeSet<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\b(\\d+\\.\\d+\\.\\d+)\\b").matcher(header);
        while (m.find()) covered.add(m.group(1));
        Set<String> expected = new java.util.TreeSet<>(FixtureVersions.versionsWith("skill-2x/init-texts.json", REQUIRED));
        for (String v : FixtureVersions.atLeast(FixtureVersions.versionsWith("version.txt"), "2.0.0")) {
            assertTrue(Files.isRegularFile(FixtureVersions.CLI.resolve(v).resolve("skill-2x/init-texts.json")),
                    "captured release " + v + " has no skill-2x capture; rerun scripts/capture-2x-skill-fingerprints.py");
            expected.add(v);
        }
        expected.add(com.johnnyblabs.openspec.util.PluginVersions.targetCliVersion());
        assertTrue(covered.containsAll(expected), "the 2.x set's header names " + covered + ", not all of " + expected
                + "; rerun scripts/capture-2x-skill-fingerprints.py");
    }

    private static JsonObject vectors(String v) throws IOException {
        return JsonParser.parseString(Files.readString(
                FixtureVersions.CLI.resolve(v).resolve("fingerprints/vectors.json"), StandardCharsets.UTF_8)).getAsJsonObject();
    }

    /** The resource's fingerprints, sorted, read the way a Windows checkout may hand it over (CRLF tolerated). */
    private static List<String> shippedFingerprints() throws IOException {
        try (InputStream in = ReleasedSkillFingerprints.class.getResourceAsStream(ReleasedSkillFingerprints.RESOURCE)) {
            assertNotNull(in, "resource " + ReleasedSkillFingerprints.RESOURCE);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .map(String::strip).filter(s -> !s.isEmpty() && !s.startsWith("#")).sorted().toList();
        }
    }

    private static String sha256(String text) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    }
}
