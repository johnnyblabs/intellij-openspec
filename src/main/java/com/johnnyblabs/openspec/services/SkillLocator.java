package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.util.CliVersion;

import com.johnnyblabs.openspec.services.AiToolRegistry.AiTool;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Where a tool's OpenSpec skill is, as the CLI release reads it: a port of the folders upstream's
 * {@code getToolSkillStatus} counts for the tool ({@code dist/core/shared/tool-detection.js}), in the order its
 * {@code getToolVersionStatus} reads them. A skill exists in a folder when {@code <folder>/<skill>/SKILL.md} is a file,
 * reached through a link or not, as upstream's {@code existsSync} checks it: link text or a broken link is no file.
 * <ul>
 *   <li><b>1.3-1.7:</b> the tool's own {@code <skillsDir>/skills} (that release's folder, {@link AiToolRegistry#asOf1x}).</li>
 *   <li><b>1.8-1.17:</b> the same, under the home folder for a tool rooted there (MiniMax Code), then its legacy
 *       folders. A tool sharing its root with another counts nothing unless it owns the root
 *       ({@code isSharedSkillTargetActive}; the owner is {@link SkillToolList#listed}'s, with upstream's inference).</li>
 *   <li><b>2.x:</b> {@link Detector2x#skillDirsForTool}.</li>
 * </ul>
 * With no CLI, the project's line as its files show it ({@link WorkflowInvocation#rulesRelease}). Captured per release
 * in {@code fixtures/cli/<v>/skill-lookup/} and replayed by {@code SkillLookupContractTest}.
 * <p>
 * Pure nio, plus the {@link HomeSkills} snapshot for the home folder. Revise and Continue call it on the EDT: a few
 * attribute reads per candidate tool.
 */
public final class SkillLocator {

    private static final String SHARED = ".agents/skills";
    /** The target release's rules, for a 2.x project with no CLI detected; held to the target by SkillLookupContractTest. */
    static final String NEWEST = "2.3.0";

    private SkillLocator() {
    }

    /**
     * The {@code SKILL.md} of {@code skill} for {@code tool}: the project's skill as the release counts it
     * ({@link Lookup#findInProject}), else on 2.1+ the tool's skill installed for the machine. Upstream accepts machine
     * skills as a setup ({@code update} stops before "No configured tools" when {@code readGlobalSkills} finds any and,
     * from 2.3.0, the project doesn't keep skills of its own) and
     * installs a tool's in the folder of {@code installerAgent(tool)}, else the shared one ({@code installGlobalSkills});
     * the tool reads them there. Looking there for one tool's file is the plugin's step: no upstream path reads a
     * machine skill for a handoff. For several tools, build one {@link Lookup}.
     */
    public static @Nullable Path find(Path project, HomeSkills home, AiTool tool, String skill, @Nullable String cliVersion,
                                      java.util.function.BooleanSupplier projectHasOwnSkills) {
        Lookup lookup = new Lookup(project, home, cliVersion, projectHasOwnSkills);
        Path inProject = lookup.findInProject(tool, skill);
        return inProject != null ? inProject : lookup.machine(tool, skill, false);
    }

    /** {@link Lookup#findInProject} for one tool: the project alone, so no machine verdict is needed. */
    public static @Nullable Path findInProject(Path project, HomeSkills home, AiTool tool, String skill,
                                               @Nullable String cliVersion) {
        return new Lookup(project, home, cliVersion, () -> true).findInProject(tool, skill);
    }

    /**
     * One project's lookup, read once for every tool asked about: the release whose rules apply, and what its list
     * says. Building it reads the project's list (and, with no CLI, its layout); each {@link #find} then checks only
     * the candidate files.
     */
    public static final class Lookup {
        private final Path project;
        private final HomeSkills home;
        private final @Nullable String cliVersion;
        private final String release;
        private final DetectionRules rules;
        private final Detector2x.@Nullable Context context;
        /** 1.8-1.17: the shared root's owner, as {@link SkillToolList#listed} reads it. */
        private final List<String> owners;

        private final java.util.function.BooleanSupplier projectHasOwnSkills;

        /**
         * @param projectHasOwnSkills upstream's verdict for the project ({@link AiToolDetectionService#projectHasOwnSkills});
         *                            only a project without skills of its own reaches the machine step
         */
        public Lookup(Path project, HomeSkills home, @Nullable String cliVersion,
                      java.util.function.BooleanSupplier projectHasOwnSkills) {
            this.project = project;
            this.projectHasOwnSkills = projectHasOwnSkills;
            this.home = home;
            this.cliVersion = cliVersion;
            String r = WorkflowInvocation.rulesRelease(project, cliVersion);
            this.release = r == null ? NEWEST : r;
            this.rules = java.util.Objects.requireNonNull(DetectionRules.forVersion(release));
            this.context = rules.is2x() ? new Detector2x.Context(project, rules, release) : null;
            this.owners = !rules.is2x() && CliVersion.atLeast(release, "1.8.0") ? SkillToolList.listed(project, release)
                    : List.of();
        }

        private @Nullable Boolean ownSkills;

        /**
         * Upstream's {@code projectHasOwnSkills} ({@code dist/core/global-skills.js}): not the home folder, and some
         * tool set up in the project by {@code getConfiguredTools}, command files included. The caller passes the
         * plugin's port of it ({@link AiToolDetectionService#projectHasOwnSkills}); asked once, on the first machine
         * step only.
         */
        public boolean projectHasOwnSkills() {
            if (ownSkills == null) ownSkills = projectHasOwnSkills.getAsBoolean();
            return ownSkills;
        }

        /**
         * The tool's skill installed for the machine, for a project with no skill of its own on 2.1+ (or with no CLI:
         * only 2.1+ installs for the machine, and a 1.x home tool's folder is part of the project's). It is in the folder
         * upstream installs it to ({@code installGlobalSkills}: {@code installerAgent(tool)}'s, else the shared one). The
         * shared folder is {@code readGlobalSkills}' {@code universal} agent, no particular tool's: it goes to upstream's
         * universal entry ({@code agents}) or the tool the user prefers, never to whichever tool comes first.
         */
        public @Nullable Path machine(AiTool tool, String skill, boolean preferred) {
            if (cliVersion != null && !cliVersion.isBlank() && !CliVersion.atLeast(cliVersion, "2.1.0")) return null;
            MachineSkillFolders.Folder folder = MachineSkillFolders.of(tool.id());
            if (folder == null) return null;
            boolean shared = folder.equals(MachineSkillFolders.of(AiToolRegistry.UNIVERSAL_ID));
            if (shared && !preferred && !AiToolRegistry.UNIVERSAL_ID.equals(tool.id())) return null;
            Path file = home.machineSkill(tool.id(), skill);
            // The project's verdict is asked only when there is a machine skill to give.
            return file == null || projectHasOwnSkills() ? null : file;
        }

        /** The project's skill for {@code tool} as the CLI release counts it, in the order it reads it, or {@code null}. */
        public @Nullable Path findInProject(AiTool tool, String skill) {
            Path h = home.home();
            for (Path dir : dirs(tool)) {
                Path file = dir.resolve(skill).resolve("SKILL.md");
                if (h != null && file.startsWith(h) && !file.startsWith(project)) {
                    Path snap = home.skill(h.relativize(dir).toString().replace('\\', '/'), skill);
                    if (snap != null) return snap;
                    continue;
                }
                if (Files.isRegularFile(file)) return file;
            }
            return null;
        }

        /** The folders the release counts for {@code tool}, in the order it reads them. */
        List<Path> dirs(AiTool tool) {
            if (context != null) {
                if (!rules.knows(tool)) return List.of();
                // getConfiguredTools' alias rule: a dropped alias isn't the CLI's tool here, whatever its folders hold.
                if (Detector2x.droppedAlias(context, tool)) return List.of();
                return Detector2x.skillDirsForTool(context, tool, home.home());
            }
            if (!AiToolRegistry.acceptedBy(tool, release)) return List.of();
            AiTool then = AiToolRegistry.asOf1x(tool, release);
            boolean from18 = CliVersion.atLeast(release, "1.8.0");
            String global = from18 ? then.globalSkillsDir() : null;
            String skillsDir = then.skillsDir();
            if (global == null && skillsDir == null) return List.of();
            if (from18 && skillsDir != null && sharesRoot(then, release) && !owners.contains(tool.id())) {
                return List.of(); // isSharedSkillTargetActive: a tool that doesn't own its shared root counts nothing
            }
            List<Path> out = new java.util.ArrayList<>();
            if (global != null) {
                if (home.home() != null) out.add(home.home().resolve(global).resolve("skills"));
            } else {
                out.add(project.resolve(skillsDir).resolve("skills"));
            }
            if (from18) for (String l : then.legacySkillsDirs()) out.add(project.resolve(l).resolve("skills"));
            return out;
        }
    }

    /** Whether another tool of {@code release} keeps its skills in {@code tool}'s root (1.x: {@code .agents}). */
    private static boolean sharesRoot(AiTool tool, String release) {
        int sharing = 0;
        for (AiTool other : AiToolRegistry.all()) {
            if (!AiToolRegistry.acceptedBy(other, release)) continue;
            if (tool.skillsDir().equals(AiToolRegistry.asOf1x(other, release).skillsDir())) sharing++;
        }
        return sharing >= 2;
    }
}
