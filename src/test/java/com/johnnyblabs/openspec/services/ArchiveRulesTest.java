package com.johnnyblabs.openspec.services;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;

/** {@link ArchiveRules} on each side of each boundary, with a clock whose local and UTC dates differ. */
class ArchiveRulesTest {

    /** UTC date 2026-10-17, local date 2026-10-18. */
    private static final Clock KIRITIMATI = Clock.fixed(Instant.parse("2026-10-17T12:00:00Z"), ZoneId.of("Pacific/Kiritimati"));

    @Test
    void before17TheFolderIsAlwaysPrefixedWithTheUtcDate() {
        assertEquals("2026-10-17-c1", ArchiveRules.of("1.6.0").targetName("c1", KIRITIMATI));
        assertEquals("2026-10-17-2026-01-02-c1", ArchiveRules.of("1.6.0").targetName("2026-01-02-c1", KIRITIMATI));
        assertEquals("2026-10-17-c1", ArchiveRules.of("1.3.0").targetName("c1", KIRITIMATI));
    }

    @Test
    void from17TheLocalDateNamesTheFolderAndADatedNameIsKept() {
        assertEquals("2026-10-18-c1", ArchiveRules.of("1.7.0").targetName("c1", KIRITIMATI));
        assertEquals("2026-01-02-c1", ArchiveRules.of("1.7.0").targetName("2026-01-02-c1", KIRITIMATI));
        assertEquals("2026-10-18-c1", ArchiveRules.of(null).targetName("c1", KIRITIMATI));
        assertEquals("2026-01-02-c1", ArchiveRules.of(null).targetName("2026-01-02-c1", KIRITIMATI));
    }

    @Test
    void theDatedOverloadFollowsTheReleaseToo() {
        java.time.LocalDate day = java.time.LocalDate.of(2026, 10, 17);
        assertEquals("2026-10-17-2026-01-02-c1", ArchiveRules.of("1.6.0").targetName("2026-01-02-c1", day));
        assertEquals("2026-01-02-c1", ArchiveRules.of("1.7.0").targetName("2026-01-02-c1", day));
    }

    @Test
    void aSecondSyncIsRefusedBefore17() {
        assertTrue(ArchiveRules.of("1.6.0").reappliesWrittenDeltas());
        assertFalse(ArchiveRules.of("1.7.0").reappliesWrittenDeltas());
        assertFalse(ArchiveRules.of(null).reappliesWrittenDeltas());
    }

    @Test
    void theTargetIsCheckedFirstFrom18() {
        assertFalse(ArchiveRules.of("1.3.1").checksTargetFirst());
        assertFalse(ArchiveRules.of("1.7.0").checksTargetFirst());
        assertTrue(ArchiveRules.of("1.8.0").checksTargetFirst());
        assertTrue(ArchiveRules.of("2.2.0").checksTargetFirst());
        assertTrue(ArchiveRules.of(null).checksTargetFirst());
    }

    @Test
    void aSharedFolderIsBlockedFrom1131() {
        assertFalse(ArchiveRules.of("1.13.0").blocksSharedTarget());
        assertTrue(ArchiveRules.of("1.13.1").blocksSharedTarget());
        assertTrue(ArchiveRules.of(null).blocksSharedTarget());
    }

    @Test
    void bulkWordingFollowsTheWorkflowFrom1131AndTheArchiveBefore() {
        assertEquals("Archive '2026-10-18-c1' already exists.", ArchiveRules.of("1.13.0").bulkExistsReason("2026-10-18-c1"));
        assertEquals("Archive directory already exists: 2026-10-18-c1", ArchiveRules.of("1.13.1").bulkExistsReason("2026-10-18-c1"));
        assertEquals("Archive directory already exists: 2026-10-18-x (also the target of x)",
                ArchiveRules.sharedTargetReason("2026-10-18-x", "x"));
    }
}
