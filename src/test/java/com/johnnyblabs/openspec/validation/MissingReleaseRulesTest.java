package com.johnnyblabs.openspec.validation;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A missing release (a CLI whose version can't be read) counts as the newest for the release-introduced delta
 * rules, as the merge counts it, so it never makes the validator stricter than the target. On 1.12.0 a `*` REMOVED
 * bullet is not an entry (captured: validator-rules removed-star), on the target it is.
 */
class MissingReleaseRulesTest {

    static final String STAR_REMOVED = "## REMOVED Requirements\n\n* `### Requirement: Old`\n";

    static List<String> rules(String release) {
        List<ValidationIssue> issues = new ArrayList<>();
        BuiltInValidator.validateDeltaContent(STAR_REMOVED, "demo/spec.md", issues, release, null);
        return issues.stream().map(ValidationIssue::rule).toList();
    }

    @Test
    void aMissingReleaseReadsBulletsAsTheTargetDoes() {
        assertTrue(rules("1.12.0").contains("delta-no-entries"), "1.12.0 reads only - bullets");
        assertFalse(rules("2.2.0").contains("delta-no-entries"));
        assertEquals(rules("2.2.0"), rules(null), "no release: the target's rules");
    }

    @Test
    void theHelperCountsAMissingReleaseAsTheNewest() {
        assertTrue(ValidationRelease.from(null, ValidationRelease.SKIP_SPECS));
        assertFalse(ValidationRelease.from("1.6.0", ValidationRelease.SKIP_SPECS));
        assertTrue(ValidationRelease.from("1.7.0", ValidationRelease.SKIP_SPECS));
    }
}
