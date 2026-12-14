package com.johnnyblabs.openspec.util;

import org.junit.jupiter.api.function.Executable;
import org.opentest4j.AssertionFailedError;

import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The CLI 2.x cases the plugin doesn't handle yet, each named with the change that closes it.
 * <p>
 * The contract tests run over every captured CLI version. A case listed here still runs, and must still fail its
 * assertion: once the change that closes a gap lands, the case passes, {@link #check} fails, and the entry has to be
 * removed in that change. A gap can't be added without a reason, and a fixed one can't linger. Only an assertion
 * failure counts as the gap: any other exception (a reshaped fixture, a parser crash) fails the test as usual.
 * <p>
 * Keys are {@code <version>/<family>/<case>}. A value is {@code <closer>|<fragment>}: the change that closes the gap,
 * and text the case's failure message must contain, so a case that fails for another reason doesn't pass for the gap.
 * {@code KnownGapsTest} checks that every key names a real capture and every family reaches {@link #check}.
 */
public final class KnownGaps {

    /**
     * Key to the change that closes the gap, and the fragment its failure must show. The 2.x closers
     * ({@code skills-layout-2x}, {@code tool-registry-2x}, {@code detection-1x-release-rules}) closed every gap they
     * owned. The open ones are 2.4's, recorded by {@code cli-2-4-fixtures}: {@code store-dedicated-checkouts} (the
     * store map form), {@code change-metadata-preset} ({@code preset:} in {@code .openspec.yaml}) and
     * {@code update-global-skill-guard} (2.4.1's {@code globalSkills} in the update plan).
     */
    public static final Map<String, String> GAPS = new TreeMap<>(Map.ofEntries(
            // 2.4.0 rewords a malformed store declaration for the new map form; the resolver still says 2.3's words.
            storeMapWording("2.4.0", "malformed-pointer"), storeMapWording("2.4.1", "malformed-pointer"),
            storeMapWording("2.4.0", "empty-store-key"), storeMapWording("2.4.1", "empty-store-key"),
            storeMapWording("2.4.0", "store-marker-beside-malformed-pointer"),
            storeMapWording("2.4.1", "store-marker-beside-malformed-pointer"),
            // 2.4.0 makes .openspec.yaml's schema optional beside preset, so the no-schema reason is reworded.
            Map.entry("2.4.0/retire/marker-true-no-schema", "change-metadata-preset|(schema: Invalid input: expected string, received undefined).>"),
            Map.entry("2.4.1/retire/marker-true-no-schema", "change-metadata-preset|(schema: Invalid input: expected string, received undefined).>"),
            // 2.4.1's dry run lists the machine-wide skill changes under globalSkills; the plan reader drops them.
            globalSkills("earlier-release"), globalSkills("global-skills-added"), globalSkills("global-skills-removed"),
            globalSkills("legacy-one-edited"), globalSkills("legacy-unedited"), globalSkills("read-only-failure"),
            globalSkills("stale-skills")));

    private static Map.Entry<String, String> globalSkills(String caseName) {
        return Map.entry("2.4.1/update-global-skills/" + caseName,
                "update-global-skill-guard|the preview shows every global skill change the update plans");
    }

    private static Map.Entry<String, String> storeMapWording(String version, String scenario) {
        return Map.entry(version + "/store-root/" + scenario,
                "store-dedicated-checkouts|the store key must be a single store id string.>");
    }

    private KnownGaps() {
    }

    public static String key(String version, String family, String caseName) {
        return version + "/" + family + "/" + caseName;
    }

    /** Runs {@code assertion}: directly for a case that isn't a gap, expecting it to fail for one that is. */
    public static void check(String version, String family, String caseName, Executable assertion) throws Throwable {
        check(GAPS, version, family, caseName, assertion);
    }

    /** {@link #check} against {@code gaps}, so the mechanism can be tested while no gap is open. */
    static void check(Map<String, String> gaps, String version, String family, String caseName, Executable assertion)
            throws Throwable {
        String key = key(version, family, caseName);
        String value = gaps.get(key);
        if (value == null) {
            assertion.execute();
            return;
        }
        int bar = value.indexOf('|');
        String closer = bar < 0 ? value : value.substring(0, bar);
        String fragment = bar < 0 ? "" : value.substring(bar + 1);
        AssertionFailedError e = assertThrows(AssertionFailedError.class, assertion,
                "gap fixed: remove KnownGaps entry " + key + " (closed by " + closer + ")");
        String message = String.valueOf(e.getMessage());
        assertTrue(message.contains(fragment), "gap " + key + " (closed by " + closer + ") failed for another reason: "
                + message + "\n(expected the message to contain: " + fragment + ")");
    }
}
