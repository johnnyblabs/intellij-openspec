package com.johnnyblabs.openspec.dialogs;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.johnnyblabs.openspec.model.SchemaInfo;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.SchemaService;
import com.johnnyblabs.openspec.util.ChangeCreation;
import com.johnnyblabs.openspec.util.CreationOptions;
import com.johnnyblabs.openspec.util.ConfigYaml;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import java.util.List;

/**
 * The selector a change-creating flow (New Change, Direct API Propose, the FF form) shows to pick how the change is
 * created ({@link ChangeCreation}), with the notice to show beside it: {@link CreationOptions} decides, from the
 * project's inputs this gathers.
 *
 * <p>When the root the CLI resolves links presets (CLI 2.4.0+, or undetected, which counts as the target release),
 * the items are the linked presets, the first as the default passing no flag as upstream's workflows do, then each
 * schema as using no preset; the default is preselected. Otherwise the first, preselected, is the schema the config
 * names (else {@code spec-driven}), passing no flag, then the other schemas, shown only when there are several; and
 * when presets are linked but won't apply (an older CLI, or none), or the default names a schema the CLI will refuse,
 * the notice says so. Its accessible name stays {@code Schema} whichever label it shows.
 */
public record SchemaChoice(JComboBox<CreationOptions.Item> combo, boolean visible, String label, @Nullable String notice) {

    public static final SchemaChoice NONE = new SchemaChoice(new JComboBox<>(), false, CreationOptions.SCHEMA_LABEL, null);

    /** Gathers a project's inputs; tests replace it to see which thread gathers and what the dialog gets. */
    public interface Gatherer {
        CreationOptions.Built gather(Project project);
    }

    private static final Gatherer REAL_GATHERER = SchemaChoice::gather;
    private static volatile Gatherer gatherer = REAL_GATHERER;

    @org.jetbrains.annotations.TestOnly
    public static void setGathererForTest(@Nullable Gatherer testGatherer) {
        gatherer = testGatherer == null ? REAL_GATHERER : testGatherer;
    }

    /**
     * {@link #gather} for a dialog about to open: from the EDT under a short cancellable progress, since it may run
     * {@code openspec schemas} (its list is cached only once a run succeeds), directly elsewhere. {@code null} when
     * the user cancels, so the dialog doesn't open.
     */
    public static CreationOptions.@Nullable Built gatherWithProgress(Project project) {
        com.intellij.openapi.application.Application app = com.intellij.openapi.application.ApplicationManager.getApplication();
        if (!app.isDispatchThread()) return gatherer.gather(project);
        try {
            return com.intellij.openapi.progress.ProgressManager.getInstance().runProcessWithProgressSynchronously(
                    (com.intellij.openapi.util.ThrowableComputable<CreationOptions.Built, RuntimeException>)
                            () -> {
                                CreationOptions.Built built = gatherer.gather(project);
                                // A Cancel pressed after the CLI returned, during the config reads, still stops.
                                com.intellij.openapi.progress.ProgressManager.checkCanceled();
                                return built;
                            }, "Reading schemas", true, project);
        } catch (com.intellij.openapi.progress.ProcessCanceledException e) {
            return null;
        }
    }

    /**
     * What {@link CreationOptions} decides from the project's inputs: its schemas (which may run {@code openspec
     * schemas} when not cached), its linked presets, its CLI and the Settings default. No UI: callable off the EDT.
     */
    public static CreationOptions.Built gather(Project project) {
        SchemaService schemaService = project.getService(SchemaService.class);
        List<String> schemas = schemaService == null ? List.of()
                : schemaService.listSchemas().stream().map(SchemaInfo::name).toList();
        CliDetectionService detection = project.getService(CliDetectionService.class);
        boolean cliAvailable = detection != null && detection.isAvailable();
        String release = cliAvailable ? detection.getDetectedVersion() : null;
        String config = com.intellij.openapi.application.ApplicationManager.getApplication().runReadAction(
                (com.intellij.openapi.util.ThrowableComputable<String, RuntimeException>) () -> configText(project));
        List<String> presets = config == null ? List.of() : ConfigYaml.linkedPresetNames(config);
        boolean presetsKey = config != null && ConfigYaml.linksPresets(config);
        // The schema a change gets with no flag, read as the CLI reads the root's config; null while it isn't known.
        // The Settings default schema doesn't take part: the CLI preserves the configured default.
        String configSchema = config == null ? null : ConfigYaml.newChangeSchema(config, release);
        return CreationOptions.build(presets, presetsKey, config != null, schemas, release, cliAvailable, configSchema,
                storeRoot(project), configSchema != null && onDisk(project, configSchema));
    }

