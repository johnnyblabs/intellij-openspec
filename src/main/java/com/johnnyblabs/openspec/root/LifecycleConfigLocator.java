package com.johnnyblabs.openspec.root;

import com.johnnyblabs.openspec.util.CliOutputParser;
import com.johnnyblabs.openspec.util.ConfigYaml;
import com.johnnyblabs.openspec.validation.ValidationIssue;
import com.johnnyblabs.openspec.validation.ValidationResult;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;

/**
 * Moves the issues of {@code validate --all}'s {@code lifecycle} config item (CLI 2.3+) from the pseudo-path
 * {@code config/lifecycle} to the config file the CLI read for it, at the line of its top-level {@code lifecycle} key.
 *
 * <p>The file is chosen as upstream's {@code readLifecycleConfigForRoot} chooses it ({@code dist/core/lifecycle.js}),
 * from the root the same run reports: for a store-selected root (one with a {@code store_id}, as upstream's
 * {@code isStoreSelectedRoot} tests), the nearest qualifying root from the working
 * directory ({@code findDeclaringProjectRoot}, {@code root-selection.js}) when it has no planning shape and its config
 * has a top-level {@code lifecycle} key; otherwise the reported root's {@code config.yaml}, else {@code config.yml}
 * ({@code project-config.js} {@code resolveConfigFilePath}). The pointer's value isn't re-read: a store-selected
 * root found from the working directory already means the nearest root's pointer names the store. When no file is
 * found the issues stay as they are.
 *
 * <p>The walk follows 2.3.0's planning rule whatever release the plugin follows: only 2.3.0 and later emit the item,
 * and they exclude store folders from planning ({@code RootResolver.STORE_FOLDERS_EXCLUDED}).
 *
 * <p>From 2.4.0 the item also carries each linked preset's own problems, prefixed {@code Preset '<name>' (<file>): }
 * ({@code checkLifecycleConfigs}, {@code dist/core/lifecycle.js:206}). Those go to the preset file the prefix names, at
 * its {@code lifecycle} key's line, when that is an absolute path to a file on disk. A downloaded collection's preset is
 * named by its path in the repo ({@code shownPath}, {@code dist/core/presets/preset.js:20}), which upstream does on
 * purpose so the downloaded copy isn't edited: such an issue, like one whose file is gone, stays at the pseudo-path. An
 * action in both a preset and the project ({@code combineLifecycleConfigs}) is reported against the project's config,
 * so it goes where the project's issues go.
 *
 * <p>Plain {@code java.nio.file}, no VFS: runs in Validate's background task.
 */
public final class LifecycleConfigLocator {

    /** Where {@link CliOutputParser#parseJsonOutput} puts the item's issues: {@code type/id}. */
    public static final String PSEUDO_PATH = "config/lifecycle";

    /** The CLI's prefix for a linked preset's own problem. A preset's name is a kebab id, so holds no quote. */
    private static final java.util.regex.Pattern PRESET_PREFIX = java.util.regex.Pattern.compile("^Preset '[^']+' \\(");
    /**
     * The same prefix naming a local collection's file, {@code <collection>/presets/<name>.yaml} with either separator
     * ({@code readPreset}): anchored on that ending, since a folder in the path, or the problem after it, can hold
     * {@code "): "}.
     */
    private static final java.util.regex.Pattern PRESET_FILE =
            java.util.regex.Pattern.compile("^Preset '([^']+)' \\((.+?[/\\\\]presets[/\\\\]\\1\\.yaml)\\): ");

    /** The first release that emits the item, whose root walk the locator follows. */
    static final String ITEM_RELEASE = com.johnnyblabs.openspec.validation.ValidationRelease.LIFECYCLE_BLOCK_APART;

    private LifecycleConfigLocator() {
    }

