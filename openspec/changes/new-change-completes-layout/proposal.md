## Why

From 1.5.0, `openspec new change` completes an incomplete project before it writes the change (`createChange`, `dist/utils/change-utils.js`; 1.5.0 lines 118–127, 2.4.1 lines 125–151). It creates `openspec/specs/` and `openspec/changes/archive/`. When neither `openspec/config.yaml` nor `config.yml` exists, it writes `config.yaml` as `schema: <the root's default schema>`, which is `spec-driven` on every release (`core/planning-home.js:45`, `core/root-selection.js:77` in 2.4.1), never the `--schema` given for the change. 1.3.0 to 1.4.x create only the change folder.

The plugin's own New Change, which runs when no CLI is installed and so follows the target release, creates `openspec/changes/` when it's missing and nothing else. A project set up by hand, or cloned without its empty folders, is left without a config, `specs/` or `changes/archive/`, where the CLI would have completed it.

## What Changes

- With no CLI, New Change (and Fast-Forward's and Direct API Propose's creation step, which share it) completes the resolved root (the project's, or a followed store's) as `createChange` does from 1.5.0, after the name and schema checks and only when the change is created: `openspec/specs/`, `openspec/changes/archive/`, and `openspec/config.yaml` as `schema: spec-driven` when the project has neither `config.yaml` nor `config.yml`. A schema chosen for the change is not written to the config.
- On a followed release before 1.5.0 it creates only the change folder, as those releases do. With no CLI the followed release is the target, so this branch is reached only by tests; it is kept so the port follows the release like the scaffold's name rule.
- Every check runs before the first write: today `openspec/changes/` is created before the schema check, so a refused schema left it behind. It is now created in the same write command as the change, after every check.
- An empty `openspec/` is not a root for the plugin, so New Change keeps refusing there; upstream 2.x then tries a default store, refuses when stores are registered, and otherwise creates an implicit root, which the plugin doesn't model.
- New captures on 1.3.0, 1.4.1, 1.5.0, 1.6.0, 2.0.0 and 2.4.1: `new change` with no config and no folders, with `--schema` naming a project schema, with only `config.yml`, with only `config.yaml`, onto an existing change, with a refused name, and (from 1.5.0) in a followed store missing its config, or only its folders. A store missing anything is refused as unhealthy on 1.5.x, and from 1.6.0 only one missing its config. The plugin's root resolver ports the 1.6.0 rule, which is the followed release's when there's no CLI; its pre-1.6.0 rule is tracked separately.
- `docs/cli-parity.md`: the Known gap becomes the rule.

## Capabilities

### New Capabilities
<!-- none -->

### Modified Capabilities
- `workflow`: creating a change without the CLI completes the project layout.

## Impact

- `scaffolding/ScaffoldingService.createEmptyChange`.
- `scripts/capture-new-change-layout.py`, `fixtures/cli/<v>/new-change-layout/`.
- A contract test replaying the captures through `createEmptyChange`.
