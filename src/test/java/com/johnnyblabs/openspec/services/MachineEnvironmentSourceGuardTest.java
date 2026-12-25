package com.johnnyblabs.openspec.services;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The readers of where the CLI looks on this machine take the environment the CLI is started with
 * ({@link CliMachineEnvironment#current}), never the IDE process's own. A test JVM can't tell the two apart, so this
 * reads the sources: none of these files may read {@code System.getenv} or decide the platform by
 * {@code SystemInfo.isWindows}.
 */
class MachineEnvironmentSourceGuardTest {

    static final Path MAIN = Path.of("src/main/java/com/johnnyblabs/openspec");
    static final List<String> READERS = List.of("services/HomeSkills.java", "services/MachineSkillFolders.java",
            "services/MachineToolMarkers.java", "services/InstallToolTicks.java", "services/GlobalSkillsCache.java",
            "services/SavedSkillsScope.java", "services/CliMachineEnvironment.java", "root/GlobalConfigPaths.java", "coordination/CoordinationPaths.java",
            "dialogs/ManageAiToolsDialog.java");

    @Test
    void theMachineReadersNeverReadTheIdesOwnEnvironment() throws IOException {
        List<String> found = new ArrayList<>();
        for (String file : READERS) {
            List<String> lines = Files.readAllLines(MAIN.resolve(file));
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i).strip();
                if (line.startsWith("*") || line.startsWith("//")) continue;
                // The dialog's install hint picks its wording by OS: not a machine read, so only its environment counts.
                boolean platform = !file.startsWith("dialogs/") && line.contains("SystemInfo.isWindows");
                if (line.contains("System.getenv") || platform) found.add(file + ":" + (i + 1));
            }
        }
        assertEquals(List.of(), found);
    }

    @Test
    void theCliEnvironmentIsTheOneGeneralCommandLineStartsTheCliWith() throws IOException {
        String source = Files.readString(MAIN.resolve("services/CliMachineEnvironment.java"));
        assertTrue(source.contains("com.intellij.util.EnvironmentUtil.getEnvironmentMap()"), "GeneralCommandLine's default parent environment");
        assertTrue(source.contains("com.intellij.util.system.OS.CURRENT == com.intellij.util.system.OS.Windows"));
    }
}
