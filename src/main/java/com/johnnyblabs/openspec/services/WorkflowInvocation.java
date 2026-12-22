package com.johnnyblabs.openspec.services;

import com.intellij.openapi.project.Project;
import com.johnnyblabs.openspec.services.AiToolRegistry.AiTool;
import com.johnnyblabs.openspec.settings.OpenSpecSettings;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What a user types to run an OpenSpec workflow (e.g. {@code explore}, {@code update}) in their AI tool, by upstream's own
 * rules: the ones {@code openspec init}'s "getting started" hint applies ({@code core/init.js} {@code startHintLines},
 * built from {@code utils/command-references.js} and {@code core/command-generation/invocation.js}). The delivery mode
 * is never read; the workflow files the CLI generated imply it. Contract-tested against a matrix captured from upstream
 * for every workflow, tool and delivery ({@code fixtures/cli/<version>/workflow-invocations.json}).
 */
public final class WorkflowInvocation {

    /** Explore: the workflow id and its skill. */
    public static final String EXPLORE = "explore";
    public static final String EXPLORE_SKILL = "openspec-explore";
    /** Update, which the plugin calls Revise Change: the workflow id and its skill. */
    public static final String UPDATE = "update";
    public static final String UPDATE_SKILL = "openspec-update-change";
    public static final String APPLY = "apply";
    public static final String APPLY_SKILL = "openspec-apply-change";
    public static final String CONTINUE = "continue";
    public static final String CONTINUE_SKILL = "openspec-continue-change";
    /** CLI 2.2's skill router: the `openspec` skill (upstream's references map the {@code router} id to it). */
    public static final String ROUTER = "router";
    public static final String ROUTER_SKILL = "openspec";
    public static final String PROPOSE = "propose";
    public static final String PROPOSE_SKILL = "openspec-propose";
    public static final String FF = "ff";
    public static final String FF_SKILL = "openspec-ff-change";
    public static final String VERIFY = "verify";
    public static final String VERIFY_SKILL = "openspec-verify-change";
    /** Archive, Bulk Archive and New Change: the agent workflows a lifecycle notice hands off to. */
    public static final String ARCHIVE = "archive";
    public static final String ARCHIVE_SKILL = "openspec-archive-change";
    public static final String BULK_ARCHIVE = "bulk-archive";
    public static final String BULK_ARCHIVE_SKILL = "openspec-bulk-archive-change";
    public static final String NEW = "new";
    public static final String NEW_SKILL = "openspec-new-change";

    /** From this release the CLI installs skills only, so a skill wins over a leftover command file. */
    static final String SKILLS_ONLY_FROM = "2.0.0";
    /** The release {@link #of} follows for a project on disk laid out for 1.x, when no CLI is detected. */
    static final String LAST_1X = "1.17.0";

    /**
     * The release {@link #of} follows: the detected one, or with none (or a blank one) the project's own line, read
     * from disk as detection reads it ({@link DetectionRules#fromDisk}): a 1.x layout follows 1.x, otherwise the target
     * release ({@code null}).
     */
    public static @Nullable String rulesRelease(Path base, @Nullable String cliVersion) {
        if (cliVersion != null && !cliVersion.isBlank()) return cliVersion;
        return DetectionRules.fromDisk(base).is2x() ? null : LAST_1X;
    }

    /**
     * Tools with no slash surface: upstream names their skills in plain words ({@code NATURAL_LANGUAGE_SKILL_TOOLS}).
     * Each joined in the release that added the tool (rovodev 1.8.0, codeassistant 1.12.0, gsd 1.14.0), so no
     * release gate is needed.
     */
    private static final Set<String> PLAIN_WORDS_SKILL_TOOLS = Set.of("gsd", "rovodev", "codeassistant");

    private WorkflowInvocation() {
    }

    /**
     * The tools to look for a workflow's files in: the preferred tool from Settings, then every tool in registry order.
     * Only files that exist are used, so this finds whichever tools the project has. Detection isn't consulted: a
     * generated workflow file creates the directory detection looks for, except a commands-only tool detection can't
     * see (Cline's {@code .clinerules}, Kilo Code's {@code .kilo}), which this still finds.
     */
    public static List<AiTool> candidateTools(Project project) {
        Set<AiTool> tools = new LinkedHashSet<>();
        OpenSpecSettings settings = OpenSpecSettings.getInstance(project);
        if (settings != null) {
            AiTool preferred = AiToolRegistry.byName(settings.getPreferredTool());
            if (preferred != null) tools.add(preferred);
        }
        tools.addAll(AiToolRegistry.all());
        return new ArrayList<>(tools);
    }

    /**
     * A tool that has the workflow installed in the project, what to type to run it there, and the file that invocation
     * runs: its {@code SKILL.md}, or its command file when {@code command} ({@code null} when not known).
     */
    public record Found(AiTool tool, String invocation, @Nullable Path file, boolean command) {

