package com.johnnyblabs.openspec.validation;

import com.intellij.openapi.project.Project;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.util.CliVersion;
import com.johnnyblabs.openspec.util.PluginVersions;
import org.jetbrains.annotations.Nullable;

/**
 * The OpenSpec CLI release whose rules the built-in validator follows: the detected CLI's version, or the plugin's
 * target release when no CLI is detected. A rule a release introduced applies only from that release
 * ({@link #has}); a detected version that can't be read as a release number satisfies no rule, the laxest outcome.
 */
public final class ValidationRelease {

    /** Long requirements are a warning (strict-failing) from here: main specs and ADDED deltas. */
    public static final String TOO_LONG = "1.14.1";
    /** A {@code *} or {@code +} bullet on a RENAMED {@code FROM:}/{@code TO:} line or a REMOVED entry is read from here. */
    public static final String RENAME_BULLETS = "1.13.0";
    /** A requirement outside every delta section, and an unpaired rename, are reported from here. */
    public static final String ORPHANS = "1.13.1";
    public static final String UNPAIRED_RENAMES = "1.13.1";
    /** From here an orphan under an unrecognized {@code ## ... Requirement(s)} header is an ERROR. */
    public static final String ORPHAN_ERRORS = "1.16.1";
    /**
     * From here {@code validate --all} validates an active change with no {@code proposal.md}: before it,
     * {@code getActiveChangeIds} skipped one; from it, {@code getAvailableChanges} takes every folder.
     */
    public static final String CHANGES_WITHOUT_PROPOSAL = "1.6.0";
    /**
     * From here {@code new change} completes the root it writes to: {@code specs/}, {@code changes/archive/}, and a
     * {@code config.yaml} naming the root's default schema when there is no config ({@code change-utils.js}
     * {@code createChange}, 1.5.0 lines 118-127).
     */
    public static final String NEW_CHANGE_COMPLETES_ROOT = "1.5.0";
    /**
     * From here {@code new change} writes {@code skip_specs: true} for a schema with no artifact that generates specs
     * ({@code change-utils.js} {@code createChange}, 1.10.0 line 123; {@code SchemaSpecsArtifact}).
     */
    public static final String NEW_CHANGE_SKIPS_SPECS = "1.10.0";
    /** {@code skip_specs} in a change's metadata, honored from here (with its conflict and metadata errors). */
    public static final String SKIP_SPECS = "1.7.0";
    /** A main spec's placeholder Purpose is reported from here. */
    public static final String PURPOSE_PLACEHOLDER = "1.11.0";
    /** From here a lowercase {@code tbd}/{@code todo} is a placeholder only when punctuation follows it. */
    public static final String PURPOSE_MARKER_CASE = "1.13.2";
    /** From here a heading's closing {@code #} sequence is dropped, so {@code ## Purpose ##} is the Purpose. */
    public static final String CLOSING_HEADING_HASHES = "1.16.1";
    /** A scenario needs a trigger and an outcome from here. */
    public static final String SCENARIO_STEPS = "1.16.0";
    /** A MODIFIED requirement that grows past the limit, and delta front matter, from here. */
    public static final String MODIFIED_GROWTH = "2.1.1";
    public static final String DELTA_FRONT_MATTER = "2.1.1";
    /**
     * A new main spec's layout and the delta Purpose reader, from here: a blank line after {@code ## Purpose}, a
     * byte-order mark dropped, and the delta's front matter read past (left out of the merge, with a warning).
     */
    public static final String NEW_SPEC_LAYOUT = "2.1.1";
    /**
     * From here {@code config.yaml} is parsed without its top-level {@code lifecycle:} block, so a YAML problem only
     * the block holds no longer makes the file unparseable ({@code project-config.js} {@code parseConfigYaml}).
     */
    public static final String LIFECYCLE_BLOCK_APART = "2.3.0";

    private ValidationRelease() {
    }

    /** The release followed in {@code project}. Cheap: reads the detection snapshot and a cached target. */
    public static @Nullable String followed(Project project) {
        CliDetectionService detection = project.getService(CliDetectionService.class);
        if (detection != null && detection.isAvailable()) return detection.getDetectedVersion();
        return Target.VERSION;
    }

    /** The plugin's target release, read once from the build's properties. */
    private static final class Target {
        static final String VERSION = PluginVersions.targetCliVersion();
    }

    /** Whether {@code release} has a rule introduced in {@code since}. */
    public static boolean has(@Nullable String release, String since) {
        return release != null && CliVersion.atLeast(release, since);
    }

    /**
     * Whether {@code release} has the behavior introduced in {@code since}, a missing release (a CLI whose version
     * can't be read) counting as the newest, as the merge counts it. For rules where the newer behavior is the laxer
     * one (bullets, {@code skip_specs}), so an unreadable version never makes the validator stricter than the target.
     */
    public static boolean from(@Nullable String release, String since) {
        return release == null || CliVersion.atLeast(release, since);
    }

    /**
     * Whether {@code release} reads {@code config.yaml} without its {@code lifecycle:} block. A missing release counts as
     * the newest, so it reads as the target does (2.3.0 is laxer for most files, stricter for an alias outside the block
     * to an anchor inside it).
     */
    public static boolean readsLifecycleApart(@Nullable String release) {
        return from(release, LIFECYCLE_BLOCK_APART);
    }
}
