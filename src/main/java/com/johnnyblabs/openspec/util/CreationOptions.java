package com.johnnyblabs.openspec.util;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What a change-creating flow offers to pick how the change is created ({@link ChangeCreation}), and the notice to
 * show beside it, from the project's inputs. No UI: the selector ({@code dialogs.SchemaChoice}) shows it.
 *
 * <p>When the root the CLI resolves links presets and the CLI is 2.4.0+ (an undetected release counts as the target
 * release, as {@link CliArgs} resolves it), the items are the linked presets, the first as the default passing no flag, as upstream's workflows run
 * {@code new change}, then each schema as using no preset; the default is preselected, whatever the Settings default
 * schema, since upstream ranks a preset's schema first. A {@code presets} key whose names can't be read still gets
 * the default item, so the change never silently opts out. Otherwise the first item is the default, preselected and
 * passing no flag: it names the schema {@code openspec new change} picks with no {@code --schema} (the config's, else
 * {@code spec-driven}), as upstream's {@code new} and {@code propose} workflows preserve the configured default; the
 * other schemas follow. They are shown only when there are several schemas, or the default isn't one of them. The
 * Settings default schema never preselects: an IDE-local setting would override the project's committed config. When
 * presets are linked but won't apply (an older CLI, or none), or the default names a schema the CLI will refuse, the
 * notice says so.
 */
public final class CreationOptions {

    public static final String SCHEMA_LABEL = "Schema:";
    public static final String PRESET_LABEL = "Preset or schema:";
    public static final String TOOLTIP = "The first linked preset is the default, as openspec new change uses it. A"
            + " schema creates the change with no preset.";
    /** From this release {@code openspec schemas} lists the resolved root's schemas, a store's included. */
    static final String SCHEMAS_FROM_ROOT = "1.9.0";
    public static final String SCHEMA_TOOLTIP = "The default is the schema this project's config.yaml names, or"
            + " spec-driven when it names none, as openspec new change picks it. Another schema passes --schema.";

    private CreationOptions() {
    }

    /** One choice: what it shows and what it passes. */
    public record Item(String label, ChangeCreation creation) {
        @Override
        public String toString() {
            return label;
        }
    }

    /** What {@link #build} decided: the items, which is preselected, whether to show them, and the notice. */
    public record Built(List<Item> items, int selected, boolean visible, boolean presetsOffered, @Nullable String notice) {
    }