        public Found(AiTool tool, String invocation) {
            this(tool, invocation, null, false);
        }
    }

    /**
     * Whether {@link #of} runs the command file rather than the skill: from 2.0.0 a skill wins over a command file;
     * before, Devin with both runs the skill (only Devin Desktop reads its workflows, the skill works on both).
     */
    static boolean commandWins(String toolId, @Nullable String commandPath, boolean hasCommand, boolean hasSkill,
                               @Nullable String release) {
        if (commandPath == null || !hasCommand) return false;
        if ("codex".equals(toolId) && hasSkill) return false;
        boolean skillsOnly = release == null || release.isBlank()
                || com.johnnyblabs.openspec.util.CliVersion.atLeast(release, SKILLS_ONLY_FROM);
        return !(hasSkill && (skillsOnly || "devin".equals(toolId)));
    }

    /**
     * The first of the project's {@link #candidateTools} with the workflow installed, and its invocation, or
     * {@code null}. Machine-wide skills come from {@link GlobalSkillsCache}, which never reads the disk on the EDT.
     */
    public static @Nullable Found find(Project project, String workflowId, String skillName) {
        String base = project.getBasePath();
        if (base == null) return null;
        GlobalSkillsCache cache = GlobalSkillsCache.getInstance(project);
        HomeSkills home = cache != null ? cache.snapshot() : HomeSkills.NONE;
        AiToolDetectionService tools = project.getService(AiToolDetectionService.class);
        return find(Path.of(base), tools == null ? null : tools.detectedCliVersion(), candidateTools(project), workflowId,
                skillName, home, preferredTool(project), () -> tools != null && tools.projectHasOwnSkills());
    }


    /**
     * The {@code SKILL.md} of {@code skillName} that {@link #find} would hand off to: the first candidate tool's skill in
     * the project, else the machine's, or {@code null}. Reads the disk: call it off the EDT.
     */
    public static @Nullable Path installedSkill(Project project, String skillName) {
        String base = project.getBasePath();
        if (base == null) return null;
        GlobalSkillsCache cache = GlobalSkillsCache.getInstance(project);
        HomeSkills home = cache != null ? cache.snapshot() : HomeSkills.NONE;
        AiToolDetectionService tools = project.getService(AiToolDetectionService.class);
        String cliVersion = tools == null ? null : tools.detectedCliVersion();
        SkillLocator.Lookup lookup = new SkillLocator.Lookup(Path.of(base), home, cliVersion,
                () -> tools != null && tools.projectHasOwnSkills());
        List<AiTool> candidates = candidateTools(project);
        for (AiTool tool : candidates) {
            if (!AiToolRegistry.acceptedBy(tool, cliVersion)) continue;
            Path file = lookup.findInProject(tool, skillName);
            if (file != null) return file;
        }
        AiTool preferred = preferredTool(project);
        for (AiTool tool : candidates) {
            if (!AiToolRegistry.acceptedBy(tool, cliVersion)) continue;
            Path file = lookup.machine(tool, skillName, tool.equals(preferred));
            if (file != null) return file;
        }
        return null;
    }

    /** {@link #find(Path, String, List, String, String, HomeSkills, AiTool, java.util.function.BooleanSupplier)} for the project's files alone. */
    public static @Nullable Found find(Path base, @Nullable String cliVersion, List<AiTool> candidates, String workflowId,
                                       String skillName) {
        return find(base, cliVersion, candidates, workflowId, skillName, HomeSkills.NONE, null, () -> true);
    }

    /**
     * The first of {@code candidates} with the workflow's command or skill, and its invocation, or {@code null} when
     * none has either. The skill is found wherever it is ({@link SkillLocator}): the shared {@code .agents/skills/}
     * for a listed tool, through a tool folder's link, a copy, or the home directory.
     */
    public static @Nullable Found find(Path base, @Nullable String cliVersion, List<AiTool> candidates, String workflowId,
                                       String skillName, HomeSkills home, @Nullable AiTool preferred,
                                       java.util.function.BooleanSupplier projectHasOwnSkills) {
        String rules = rulesRelease(base, cliVersion);
        // Read once for every candidate; the machine verdict only if no candidate has the workflow in the project.
        SkillLocator.Lookup lookup = new SkillLocator.Lookup(base, home, cliVersion, projectHasOwnSkills);
        for (AiTool tool : candidates) {
            // A tool the release doesn't have (Amazon Q from 2.0.0) gets no handoff, whatever leftover files it has: 2.x
            // removes them on its next init or update ("Removed … OpenSpec files from .amazonq/").
            if (!AiToolRegistry.acceptedBy(tool, cliVersion)) continue;
            String commandPath = AiToolRegistry.commandPath(tool, workflowId, cliVersion);
            boolean hasCommand = commandPath != null && Files.isRegularFile(base.resolve(commandPath));
            Path skill = lookup.findInProject(tool, skillName);
            String invocation = of(tool.id(), workflowId, skillName, commandPath, hasCommand, skill != null, rules);
            if (invocation != null) {
                boolean command = commandWins(tool.id(), commandPath, hasCommand, skill != null, rules);
                return new Found(tool, invocation, command ? base.resolve(commandPath) : skill, command);
            }
        }
        // A project with no skill of its own uses the machine's (SkillLocator.Lookup#machine), in candidate order.
        for (AiTool tool : candidates) {
            if (!AiToolRegistry.acceptedBy(tool, cliVersion)) continue;
            Path skill = lookup.machine(tool, skillName, tool.equals(preferred));
            if (skill == null) continue;
            String invocation = of(tool.id(), workflowId, skillName, null, false, true, rules);
            if (invocation != null) return new Found(tool, invocation, skill, false);
        }
        return null;
    }

