package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.model.DeltaSpecOperation;
import com.johnnyblabs.openspec.model.SpecSyncResult;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Where a change's delta specs stand before archiving, as the archive workflow assesses each capability (2.3.0
 * {@code templates/workflows/archive-change.js}, step 4; the three-way question from 1.13.1). Read from the sync
 * preview ({@link SpecSyncService#computeSync}), so it follows the CLI's own merge when one runs, else the plugin's.
 * <ul>
 *   <li>{@link State#BLOCKED}: a capability with no main spec whose delta has MODIFIED or RENAMED requirements, or
 *       REMOVED ones and no ADDED, unless the merge reads it as already retired (the change declares
 *       {@code retire_capabilities}, from 1.8). The CLI's archive refuses these on every release. A delta with no
 *       requirement the merge can read is left to the archive, whose validation refuses it whether or not it
 *       syncs.</li>
 *   <li>{@link State#ALREADY_SYNCED}: nothing is refused and a sync would change no main spec. Faithful from 1.7,
 *       where a merge that is already applied became a no-op; below 1.7 the release refuses it, so it reads as
 *       {@link State#NEEDS_SYNC} there, and its sync fails as the CLI's does.</li>
 *   <li>{@link State#NEEDS_SYNC}: everything else, including a merge the CLI refuses for another reason, as the
 *       workflow offers a sync there too and reports the failure.</li>
 * </ul>
 * Pure: no disk, no platform.
 */
public record SyncAssessment(State state, List<Blocked> blocked, List<String> retiring, List<String> refusals) {

    public enum State { NEEDS_SYNC, BLOCKED, ALREADY_SYNCED }

    /** A capability that can't be synced, with the workflow's reason. */
    public record Blocked(String capability, String reason) {
    }

    /** The workflow's reason for a MODIFIED or RENAMED delta against a missing main spec. */
    static final String ONLY_ADDED = "only ADDED requirements can create a new main spec";
    /** The workflow's reason for a REMOVED-only delta against a missing main spec. */
    static final String NOTHING_TO_REMOVE_FROM = "there is no main spec to remove from";

    public SyncAssessment {
        blocked = List.copyOf(blocked);
        retiring = List.copyOf(retiring);
        refusals = List.copyOf(refusals);
    }

    public SyncAssessment(State state, List<Blocked> blocked, List<String> retiring) {
        this(state, blocked, retiring, List.of());
    }

    /** A change with no delta specs: nothing to assess. */
    public static final SyncAssessment NONE = new SyncAssessment(State.NEEDS_SYNC, List.of(), List.of());

    /**
     * The assessment of a sync preview for {@code release}, the one whose archive the preview follows. Below 1.7 an
     * applied delta is re-applied and refused ({@link ArchiveRules#reappliesWrittenDeltas}), so nothing reads as
     * already synced there.
     */
    public static SyncAssessment of(List<SpecSyncResult> results, @org.jetbrains.annotations.Nullable String release) {
        List<Blocked> blocked = new ArrayList<>();
        List<String> retiring = new ArrayList<>();
        List<String> refusals = new ArrayList<>();
        boolean changes = false;
        for (SpecSyncResult r : results) {
            if (r.retired()) retiring.add(r.capabilityName());
            Set<DeltaSpecOperation.OperationType> types = EnumSet.noneOf(DeltaSpecOperation.OperationType.class);
            for (DeltaSpecOperation op : r.appliedOperations()) types.add(op.type());
            boolean missing = r.originalContent() == null;
            if (missing && (types.contains(DeltaSpecOperation.OperationType.MODIFIED)
                    || types.contains(DeltaSpecOperation.OperationType.RENAMED))) {
                blocked.add(new Blocked(r.capabilityName(), ONLY_ADDED));
                continue;
            }
            if (missing && types.contains(DeltaSpecOperation.OperationType.REMOVED)
                    && !types.contains(DeltaSpecOperation.OperationType.ADDED)) {
                // Already retired when the merge accepts it (a declared marker, from 1.8): it writes nothing.
                if (r.refused()) blocked.add(new Blocked(r.capabilityName(), NOTHING_TO_REMOVE_FROM));
                continue;
            }
            if (r.refused()) refusals.addAll(r.refusals());
            if (r.refused() || r.hasChanges()) changes = true;
        }
        boolean reapplies = ArchiveRules.of(release).reappliesWrittenDeltas();
        State state = !blocked.isEmpty() ? State.BLOCKED
                : changes || !retiring.isEmpty() || results.isEmpty() || reapplies ? State.NEEDS_SYNC : State.ALREADY_SYNCED;
        return new SyncAssessment(state, blocked, retiring, refusals);
    }
}
