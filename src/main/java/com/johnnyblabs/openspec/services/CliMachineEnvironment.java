package com.johnnyblabs.openspec.services;

import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Where the OpenSpec CLI the plugin runs looks on this machine (2.1+): its environment, its platform, its home folder and
 * its working directory, with upstream's own rules for the folders those move. Captured per case in
 * {@code fixtures/cli/<v>/machine-homes/} by {@code scripts/capture-machine-homes.py}.
 * <ul>
 *   <li><b>The environment</b> is the one the plugin starts the CLI with: {@code GeneralCommandLine}'s default parent
 *       environment, {@code EnvironmentUtil.getEnvironmentMap()}. On macOS that is the shell environment, which an IDE
 *       started from the Dock lacks in {@code System.getenv}.</li>
 *   <li><b>The home folder</b> is {@code os.homedir()}: on macOS and Linux {@code HOME} when present, even empty, and the
 *       account's home folder ({@code user.home}) when absent; on Windows {@code USERPROFILE}, else the profile folder
 *       (Node's {@code os.homedir} documentation). This is the rule the CLI reads machine skills and its config by; its
 *       install rule for the 1.x-style home tools is {@link HomeDirectory}'s.</li>
 *   <li><b>A relative path</b>, an empty home's included, resolves against the working directory: the project.</li>
 * </ul>
 * Paths are joined as strings, the way Node's {@code path.join} joins them, and become {@link Path}s only at the end.
 */
public record CliMachineEnvironment(Map<String, String> env, boolean windows, String home, @Nullable Path cwd) {

    /** The environment, platform and home of the CLI the plugin runs in {@code cwd} (the project). Off the EDT. */
    public static CliMachineEnvironment current(@Nullable Path cwd) {
        Map<String, String> env = com.intellij.util.EnvironmentUtil.getEnvironmentMap();
        boolean windows = com.intellij.util.system.OS.CURRENT == com.intellij.util.system.OS.Windows;
        return new CliMachineEnvironment(env, windows, homedir(env, windows, System.getProperty("user.home")), cwd);
    }

    /**
     * Node's {@code os.homedir()} for {@code env}: on macOS and Linux {@code HOME} as given, even empty, else the
     * account's home; on Windows {@code USERPROFILE} when not empty, else the account's home.
     */
    public static String homedir(Map<String, String> env, boolean windows, @Nullable String accountHome) {
        String fallback = accountHome == null ? "" : accountHome;
        if (windows) {
            String profile = env.get("USERPROFILE");
            return profile != null && !profile.isEmpty() ? profile : fallback;
        }
        String home = env.get("HOME");
        return home != null ? home : fallback;
    }

    /** Node's {@code path.join(a, b)} for the joins these rules make: an empty part adds nothing. */
    String join(String a, String b) {
        if (a.isEmpty()) return b;
        if (b.isEmpty()) return a;
        // POSIX path.join knows only "/"; win32's knows "\\" too.
        boolean separated = a.endsWith("/") || windows && a.endsWith("\\");
        return separated ? a + b : a + "/" + b;
    }

    /** {@code path} on disk: an absolute one as is, a relative one against the working directory. */
    public @Nullable Path path(String path) {
        try {
            Path p = Path.of(path);
            if (p.isAbsolute()) return p.normalize();
            Path base = cwd != null ? cwd : Path.of("").toAbsolutePath();
            return base.resolve(p).normalize();
        } catch (InvalidPathException e) {
            return null; // a value this platform can't use as a path names nothing on disk
        }
    }

    /** A variable as the {@code skills} package reads it ({@code process.env.VAR?.trim()}): trimmed, or {@code null}. */
    @Nullable String trimmed(String var) {
        String value = env.get(var);
        if (value == null) return null;
        String t = jsTrim(value);
        return t.isEmpty() ? null : t;
    }

    /** JavaScript's {@code String.prototype.trim}: white space and line terminators, U+00A0 and U+FEFF included. */
    static String jsTrim(String s) {
        int start = 0, end = s.length();
        while (start < end && jsSpace(s.charAt(start))) start++;
        while (end > start && jsSpace(s.charAt(end - 1))) end--;
        return s.substring(start, end);
    }

    private static boolean jsSpace(char c) {
        return c == '\t' || c == '\n' || c == 0x0B || c == '\f' || c == '\r' || c == ' ' || c == 0x00A0 || c == 0x1680
                || c >= 0x2000 && c <= 0x200A || c == 0x2028 || c == 0x2029 || c == 0x202F || c == 0x205F || c == 0x3000
                || c == 0xFEFF;
    }

    /** {@code xdg-basedir}'s config home, as the {@code skills} package uses it: {@code $XDG_CONFIG_HOME} as given. */
    public String configHome() {
        String xdg = env.get("XDG_CONFIG_HOME");
        return xdg != null && !xdg.isEmpty() ? xdg : join(home, ".config");
    }

    /** A tool's home: {@code $var} trimmed when not empty, else {@code <home>/<fallback>}. */
    String toolHome(String var, String fallback) {
        String value = trimmed(var);
        return value != null ? value : join(home, fallback);
    }

    /** Reasonix's home: {@code $REASONIX_HOME}; on Windows {@code %APPDATA%/reasonix}; else {@code ~/.reasonix}. */
    String reasonixHome() {
        String value = trimmed("REASONIX_HOME");
        if (value != null) return value;
        if (!windows) return join(home, ".reasonix");
        String appData = trimmed("APPDATA");
        return join(appData != null ? appData : join(join(home, "AppData"), "Roaming"), "reasonix");
    }

    /** The first of {@code <home>/<name>} that exists, else the first ({@code getOpenClawGlobalSkillsDir}). */
    String firstExisting(List<String> names) {
        for (String name : names) {
            Path p = path(join(home, name));
            if (p != null && Files.exists(p)) return join(home, name);
        }
        return join(home, names.get(0));
    }

    /**
     * Whether {@code base} is a root form the shipped lists may use ({@code scripts/capture-machine-homes.py} documents
     * each): {@code home}, {@code configHome}, {@code env:VAR=<default>}, {@code reasonixHome},
     * {@code firstExisting:a|b|c}, {@code envOnly:VAR} or {@code absolute}, and for the installer's project checks
     * {@code project} (the working directory) or {@code projectDependency:<name>} (the same, with a package.json
     * dependency the check also needs).
     */
    static boolean knownBase(String base) {
        return switch (base) {
            case "home", "configHome", "reasonixHome", "absolute", "project" -> true;
            default -> base.matches("env:[A-Z_]+=[^=|]+") || base.matches("firstExisting:[^|]+(\\|[^|]+)*")
                    || base.matches("envOnly:[A-Z_]+") || base.matches("projectDependency:[A-Za-z0-9@/._-]+");
        };
    }

    /**
     * The folder {@code base} names here, or {@code null} when it names none ({@code envOnly} with its variable unset).
     * {@code absolute} is the empty root: the entry's path is the whole path.
     */
    @Nullable String root(String base) {
        switch (base) {
            case "home": return home;
            case "configHome": return configHome();
            case "reasonixHome": return reasonixHome();
            case "absolute": return "";
            case "project": return cwd == null ? null : cwd.toString();
            default:
                if (base.startsWith("projectDependency:")) return cwd == null ? null : cwd.toString();
                if (base.startsWith("env:")) {
                    int eq = base.indexOf('=');
                    return toolHome(base.substring(4, eq), base.substring(eq + 1));
                }
                if (base.startsWith("firstExisting:")) return firstExisting(List.of(base.substring(14).split("\\|")));
                if (base.startsWith("envOnly:")) return trimmed(base.substring(8));
                throw new IllegalArgumentException("unknown base: " + base);
        }
    }

    /** {@code <root of base>/<path>} on disk ({@code .} is the root itself), or {@code null} when the base names none. */
    public @Nullable Path resolve(String base, String path) {
        String root = root(base);
        if (root == null) return null;
        return path(path.equals(".") ? root : join(root, path));
    }

    /**
     * The CLI's global config folder ({@code getGlobalConfigDir}, {@code dist/core/global-config.js}):
     * {@code $XDG_CONFIG_HOME/openspec} when not empty, else on Windows {@code %APPDATA%/openspec} (or
     * {@code ~/AppData/Roaming/openspec}), else {@code ~/.config/openspec}. Neither variable is trimmed.
     */
    public @Nullable Path globalConfigDir() {
        // One implementation of the rule: the root resolver reads the same file for defaultStore.
        Path file = com.johnnyblabs.openspec.root.GlobalConfigPaths.configFile(this);
        return file.isAbsolute() ? file.getParent().normalize() : path(file.getParent().toString());
    }

    /**
     * Upstream's {@code isHomeFolder}: {@code project} and the home folder are the same once links are resolved. An
     * empty home is the working directory, so a project the CLI runs in is then its home folder.
     */
    public boolean isHomeFolder(Path project) {
        Path home = path(this.home);
        return home != null && real(project).equals(real(home));
    }

    private static Path real(Path p) {
        try {
            return p.toRealPath();
        } catch (IOException | RuntimeException e) {
            return p.toAbsolutePath().normalize();
        }
    }
}
