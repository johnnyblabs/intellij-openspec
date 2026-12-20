## Why

From CLI 2.4.0, a change's schema comes from its preset before its own `schema:` (`chooseSchema` in `utils/change-metadata.js`). Without a CLI, the plugin counts tasks with `TaskFiles`, which still reads `schema:`, then the config, then `spec-driven`. For a change with a `preset:` it finds the wrong schema's `apply.tracks`. The change node, Bulk Archive, the workflow panel, Apply and Verify then count the wrong files.

With a CLI the plugin shows the CLI's own counts, but the workflow panel's link to the tracked task file is read from disk. For a preset change it links `tasks.md`, where the CLI tracks another file.

## What Changes

These rules apply from 2.4.0. They follow `prepareLinkedPresets`, which runs before every command that reads a project's changes, and `chooseSchema`.

- **A change's preset decides its schema.** The schema's folder is the collection's `schemas/<name>/` when that folder has a `schema.yaml`, else the built-in schema of that name. The project's own `openspec/schemas/` is never consulted for a preset's schema.
- **Every link and every linked preset must load.** If one doesn't, the CLI stops every command that reads the project's changes. The plugin then shows no task count for any change in the project. These checks are ported:
  - the shape of the `presets` list: known keys, `repo` or `path`, a full commit hash, lower-case kebab names, each name listed once;
  - a config that doesn't parse but has a `presets` key;
  - a `path:` collection that isn't a folder;
  - a preset with no file, matched in exact case;
  - a preset file that isn't a mapping, sets a field a preset can't have, or names no schema;
  - a schema named as a path;
  - a schema in neither the collection (exact case) nor the built-ins.
- **A `repo:` link** is read from the commit the CLI downloaded into its global data directory (`PresetDownloads.collectionDir`). When that folder isn't there, the CLI would try to download it, so the plugin can't tell what the CLI would find, and shows no counts.
- **A change whose preset can't be resolved** names a preset no link uses, or has a `preset:` that isn't a non-empty string. It is counted from `tasks.md` for the change node, as `list` counts it. It has no apply count, since `instructions apply` refuses it.
- **A change file the CLI can't read** is counted from `tasks.md` for the change node, and has no apply count. From 1.4.0 that is YAML that isn't a mapping, a `schema:` that isn't non-empty text, a `created:` that isn't `YYYY-MM-DD`, neither `schema:` nor (from 2.4.0) `preset:`, or a schema name no schema has. A name is used as written, so `todo.yaml` names no schema. A name that only the user's global schemas have still counts `tasks.md`, as those aren't read. Before 1.4.0 the change's own schema is used when it names one there is, else the config's. This applies at today's target, so it corrects the no-CLI count now: it used to fall back to the config's schema.
- **Below 2.4.0** a change's `preset:` is ignored, as those releases ignore it.
- **The workflow panel's tracked-file link** uses the detected CLI's release, or the target release when there is none.

The plugin's target release is 2.3.0 today. So without a CLI these rules take effect when the target moves to 2.4.x. The tracked-file link follows a detected 2.4 CLI at once.

## Not covered

These are recorded in `docs/cli-parity.md` as deliberate differences:

- **What a preset or its schema sets is not validated.** The CLI stops on bad preset settings (`context`, `rules`, `operations`; `parsePresetSettings`), and on a collection `schema.yaml` that isn't a valid schema. The plugin still counts. Both cases are captured.
- **A schema folder that leads outside its collection through a link** (`assertPathWithin`) isn't refused.
- **Store roots.** 2.4 reads a store's links from the store's config, and stops when the pointing repo's config has a `presets` key too. Without a CLI the plugin doesn't check the pointing repo's config.

## Evidence

`scripts/capture-task-progress.py` adds forty-one preset projects on 2.3.0, 2.4.0 and 2.4.1, and a `no-schema` project on every captured release, 1.4.0 included, under `<version>/task-progress/`. Each preset project holds:
- its input tree and preset collections;
- for a `repo:` link, the downloaded commit as the CLI found it;
- `list --json`, and `instructions apply --json` per change.

What they show:

- **`presets`, `preset-repo`, `preset-no-templates`, `preset-schema-folder-only`:**
  - A preset whose schema only its collection has, tracking `todo.md`, counts `todo.md` (1/3), although the change's own `schema:` is `spec-driven`.
  - A preset naming the built-in `spec-driven` counts `tasks.md` (1/2), although the change's own schema tracks `todo.md`.
  - A collection's own `spec-driven` wins over the built-in one. A schema folder without `schema.yaml` falls back to the built-in.
  - `templates/` isn't required.
  - A preset-only change works.
  - On 2.3.0 every `preset:` is ignored.
- **`preset-not-linked`, `preset-unreadable`, `preset-config-unparseable-no-key`:** `list` counts the change from `tasks.md`, and `apply` fails for it alone, with `preset_not_linked` or `preset_unreadable`.
- **Every other preset project stops every command, including the plain change in each:** `list` returns no changes, and every `apply` fails. Each breaks one rule alone: a link's shape, keys, names or path, a refused repo address (with a commit planted where the plugin would look), a preset or schema the CLI can't load, or a config that doesn't parse but has a `presets` key. The accepted repo addresses (`ssh://`, the short SSH form, no `.git`) count.

- **`no-schema`:** from 1.4.0, `list` counts `tasks.md` and `apply` refuses a change file with no `schema:`, an empty one, a bad `created:`, a schema no schema has, or `todo-local.yaml`; a change naming another real schema counts with it. 1.3.0 counts the config's schema for each of those, and the change's own when it names a real one. 1.4.0 refuses in text, not JSON.

## Capabilities

### New Capabilities

### Modified Capabilities

- `verify-workflow`: adds a requirement on how the plugin counts a preset change's tasks without a CLI.

## Impact

- **`util/TaskFiles.java`:** schema resolution that depends on the release, and a result that tells "no answer" apart from "no tracking configured".
- **A no-CLI reading of a project's preset links.** It reuses and tightens `SpecSyncService`'s link checks, and uses `PresetDownloads.collectionDir`.
- **Callers:**
  - `services/TaskProgress`;
  - `actions/OpenSpecApplyAction`;
  - `toolwindow/WorkflowActionPanel`, for the tracked file it links to.
- **`docs/cli-parity.md`:** the no-CLI task-count row gains the preset rules. The row that counted an unresolvable schema's `tasks.md` on the apply side is updated.
