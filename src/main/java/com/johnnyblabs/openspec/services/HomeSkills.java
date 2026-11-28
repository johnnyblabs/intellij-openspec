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

    public static final HomeSkills NONE = new HomeSkills(null, Set.of(), Set.of());

    private final @Nullable Path home;
    private final Set<String> present;
    /** The OpenSpec skill names found in any of the CLI's machine skill folders ({@link MachineSkillFolders}). */
    private final Set<String> onMachine;

    private HomeSkills(@Nullable Path home, Set<String> present, Set<String> onMachine) {
        this.home = home;
        this.present = Set.copyOf(present);
        this.onMachine = Set.copyOf(onMachine);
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

    /** Reads which skill files exist under {@code home} (links followed: a skill reached through one is there). */
    public static HomeSkills scan(@Nullable Path home) {
        Path configHome;
        try {
            configHome = MachineToolMarkers.configHome(home, System.getenv("XDG_CONFIG_HOME"));
        } catch (java.nio.file.InvalidPathException e) {
            configHome = home == null ? null : home.resolve(".config"); // a value Java can't use as a path: the default
        }
        return scan(home, configHome);
    }

    /** {@link #scan(Path)} with the config home given ({@code $XDG_CONFIG_HOME}, else {@code ~/.config}). */
    public static HomeSkills scan(@Nullable Path home, @Nullable Path configHome) {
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
        for (MachineSkillFolders.Folder folder : MachineSkillFolders.all()) {
            Path dir = folder.resolve(home, configHome);
            // Most of the folders are absent: one check each, not one per skill name.
            if (dir == null || !Files.isDirectory(dir)) continue;
            for (String skill : AiToolRegistry.SKILL_NAMES) {
                if (Files.exists(dir.resolve(skill).resolve("SKILL.md"))) onMachine.add(skill);
            }
        }
        return new HomeSkills(home, present, onMachine);
    }

    /** The skill file at {@code dir/skill/SKILL.md} under home, or {@code null} when it wasn't there when scanned. */
    public @Nullable Path skill(String dir, String skill) {
        String rel = dir + "/" + skill + "/SKILL.md";
        return home != null && present.contains(rel) ? home.resolve(rel) : null;
    }

    /** Whether any OpenSpec skill was under {@code dir} (relative to home) when scanned. */
    public boolean holdsAny(String dir) {
        return AiToolRegistry.SKILL_NAMES.stream().anyMatch(s -> skill(dir, s) != null);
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
