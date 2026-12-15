# Design

## Context

2.4.0's `ChangeMetadataSchema` (`dist/core/change-metadata/schema.js`) checks its fields in this order:
1. `schema`: optional, a non-empty string;
2. `preset`: optional, a non-empty string, "preset must not be empty";
3. then, as before, `created`, `goal`, `affected_areas`, `initiative`, `skip_specs`, `retire_capabilities`;
4. a refinement: with neither key, `schema: schema or preset is required`.

The first issue decides a marker's reason, and the refinement's comes after every field's.

`readBooleanMarker` (`dist/utils/change-metadata.js`) honors a valid marker only when its schema loads: with `preset:`, `loadLinkedPreset`, else the schema check as before. The preset wins over `schema:` (captured: `marker-preset-over-unknown-schema` deletes the spec).

Every 2.4 command first prepares every linked preset and fails on a missing collection (`prepareLinkedPresets`). So for a marker, the question left is whether the change's preset is linked and loads.

## Decisions

### A preset check beside the schema check

`RetirementMarkers.SchemaCheck` gains a default `preset(String name)`: a verdict on the preset as `loadLinkedPreset` would reach it.
- **LOADS:** the name is linked by a `path:` link whose folder lists `presets/<name>.yaml` under that exact name, and that file has only a preset's fields and a schema that is the collection's own or built in (`readPreset`).
- **NOT_LINKED:** the links parse and don't name it.
- **CANNOT_LOAD:** in every other case:
  - a config with a `presets` key that doesn't parse, or links whose shape `parsePresetLinks` refuses (unknown keys, `sha` with `path`, a `~` path, non-kebab or repeated names);
  - a `repo:` link, whose checkout only the CLI downloads;
  - a missing folder or preset file.

  A command would then stop on `prepareLinkedPresets` (`preset_collection_missing` and friends) before any marker. `SpecSyncService.schemaCheck()` reads the resolved root's config (`RootResolver.configFileOf`).

### An unlinked or unreadable preset refuses the change

On 2.4 `archive` and `validate` call `loadChangePreset` before anything else (`dist/core/archive.js`, `dist/commands/validate.js`). So a change whose preset isn't linked, or is empty or not a string, is refused whole, marker or not (captured: `retire/marker-preset-unlinked`, `marker-preset-empty`, `marker-preset-not-string`, `marker-preset-no-links`).

`RetirementMarkers.presetRefusal(raw, check, changeName, metadataPath, release)` gives that refusal in the CLI's words, the message and fix joined with a space as the plugin reports every CLI refusal (the CLI prints `Fix:` on a line of its own):
- **Not linked:** "Change '<c>' uses the preset '<p>', which isn't linked. Linked presets: <names>." (or "This project doesn't link any presets.") with "Link it again with: openspec preset add <p> <repo-or-path>";
- **Unreadable:** "Can't tell which preset the change '<c>' uses." with "Fix preset in <metadata path>.".

When the plugin merges the change itself (no CLI, or the CLI's merge didn't run), `SpecSyncService.results` refuses every capability with it. When the CLI ran the merge, its own refusal already says so.

### The marker's metadata rules on 2.4

These follow zod 4's first issue, confirmed by running the cached package:
1. `schema`, if present, a non-empty string, even beside a preset;
2. `preset`, if present, a non-empty string;
3. the other fields as before;
4. then, with neither key, `schema: schema or preset is required`. An earlier field's issue comes first (captured: `marker-true-no-schema-bad-created`).

### Following the release

`RetirementMarkers.parse` already takes a release; 2.4's rules apply from `OperationLifecycle.PRESET_FLOOR`. Sync Specs (`SpecSyncService.retirementMarker`) and the retire-marker fix now pass the followed release (`ValidationRelease.followed`) as Validate does. Null still means the newest rules, for callers with no project.

### The readers that name a schema

- **`ChangeMetadata.getPreset()`**, read-only, like `goal`.
- **Explore:** with a preset on 2.4.0+, the heading says `(preset <name>)`. The plugin doesn't resolve the preset's schema, which may live only in its collection.
- **`BuiltInValidator`'s change schema cross-check** is skipped for a preset change on 2.4.0+, as upstream checks only a schema with no preset.
- **The "no schema" advisory**, in the config inspection and the validator's `config-schema-required`, is skipped on 2.4.0+ when the config links presets (`ConfigYaml.linksPresets`). Below 2.4 presets are ignored and the change does default to spec-driven, so the advisory stays.

### Not in this change

- **The sync preview's copied root breaks a relative preset link** (`CliArchiveMerge` copies `config.yaml` verbatim). A separate tracked change owns that: the copy must keep a relative `path:` working.
- **`TaskFiles` resolves a change's schema from `schema:` for `apply.tracks`**, where 2.4 takes the preset's schema. This is tracked separately.
- **The "no schema" advisory has no upstream counterpart:** `validate` prints nothing about a config without a schema on any release (captured: `presets-no-schema/`). It stays a plugin advisory, recorded in `docs/cli-parity.md`, and stands down where its text would be wrong.

## Risks

- **Fixed text, not a parser.** The "isn't linked" message is upstream's text; a later release could reword it. It's held by the capture, like the other pinned reasons.
- **Upstream's own hint is out of date (internal note).** Its archive hint still says `.openspec.yaml` requires `schema:`. The plugin's refusal shows the CLI's text as it is.
