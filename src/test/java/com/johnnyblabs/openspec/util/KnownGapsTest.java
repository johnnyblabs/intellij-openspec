package com.johnnyblabs.openspec.util;

import com.johnnyblabs.openspec.CliFixtureSuite;

import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Every {@link KnownGaps} entry names a case that runs. A mistyped key never matches a test, so its gap would never
 * be checked and would linger after the gap closed; this test fails on it instead.
 */
@CliFixtureSuite
class KnownGapsTest {

    /** The case names each family's contract test passes to {@link KnownGaps#check}, beyond per-capture names. */
    static final Map<String, Set<String>> FIXED_CASES = Map.of(
            "registry", Set.of("tools-in-order", "tool-fields", "aliases", "passed-ids-accepted"),
            "invocation", Set.of("every-row", "registry-paths"));

    /** The changes that may close a gap. A closer with no entry is fine: its change removed them, or records none. */
    static final Set<String> CLOSERS = Set.of("skills-layout-2x", "openspec-target-2x",
            "init-skills-scope", "update-migration-2x", "detection-1x-release-rules", "skills-scope-parity",
            "update-global-skill-guard", "lifecycle-presets", "new-change-presets", "change-metadata-preset",
            "store-dedicated-checkouts", "init-scope-saved", "archive-merge-presets");

    @Test
    void everyKeyNamesACaseThatRuns() {
        List<String> bad = new ArrayList<>();
        for (Map.Entry<String, String> gap : KnownGaps.GAPS.entrySet()) {
            String[] parts = gap.getKey().split("/", 3);
            if (parts.length != 3) {
                bad.add(gap.getKey() + ": not <version>/<family>/<case>");
                continue;
            }
            Path release = FixtureVersions.CLI.resolve(parts[0]);
            boolean real = switch (parts[1]) {
                case "detect" -> Files.isRegularFile(release.resolve("detect").resolve(parts[2]).resolve("layout.json"));
                case "machine-wide" -> Files.isRegularFile(release.resolve("machine-wide").resolve(parts[2]).resolve("probe.json"));
                case "update-dry-run" -> Files.isRegularFile(release.resolve("update-dry-run").resolve(parts[2] + ".exit"));
                case "registry" -> Files.isRegularFile(release.resolve("ai-tools.json"))
                        && FIXED_CASES.get("registry").contains(parts[2]);
                case "invocation" -> Files.isRegularFile(release.resolve("workflow-invocations.json"))
                        && FIXED_CASES.get("invocation").contains(parts[2]);
                case "update-global-skills" -> Files.isRegularFile(release.resolve("update-dry-run").resolve(parts[2] + ".json"));
                case "store-root" -> scenarioNames(release.resolve("store-root/scenarios.json")).contains(parts[2]);
                // Other families: a case is a folder or file named after it, or a file of it with an extension.
                default -> caseExists(release.resolve(parts[1]), parts[2]);
            };
            if (!real) bad.add(gap.getKey() + ": no such capture or case");
            String closer = gap.getValue().contains("|") ? gap.getValue().substring(0, gap.getValue().indexOf('|')) : gap.getValue();
            if (!CLOSERS.contains(closer)) bad.add(gap.getKey() + ": unknown closing change " + closer);
            if (!gap.getValue().contains("|") || gap.getValue().endsWith("|")) {
                bad.add(gap.getKey() + ": no failure-message fragment (<closer>|<fragment>)");
            }
        }
        assertEquals(List.of(), bad);
    }

