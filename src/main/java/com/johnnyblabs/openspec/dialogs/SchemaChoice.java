package com.johnnyblabs.openspec.dialogs;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.johnnyblabs.openspec.model.SchemaInfo;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.SchemaService;
import com.johnnyblabs.openspec.settings.OpenSpecSettings;
import com.johnnyblabs.openspec.util.ChangeCreation;
import com.johnnyblabs.openspec.util.CreationOptions;
import com.johnnyblabs.openspec.util.ConfigYaml;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import java.io.IOException;
import java.util.List;

/**
 * The selector a change-creating flow (New Change, Direct API Propose, the FF form) shows to pick how the change is
 * created ({@link ChangeCreation}), with the notice to show beside it: {@link CreationOptions} decides, from the
 * project's inputs this gathers.
 *
 * <p>When the root the CLI resolves links presets (CLI 2.4.0+, or undetected, which counts as the target release),
 * the items are the linked presets, the first as the default passing no flag as upstream's workflows do, then each
 * schema as using no preset; the default is preselected. Otherwise they are the schemas, shown only when there are
 * several, with the Settings default schema preselected; and when presets are linked but won't apply (an older CLI, or
 * none), the notice says so. Its accessible name stays {@code Schema} whichever label it shows.
 */
public record SchemaChoice(JComboBox<CreationOptions.Item> combo, boolean visible, String label, @Nullable String notice) {

    public static final SchemaChoice NONE = new SchemaChoice(new JComboBox<>(), false, CreationOptions.SCHEMA_LABEL, null);

    public static SchemaChoice forProject(Project project) {
        return of(gather(project));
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
        // getDefaultSchema (raw), NOT getEffectiveSchema — see OpenSpecSettings.getDefaultSchema Javadoc.
        String settingsDefault = OpenSpecSettings.getInstance(project).getDefaultSchema();
        return CreationOptions.build(presets, presetsKey, config != null, schemas, release, cliAvailable, settingsDefault);
    }

    public static SchemaChoice of(CreationOptions.Built built) {
        JComboBox<CreationOptions.Item> combo = new JComboBox<>(built.items().toArray(CreationOptions.Item[]::new));
        combo.getAccessibleContext().setAccessibleName("Schema");
        if (!built.items().isEmpty()) combo.setSelectedIndex(built.selected());
        if (built.presetsOffered()) combo.setToolTipText(CreationOptions.TOOLTIP);
        return new SchemaChoice(combo, built.visible(), built.presetsOffered() ? CreationOptions.PRESET_LABEL : CreationOptions.SCHEMA_LABEL,
                built.notice());
    }

    /**
     * The config of the root the CLI resolves ({@link OpenSpecFileUtil#getOpenSpecRoot}: a store's, for a project
     * that points to one), {@code config.yaml} else {@code config.yml}, from the in-memory file system: empty when the
     * root has neither (so it links no presets), null when the root isn't resolved yet or the file can't be read.
     */
    static @Nullable String configText(Project project) {
        VirtualFile root = OpenSpecFileUtil.getOpenSpecRoot(project);
        if (root == null) return null;
        VirtualFile file = root.findChild("config.yaml");
        if (file == null) file = root.findChild("config.yml");
        if (file == null) return "";
        if (file.isDirectory()) return null;
        try {
            return VfsUtilCore.loadText(file);
        } catch (IOException e) {
            return null;
        }
    }

    /** How to create the change: the selected item's, or the CLI's default when the selector isn't shown. */
    public ChangeCreation selected() {
        if (!visible) return ChangeCreation.DEFAULT;
        return combo.getSelectedItem() instanceof CreationOptions.Item item ? item.creation() : ChangeCreation.DEFAULT;
    }
}
