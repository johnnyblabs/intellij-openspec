package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.model.OpenSpecConfig;
import com.johnnyblabs.openspec.root.RootResolver;
import com.johnnyblabs.openspec.util.CliVersion;
import com.johnnyblabs.openspec.util.ConfigYaml;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The team's {@code skillsScope} recorded in the project's OpenSpec config, as CLI 2.4.1's {@code init} reads and
 * writes it ({@code dist/core/project-skills-scope.js}). The file is {@code config.yaml}, else {@code config.yml}
 * ({@code resolveConfigFilePath}). Reads the disk: off the UI thread.
 */
public final class RecordedSkillsScope {

    /** The release whose {@code init} follows the recorded choice and records it on {@code --scope project}. */
    public static final String INIT_RECORDS = "2.4.1";

    private RecordedSkillsScope() {
    }

    /**
     * Whether the config records {@code skillsScope: project} ({@code keepsProjectSkills}): exactly that value, read
     * as {@code release} reads the file; a file that doesn't parse records nothing.
     */
    public static boolean recordsProject(Path base, @Nullable String release) {
        Path config = RootResolver.configFileOf(base);
        if (config == null || !Files.isRegularFile(config)) return false;
        OpenSpecConfig read = com.johnnyblabs.openspec.services.ConfigService
                .load(() -> Files.newInputStream(config), release).config();
        return read.getSkillsScope() == OpenSpecConfig.SkillsScope.PROJECT;
    }

    /**
     * Whether {@code release}'s {@code init} sends the skills to the project because the config records it: 2.4.1 and
     * later, which read it before the environment and the global config.
     */
    public static boolean keepsProject(Path base, @Nullable String release) {
        return release != null && CliVersion.atLeast(release, INIT_RECORDS) && recordsProject(base, release);
    }

    /**
     * The file {@code init --scope project} with a tool will write {@code skillsScope: project} into, as the CLI names
     * it (relative to the project, {@code /}-separated), or {@code null} when it writes nothing: below 2.4.1, when the
     * value already reads {@code project}, when the config points to a store from an {@code openspec/} with no
     * planning folder (the CLI skips), when {@code init} stops first (a project inside a store pointer's folder), or
     * when it would refuse (an anchored or aliased value, a file that isn't a YAML mapping, a file it can't write, a
     * config whose real path is outside the project). With no config, the one {@code init} creates.
     */
    public static @Nullable String installSaves(Path base, @Nullable String release) {
        if (release == null || !CliVersion.atLeast(release, INIT_RECORDS)) return null;
        if (!Files.isDirectory(base.resolve(RootResolver.OPENSPEC_DIR)) && underPointer(base, release)) return null;
        Path config = RootResolver.configFileOf(base);
        if (config == null) return "openspec/config.yaml";
        // replaceConfig writes only inside the project (assertProjectArtifactPath on the real paths).
        if (!insideProject(base, config)) return null;
        String text;
        try {
            text = new String(Files.readAllBytes(config), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
        RootResolver.StoreKey store = RootResolver.storeKey(text, release);
        if (store != null && !RootResolver.planningShape(base.resolve(RootResolver.OPENSPEC_DIR), release)) return null;
        if (ConfigYaml.skillsScopeEdit(text) != ConfigYaml.SkillsScopeEdit.SAVES) return null;
        // replaceConfig refuses a file it can't write ("The config is not writable."), even in a writable folder.
        if (!Files.isWritable(config)) return null;
        return named(base, config);
    }

    /**
     * Whether {@code init}'s pointer guard refuses before anything is saved: the project has no {@code openspec/} of
     * its own and the nearest folder above it with one points to a store from an {@code openspec/} with no planning
     * folder ({@code findRepoPlanningRootSync} and {@code classifyOpenSpecDir}; captured: init-records/under-pointer).
     */
    static boolean underPointer(Path base, String release) {
        Path parent = base.toAbsolutePath().normalize().getParent();
        Path root = parent == null ? null : RootResolver.qualifyingRoot(parent, release);
        if (root == null) return false;
        Path config = RootResolver.configFileOf(root);
        if (config == null || RootResolver.planningShape(root.resolve(RootResolver.OPENSPEC_DIR), release)) return false;
        try {
            return RootResolver.storeKey(new String(Files.readAllBytes(config), StandardCharsets.UTF_8), release) != null;
        } catch (IOException e) {
            return false;
        }
    }

    /** Whether {@code config}'s real path is inside the project's real path; unresolvable counts as outside. */
    static boolean insideProject(Path base, Path config) {
        try {
            return config.toRealPath().startsWith(base.toRealPath());
        } catch (IOException e) {
            return false;
        }
    }

    /** {@code config} as the CLI names it: the file behind a link, relative to the project's real path. */
    static String named(Path base, Path config) {
        Path relative;
        try {
            relative = base.toRealPath().relativize(config.toRealPath());
        } catch (IOException | IllegalArgumentException e) {
            relative = base.toAbsolutePath().normalize().relativize(config.toAbsolutePath().normalize());
        }
        return relative.toString().replace('\\', '/');
    }
}
