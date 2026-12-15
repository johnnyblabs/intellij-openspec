## 1. Captures

- [x] 1.1 `capture-spec-retirement.py`: seven cases on 2.3.0, 2.4.0 and 2.4.1 (`CAPTURE_CASES` re-captures only them)
- [x] 1.2 `capture-lifecycle.py --new-change-only`: `new-change-presets/change-metadata/` (status, validate, instructions proposal for a preset change, both keys, a preset beside an unknown schema, unlinked, empty, neither) and `presets-no-schema/`, on 2.3.0, 2.4.0 and 2.4.1
- [x] 1.3 Fixtures README for both

## 2. Markers

- [x] 2.1 `RetirementMarkers`: 2.4's field order from `PRESET_FLOOR` (schema optional but non-empty when present, preset non-empty, the refinement after every field); a preset change's marker honored when its preset loads, fail closed when it can't be checked; `presetRefusal` gives the CLI's whole-change refusal for an unlinked or unreadable preset
- [x] 2.2 `SchemaCheck.preset(name)` (`SpecSyncService.schemaCheck(openspecDir, …)` for contract tests); `SpecSyncService.schemaCheck()` judges it from the resolved root's config and a `path:` collection's files; the validator's `honorUncheckable` wrapper forwards it; Sync Specs refuses the whole change on `presetRefusal` when it merges itself; Sync Specs and the retire-marker fix (`decide`) pass the followed release
- [x] 2.3 Contract tests: `RetirementContractTest` and `RetireMarkerFixContractTest` replay the preset cases with the release and the production preset check (refused with `preset_not_linked` or `preset_unreadable` as the CLI's message and fix); the `KnownGaps` entry for 2.4.x `marker-true-no-schema` is removed; `change-metadata/` holds the refusal texts

## 3. Readers

- [x] 3.1 `ChangeMetadata.getPreset()`, read-only
- [x] 3.2 Explore names a preset change's preset on 2.4.0+
- [x] 3.3 `BuiltInValidator`: no schema cross-check for a preset change on 2.4.0+; no `config-schema-required` when the config links presets on 2.4.0+
- [x] 3.4 `ConfigValidationInspection`: the same advisory rule
- [x] 3.5 Tests for each: `ChangeMetadataPresetContractTest`, `HonorUncheckableTest`, and new cases in `BuiltInValidatorTest` and `ConfigValidationInspectionTest`

## 4. Docs

- [x] 4.1 `docs/cli-parity.md`: the marker port row (2.4.0), the inspection advisory as a deliberate difference, and the `TaskFiles` gap
- [x] 4.2 `CHANGELOG.md`: a Fixed entry

## 5. Review

- [x] 5.1 `change-review plan` findings folded in; `TaskFiles` follow-up filed.
  - test-engineer PLAN: the validator's wrapper forwards the preset verdict; "can't tell" kept apart from "links none"; the release passed everywhere, `decide` included; captures for a config linking nothing, a preset beside an unknown schema, a config with presets and no schema, and the refinement's order.
  - openspec-guru, twice:
    - an unlinked or unreadable preset is a whole-change refusal, in the CLI's words with its fix (`<preset>` for a non-kebab name, `sanitizeInline`), an unparseable file that mentions `preset:` included;
    - the preset check fails closed on what it can't see (a `repo:` link, malformed links, a missing file);
    - a `schema` beside a preset must still be non-empty;
    - the advisory is recorded as a plugin-only difference.
  - Left out, with the reason: a missing `path:` folder or preset file, which the CLI refuses whole (`preset_collection_missing`, `preset_not_found`), and a preset file that exists but is invalid (`preset_invalid`), aren't captured on this flow. The plugin fails the marker closed there and gives no refusal of its own.
  - Not applicable: plugin-ui-specialist (no new surface), jetbrains-platform-guru (no new platform API), the workflow ↔ UI parity audit (no gating, name or description changes).
- [x] 5.2 `change-review pr`, mutations through `scripts/mutation-check.py`: 29 of 29 killed (22 at first; the seven survivors were weak tests, strengthened in `PresetVerdictTest`, and re-run with the validator's mutations on the final code). Findings fixed:
  - code review:
    - the validator's lax wrapper now reads a preset it can't check as loading, as it does a schema, so a `repo:`-linked preset change's `skip_specs` isn't a false ERROR;
    - from 2.4 the validator refuses an unlinked or unreadable preset in the CLI's words (`change-preset-unusable`), as `openspec validate` does;
    - an empty `preset:` doesn't skip the schema cross-check;
    - the advisory reads the config file `validateConfig` resolved;
    - the kebab check matches the whole name, as JavaScript's `$` does.

  - openspec-guru (code):
    - the preset check reads the links as `parsePresetLinks` checks their shape, and the preset file as `readPreset` reads it, matching the exact file name and checking the fields and the schema;
    - `inline` trims as JavaScript's `trim()` does;
    - the parity rows are corrected;
    - a known-gap row covers the whole-command refusals the plugin doesn't give.
  - test-engineer AUDIT:
    - `PresetVerdictTest` covers every branch of the preset check, a marker on an uncheckable preset, and Sync Specs' whole-change refusal;
    - `ChangeMetadataPresetContractTest` holds the validator's text to the captured `validate`;
    - captures `m-non-kebab` and `m-unparseable` replace two hand-written oracles;
    - `RetirementContractTest` requires 2.4.0 and 2.4.1 and pins the preset cases;
    - Explore's caller follows the release.
  - intellij-code-reviewer: no errors. The validator now reads the config from the change's own VFS root, and a path link's files only when that root is on disk, so its reads can't disagree about the root (tested: the refusal names the VFS config's linked presets).
  Kept, with the reason: a marker on a preset the plugin can't check (a `repo:` link, a missing file) is declined with no reason, as a schema override it can't check is (`marker-invalid-project-schema`). The CLI would either honor it once the collection loads, or refuse the change in words not captured on this flow.
- [ ] 5.3 Full build and `openspec validate --all --strict`
