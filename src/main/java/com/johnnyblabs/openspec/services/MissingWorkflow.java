package com.johnnyblabs.openspec.services;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.intellij.notification.NotificationAction;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.project.Project;
import com.johnnyblabs.openspec.services.AiToolRegistry.AiTool;
import com.johnnyblabs.openspec.util.OpenSpecNotifier;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * What the plugin does when the user's AI tool lacks the workflow a handoff needs, and what it tells them.
 * <p>
 * From CLI 2.3 the agent's {@code openspec} router skill rules that when the skill for a step is unavailable, the agent
 * stops and names the skill to add rather than substitute another workflow ({@code dist/core/templates/workflows/router.js}).
 * 2.2's router told it to carry on instead, through {@code references/without-skills.md}, which 2.3 no longer ships.
 * The plugin adopts the rule deliberately: {@link #stops} reads which router the agent has, and the notice gives the
 * remedy for the cause ({@link #cause}).
 */
public final class MissingWorkflow {

    /** The router skill's folder name (2.2+). */
    static final String ROUTER = WorkflowInvocation.ROUTER_SKILL;
    /** The router reference 2.2 ships and 2.3 doesn't: the agent carried on without the skill while it was there. */
    static final String CARRY_ON_REFERENCE = "references/without-skills.md";

    static final String UPDATE_ACTION_ID = "OpenSpec.Update";
    static final String MANAGE_TOOLS_ACTION_ID = "OpenSpec.ManageTools";
    /** Not an action id: {@link #show} opens the plugin's settings, where Config Profile is. */
    static final String SETTINGS = "settings";
    public static final String PROFILE_SETTINGS = "Settings → Tools → OpenSpec → Config Profile";

    private MissingWorkflow() {
    }

    /** Why the workflow is missing, which decides the remedy. */
    public enum Cause {
        /** No OpenSpec CLI: adding a workflow needs it. */
        NO_CLI,
        /** Another tool has the workflow, so the selected one was never set up (2.3 tools share one skill set). */
        OTHER_TOOL,
        /**
         * No profile is saved and the project has skills of its own: {@code update}'s one-time migration would save the
         * workflows the project has as the profile and lock the gap in. Machine-wide skills aren't scanned by it.
         */
        NO_PROFILE,
        /** The saved profile leaves the workflow out. */
        PROFILE_LACKS,
        /** The saved profile has it, but OpenSpec hasn't generated it: {@code update} adds it. */
        NOT_GENERATED
    }

    /** A notice's text and its one button (action text and id), or none. */
    public record Notice(String text, @Nullable String actionText, @Nullable String actionId) {
    }

    // --- The router rule ---

    /**
     * Whether a handoff that finds no workflow stops instead of sending the plugin's own prompt: the project's router
     * skill (the project's, else the machine's) comes from 2.3 or later. No router found (before 2.2, or machine skills
     * not read yet) continues, so a cache that hasn't loaded never causes a false stop. Reads the disk: off the EDT.
     */
    public static boolean stops(Project project) {
        String base = project.getBasePath();
        if (base == null) return false;
        GlobalSkillsCache cache = GlobalSkillsCache.getInstance(project);
        AiToolDetectionService tools = project.getService(AiToolDetectionService.class);
        return stops(Path.of(base), cache != null ? cache.snapshot() : HomeSkills.NONE,
                tools == null ? null : tools.detectedCliVersion(), () -> tools != null && tools.projectHasOwnSkills());
    }

    /**
     * {@link #stops(Project)} for a project folder, the machine's skills and the detected CLI. It stops only when a
     * router is found and none carries {@link #CARRY_ON_REFERENCE}: a 2.2 router anywhere means the agent carries on.
     */
    public static boolean stops(Path project, HomeSkills home, @Nullable String cliVersion,
                                BooleanSupplier projectHasOwnSkills) {
        List<Path> routers = routers(project, home, cliVersion, projectHasOwnSkills);
        if (routers.isEmpty()) return false;
        for (Path router : routers) {
            if (Files.isRegularFile(router.resolveSibling(CARRY_ON_REFERENCE))) return false;
        }
        return true;
    }

    /** The router {@code SKILL.md} files the release counts: the project's for any tool, else the machine's. */
    static List<Path> routers(Path project, HomeSkills home, @Nullable String cliVersion,
                              BooleanSupplier projectHasOwnSkills) {
        SkillLocator.Lookup lookup = new SkillLocator.Lookup(project, home, cliVersion, projectHasOwnSkills);
        List<Path> found = new ArrayList<>();
        for (AiTool tool : AiToolRegistry.all()) {
            Path file = lookup.findInProject(tool, ROUTER);
            if (file != null && !found.contains(file)) found.add(file);
        }
        if (!found.isEmpty()) return found;
        for (AiTool tool : AiToolRegistry.all()) {
            Path file = lookup.machine(tool, ROUTER, true);
            if (file != null && !found.contains(file)) found.add(file);
        }
        return found;
    }

    // --- The saved profile ---

    /**
     * Whether the CLI's global {@code config.json} has a profile saved, as upstream's one-time migration asks
     * ({@code computeProfileMigration}, {@code dist/core/migration.js}): no file, or no {@code profile} key, is none; a
     * file it can't read skips the migration, so it counts as saved. {@code config list} can't tell: it fills in
     * {@code profile: core}. Reads a file: off the EDT.
     */
    public static boolean profileSaved(Path globalConfig) {
        if (!Files.isRegularFile(globalConfig)) return false;
        try {
            JsonElement root = JsonParser.parseString(Files.readString(globalConfig, StandardCharsets.UTF_8));
            // A root that isn't an object makes the migration skip (it finds no config to read), so it counts as saved.
            return !root.isJsonObject() || root.getAsJsonObject().has("profile");
        } catch (Exception e) {
            return true;
        }
    }

    private static volatile @Nullable BooleanSupplier profileSavedForTest;

    /** Replaces the read of the machine's global config; {@code null} restores it. */
    @org.jetbrains.annotations.TestOnly
    public static void setProfileSavedForTest(@Nullable BooleanSupplier saved) {
        profileSavedForTest = saved;
    }

    /** {@link #profileSaved(Path)} for the CLI the plugin runs. Off the EDT. */
    public static boolean profileSaved() {
        BooleanSupplier override = profileSavedForTest;
        if (override != null) return override.getAsBoolean();
        return profileSaved(com.johnnyblabs.openspec.root.GlobalConfigPaths.configFile(CliMachineEnvironment.current(null)));
    }

    // --- The notice ---

    /**
     * Why {@code workflowId} is missing for {@code project}. {@code otherToolHasIt} is for a handoff to the selected
     * tool only; a lookup across every tool passes {@code false}. Reads the CLI's state: off the EDT.
     */
    public static Cause cause(Project project, String workflowId, boolean otherToolHasIt) {
        CliDetectionService cli = project.getService(CliDetectionService.class);
        WorkflowProfileService profile = project.getService(WorkflowProfileService.class);
        return cause(cli != null && cli.isAvailable(), otherToolHasIt, MissingWorkflow::profileSaved,
                () -> {
                    AiToolDetectionService tools = project.getService(AiToolDetectionService.class);
                    return tools != null && tools.projectHasOwnSkills();
                },
                () -> profile == null || profile.isWorkflowEnabled(workflowId));
    }

    /** {@link #cause(Project, String, boolean)} from its inputs; each check is asked only when it decides. */
    public static Cause cause(boolean cliAvailable, boolean otherToolHasIt, BooleanSupplier profileSaved,
                              BooleanSupplier projectHasOwnSkills, BooleanSupplier profileHasIt) {
        // Picking the tool that has it needs no CLI, so that remedy comes first.
        if (otherToolHasIt) return Cause.OTHER_TOOL;
        if (!cliAvailable) return Cause.NO_CLI;
        // The migration (updateProject's migrateIfNeeded) scans the project's own tools only: skills installed for the
        // machine are refreshed from the default profile, so update restores the workflow there.
        if (!profileSaved.getAsBoolean() && projectHasOwnSkills.getAsBoolean()) return Cause.NO_PROFILE;
        return profileHasIt.getAsBoolean() ? Cause.NOT_GENERATED : Cause.PROFILE_LACKS;
    }

    /**
     * The notice for {@code operation} (the action's name, e.g. "Apply") needing {@code workflowId} (e.g. "apply"), for
     * {@code cause}. {@code tool} is the selected tool, named for {@link Cause#OTHER_TOOL}.
     */
    public static Notice message(String operation, String workflowId, Cause cause, @Nullable String tool) {
        String needs = operation + " needs your AI tool's " + workflowId + " workflow, which ";
        return switch (cause) {
            case NO_CLI -> new Notice(needs + "this project doesn't have. Adding it needs the OpenSpec CLI.", null, null);
            case OTHER_TOOL -> new Notice(operation + " needs the " + workflowId + " workflow, which "
                    + (tool == null || tool.isBlank() ? "the selected tool" : tool) + " isn't set up with. Set it up in "
                    + "Manage AI Tools…, or pick a tool that has it, then retry.",
                    "Manage AI Tools…", MANAGE_TOOLS_ACTION_ID);
            case NO_PROFILE -> new Notice(needs + "this project doesn't have. No OpenSpec profile is saved, so Update "
                    + "OpenSpec… alone would save one without " + workflowId + ". Choose your workflows first in "
                    + PROFILE_SETTINGS + ", then update.", "Open Settings", SETTINGS);
            case PROFILE_LACKS -> new Notice(needs + "your OpenSpec profile leaves out. Add it in " + PROFILE_SETTINGS
                    + ", then update.", "Open Settings", SETTINGS);
            case NOT_GENERATED -> new Notice(needs + "this project doesn't have yet. Update OpenSpec… adds it; "
                    + "then retry.", "Update OpenSpec…", UPDATE_ACTION_ID);
        };
    }

    /** Shows {@code notice} as a warning titled {@code operation}, with its button. Any thread. */
    public static void show(Project project, String operation, Notice notice) {
        NotificationAction[] actions = notice.actionId() == null ? new NotificationAction[0]
                : SETTINGS.equals(notice.actionId()) ? new NotificationAction[] {OpenSpecNotifier.openSettingsAction()}
                : new NotificationAction[] {com.johnnyblabs.openspec.actions.ActionLauncher.notificationAction(
                        project, notice.actionText(), notice.actionId())};
        OpenSpecNotifier.notify(project, OpenSpecNotifier.GROUP_WORKFLOW, operation, notice.text(),
                NotificationType.WARNING, actions);
    }
}
