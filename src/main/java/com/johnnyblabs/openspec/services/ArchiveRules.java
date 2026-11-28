package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.util.CliVersion;
import org.jetbrains.annotations.Nullable;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.regex.Pattern;

/**
 * How an OpenSpec release names an archive folder and when it refuses one that already exists, as the released
 * {@code dist/core/archive.js} and bulk-archive workflow template do. A {@code null} release means no CLI: the plugin
 * then follows its target release, whose rules are the newest below.
 */
public final class ArchiveRules {

    /**
     * 1.7.0 keeps a name that already starts with a date, and dates the folder in local time ({@code formatLocalDate},
     * {@code dist/core/archive.js:460-462}). Through 1.6 it is always {@code toISOString()}'s UTC date ({@code 1.6.0 :467}).
     */
    static final String KEEPS_DATED_NAME = "1.7.0";
    /**
     * 1.8.0 checks the target ({@code assertArchiveDestinationAvailable}, {@code dist/core/archive.js:1111}) before it
     * writes any spec ({@code :1354}), on every path ({@code --skip-specs}, {@code --json} or not). Through 1.7 the check
     * follows the spec writes ({@code 1.7.0 :434} then {@code :464}).
     */
    static final String CHECKS_TARGET_FIRST = "1.8.0";
    /**
     * 1.13.1's bulk-archive template adds step 3d ({@code dist/core/templates/workflows/bulk-archive-change.js:94-97}):
     * an existing target, or two selected changes resolving to the same one, are Blocked before any spec is written,
     * worded {@link #WORKFLOW_EXISTS}. 1.13.0 has no such step.
     */
    static final String BLOCKS_SHARED_TARGET = "1.13.1";

    /**
     * 1.7.0 skips a delta already in the main spec ("already in sync", {@code dist/core/specs-apply.js:291}). Through 1.6 a
     * second archive with sync re-applies it and the merge refuses ({@code 1.6.0 specs-apply.js:228-229}; captured as
     * {@code existing-target-already-applied} on 1.3.1 to 1.6.0).
     */
    static final String SKIPS_APPLIED_DELTAS = "1.7.0";

    /** The bulk-archive template's wording for an existing or shared target (1.3.0 to 2.2.0). */
    public static final String WORKFLOW_EXISTS = "Archive directory already exists";

    private static final Pattern DATED_NAME = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}-");

    private final @Nullable String release;

    private ArchiveRules(@Nullable String release) {
        this.release = release;
    }

    /** The rules of {@code release}, or of the target release when it is {@code null}. */
    public static ArchiveRules of(@Nullable String release) {
        return new ArchiveRules(release);
    }

    private boolean atLeast(String version) {
        return release == null || CliVersion.atLeast(release, version);
    }

    /**
     * The archive folder for {@code change}. Before 1.7: the UTC date, a hyphen and the name, always. From 1.7: the
     * local date and the name, or the name unchanged when it already starts with a date.
     */
    public String targetName(String change, Clock clock) {
        if (!atLeast(KEEPS_DATED_NAME)) {
            return LocalDate.now(clock.withZone(ZoneOffset.UTC)) + "-" + change;
        }
        return DATED_NAME.matcher(change).find() ? change : LocalDate.now(clock) + "-" + change;
    }

    /** {@link #targetName(String, Clock)} for a given date, already in the zone the release dates by. */
    public String targetName(String change, LocalDate date) {
        return atLeast(KEEPS_DATED_NAME) && DATED_NAME.matcher(change).find() ? change : date + "-" + change;
    }

    /** Whether the release refuses an existing target before writing any spec (1.8 and later). */
    public boolean checksTargetFirst() {
        return atLeast(CHECKS_TARGET_FIRST);
    }

    /** Whether a second archive with sync, after the first wrote the specs, would be refused by the merge (before 1.7). */
    public boolean reappliesWrittenDeltas() {
        return !atLeast(SKIPS_APPLIED_DELTAS);
    }

    /** Whether Bulk Archive blocks two selected changes that resolve to the same folder (1.13.1 and later). */
    public boolean blocksSharedTarget() {
        return atLeast(BLOCKS_SHARED_TARGET);
    }

    /**
     * How Bulk Archive words an existing target it blocks early: the workflow's text from 1.13.1, the archive's own
     * refusal before that. From 1.8 to 1.13.0 the workflow itself has no early check (it syncs, then fails the move);
     * the early block follows {@code openspec archive}, which refuses before writing from 1.8, so the files end the
     * same. Recorded as a deliberate difference in docs/cli-parity.md. A change both existing and shared gets the
     * shared reason, which names the other change.
     */
    public String bulkExistsReason(String target) {
        return blocksSharedTarget() ? WORKFLOW_EXISTS + ": " + target : ChangeService.archiveExistsMessage(target);
    }

    /** How Bulk Archive words a change that shares its folder with {@code other}: the workflow's text, then the names. */
    public static String sharedTargetReason(String target, String other) {
        return WORKFLOW_EXISTS + ": " + target + " (also the target of " + other + ")";
    }
}
