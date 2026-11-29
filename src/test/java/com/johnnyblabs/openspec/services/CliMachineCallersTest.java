package com.johnnyblabs.openspec.services;

import com.intellij.openapi.project.Project;
import com.johnnyblabs.openspec.root.GlobalConfigPaths;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The callers of {@link CliMachineEnvironment} read the CLI's environment, home and working directory. */
class CliMachineCallersTest {

    @TempDir
    Path tmp;

    @AfterEach
    void restore() {
        AiToolDetectionService.setMachineForTest(null);
        AiToolDetectionService.setHomeForTest(null);
        HomeDirectory.setEnvForTest(null);
    }

    /** The home-folder check uses the CLI's own home ({@code os.homedir()}), not the install rule's. */
    @Test
    void theHomeFolderCheckUsesTheClisHomeNotTheInstallRules() throws IOException {
        Path project = Files.createDirectories(tmp.resolve("project"));
        Path elsewhere = Files.createDirectories(tmp.resolve("profile"));
        // The install rule (USERPROFILE ?? HOME) would say elsewhere; the CLI reads HOME, which is the project.
        HomeDirectory.setEnvForTest(Map.of("USERPROFILE", elsewhere.toString(), "HOME", project.toString()));
        AiToolDetectionService.setMachineForTest(p -> new CliMachineEnvironment(Map.of("HOME", project.toString(),
                "USERPROFILE", elsewhere.toString()), false, project.toString(), p));
        Project ide = mock(Project.class);
        when(ide.getBasePath()).thenReturn(project.toString());
        assertTrue(new AiToolDetectionService(ide).isHomeFolder());

        AiToolDetectionService.setMachineForTest(p -> new CliMachineEnvironment(Map.of(), false, elsewhere.toString(), p));
        assertFalse(new AiToolDetectionService(ide).isHomeFolder());
    }

    /** The saved scope is read from the CLI's global config folder, moved here by XDG_CONFIG_HOME. */
    @Test
    void theSavedScopeIsReadFromTheClisConfigFolder() throws IOException {
        Path config = Files.createDirectories(tmp.resolve("xdg/openspec")).resolve(GlobalConfigPaths.FILE_NAME);
        Files.writeString(config, "{\"skillsScope\": \"global\"}\n");
        CliMachineEnvironment machine = new CliMachineEnvironment(Map.of("XDG_CONFIG_HOME", tmp.resolve("xdg").toString()),
                false, tmp.resolve("home").toString(), null);
        assertEquals("global", SavedSkillsScope.current(machine));
        assertEquals("project", SavedSkillsScope.current(new CliMachineEnvironment(Map.of("XDG_CONFIG_HOME",
                tmp.resolve("xdg").toString(), "OPENSPEC_SKILLS_SCOPE", "project"), false, "/h", null)), "the variable wins");
    }

    /** A relative config folder (an empty HOME) resolves against the CLI's working directory: the project. */
    @Test
    void aRelativeConfigFolderIsTheProjects() {
        Path project = tmp.resolve("project");
        CliMachineEnvironment machine = new CliMachineEnvironment(Map.of("HOME", ""), false, "", project);
        assertEquals(project.resolve(".config/openspec").normalize(), machine.globalConfigDir());
    }

    @Test
    void theConfigFileFollowsTheClisPlatform() {
        CliMachineEnvironment windows = new CliMachineEnvironment(Map.of("APPDATA", tmp.resolve("appdata").toString()),
                true, tmp.resolve("home").toString(), null);
        assertEquals(tmp.resolve("appdata/openspec/config.json"), GlobalConfigPaths.configFile(windows));
    }

    /** Upstream's `if (appData)`: a value of spaces is used as is; only an empty one falls back. */
    @Test
    void aSpaceOnlyAppDataIsUsedAsIs() {
        assumeFalse(System.getProperty("os.name").startsWith("Windows"), "Windows can't hold a folder named \" \"");
        assertEquals(Path.of(" ", "openspec", "config.json"), GlobalConfigPaths.configFile(Map.of("APPDATA", " ")::get, true, "/h"));
        assertEquals(Path.of("/h", "AppData", "Roaming", "openspec", "config.json"),
                GlobalConfigPaths.configFile(Map.of("APPDATA", "")::get, true, "/h"));
    }

    /** A value the platform can't hold as a path is no crash: nothing is read from it. */
    @Test
    void aConfigFolderNoPathCanHoldIsNoCrash() {
        Path file = GlobalConfigPaths.configFile(Map.of("XDG_CONFIG_HOME", "a\u0000b")::get, false, tmp.toString());
        assertFalse(Files.exists(file));
        assertTrue(file.toString().contains(".openspec-config-path-unreadable"));
    }

    /** The install's ticks run the CLI's rules in the project, where a relative value resolves. */
    @Test
    void theInstallDialogsEnvironmentRunsInTheProject() {
        CliMachineEnvironment machine = com.johnnyblabs.openspec.dialogs.ManageAiToolsDialogTestSupport
                .installEnvironment(tmp.resolve("project").toString());
        assertEquals(tmp.resolve("project"), machine.cwd());
    }
}
