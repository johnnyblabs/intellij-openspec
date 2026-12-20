package com.johnnyblabs.openspec.util;

import com.intellij.openapi.Disposable;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Disposer;
import com.intellij.testFramework.ServiceContainerUtil;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.settings.OpenSpecSettings;

import java.util.ArrayList;
import java.util.List;

/**
 * Sets a project up the way issue reports describe it: the CLI path in Settings is one the shell's PATH doesn't find.
 * Detection probes only that path (it answers 2.4.1); hand-offs run inline, in a zsh terminal, and record the line
 * the terminal would get. Everything is restored when {@code disposable} is disposed.
 */
public final class TerminalHandOffTestSupport {

    /** A configured CLI under a folder with a space, which no shell finds on its PATH. */
    public static final String CONFIGURED = "/opt/openspec 2.4/bin/openspec";
    /** The line a zsh terminal gets for {@code openspec update} with {@link #CONFIGURED}. */
    public static final String CONFIGURED_UPDATE = "'/opt/openspec 2.4/bin/openspec' update";

    private static final List<String> TABS = new java.util.concurrent.CopyOnWriteArrayList<>();

    private TerminalHandOffTestSupport() {
    }

    /** The tab names of the hand-offs since the last {@link #handOffs}, in order. */
    public static List<String> tabs() {
        return List.copyOf(TABS);
    }

    /** Detects {@code cliPath} (null: no CLI anywhere) and hands off inline; returns the lines the terminal gets. */
    public static List<String> handOffs(Project project, Disposable disposable, String cliPath, boolean terminalOpens) {
        OpenSpecSettings settings = OpenSpecSettings.getInstance(project);
        String before = settings.getCliPath();
        settings.setCliPath(cliPath == null ? "" : cliPath);
        CliDetectionService detection = new CliDetectionService(project);
        detection.setIsWindowsForTest(false);
        detection.setEnvForTest(name -> null);
        detection.setUserHomeForTest(null);
        detection.setIdePathForTest(name -> null, () -> "");
        detection.setExecutableCheckForTest(path -> false);
        com.johnnyblabs.openspec.services.CliDetectionTestSupport.setRunner(detection, cmd -> cliPath != null && cliPath.equals(cmd.getExePath())
                && cmd.getParametersList().getList().equals(List.of("--version")) ? "2.4.1" : null);
        detection.detect();
        ServiceContainerUtil.replaceService(project, CliDetectionService.class, detection, disposable);

        List<String> lines = new java.util.concurrent.CopyOnWriteArrayList<>();
        TABS.clear();
        OpenSpecTerminalLauncher.setHandOffInlineForTest(true);
        OpenSpecTerminalLauncher.setShellForTest("/bin/zsh -l");
        OpenSpecTerminalLauncher.setLaunchForTest((line, tab) -> {
            lines.add(line);
            TABS.add(tab);
            return terminalOpens;
        });
        Disposer.register(disposable, () -> {
            OpenSpecTerminalLauncher.setHandOffInlineForTest(false);
            OpenSpecTerminalLauncher.setShellForTest(null);
            OpenSpecTerminalLauncher.setLaunchForTest(null);
            settings.setCliPath(before);
        });
        return lines;
    }
}