    /**
     * {@code cli} with its {@code config/lifecycle} issues moved to the located file and line, every other issue
     * unchanged; {@code cli} itself when there are none or nothing is located.
     *
     * @param basePath     the directory the CLI ran in (the project's base path)
     * @param openspecPath the plugin's {@code openspec/} path for the project, whose config the built-in check reports
     *                     at; a located file in that directory is reported with this path string, so both group together
     */
    public static ValidationResult locate(ValidationResult cli, @Nullable CliOutputParser.ValidateRoot root,
                                          @Nullable Path basePath, @Nullable String openspecPath) {
        if (root == null || basePath == null || cli.issues().stream().noneMatch(LifecycleConfigLocator::isLifecycle)) {
            return cli;
        }
        Path file = configFile(root, basePath);
        int line = file == null ? 0 : ConfigYaml.lifecycleKeyLine(read(file));
        String path = file == null ? null : pathString(file, openspecPath);
        List<ValidationIssue> issues = cli.issues().stream().map(i -> {
            if (!isLifecycle(i)) return i;
            if (PRESET_PREFIX.matcher(i.message()).find()) {
                java.util.regex.Matcher named = PRESET_FILE.matcher(i.message());
                Path presetFile = named.find() ? presetFile(named.group(2)) : null;
                return presetFile == null ? i : new ValidationIssue(i.severity(), pathString(presetFile, openspecPath),
                        ConfigYaml.lifecycleKeyLine(read(presetFile)), i.message(), i.rule());
            }
            return path == null ? i : new ValidationIssue(i.severity(), path, line, i.message(), i.rule());
        }).toList();
        return issues.equals(cli.issues()) ? cli : new ValidationResult(cli.passed(), issues, cli.source());
    }

    /** The preset file a prefix names, when it is an absolute path to a file on disk; else {@code null}. */
    private static @Nullable Path presetFile(String named) {
        try {
            Path file = Path.of(named);
            return file.isAbsolute() && Files.isRegularFile(file) ? file : null;
        } catch (InvalidPathException | SecurityException e) {
            return null;
        }
    }

    /** The config file the CLI read the block from, or {@code null} when it can't be found on disk. */
    public static @Nullable Path configFile(CliOutputParser.ValidateRoot root, Path basePath) {
        if (root.storeId() != null) {
            Path nearest = RootResolver.findQualifying(RootResolver.canonical(basePath), ITEM_RELEASE);
            if (nearest != null && !RootResolver.hasPlanningShape(nearest.resolve(RootResolver.OPENSPEC_DIR), ITEM_RELEASE)) {
                Path pointerConfig = RootResolver.configFile(nearest);
                if (pointerConfig != null && ConfigYaml.lifecycleKeyLine(read(pointerConfig)) > 0) {
                    return pointerConfig;
                }
            }
        }
        try {
            return RootResolver.configFile(Path.of(root.path()));
        } catch (InvalidPathException e) {
            return null;
        }
    }

    /**
     * Whether {@code path} is the project's own {@code openspec/config.yaml} (or {@code .yml}) under {@code basePath}.
     * For a store root, that is the pointer config, outside the resolved {@code openspec/}; the CLI still reads a
     * {@code lifecycle:} block there (as a refused one), so the tool window rebuilds on an edit to it.
     */
    public static boolean isProjectConfig(@Nullable String path, @Nullable String basePath) {
        if (path == null || basePath == null) return false;
        String dir = basePath.replace('\\', '/') + "/" + RootResolver.OPENSPEC_DIR + "/";
        String p = path.replace('\\', '/');
        // Windows paths compare without case (a drive letter's case can differ between the two sources).
        if (java.io.File.separatorChar == '\\') {
            return p.equalsIgnoreCase(dir + "config.yaml") || p.equalsIgnoreCase(dir + "config.yml");
        }
        return p.equals(dir + "config.yaml") || p.equals(dir + "config.yml");
    }

    private static boolean isLifecycle(ValidationIssue issue) {
        return PSEUDO_PATH.equals(issue.filePath());
    }

    /**
     * {@code file} as the built-in config check names it when it is in {@code openspecPath}; else its own path, with
     * forward slashes as the plugin's other paths are.
     */
    private static String pathString(Path file, @Nullable String openspecPath) {
        if (openspecPath != null) {
            try {
                Path dir = file.getParent();
                if (dir != null && Files.isSameFile(dir, Path.of(openspecPath))) {
                    return openspecPath + "/" + file.getFileName();
                }
            } catch (IOException | InvalidPathException | SecurityException e) {
                // not the same directory as far as we can tell: keep the file's own path
            }
        }
        return file.toString().replace('\\', '/');
    }

    /** The file's text, or empty when it can't be read (no key, no line). */
    private static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }
}