    static Set<String> scenarioNames(Path scenarios) {
        if (!Files.isRegularFile(scenarios)) return Set.of();
        try {
            Set<String> out = new java.util.TreeSet<>();
            for (var e : com.google.gson.JsonParser.parseString(Files.readString(scenarios)).getAsJsonArray()) {
                out.add(e.getAsJsonObject().get("name").getAsString());
            }
            return out;
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    static boolean caseExists(Path family, String name) {
        if (Files.exists(family.resolve(name))) return true;
        try (java.util.stream.Stream<Path> files = Files.list(family)) {
            return files.anyMatch(f -> f.getFileName().toString().startsWith(name + "."));
        } catch (java.io.IOException e) {
            return false;
        }
    }

    /** The family literals passed to {@code KnownGaps.check(<version>, "<family>", ...)} in {@code sources}. */
    static Set<String> checkedFamilies(java.util.stream.Stream<String> sources) {
        java.util.regex.Pattern call = java.util.regex.Pattern.compile("KnownGaps\\.check\\(\\s*[^,()]+,\\s*\"([a-z0-9-]+)\"");
        Set<String> out = new java.util.TreeSet<>();
        sources.forEach(src -> {
            java.util.regex.Matcher m = call.matcher(src);
            while (m.find()) out.add(m.group(1));
        });
        return out;
    }

    /** A family with a gap that no test passes to {@link KnownGaps#check} would never be checked. */
    @Test
    void everyGapFamilyReachesACheck() throws java.io.IOException {
        Set<String> checked;
        try (java.util.stream.Stream<Path> all = Files.walk(Path.of("src/test/java"))) {
            checked = checkedFamilies(all.filter(f -> f.toString().endsWith(".java")).map(f -> {
                try {
                    return Files.readString(f);
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }).toList().stream());
        }
        assertTrue(checked.containsAll(Set.of("update-dry-run", "detect", "machine-wide", "registry", "invocation")),
                "sanity: the families checked today: " + checked);
        assertEquals(Set.of(), uncheckedFamilies(KnownGaps.GAPS.keySet(), checked), "pass each gap's family to KnownGaps.check");
    }

    /** The families of {@code gapKeys} that no {@code KnownGaps.check} call names. */
    static Set<String> uncheckedFamilies(Set<String> gapKeys, Set<String> checked) {
        Set<String> unchecked = new java.util.TreeSet<>();
        for (String key : gapKeys) {
            String family = key.split("/", 3)[1];
            if (!checked.contains(family)) unchecked.add(family);
        }
        return unchecked;
    }

    @Test
    void aGapWhoseFamilyNoCheckNamesIsReported() {
        assertEquals(Set.of("store-root"), uncheckedFamilies(Set.of("2.4.1/store-root/x", "2.4.1/retire/y"),
                Set.of("retire", "detect")));
    }

    @Test
    void theFamilyScanFindsOnlyCheckCalls() {
        String source = """
                KnownGaps.check(v, "update-dry-run", c, () -> {});
                KnownGaps.check(version,
                        "lifecycle", name, this::replay);
                Other.check(v, "not-a-gap", c, () -> {});
                """;
        assertEquals(Set.of("update-dry-run", "lifecycle"), checkedFamilies(java.util.stream.Stream.of(source)));
    }

    @Test
    void aGapFailingForAnotherReasonIsNotTheGap() {
        Map<String, String> gaps = Map.of("2.1.1/registry/tools-in-order", "tool-registry-2x|expected: <87>");
        assertDoesNotThrow(() -> KnownGaps.check(gaps, "2.1.1", "registry", "tools-in-order",
                () -> assertEquals(87, 86)));
        AssertionFailedError e = assertThrows(AssertionFailedError.class, () -> KnownGaps.check(gaps, "2.1.1",
                "registry", "tools-in-order", () -> fail("a different failure")));
        assertTrue(e.getMessage().contains("failed for another reason"), e.getMessage());
    }

    /** A gap to exercise the mechanism with, since none is open. */
    static final Map<String, String> SAMPLE = Map.of("2.1.1/registry/tools-in-order", "tool-registry-2x");

    @Test
    void aListedCaseMustStillFail() throws Throwable {
        String key = SAMPLE.keySet().iterator().next();
        String[] p = key.split("/", 3);
        // Still failing: the gap holds, so check passes.
        KnownGaps.check(SAMPLE, p[0], p[1], p[2], () -> fail("still diverges"));
        // Now passing: the gap closed, so check fails and asks for the entry to go.
        AssertionFailedError e = assertThrows(AssertionFailedError.class, () -> KnownGaps.check(SAMPLE, p[0], p[1], p[2], () -> {
        }));
        assertTrue(e.getMessage().contains("gap fixed: remove KnownGaps entry " + key), e.getMessage());
    }

    @Test
    void aListedCaseThatCrashesIsNotTheGap() {
        String key = SAMPLE.keySet().iterator().next();
        String[] p = key.split("/", 3);
        assertThrows(AssertionFailedError.class, () -> KnownGaps.check(SAMPLE, p[0], p[1], p[2], () -> {
            throw new IllegalStateException("a parser crash is a failure, not the gap");
        }));
    }

    @Test
    void anUnlistedCaseRunsDirectly() {
        assertThrows(AssertionFailedError.class, () -> KnownGaps.check("1.17.0", "detect", "claude", () -> fail("real")));
    }
}
