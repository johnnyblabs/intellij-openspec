package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.util.UpdatePlanParser.Change;
import com.johnnyblabs.openspec.util.UpdatePlanParser.Failure;
import com.johnnyblabs.openspec.util.UpdatePlanParser.GlobalChange;
import com.johnnyblabs.openspec.util.UpdatePlanParser.GlobalSkills;
import com.johnnyblabs.openspec.util.UpdatePlanParser.Note;
import com.johnnyblabs.openspec.util.UpdatePlanParser.Plan;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Everything the update preview shows, worked out from a plan so the rules can be tested without Swing:
 * <ul>
 *   <li>a summary of the changes by action;</li>
 *   <li>the notes, with the legacy tool-directory move flagged;</li>
 *   <li>the failures;</li>
 *   <li>in-project changes grouped by tool (the focus tool first, then by name; deletes first within a group);</li>
 *   <li>one "Outside this project" group last;</li>
 *   <li>whether the plan is the move to OpenSpec 2 ({@link UpdateMigration}): then the shared skills, the replaced
 *       skill copies and the command files each form one group, ahead of the tools' groups;</li>
 *   <li>the files the update would delete or overwrite that OpenSpec can't confirm as its own
 *       ({@link UpdateMigration#atRiskFiles}, read before the preview opens);</li>
 *   <li>the machine-wide skills the update plans (CLI 2.4.1's {@code globalSkills}), with whether Apply writes them;</li>
 *   <li>whether the plan is guarded: a machine-wide skill that isn't {@code clean} makes a non-interactive update
 *       fail, so Apply is replaced by Update in Terminal and Discard Edits ({@link #guarded()});</li>
 *   <li>whether this is the forced plan ({@code update --dry-run --force}), applied only after the user confirms
 *       discarding the edits it names;</li>
 *   <li>whether Apply is allowed and whether Cancel is the default button. With files at risk, Apply also needs the
 *       user's confirmation that they backed them up ({@link #canApply}).</li>
 * </ul>
 */
public record UpdatePreviewModel(String summary, List<NoteRow> notes, List<Failure> failures, List<Group> groups,
                                 @Nullable String focusTool, boolean applyEnabled, boolean cancelIsDefault,
                                 boolean migration, List<UpdateMigration.AtRisk> atRisk, @Nullable Global global,
                                 boolean asks, boolean forced) {

    public static final String OUTSIDE_PROJECT = "Outside this project";
    /** The plan's tool value for untouched files an earlier release left where no tool reads them (CLI 1.17.0+). */
    public static final String EARLIER_RELEASE_TOOL = "earlier-release";
    /** How the preview names the {@link #EARLIER_RELEASE_TOOL} group. */
    public static final String EARLIER_RELEASE_LABEL = "Left by an earlier OpenSpec release";
    /** The migration's groups, keyed (in {@link Group#tool()}) by how the preview names them. */
    public static final String SHARED_SKILLS_GROUP = "Shared skills (.agents/skills)";
    public static final String REPLACED_COPIES_GROUP = "Skill copies replaced by the shared copy";
    public static final String COMMAND_FILES_GROUP = "Command files (OpenSpec 2 installs skills only)";
    /** The banner a migration plan shows above its changes. */
    public static final String MIGRATION_BANNER = "This update moves the project to OpenSpec 2: one shared copy of each "
            + "skill in .agents/skills, linked from the tool folders that need it, and no command files.";
    public static final String FAILURES_EXPLANATION =
            "openspec update stops at the first tool it can't update, so fix these before applying.";

    /**
     * The notes shown as warnings: the legacy tool-directory move (done without asking), the refresh and removal of the
     * skills shared by every project on the machine (CLI 2.1), and replaced edits in a shared copy (2.0.0).
     */
    public static final java.util.Set<String> WARNING_NOTES = java.util.Set.of(
            com.johnnyblabs.openspec.util.UpdatePlanParser.LEGACY_TOOL_DIRECTORIES, "global-skills", "removed-skills",
            "edited-skills");

    /** How the preview names the machine-wide skills group. */
    public static final String GLOBAL_GROUP = "This machine's OpenSpec skills (shared by every project)";
    /** Said of the machine-wide skills when the update writes them ({@code write: definite}). */
    public static final String GLOBAL_APPLY_WRITES = "Apply updates these machine-wide skills.";
    /**
     * Said of a plan without the {@code global-skills} note: its machine-wide changes describe an alternative a
     * terminal user can choose (upstream's "If you switch to global skills:"), which Apply doesn't make.
     */
    public static final String GLOBAL_IF_SWITCHED = "If you switch to global skills, these change. "
            + "Apply leaves the machine-wide skills unchanged.";
    /** As {@link #GLOBAL_IF_SWITCHED}, when setup hasn't chosen tools yet ({@code toolSelectionPending}). */
    public static final String GLOBAL_IF_SET_UP = "If you set up global skills, these change. Only shared files are "
            + "shown: setup checks tool folders for edits after you choose your tools. "
            + "Apply leaves the machine-wide skills unchanged.";
    /** Said of them in the forced plan. */
    public static final String GLOBAL_FORCED_WRITES = "The update rewrites these machine-wide skills, including the "
            + "marked files.";
    /** The banner of a guarded plan; its first sentences are the CLI's own. */
    public static final String GUARD_WARNING = "These files are shared across projects. They contain edits or could "
            + "not be verified, so openspec update won't change the machine-wide skills without approval, and Apply "
            + "isn't offered. Update in a terminal to review the changes, or discard them.";
    /** Said when a terminal run would ask ({@code asks}) and nothing is guarded. */
    public static final String ASKS_LINE = "At a terminal, openspec update would ask before some of these steps. "
            + "Apply makes the choices listed here.";
    /** The forced plan's heading. */
    public static final String FORCED_WARNING = "These files are shared across projects. They contain edits or could "
            + "not be verified. openspec update --force discards those changes, and also removes legacy files without "
            + "asking. Save your edits outside the listed skill folders before continuing. Every file it changes is "
            + "listed here.";
    /** The confirmation the forced plan's Apply waits for (the CLI's own question, as a statement). */
    public static final String DISCARD_CONFIRM = "Discard these changes and update the global skills";

    /**
     * The machine-wide skill changes, in the CLI's order, with what the preview says about them. {@code direct} is a
     * plan with the {@code global-skills} note: the update itself refreshes these, rather than describing a switch.
     */
    public record Global(List<GlobalChange> changes, String wording, boolean direct) {
        public String label() {
            return GLOBAL_GROUP + " (" + changes.size() + ")";
        }
    }

    /** How a row names an edit state other than {@code clean}, or {@code null} for a clean file. */
    public static @Nullable String editLabel(GlobalChange change) {
        if (change.clean()) return null;
        return switch (change.edit()) {
            case "edited" -> "contains edits";
            case "unknown" -> "could not be verified";
            default -> "edit state: " + change.edit();
        };
    }

    /** A note to show; {@code warning} marks a note in {@link #WARNING_NOTES}. */
    public record NoteRow(String code, String message, boolean warning) {
    }

    /** {@code tool} is the tool's id, or {@link #OUTSIDE_PROJECT} for the outside group. */
    public record Group(String tool, boolean outsideProject, List<Change> changes) {
        /** The tool's id and count; the earlier-release sweep is named in words rather than by its tool value. */
        public String label() {
            String name = !outsideProject && EARLIER_RELEASE_TOOL.equals(tool) ? EARLIER_RELEASE_LABEL : tool;
            return name + " (" + changes.size() + ")";
        }
    }

    private static final List<String> ACTION_ORDER = List.of("delete", "update", "add");

    public static UpdatePreviewModel of(Plan plan, @Nullable String focusTool) {
        return of(plan, focusTool, null);
    }

    /** As {@link #of(Plan, String)}, for a plan from CLI {@code cliVersion} (null when unknown: never a migration). */
    public static UpdatePreviewModel of(Plan plan, @Nullable String focusTool, @Nullable String cliVersion) {
        return of(plan, focusTool, cliVersion, List.of());
    }

    /** As {@link #of(Plan, String, String)}, with the files at risk already read from the project. */
    public static UpdatePreviewModel of(Plan plan, @Nullable String focusTool, @Nullable String cliVersion,
                                        List<UpdateMigration.AtRisk> atRisk) {
        return of(plan, focusTool, cliVersion, atRisk, false);
    }

    /** As {@link #of(Plan, String, String, List)}; {@code forced} marks the plan of {@code update --dry-run --force}. */
    public static UpdatePreviewModel of(Plan plan, @Nullable String focusTool, @Nullable String cliVersion,
                                        List<UpdateMigration.AtRisk> atRisk, boolean forced) {
        List<NoteRow> notes = plan.notes().stream()
                .map(n -> new NoteRow(n.code(), n.message(), WARNING_NOTES.contains(n.code())))
                .toList();

        boolean migration = UpdateMigration.isMigration(plan, cliVersion);
        Map<String, List<Change>> migrationGroups = new LinkedHashMap<>();
        if (migration) {
            List.of(SHARED_SKILLS_GROUP, REPLACED_COPIES_GROUP, COMMAND_FILES_GROUP)
                    .forEach(g -> migrationGroups.put(g, new ArrayList<>()));
        }
        Map<String, List<Change>> byTool = new TreeMap<>();
        List<Change> outside = new ArrayList<>();
        for (Change c : plan.changes()) {
            if (c.outsideProject()) {
                outside.add(c);
                continue;
            }
            String group = migration ? migrationGroup(UpdateMigration.kind(c)) : null;
            if (group != null) {
                migrationGroups.get(group).add(c);
            } else {
                byTool.computeIfAbsent(c.tool(), t -> new ArrayList<>()).add(c);
            }
        }
        Map<String, List<Change>> ordered = new LinkedHashMap<>();
        if (focusTool != null && byTool.containsKey(focusTool)) {
            ordered.put(focusTool, byTool.remove(focusTool));
        }
        ordered.putAll(byTool);

        List<Group> groups = new ArrayList<>();
        migrationGroups.forEach((name, changes) -> {
            if (!changes.isEmpty()) groups.add(new Group(name, false, sorted(changes)));
        });
        ordered.forEach((tool, changes) -> groups.add(new Group(tool, false, sorted(changes))));
        if (!outside.isEmpty()) {
            groups.add(new Group(OUTSIDE_PROJECT, true, sorted(outside)));
        }

        Global global = global(plan, forced);
        // A direct refresh's machine-wide deletes are real deletes too; a switch preview's are only described.
        boolean deletes = plan.changes().stream().anyMatch(c -> c.action().equals("delete"))
                || global != null && global.direct() && global.changes().stream().anyMatch(c -> c.action().equals("delete"));
        String summary = summary(plan.changes());
        if (global != null && plan.changes().isEmpty()) summary = "No file changes in this project";
        return new UpdatePreviewModel(summary, notes, plan.failures(), List.copyOf(groups), focusTool,
                plan.failures().isEmpty(), deletes || forced, migration, List.copyOf(atRisk), global, plan.asks(),
                forced);
    }

    /** The plan note of a direct refresh of the machine-wide skills. */
    public static final String GLOBAL_SKILLS_NOTE = "global-skills";

    private static @Nullable Global global(Plan plan, boolean forced) {
        GlobalSkills skills = plan.globalSkills();
        if (skills == null || skills.changes().isEmpty()) return null;
        boolean direct = plan.hasNote(GLOBAL_SKILLS_NOTE);
        // On a direct refresh the edit states decide, as they decide the guard (upstream's write follows them too).
        boolean unclean = skills.changes().stream().anyMatch(c -> !c.clean());
        String wording = forced ? GLOBAL_FORCED_WRITES
                : !direct ? (skills.toolSelectionPending() ? GLOBAL_IF_SET_UP : GLOBAL_IF_SWITCHED)
                : unclean ? GUARD_WARNING : GLOBAL_APPLY_WRITES;
        return new Global(skills.changes(), wording, direct);
    }

    /**
     * Whether the plan is guarded: outside the forced plan, a direct refresh of the machine-wide skills (the
     * {@code global-skills} note) with a change whose file isn't {@code clean}. That is the CLI's own rule
     * ({@code needsApproval = !force && changes.some(edit !== 'clean')}, reached only on a direct refresh): a
     * non-interactive update then exits 1 and leaves them unchanged, so Apply isn't offered. A plan without the note lists
     * them as what switching to global skills would change, and its update succeeds.
     */
    public boolean guarded() {
        return !forced && global != null && global.direct() && global.changes().stream().anyMatch(c -> !c.clean());
    }

    /** The files whose changes the forced plan discards; empty outside the forced plan. */
    public List<GlobalChange> lostEdits() {
        return forced && global != null && global.direct()
                ? global.changes().stream().filter(c -> !c.clean()).toList() : List.of();
    }

    /** The {@link #ASKS_LINE}, shown when a terminal run would ask and the plan isn't guarded or forced. */
    public @Nullable String asksLine() {
        return asks && !forced && !guarded() ? ASKS_LINE : null;
    }

    /** Whether the preview offers Update in Terminal: on a guarded plan, and beside Apply when a terminal run would ask. */
    public boolean offersTerminal() {
        return guarded() || asksLine() != null;
    }

    /** The heading of the at-risk warning. */
    public static final String AT_RISK_WARNING = "OpenSpec can't confirm it generated these files. "
            + "Update will delete or overwrite them and keep no copy.";
    /** The confirmation Apply waits for when files are at risk. */
    public static final String BACKED_UP = "I've backed up these files";

    /** Whether Apply may run: no failures, and, when files are at risk, the user confirmed they backed them up. */
    public boolean canApply(boolean backedUp) {
        return canApply(backedUp, false);
    }

    /**
     * As {@link #canApply(boolean)}; never on a guarded plan, and on the forced plan only once the user confirmed
     * discarding the edits ({@code discardConfirmed}).
     */
    public boolean canApply(boolean backedUp, boolean discardConfirmed) {
        return applyEnabled && !guarded() && (atRisk.isEmpty() || backedUp) && (!forced || discardConfirmed);
    }

    /** The migration group a change of {@code kind} belongs to, or {@code null} for its tool's group. */
    private static @Nullable String migrationGroup(UpdateMigration.Kind kind) {
        return switch (kind) {
            case SHARED -> SHARED_SKILLS_GROUP;
            case REPLACED_COPY -> REPLACED_COPIES_GROUP;
            case COMMAND_FILE -> COMMAND_FILES_GROUP;
            case LINK, OTHER -> null;
        };
    }

    /** A link's row text, {@code <path> → .agents/skills/<skill>}, or {@code null} for a change that isn't a link. */
    public static @Nullable String linkRow(Change change) {
        return UpdateMigration.kind(change) == UpdateMigration.Kind.LINK
                ? change.path() + " \u2192 " + UpdateMigration.linkTarget(change) : null;
    }

    private static List<Change> sorted(List<Change> changes) {
        return changes.stream().sorted(Comparator.comparingInt(UpdatePreviewModel::actionRank)
                .thenComparing(Change::path)).toList();
    }

    private static int actionRank(Change c) {
        int i = ACTION_ORDER.indexOf(c.action());
        return i < 0 ? ACTION_ORDER.size() : i;
    }

    /** "24 changes: 12 deletes, 12 adds", or "No file changes" when the plan only has notes or failures. */
    static String summary(List<Change> changes) {
        if (changes.isEmpty()) {
            return "No file changes";
        }
        Map<String, Integer> counts = new TreeMap<>(Comparator.comparingInt((String a) -> {
            int i = ACTION_ORDER.indexOf(a);
            return i < 0 ? ACTION_ORDER.size() : i;
        }).thenComparing(a -> a));
        changes.forEach(c -> counts.merge(c.action(), 1, Integer::sum));
        List<String> parts = new ArrayList<>();
        counts.forEach((action, n) -> parts.add(n + " " + action + (n == 1 ? "" : "s")));
        return changes.size() + (changes.size() == 1 ? " change: " : " changes: ") + String.join(", ", parts);
    }
}
