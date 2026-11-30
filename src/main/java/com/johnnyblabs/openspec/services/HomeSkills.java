package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.services.AiToolRegistry.AiTool;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Which OpenSpec skill files exist in the home directory, read once: {@code ~/.agents/skills/<skill>/SKILL.md} (where
 * 2.1 installs machine-wide), each tool's home link folder (the same relative folder as in a project, e.g.
 * {@code ~/.claude/skills}) and the 1.x home-directory skills folders (MiniMax Code's {@code ~/.minimax/skills}).
 * <p>
 * An immutable snapshot, so lookups never touch the disk; {@link #scan} does, and must run off the EDT.
 */
public final class HomeSkills {

    public static final HomeSkills NONE = new HomeSkills(null, Set.of(), Set.of(), java.util.Map.of());

    private final @Nullable Path home;
    private final Set<String> present;
    /** The OpenSpec skill names found in any of the CLI's machine skill folders ({@link MachineSkillFolders}). */
    private final Set<String> onMachine;

    /** Each machine folder's OpenSpec skill files as found ({@link MachineSkillFolders}), by folder. */
    private final java.util.Map<MachineSkillFolders.Folder, java.util.Map<String, Path>> machineFiles;

    private HomeSkills(@Nullable Path home, Set<String> present, Set<String> onMachine,
                       java.util.Map<MachineSkillFolders.Folder, java.util.Map<String, Path>> machineFiles) {
        this.home = home;
        this.present = Set.copyOf(present);
        this.onMachine = Set.copyOf(onMachine);
        this.machineFiles = java.util.Map.copyOf(machineFiles);
    }

    /**
     * The {@code SKILL.md} of {@code skill} in the machine folder upstream installs {@code toolId}'s machine skills to
     * ({@link MachineSkillFolders#of}), or {@code null} when it wasn't there when scanned.
     */
    public @Nullable Path machineSkill(String toolId, String skill) {
        MachineSkillFolders.Folder folder = MachineSkillFolders.of(toolId);
        if (folder == null) return null;
        java.util.Map<String, Path> files = machineFiles.get(folder);
        return files == null ? null : files.get(skill);
    }

    /** The folders, relative to home, whose skills are looked for. */
    static Set<String> folders() {
        Set<String> dirs = new LinkedHashSet<>();
        dirs.add(".agents/skills");
        for (AiTool tool : AiToolRegistry.all()) {
            dirs.addAll(SkillLinkDirs.linkDirsAnyLine(tool.id()));
            if (tool.globalSkillsDir() != null) dirs.add(tool.globalSkillsDir() + "/skills");
        }
        return dirs;
    }

    /**
     * Reads which skill files exist under {@code home} (links followed: a skill reached through one is there), and
     * which OpenSpec skills the CLI {@code machine} describes finds in its machine folders ({@link MachineSkillFolders}).
     */
    public static HomeSkills scan(@Nullable Path home, CliMachineEnvironment machine) {
        if (home == null) return NONE;
        Set<String> present = new LinkedHashSet<>();
        for (String dir : folders()) {
            for (String skill : AiToolRegistry.SKILL_NAMES) {
                String rel = dir + "/" + skill + "/SKILL.md";
                if (Files.isRegularFile(home.resolve(rel))) present.add(rel);
            }
        }
        // Upstream's readGlobalSkills: an existing <folder>/<name>/SKILL.md in any machine folder (links followed).
        Set<String> onMachine = new LinkedHashSet<>();
        java.util.Map<MachineSkillFolders.Folder, java.util.Map<String, Path>> machineFiles = new java.util.HashMap<>();
        for (MachineSkillFolders.Folder folder : MachineSkillFolders.all()) {
            Path dir = folder.resolve(machine);
            // Most of the folders are absent: one check each, not one per skill name.
            if (dir == null || !Files.isDirectory(dir)) continue;
            java.util.Map<String, Path> files = new java.util.HashMap<>();
            for (String skill : AiToolRegistry.SKILL_NAMES) {
                Path file = dir.resolve(skill).resolve("SKILL.md");
                if (Files.exists(file)) {
                    onMachine.add(skill);
                    files.put(skill, file);
                }
            }
            if (!files.isEmpty()) machineFiles.put(folder, files);
        }
        return new HomeSkills(home, present, onMachine, machineFiles);
    }

    /** The home folder this snapshot was read from, or {@code null} for none. */
    public @Nullable Path home() {
        return home;
    }

    /** The skill file at {@code dir/skill/SKILL.md} under home, or {@code null} when it wasn't there when scanned. */
    public @Nullable Path skill(String dir, String skill) {
        String rel = dir + "/" + skill + "/SKILL.md";
        return home != null && present.contains(rel) ? home.resolve(rel) : null;
    }

    /** Whether any of {@code skillNames} (the detected release's) was under {@code dir} (relative to home) when scanned. */
    public boolean holdsAny(String dir, java.util.List<String> skillNames) {
        return skillNames.stream().anyMatch(s -> skill(dir, s) != null);
    }

    /**
     * Whether any of {@code skillNames} (the detected release's) was in one of the CLI's machine skill folders when
     * scanned: upstream's {@code readGlobalSkills} finding skills.
     */
    public boolean holdsAnyOnMachine(java.util.Collection<String> skillNames) {
        return skillNames.stream().anyMatch(onMachine::contains);
    }

    public boolean isEmpty() {
        return present.isEmpty();
    }
}
