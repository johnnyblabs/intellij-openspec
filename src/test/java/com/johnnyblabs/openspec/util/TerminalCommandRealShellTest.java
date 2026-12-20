package com.johnnyblabs.openspec.util;

import com.johnnyblabs.openspec.util.TerminalCommand.Shell;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Runs the line {@link TerminalCommand} builds in real shells: a stand-in CLI, in a folder whose name has a space and
 * a quote, writes the arguments it got to a marker file. The expected strings in {@link TerminalCommandTest} are only
 * an author's reading of each shell's rules; this is the shells' own answer. Shells that aren't installed are skipped.
 */
class TerminalCommandRealShellTest {

    @TempDir
    Path tmp;

    private Path marker() {
        return tmp.resolve("marker.txt");
    }

    private String ran() throws Exception {
        assertTrue(Files.exists(marker()), "the stand-in CLI didn't run");
        return Files.readString(marker(), StandardCharsets.UTF_8).strip();
    }

    private static int run(List<String> command, Path marker) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(command).redirectErrorStream(true);
        pb.environment().put("MARKER", marker.toString());
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(p.waitFor(30, TimeUnit.SECONDS), "the shell didn't finish");
        assertEquals(0, p.exitValue(), String.join(" ", command) + " failed: " + out);
        return p.exitValue();
    }

    private Path unixCli() throws Exception {
        Path dir = Files.createDirectories(tmp.resolve("open spec 2.4").resolve("it's"));
        Path cli = dir.resolve("openspec");
        Files.writeString(cli, "#!/bin/sh\nprintf '%s\\n' \"$*\" > \"$MARKER\"\n");
        assertTrue(cli.toFile().setExecutable(true));
        return cli;
    }

    private static String installed(String... candidates) {
        for (String c : candidates) {
            if (new File(c).canExecute()) return c;
        }
        return null;
    }

    private void runPosix(String shell, Shell family) throws Exception {
        assumeTrue(shell != null, "shell not installed");
        String line = TerminalCommand.line(unixCli().toString(), family, "config", "profile");
        run(List.of(shell, "-c", line), marker());
        assertEquals("config profile", ran(), line);
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void sh() throws Exception {
        runPosix(installed("/bin/sh"), Shell.POSIX);
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void bash() throws Exception {
        runPosix(installed("/bin/bash", "/usr/bin/bash", "/opt/homebrew/bin/bash", "/usr/local/bin/bash"), Shell.POSIX);
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void zsh() throws Exception {
        runPosix(installed("/bin/zsh", "/usr/bin/zsh", "/opt/homebrew/bin/zsh", "/usr/local/bin/zsh"), Shell.POSIX);
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void fish() throws Exception {
        runPosix(installed("/usr/bin/fish", "/opt/homebrew/bin/fish", "/usr/local/bin/fish"), Shell.FISH);
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void pwshOnUnix() throws Exception {
        String pwsh = installed("/usr/bin/pwsh", "/opt/homebrew/bin/pwsh", "/usr/local/bin/pwsh");
        assumeTrue(pwsh != null, "pwsh not installed");
        String line = TerminalCommand.line(unixCli().toString(), Shell.POWERSHELL, "update");
        run(List.of(pwsh, "-NoProfile", "-NonInteractive", "-Command", line), marker());
        assertEquals("update", ran(), line);
    }

    private Path windowsCli() throws Exception {
        Path dir = Files.createDirectories(tmp.resolve("open spec 2.4").resolve("it's"));
        Path cli = dir.resolve("openspec.cmd");
        Files.writeString(cli, "@echo off\r\necho %*> \"%MARKER%\"\r\n");
        return cli;
    }

    /** cmd and PowerShell get the line from a script file, so no Java argument quoting sits between test and shell. */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void cmd() throws Exception {
        String line = TerminalCommand.line(windowsCli().toString(), Shell.CMD, "update");
        Path script = tmp.resolve("run.bat");
        Files.writeString(script, "@" + line + "\r\n");
        run(List.of("cmd.exe", "/d", "/c", script.toString()), marker());
        assertEquals("update", ran(), line);
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void powershell() throws Exception {
        String line = TerminalCommand.line(windowsCli().toString(), Shell.POWERSHELL, "update");
        Path script = tmp.resolve("run.ps1");
        Files.writeString(script, line + "\r\n", StandardCharsets.UTF_8);
        run(List.of("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-File",
                script.toString()), marker());
        assertEquals("update", ran(), line);
    }
}
