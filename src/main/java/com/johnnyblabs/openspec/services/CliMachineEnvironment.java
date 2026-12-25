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

    private static volatile java.util.function.@Nullable Function<@Nullable Path, CliMachineEnvironment> currentOverride;

    /** Replaces {@link #current} in tests, so a reader's source of the CLI's environment can be told apart. */
    public static void setCurrentForTest(java.util.function.@Nullable Function<@Nullable Path, CliMachineEnvironment> current) {
        currentOverride = current;
    }

    /** The environment, platform and home of the CLI the plugin runs in {@code cwd} (the project). Off the EDT. */
    public static CliMachineEnvironment current(@Nullable Path cwd) {
        java.util.function.Function<Path, CliMachineEnvironment> override = currentOverride;
        if (override != null) return override.apply(cwd);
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

    /**
     * The CLI's global data directory as upstream returns it ({@code getGlobalDataDir}, {@code dist/core/global-config.js}:
     * the no-argument form at 1.3.0, the options form from 1.4.0, with the same branches): {@code $XDG_DATA_HOME/openspec}
     * when not empty, else on Windows {@code %LOCALAPPDATA%/openspec} when not empty or {@code <home>/AppData/Local/openspec},
     * else {@code <home>/.local/share/openspec}. Only an empty value is unset: a value of white space is used. Joined by
     * Node's {@code path.join} for the platform, so the string may be relative. Captured in
     * {@code fixtures/cli/<v>/global-data-dir/} by {@code scripts/capture-global-data-dir.py}.
     */
    public String globalDataDirString() {
        String xdg = env.get("XDG_DATA_HOME");
        if (xdg != null && !xdg.isEmpty()) return nodeJoin(windows, xdg, DATA_DIR_NAME);
        if (windows) {
            String localAppData = env.get("LOCALAPPDATA");
            if (localAppData != null && !localAppData.isEmpty()) return nodeJoin(true, localAppData, DATA_DIR_NAME);
            return nodeJoin(true, home, "AppData", "Local", DATA_DIR_NAME);
        }
        return nodeJoin(false, home, ".local", "share", DATA_DIR_NAME);
    }

    /**
     * {@link #globalDataDirString} on disk, a relative one against the working directory, as the CLI run there resolves
     * it; {@code null} when this platform can't hold it as a path (Java's Windows paths refuse a segment ending in a space).
     */
    public @Nullable Path globalDataDir() {
        return path(globalDataDirString());
    }

    static final String DATA_DIR_NAME = "openspec";

    /**
     * Node's {@code path.posix.join} or {@code path.win32.join} for joins that end in a name ({@code openspec}): the
     * non-empty parts joined, then normalized. Ending in a name, the result never ends in a separator and is never
     * empty, so the normalizers leave those cases out.
     */
    static String nodeJoin(boolean win32, String... parts) {
        StringBuilder joined = new StringBuilder();
        String first = null;
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (first == null) first = part;
            else joined.append(win32 ? '\\' : '/');
            joined.append(part);
        }
        if (!win32) return posixNormalize(joined.toString());
        return win32Normalize(collapseLeadingSeparators(joined.toString(), first));
    }

    /**
     * {@code path.win32.join}'s guard before it normalizes: a UNC root is kept only when the first part starts with
     * exactly two separators and a name; otherwise two or more leading separators become one.
     */
    private static String collapseLeadingSeparators(String joined, String first) {
        int slashes = 0;
        if (isSeparator(first.charAt(0))) {
            slashes++;
            if (first.length() > 1 && isSeparator(first.charAt(1))) {
                slashes++;
                if (first.length() > 2) {
                    if (isSeparator(first.charAt(2))) slashes++;
                    else return joined; // \\server: a UNC path, left as it is
                }
            }
        }
        while (slashes < joined.length() && isSeparator(joined.charAt(slashes))) slashes++;
        return slashes >= 2 ? "\\" + joined.substring(slashes) : joined;
    }

    private static boolean isSeparator(char c) {
        return c == '\\' || c == '/';
    }

    /** Node's {@code path.posix.normalize}. */
    static String posixNormalize(String path) {
        boolean absolute = path.startsWith("/");
        String body = normalizeSegments(path, '/', !absolute, "/");
        return absolute ? "/" + body : body;
    }

    /**
     * Node's {@code path.win32.normalize}: {@code /} read as {@code \}, a drive ({@code C:}) or UNC root
     * ({@code \\server\share}) kept, {@code .} and {@code ..} segments resolved, separators collapsed.
     */
    static String win32Normalize(String path) {
        String p = path.replace('/', '\\');
        String device = "";
        boolean absolute = false;
        int rest = 0;
        if (p.length() >= 2 && p.charAt(0) == '\\' && p.charAt(1) == '\\') {
            // \\server\share: a UNC root, when the server name follows the two separators at once and a share follows
            // it (a third separator there makes it a plain root, as path.win32 reads it).
            int i = 2;
            int serverEnd = i < p.length() && p.charAt(i) != '\\' ? p.indexOf('\\', i) : -1;
            if (serverEnd > i) {
                int j = serverEnd;
                while (j < p.length() && p.charAt(j) == '\\') j++;
                int shareEnd = p.indexOf('\\', j);
                if (shareEnd < 0) shareEnd = p.length();
                if (shareEnd > j) {
                    device = "\\\\" + p.substring(i, serverEnd) + "\\" + p.substring(j, shareEnd);
                    absolute = true;
                    rest = shareEnd;
                }
            }
            if (device.isEmpty()) {
                absolute = true;
                rest = 0;
            }
        } else if (p.length() >= 2 && p.charAt(1) == ':' && Character.isLetter(p.charAt(0))) {
            device = p.substring(0, 2);
            rest = 2;
            absolute = p.length() > 2 && p.charAt(2) == '\\';
        } else {
            absolute = p.startsWith("\\");
        }
        String tail = p.substring(rest);
        String body = normalizeSegments(tail, '\\', !absolute, "\\");
        if (device.isEmpty()) return absolute ? "\\" + body : body;
        return absolute ? device + "\\" + body : device + body;
    }

    /** The segments of {@code path} with {@code .} dropped and {@code ..} applied; above the start kept when allowed. */
    private static String normalizeSegments(String path, char separator, boolean keepLeadingDotDot, String joiner) {
        java.util.ArrayDeque<String> out = new java.util.ArrayDeque<>();
        for (String segment : path.split(java.util.regex.Pattern.quote(String.valueOf(separator)))) {
            if (segment.isEmpty() || segment.equals(".")) continue;
            if (segment.equals("..")) {
                if (!out.isEmpty() && !out.peekLast().equals("..")) out.removeLast();
                else if (keepLeadingDotDot) out.addLast("..");
                continue;
            }
            out.addLast(segment);
        }
        return String.join(joiner, out);
    }
}
