package com.johnnyblabs.openspec.util;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The line a terminal hand-off types: the CLI the plugin's own runs use, quoted for the terminal's shell, then the
 * arguments. Pure, so each shell's rules are tested without a terminal.
 *
 * <p>Quoting follows the CLI's own advice when it names its full path (2.4.1 {@code dist/core/version-check.js}):
 * single quotes with {@code '\''} on POSIX shells, {@code & '…'} with {@code ''} in PowerShell. Where the path can't
 * be written safely for the shell, or means nothing there (a WSL shell), the line falls back to the bare
 * {@code openspec}, which the terminal finds on its own PATH as before.
 */
public final class TerminalCommand {

    /** The family of the terminal's shell, which decides how a path is quoted. */
    public enum Shell { POSIX, FISH, POWERSHELL, CMD, WSL, OTHER }

    static final String BARE = "openspec";

    private static final Set<String> POSIX_SHELLS = Set.of("sh", "bash", "zsh", "dash", "ksh", "mksh", "ash", "yash");
    /** A word every POSIX-like shell takes as it is: no {@code =}, which would make it a variable assignment. */
    private static final Pattern PLAIN = Pattern.compile("[A-Za-z0-9_./:+-]+");
    /** A command name PowerShell takes unquoted; a backslash is literal there. */
    private static final Pattern PLAIN_POWERSHELL = Pattern.compile("[A-Za-z0-9_./:\\\\-]+");
    /** A command name cmd takes unquoted: it splits one at {@code /}, {@code =}, {@code +} and {@code ,}. */
    private static final Pattern PLAIN_CMD = Pattern.compile("[A-Za-z0-9_.:\\\\-]+");

    private static final Pattern POWERSHELL_QUOTES = Pattern.compile("['\u2018\u2019\u201A\u201B]");

    private TerminalCommand() {
    }

    /**
     * The family of {@code shellCommand}, the terminal's shell setting as a command line (for example
     * {@code "C:\Program Files\Git\bin\bash.exe" --login -i} or {@code wsl.exe -d Ubuntu}). A project in a WSL folder
     * ({@code projectPath} under {@code \\wsl$} or {@code \\wsl.localhost}) runs its terminal in WSL. With no setting,
     * the IDE's default: PowerShell on Windows, a POSIX shell elsewhere.
     */
    public static @NotNull Shell shellOf(@Nullable String shellCommand, @Nullable String projectPath, boolean windows) {
        if (windows && projectPath != null) {
            String p = projectPath.replace('/', '\\').toLowerCase(Locale.ROOT);
            if (p.startsWith("\\\\wsl$\\") || p.startsWith("\\\\wsl.localhost\\")) return Shell.WSL;
        }
        String first = firstToken(shellCommand);
        if (first == null) return windows ? Shell.POWERSHELL : Shell.POSIX;
        Shell shell = familyOf(first, windows);
        // An unquoted path with a space, such as C:\Program Files\PowerShell\7\pwsh.exe, is one path as a whole.
        return shell == Shell.OTHER ? familyOf(shellCommand.trim(), windows) : shell;
    }

    private static @NotNull Shell familyOf(@NotNull String program, boolean windows) {
        String name = program.substring(Math.max(program.lastIndexOf('/'), program.lastIndexOf('\\')) + 1)
                .toLowerCase(Locale.ROOT);
        if (name.endsWith(".exe")) name = name.substring(0, name.length() - 4);
        if (name.equals("wsl")) return Shell.WSL;
        // System32's bash.exe starts WSL; Git Bash and MSYS bash are POSIX shells that take Windows paths.
        if (windows && name.equals("bash") && program.toLowerCase(Locale.ROOT).replace('/', '\\').contains("\\system32\\")) {
            return Shell.WSL;
        }
        if (name.equals("fish")) return Shell.FISH;
        if (name.equals("pwsh") || name.equals("powershell")) return Shell.POWERSHELL;
        if (name.equals("cmd")) return Shell.CMD;
        return POSIX_SHELLS.contains(name) ? Shell.POSIX : Shell.OTHER;
    }

    /** The line that runs {@code executable} (the bare name when null) with {@code args} in {@code shell}. */
    public static @NotNull String line(@Nullable String executable, @NotNull Shell shell, @NotNull String... args) {
        StringBuilder line = new StringBuilder(program(executable, shell));
        for (String arg : args) {
            if (!PLAIN.matcher(arg).matches()) throw new IllegalArgumentException("unquoted argument: " + arg);
            line.append(' ').append(arg);
        }
        return line.toString();
    }

    static @NotNull String program(@Nullable String executable, @NotNull Shell shell) {
        if (executable == null || executable.isBlank() || shell == Shell.WSL) return BARE;
        if (executable.indexOf('\n') >= 0 || executable.indexOf('\r') >= 0) return BARE;
        Pattern plain = switch (shell) {
            case POWERSHELL -> PLAIN_POWERSHELL;
            case CMD -> PLAIN_CMD;
            default -> PLAIN;
        };
        if (plain.matcher(executable).matches()) return executable;
        return switch (shell) {
            case POSIX -> "'" + executable.replace("'", "'\\''") + "'";
            case FISH -> "'" + executable.replace("\\", "\\\\").replace("'", "\\'") + "'";
            // PowerShell also reads the typographic single quotes as quotes, so each is doubled too, as it escapes them.
            case POWERSHELL -> "& '" + POWERSHELL_QUOTES.matcher(executable).replaceAll("$0$0") + "'";
            // cmd has no way to quote a double quote, and expands %NAME% even inside quotes.
            case CMD -> executable.contains("\"") || executable.contains("%") ? BARE : "\"" + executable + "\"";
            case WSL, OTHER -> BARE;
        };
    }

    private static @Nullable String firstToken(@Nullable String shellCommand) {
        if (shellCommand == null || shellCommand.isBlank()) return null;
        List<String> parts = com.intellij.util.execution.ParametersListUtil.parse(shellCommand.trim());
        return parts.isEmpty() || parts.get(0).isBlank() ? null : parts.get(0);
    }
}