    /**
     * The choice for these inputs, as the class comment says.
     *
     * @param presets      the linked preset names, in order ({@link ConfigYaml#linkedPresetNames})
     * @param presetsKey   whether the config links presets ({@link ConfigYaml#linksPresets}), even ones whose names
     *                     can't be read
     * @param configKnown  whether the config was read at all (false while the root is still resolving, or when its
     *                     file can't be read): then nothing says presets aren't linked
     * @param release      the detected CLI release, or null when it isn't known
     * @param cliAvailable whether the CLI will create the change (otherwise the plugin's own scaffold does)
     * @param configSchema the schema a change gets with no flag ({@link ConfigYaml#newChangeSchema}), or null when the
     *                     config isn't known
     * @param storeRoot    whether the root is a store the project points to: before 1.9.0 {@code openspec schemas}
     *                     lists the project's schemas there, not the store's, so an unlisted default isn't called
     *                     unknown
     * @param defaultOnDisk whether the root holds {@code schemas/<configSchema>/schema.yaml}: {@code openspec schemas}
     *                     leaves out a schema whose file doesn't parse, which {@code new change} doesn't refuse as
     *                     unknown, and the list may predate a schema added since; either way it isn't called unknown
     */
    public static Built build(List<String> presets, boolean presetsKey, boolean configKnown, List<String> schemas,
                              @Nullable String release, boolean cliAvailable, @Nullable String configSchema,
                              boolean storeRoot, boolean defaultOnDisk) {
        boolean linked = !presets.isEmpty() || presetsKey;
        // An undetected release counts as the target release, as CliArgs resolves it, so every flag offered resolves.
        boolean applies = cliAvailable && CliVersion.atLeast(release != null ? release : PluginVersions.targetCliVersion(),
                OperationLifecycle.PRESET_FLOOR);
        List<Item> items = new ArrayList<>();
        if (applies && (linked || !configKnown)) {
            // Unknown config: the default passes no flag, so OpenSpec picks a linked preset if there is one, rather
            // than a preselected schema opting the change out of it.
            if (!linked) {
                items.add(new Item("Default (as OpenSpec chooses)", ChangeCreation.DEFAULT));
            } else if (presets.isEmpty()) {
                items.add(new Item("Default (first linked preset)", ChangeCreation.DEFAULT));
            } else {
                items.add(new Item(presets.get(0) + " (default)", ChangeCreation.DEFAULT));
                for (String preset : presets.subList(1, presets.size())) {
                    items.add(new Item(preset + " (preset)", new ChangeCreation.Preset(preset)));
                }
            }
            for (String schema : schemas) items.add(new Item(schema + " (schema, no preset)", new ChangeCreation.Schema(schema)));
            return new Built(items, 0, items.size() > 1, true, null);
        }
        String unknown = null;
        if (configSchema == null) {
            // Without the CLI the plugin's scaffold chooses, and with no config it can read that is spec-driven.
            items.add(new Item(cliAvailable ? "Default (as OpenSpec chooses)" : ConfigYaml.DEFAULT_SCHEMA + " (default)",
                    ChangeCreation.DEFAULT));
        } else {
            items.add(new Item(configSchema + " (default)", ChangeCreation.DEFAULT));
            boolean listIsTheRoots = !storeRoot
                    || CliVersion.atLeast(release != null ? release : PluginVersions.targetCliVersion(), SCHEMAS_FROM_ROOT);
            if (listIsTheRoots && !defaultOnDisk && !schemas.isEmpty() && !schemas.contains(configSchema)) {
                // The CLI's own words (validateSchemaName), its list sorted by code unit as listSchemas sorts it.
                unknown = "The config names the schema '" + configSchema + "', which OpenSpec doesn't list, so creating"
                        + " the change with the default will fail: Unknown schema '" + configSchema + "'. Available: "
                        + String.join(", ", schemas.stream().sorted().toList())
                        + ". Pick another schema, or fix schema: in the config.";
            }
        }
        for (String schema : schemas) {
            if (!schema.equals(configSchema)) items.add(new Item(schema, new ChangeCreation.Schema(schema)));
        }
        String presetsNotice = linked ? notice(presets, release, cliAvailable) : null;
        String notice = presetsNotice == null ? unknown : unknown == null ? presetsNotice : presetsNotice + " " + unknown;
        return new Built(items, 0, schemas.size() > 1 || unknown != null, false, notice);
    }

    /** Why the linked presets won't apply to this change, in plain terms. */
    public static String notice(List<String> presets, @Nullable String release, boolean cliAvailable) {
        String links = presets.isEmpty() ? "This project links presets."
                : "This project links presets (" + names(presets) + ").";
        if (!cliAvailable) {
            return links + " Without OpenSpec, the plugin creates a plain change with a project schema, without the"
                    + " presets' schema, context, rules or lifecycle actions.";
        }
        String which = release != null ? "OpenSpec " + release + " ignores them"
                : "The installed OpenSpec's version couldn't be read, so they aren't offered";
        return links + " " + which + ", so this change gets a project schema, without the presets' schema, context,"
                + " rules or lifecycle actions. Update OpenSpec to 2.4 or later to use them.";
    }

    /** At most three names, then how many more. */
    public static String names(List<String> presets) {
        if (presets.size() <= 3) return String.join(", ", presets);
        return String.join(", ", presets.subList(0, 3)) + " and " + (presets.size() - 3) + " more";
    }
}