    /** The tool chosen in Settings, or {@code null}. */
    static @Nullable AiTool preferredTool(Project project) {
        OpenSpecSettings settings = OpenSpecSettings.getInstance(project);
        return settings == null ? null : AiToolRegistry.byName(settings.getPreferredTool());
    }

    /** The plain-words form upstream writes for {@code skillName}. */
    static String plainWords(String skillName) {
        return "the " + skillName + " skill";
    }

    /**
     * The invocation of {@code workflowId} for the tool upstream calls {@code toolId} (the registry's {@code id}, e.g.
     * {@code devin}, not the {@code windsurf} alias older CLIs accept), given which of its files for that workflow exist,
     * or {@code null} when it has neither.
     *
     * <p>The rules are 1.7's ({@code dist/core/command-generation/invocation.js}, {@code utils/command-references.js}),
     * applied to every 1.x release: 1.3 to 1.6 print one fixed {@code /opsx:propose} for every tool, which 1.7 calls a
     * bug (deliberate difference, docs/cli-parity.md). From 2.0.0 a skill wins over a command file: 2.x installs skills
     * only, removes the generated command files, and its start hint always names the skill ({@code 2.0.0
     * dist/core/init.js:1005-1030}); a leftover command is used only when the tool has no skill.
     *
     * @param commandPath the tool's command path for the workflow; its file name decides {@code /opsx-<id>} vs
     *                    {@code /opsx:<id>}
     * @param release     the release whose rules apply ({@link #rulesRelease}); {@code null} or blank follows the target
     *                    release, which is a 2.x one
     */
    public static @Nullable String of(String toolId, String workflowId, String skillName, @Nullable String commandPath,
                                      boolean hasCommand, boolean hasSkill, @Nullable String release) {
        if (!hasCommand && !hasSkill) return null;
        // Codex invokes skills directly (skills-invocable), in every delivery.
        if ("codex".equals(toolId) && hasSkill) return "$" + skillName;
        if (commandWins(toolId, commandPath, hasCommand, hasSkill, release)) {
            String prefix = "amazon-q".equals(toolId) ? "@" : "/";
            String name = commandPath.substring(commandPath.lastIndexOf('/') + 1);
            return prefix + "opsx" + (name.startsWith("opsx-") ? "-" : ":") + workflowId;
        }
        if (PLAIN_WORDS_SKILL_TOOLS.contains(toolId)) return plainWords(skillName);
        if ("kimi".equals(toolId)) return "/skill:" + skillName;
        return "/" + skillName;
    }

    /** {@code handoff} as a message shows it: quoted, its first line only (the clipboard and the editor tab hold all of it). */
    public static String quoted(String handoff) {
        String first = handoff.strip();
        int nl = first.indexOf('\n');
        if (nl >= 0) first = first.substring(0, nl).stripTrailing() + " \u2026";
        return "\u201C" + first + "\u201D";
    }

    /** {@link #quoted} for a notification, whose content renders as HTML: escaped. A panel that escapes takes {@link #quoted}. */
    public static String quotedForNotice(String handoff) {
        return com.intellij.openapi.util.text.StringUtil.escapeXmlEntities(quoted(handoff));
    }

    /**
     * What to hand the agent: the invocation and its arguments, or for the plain-words form, upstream's start-hint
     * sentence ({@code ask <Tool> to use the <skill> skill with "your idea"}, {@code dist/core/init.js}) without the part
     * addressed to the user.
     */
    public static String handoff(String invocation, String skillName, @Nullable String args) {
        String a = args == null ? "" : args.strip();
        if (plainWords(skillName).equals(invocation)) {
            return a.isEmpty() ? "Use the " + skillName + " skill." : "Use the " + skillName + " skill with \"" + a + "\"";
        }
        return a.isEmpty() ? invocation : invocation + " " + a;
    }
}