    /** Whether the root holds {@code schemas/<schema>/schema.yaml}, a project schema the CLI's list may leave out. */
    static boolean onDisk(Project project, String schema) {
        com.intellij.openapi.application.Application app = com.intellij.openapi.application.ApplicationManager.getApplication();
        if (app == null || project.isDisposed() || schema.contains("/") || schema.contains("\\")) return false;
        return app.runReadAction((com.intellij.openapi.util.Computable<Boolean>) () -> {
            VirtualFile root = OpenSpecFileUtil.getOpenSpecRoot(project);
            return root != null && root.findFileByRelativePath("schemas/" + schema + "/schema.yaml") != null;
        });
    }

    /** Whether the root whose config {@link #configText} reads is a store the project points to, not its own. */
    static boolean storeRoot(Project project) {
        com.intellij.openapi.application.Application app = com.intellij.openapi.application.ApplicationManager.getApplication();
        if (app == null || project.isDisposed()) return false;
        VirtualFile root = app.runReadAction((com.intellij.openapi.util.Computable<VirtualFile>) () -> OpenSpecFileUtil.getOpenSpecRoot(project));
        com.johnnyblabs.openspec.root.OpenSpecRootResolver resolver = com.johnnyblabs.openspec.root.OpenSpecRootResolver.getInstance(project);
        if (root == null || resolver == null) return false;
        com.johnnyblabs.openspec.root.OpenSpecRootResolver.Snapshot snapshot = resolver.snapshot();
        return snapshot.resolution().storeBacked() && root.equals(snapshot.openspecDir());
    }

    public static SchemaChoice of(CreationOptions.Built built) {
        JComboBox<CreationOptions.Item> combo = new JComboBox<>(built.items().toArray(CreationOptions.Item[]::new));
        combo.getAccessibleContext().setAccessibleName("Schema");
        if (!built.items().isEmpty()) combo.setSelectedIndex(built.selected());
        combo.setToolTipText(built.presetsOffered() ? CreationOptions.TOOLTIP : CreationOptions.SCHEMA_TOOLTIP);
        return new SchemaChoice(combo, built.visible(), built.presetsOffered() ? CreationOptions.PRESET_LABEL : CreationOptions.SCHEMA_LABEL,
                built.notice());
    }

    /** {@link OpenSpecFileUtil#rootConfigText}. */
    static @Nullable String configText(Project project) {
        return OpenSpecFileUtil.rootConfigText(project);
    }

    /** How to create the change: the selected item's, or the CLI's default when the selector isn't shown. */
    public ChangeCreation selected() {
        if (!visible) return ChangeCreation.DEFAULT;
        return combo.getSelectedItem() instanceof CreationOptions.Item item ? item.creation() : ChangeCreation.DEFAULT;
    }

    /** Selects the item labelled {@code label}; a label that isn't there fails, so a test can't pass on the default. */
    public void selectForTest(String label) {
        for (int i = 0; i < combo.getItemCount(); i++) {
            if (combo.getItemAt(i).label().equals(label)) {
                combo.setSelectedIndex(i);
                return;
            }
        }
        List<String> labels = new java.util.ArrayList<>();
        for (int i = 0; i < combo.getItemCount(); i++) labels.add(combo.getItemAt(i).label());
        throw new IllegalArgumentException("no item '" + label + "' in " + labels);
    }
}
