# Proposal

## Why

From OpenSpec CLI 2.4.0, a change's `.openspec.yaml` can name a linked preset in place of a schema:
- `preset:` is a known key, and `schema:` is optional. The metadata schema now requires "schema or preset".
- The change's schema then comes from the preset, ahead of any `schema:` beside it (`chooseSchema`).
- A preset that isn't linked fails `status`, `validate` and `instructions` with `preset_not_linked`. An empty or non-string preset fails them with `preset_unreadable`.

2.3.0 rejects the same metadata: `status` and `instructions` report "Invalid metadata … expected string" for `schema`, and `validate` warns that `preset` is an unrecognized key.

The plugin reads change metadata as 2.3 does:
- **Retirement markers.** `RetirementMarkers` requires `schema`, so a `retire_capabilities` or `skip_specs` marker on a preset change is never honored, and an unlinked preset isn't refused as the CLI refuses it. The plugin's Sync Specs then refuses a retirement that `openspec archive` performs (captured: `marker-preset` deletes the spec on 2.4.0 and 2.4.1). Its reasons also use 2.3's words where 2.4 says `schema: schema or preset is required`.
- **Metadata and Explore.** `ChangeMetadata` has no `preset`, so the Explore context names no schema for a preset change.
- **The validator's schema cross-check** reads only `schema:`, which a preset overrides.
- **The config advisory.** The config inspection and the built-in validator say a config with no `schema` "defaults to spec-driven", which isn't so when it links presets.

## What Changes

- **Metadata follows the release.** From 2.4.0, `RetirementMarkers` applies 2.4's metadata schema:
  - `schema` is optional, but a non-empty string when present;
  - `preset` must be a non-empty string;
  - with neither key, the reason is `schema: schema or preset is required`, after any field's own issue.

  When the plugin merges a change itself:
  - **An unlinked preset** refuses the whole change with the CLI's "isn't linked" message and fix, as `openspec archive` does before any marker is read.
  - **An unreadable preset** (empty or not a string) is refused the same way, with "Can't tell which preset the change '<name>' uses."
  - **A linked preset** is honored when its `path:` collection holds the preset's file.
  - **What the plugin can't check** (a repo link, or a missing folder) fails closed.

  Below 2.4.0 nothing changes. Sync Specs now passes the followed release, as Validate does.
- **`ChangeMetadata` reads `preset`**, read-only, as it reads the other newer keys.
- **Explore names the preset.** On 2.4.0+ the Active Changes heading names a preset change's preset (`(preset other)`), else its schema.
- **The validator's schema cross-check skips a preset change on 2.4.0+**, since the CLI doesn't check that change's `schema:`.
- **The advisory stands down.** On 2.4.0+ the "no schema" advisory, in both the config inspection and the built-in validator, isn't shown when the config links presets. A pointer config was already exempt.
- **Captures:**
  - `capture-spec-retirement.py` gains seven cases on 2.3.0, 2.4.0 and 2.4.1:
    - a linked preset, an unlinked one, and one in a config that links none;
    - an empty preset, and one that isn't a string;
    - a preset beside an unknown schema;
    - neither key with a bad `created:`.
  - `capture-lifecycle.py --new-change-only` gains:
    - `new-change-presets/change-metadata/`: `status`, `validate` and `instructions proposal` for a preset change, both keys, a preset beside an unknown schema, an unlinked preset, an empty preset, and neither;
    - `presets-no-schema/`: a config with presets and no schema.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `spec-sync`: retirement markers on preset changes follow 2.4.
- `validation`: the config advisory and the change schema cross-check know presets.
- `plugin-core`: change metadata reads `preset`.
- `explore-context`: active changes name their preset.

## Impact

- **Code:**
  - `services/RetirementMarkers`, `services/SpecSyncService` (a preset check beside the schema check, and the followed release);
  - `model/ChangeMetadata`;
  - `services/ExploreContextService`;
  - `validation/BuiltInValidator`, `validation/ConfigValidationInspection`.
- **Tests:** the retirement contract tests over the new cases, a metadata contract test over `change-metadata/`, and the inspection and validator tests.
- **Docs:** `docs/cli-parity.md` (the marker port row, and a row for the inspection advisory), `CHANGELOG.md`, the fixtures README.
