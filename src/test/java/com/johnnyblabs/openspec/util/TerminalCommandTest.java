package com.johnnyblabs.openspec.util;

import com.johnnyblabs.openspec.util.TerminalCommand.Shell;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The line each shell gets for a hand-off; {@link TerminalCommandRealShellTest} runs these lines in real shells. */
class TerminalCommandTest {

    @ParameterizedTest(name = "{0} on Windows={1} -> {2}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "/bin/zsh|false|POSIX",
            "/bin/zsh -l|false|POSIX",
            "/bin/bash --login|false|POSIX",
            "/usr/bin/dash|false|POSIX",
            "/opt/homebrew/bin/fish|false|FISH",
            "/usr/local/bin/pwsh|false|POWERSHELL",
            "/usr/bin/nu|false|OTHER",
            "/usr/bin/xonsh|false|OTHER",
            "powershell.exe|true|POWERSHELL",
            "powershell.exe -NoExit -ExecutionPolicy Bypass|true|POWERSHELL",
            "C:\\Program Files\\PowerShell\\7\\pwsh.exe|true|POWERSHELL",
            "\"C:\\Program Files\\PowerShell\\7\\pwsh.exe\" -NoLogo|true|POWERSHELL",
            "cmd.exe|true|CMD",
            "C:\\Windows\\System32\\cmd.exe /k|true|CMD",
            "\"C:\\Program Files\\Git\\bin\\bash.exe\" --login -i|true|POSIX",
            "wsl.exe -d Ubuntu|true|WSL",
            "C:\\Windows\\System32\\wsl.exe|true|WSL",
            "C:\\Windows\\System32\\bash.exe|true|WSL",
    })
    void theShellFamilyComesFromTheSettingsFirstToken(String shellCommand, boolean windows, Shell expected) {
        assertEquals(expected, TerminalCommand.shellOf(shellCommand, "/work/demo", windows));
    }

    @Test
    void noSettingMeansTheIdeDefault() {
        assertEquals(Shell.POWERSHELL, TerminalCommand.shellOf(null, "C:\\work\\demo", true));
        assertEquals(Shell.POSIX, TerminalCommand.shellOf("  ", "/work/demo", false));
    }

    @Test
    void aProjectInAWslFolderRunsItsTerminalInWsl() {
        assertEquals(Shell.WSL, TerminalCommand.shellOf("powershell.exe", "//wsl$/Ubuntu/home/me/demo", true));
        assertEquals(Shell.WSL, TerminalCommand.shellOf("powershell.exe", "\\\\wsl.localhost\\Ubuntu\\demo", true));
        assertEquals(Shell.POWERSHELL, TerminalCommand.shellOf("powershell.exe", "C:\\wsl$\\demo", true));
    }

    @ParameterizedTest(name = "{1}: {0}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            // The bare name, or a path every shell reads as one word, goes as it is.
            "openspec|POSIX|openspec update",
            "/usr/local/bin/openspec|POSIX|/usr/local/bin/openspec update",
            "/usr/local/bin/openspec|FISH|/usr/local/bin/openspec update",
            "/home/me/.local/share/fnm/node-versions/v22.1.0/installation/bin/openspec|POSIX|/home/me/.local/share/fnm/node-versions/v22.1.0/installation/bin/openspec update",
            "C:\\Users\\me\\AppData\\Roaming\\npm\\openspec.cmd|POWERSHELL|C:\\Users\\me\\AppData\\Roaming\\npm\\openspec.cmd update",
            "C:\\Users\\me\\AppData\\Roaming\\npm\\openspec.cmd|CMD|C:\\Users\\me\\AppData\\Roaming\\npm\\openspec.cmd update",
            // Anything else is quoted the shell's way.
            "/opt/openspec 2.4/bin/openspec|POSIX|'/opt/openspec 2.4/bin/openspec' update",
            "/opt/it's/openspec|POSIX|'/opt/it'\\''s/openspec' update",
            "/opt/openspec 2.4/bin/openspec|FISH|'/opt/openspec 2.4/bin/openspec' update",
            "/opt/it's/openspec|FISH|'/opt/it\\'s/openspec' update",
            "C:\\Program Files\\nodejs\\openspec.cmd|POWERSHELL|& 'C:\\Program Files\\nodejs\\openspec.cmd' update",
            "C:\\it's\\openspec.cmd|POWERSHELL|& 'C:\\it''s\\openspec.cmd' update",
            "C:\\Program Files\\nodejs\\openspec.cmd|CMD|\"C:\\Program Files\\nodejs\\openspec.cmd\" update",
            "C:\\Program Files\\nodejs\\openspec.cmd|FISH|'C:\\\\Program Files\\\\nodejs\\\\openspec.cmd' update",
            // cmd splits a command name at / and =; a POSIX shell reads a word with = as an assignment.
            "C:/node/openspec.cmd|CMD|\"C:/node/openspec.cmd\" update",
            "C:\\a=b\\openspec.cmd|CMD|\"C:\\a=b\\openspec.cmd\" update",
            "C:/node/openspec.cmd|POWERSHELL|C:/node/openspec.cmd update",
            "/opt/a=b/openspec|POSIX|'/opt/a=b/openspec' update",
            // PowerShell reads typographic single quotes as quotes too, so each is doubled.
            "C:\\Users\\O\u2019Brien\\openspec.cmd|POWERSHELL|& 'C:\\Users\\O\u2019\u2019Brien\\openspec.cmd' update",
            // A backslash is an escape in POSIX shells, so Git Bash gets a Windows path quoted.
            "C:\\nodejs\\openspec.cmd|POSIX|'C:\\nodejs\\openspec.cmd' update",
            // Where the path can't be written safely, the bare name runs, as before.
            "C:\\100%\\openspec.cmd|CMD|openspec update",
            "/opt/openspec 2.4/bin/openspec|OTHER|openspec update",
            "/usr/local/bin/openspec|OTHER|/usr/local/bin/openspec update",
            "/usr/local/bin/openspec|WSL|openspec update",
            "C:\\Users\\me\\AppData\\Roaming\\npm\\openspec.cmd|WSL|openspec update",
    })
    void theLineQuotesTheCliForTheShell(String executable, Shell shell, String expected) {
        assertEquals(expected, TerminalCommand.line(executable, shell, "update"));
    }

    @Test
    void noCliMeansTheBareName() {
        assertEquals("openspec config profile", TerminalCommand.line(null, Shell.POSIX, "config", "profile"));
        assertEquals("openspec init", TerminalCommand.line(" ", Shell.POWERSHELL, "init"));
    }

    @Test
    void aLineBreakInThePathNeverReachesTheTerminal() {
        assertEquals("openspec update", TerminalCommand.line("/opt/x\nrm -rf ~/openspec", Shell.POSIX, "update"));
        assertEquals("openspec update", TerminalCommand.line("C:\\x\rdel", Shell.POWERSHELL, "update"));
    }

    @Test
    void argumentsAreFixedWords() {
        assertThrows(IllegalArgumentException.class, () -> TerminalCommand.line("openspec", Shell.POSIX, "a b"));
    }
}
