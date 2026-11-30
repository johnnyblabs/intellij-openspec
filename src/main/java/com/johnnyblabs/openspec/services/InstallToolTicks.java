package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.services.AiToolRegistry.AiTool;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The tool list "Install into this project" opens in place of the CLI's own {@code init} picker, ticked and ordered as
 * that picker is ({@code getSelectedTools}, {@code dist/core/init.js}; the same on 2.1.0 to 2.2.0):
 * <ul>
 *   <li>a tool set up in the project ({@code getToolStates}: one of the release's skills in a folder the tool reads,
 *       or listed and present) is ticked, and listed first;</li>
 *   <li>a tool detected in the project ({@code getAvailableTools}) or by the installer's agent detection (its machine
 *       and project markers, {@link MachineToolMarkers}) is listed next, marked as detected, and ticked only in a
 *       first-time setup: no {@code openspec/} folder and nothing set up;</li>
 *   <li>the rest follow, each group in registry order, which is the picker's.</li>
 * </ul>
 * Only tools the CLI release has are listed. Contract-tested against the picker's captured first screen
 * ({@code fixtures/cli/<v>/install-picker/}).
 */
public final class InstallToolTicks {

    /** One row of the list: ticked, and marked as detected (only when not set up, as the picker labels it). */
    public record Row(AiTool tool, boolean ticked, boolean detected) {
    }

    private InstallToolTicks() {
    }

    /**
     * The rows for {@code project} under the CLI {@code cliVersion}, or with none (the install needs a 2.1+ CLI, so
     * only while it is re-detected) the plugin's target release. Reads the disk: never on the EDT.
     */
    public static List<Row> rows(Path project, CliMachineEnvironment machine, @Nullable String cliVersion) {
        String release = cliVersion != null && !cliVersion.isBlank() ? cliVersion
                : com.johnnyblabs.openspec.util.PluginVersions.targetCliVersion();
        DetectionRules rules = java.util.Objects.requireNonNull(DetectionRules.forVersion(release));
        @Nullable Path home = machine.home().isEmpty() ? null : Path.of(machine.home());
        List<AiTool> listed = new ArrayList<>();
        for (AiTool tool : AiToolRegistry.all()) {
            if (tool.cliId() == null || tool.skillsDir() == null && tool.globalSkillsDir() == null) continue;
            if (!AiToolRegistry.acceptedBy(tool, release)) continue;
            listed.add(tool);
        }
        Set<String> configured = new LinkedHashSet<>();
        Set<String> detected = new LinkedHashSet<>();
        if (rules.is2x()) {
            // One reading of the tool list for both: getToolStates and getAvailableTools read the same one.
            Detector2x.Context ctx = new Detector2x.Context(project, rules, release);
            for (AiTool tool : listed) if (Detector2x.isSetUpForPicker(ctx, tool, home)) configured.add(tool.id());
            for (AiTool tool : Detector2x.detect(ctx, home)) detected.add(tool.id());
        } else {
            for (AiTool tool : AiToolDetector.detect(project, home, rules, release)) detected.add(tool.id());
        }
        detected.addAll(MachineToolMarkers.installed(machine));
        // The picker's shouldPreselectDetected: init's extendMode is that the project's own openspec/ is a directory
        // (not the resolved planning root: a store pointer's config still makes the folder exist).
        boolean firstTime = !Files.isDirectory(project.resolve(com.johnnyblabs.openspec.util.OpenSpecFileUtil.OPENSPEC_DIR))
                && configured.isEmpty();

        List<Row> setUpRows = new ArrayList<>(), detectedRows = new ArrayList<>(), rest = new ArrayList<>();
        for (AiTool tool : listed) {
            if (configured.contains(tool.id())) setUpRows.add(new Row(tool, true, false));
            else if (detected.contains(tool.id())) detectedRows.add(new Row(tool, firstTime, true));
            else rest.add(new Row(tool, false, false));
        }
        List<Row> out = new ArrayList<>(setUpRows);
        out.addAll(detectedRows);
        out.addAll(rest);
        return out;
    }

    /** The {@code --tools} value for the ticked rows, in registry order. */
    public static String toolsArg(List<AiTool> ticked) {
        List<String> ids = new ArrayList<>();
        for (AiTool tool : AiToolRegistry.all()) {
            if (ticked.contains(tool)) ids.add(tool.cliId());
        }
        return String.join(",", ids);
    }
}
