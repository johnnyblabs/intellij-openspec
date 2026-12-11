package com.johnnyblabs.openspec.actions;

import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.project.Project;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.model.SpecFile;
import com.johnnyblabs.openspec.services.ChangeService;
import com.johnnyblabs.openspec.services.SpecParsingService;
import com.johnnyblabs.openspec.toolwindow.OpenSpecConsolePanel;
import com.johnnyblabs.openspec.toolwindow.OpenSpecConsoleService;
import com.johnnyblabs.openspec.util.OpenSpecNotifier;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Lists specs, active changes, and archived changes.
 *
 * <p><b>Strategy: CLI preferred, built-in fallback.</b> List is a read-only
 * operation. When the CLI is available, its formatted output is displayed
 * directly in the console — this may include richer formatting, DAG status,
 * and information from CLI-specific features. When the CLI is not available,
 * the built-in fallback reads specs and changes from the VFS and produces
 * equivalent output.</p>
 *
 * <p><b>Value-add when CLI is present:</b> CLI list output includes DAG
 * status indicators, artifact completion percentages, and spec cross-reference
 * counts that the built-in fallback does not compute.</p>
 */
public class OpenSpecListAction extends OpenSpecCliAction {

    @Override
    protected com.johnnyblabs.openspec.util.CliArgs getCliArgs() {
        return com.johnnyblabs.openspec.util.CliCommands.list();
    }

    @Override
    protected String getCommandLabel() {
        return "list";
    }

    @Override
    protected boolean handleCliMissing(Project project, AnActionEvent event) {
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            // File I/O on background thread
            String output = listing(project);

            ApplicationManager.getApplication().invokeLater(() -> {
                OpenSpecConsoleService consoleService = project.getService(OpenSpecConsoleService.class);
                OpenSpecConsolePanel console = consoleService != null ? consoleService.getAndActivate() : null;

                if (console != null) {
                    console.clear();
                    console.printCommand("openspec list (built-in)");
                    console.printOutput(output);
                } else {
                    OpenSpecNotifier.info(project, "List", "OpenSpec list generated (built-in)");
                }
            });
        });

        return true;
    }

    /**
     * The no-CLI listing: specs, the active changes as {@code openspec list} lists them, and the archived changes as the
     * CLI's archived-change discovery finds them (hidden folders dropped). Reads files: call it off the UI thread.
     */
    @org.jetbrains.annotations.VisibleForTesting
    public static String listing(Project project) {
        SpecParsingService specService = project.getService(SpecParsingService.class);
        List<SpecFile> specs = specService.parseAllSpecs();

        ChangeService changeService = project.getService(ChangeService.class);
        List<Change> active = changeService.getActiveChanges();
        List<Change> archived = changeService.getArchivedChanges();

        StringBuilder sb = new StringBuilder();
        sb.append("=== Specs ===\n");
        if (specs.isEmpty()) {
            sb.append("  (none)\n");
        } else {
            for (SpecFile spec : specs) {
                sb.append("  ").append(spec.getDomain())
                        .append(" (").append(spec.getRequirements().size()).append(" requirements)\n");
            }
        }

        sb.append("\n=== Active Changes ===\n");
        if (active.isEmpty()) {
            sb.append("  (none)\n");
        } else {
            for (Change change : active) {
                sb.append("  ").append(change.getName()).append("\n");
            }
        }

        sb.append("\n=== Archive ===\n");
        if (archived.isEmpty()) {
            sb.append("  (none)\n");
        } else {
            for (Change change : archived) {
                sb.append("  ").append(change.getName()).append("\n");
            }
        }

        return sb.toString();
    }
}
