package com.johnnyblabs.openspec.root;

import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.function.Function;

/**
 * The OpenSpec CLI's global config file, {@code <config-dir>/openspec/config.json}, where {@code defaultStore} lives.
 * The config dir follows upstream's {@code getGlobalConfigDir}: {@code $XDG_CONFIG_HOME} when set on any platform,
 * otherwise {@code %APPDATA%} on Windows (falling back to {@code ~/AppData/Roaming}), otherwise {@code ~/.config}.
 * This is not the data dir ({@code CoordinationPaths}), which uses {@code %LOCALAPPDATA%} on Windows.
 */
public final class GlobalConfigPaths {

    static final String DIR_NAME = "openspec";
    public static final String FILE_NAME = "config.json";

    private GlobalConfigPaths() {
    }

    /** The config file of the CLI the plugin runs: its environment, platform and home folder. Off the EDT. */
    public static Path configFile() {
        return configFile(com.johnnyblabs.openspec.services.CliMachineEnvironment.current(null));
    }

    /** The config file for the CLI environment {@code machine}. */
    public static Path configFile(com.johnnyblabs.openspec.services.CliMachineEnvironment machine) {
        return configFile(machine.env()::get, machine.windows(), machine.home());
    }

    public static Path configFile(Function<String, String> env, boolean windows, @Nullable String home) {
        String resolvedHome = home != null ? home : ".";
        String xdg = env.apply("XDG_CONFIG_HOME");
        // Upstream tests `if (xdgConfigHome)` and `if (appData)`: only an empty value counts as unset.
        Path dir;
        try {
            if (xdg != null && !xdg.isEmpty()) {
                dir = Path.of(xdg, DIR_NAME);
            } else if (windows) {
                String appData = env.apply("APPDATA");
                dir = appData != null && !appData.isEmpty()
                        ? Path.of(appData, DIR_NAME)
                        : Path.of(resolvedHome, "AppData", "Roaming", DIR_NAME);
            } else {
                dir = Path.of(resolvedHome, ".config", DIR_NAME);
            }
        } catch (java.nio.file.InvalidPathException e) {
            // A value this platform can't hold as a path (Windows rejects a segment ending in a space). No file is
            // there to read, so the config is read from where no file is: an empty one, as nothing was saved.
            return Path.of(resolvedHome.isEmpty() ? "." : resolvedHome).resolve(UNREADABLE).resolve(FILE_NAME);
        }
        return dir.resolve(FILE_NAME);
    }

    /** The folder name used when the CLI's config folder can't be a path here: one no tool creates. */
    static final String UNREADABLE = ".openspec-config-path-unreadable";
}
