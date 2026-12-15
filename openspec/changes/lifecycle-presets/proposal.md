# Proposal

## Why

OpenSpec CLI 2.4.0 adds presets: a project links presets from a preset collection (`presets:` in `openspec/config.yaml`), and a preset can carry its own `lifecycle:` block. Those actions reach agents, but not the plugin:
- **`lifecycle actions --json`** gains `presets: [{name, hooks} | {name, error}]` beside the project's own `hooks`. The key appears only when presets are linked. A preset with no lifecycle is left out. A preset whose block is invalid, or which reuses one of the project's action ids, carries an `error` while the project's own actions still list.
- **`instructions create|apply|archive --json`**, the agent's own read, merge one preset's actions into `lifecycle`, ahead of the project's:
  - `create` uses `--preset`, else the first linked preset, but none with `--schema`;
  - `apply` and `archive` use the change's own `preset:` in `.openspec.yaml`.

  When that preset's block is broken, the read carries `lifecycleError`, and a change or create that uses no preset is unaffected.
- **A link to a preset collection that isn't on this machine** fails the commands the plugin runs here (`lifecycle actions`, `instructions`, `new change`, `archive`) with `preset_collection_missing`.

The plugin reads only the top-level `hooks`, so:
- New Change, Propose, Fast-Forward, Archive and Bulk Archive say nothing about preset actions they skip, and nothing about a preset error the agent's workflow would stop on. This is a consent gap.
- The tool window's `Lifecycle actions` node hides preset actions and preset errors. A project whose only actions come from presets shows no node at all.
- Apply's all-done handoff misses a preset's `change.apply.completed` actions.

## What Changes

- **Read `presets`.** `LifecycleActions` keeps each linked preset's name and either its hooks and actions or its error (message, issues, fix), in the CLI's order. Absent `presets` reads as none.
- **Show them in the tool window.** Under `Lifecycle actions`, each preset with actions gets a node named as the CLI's text output names it (`Preset: <name>`), after the project's hooks, with its hooks and actions as for the project's. A preset error is a warning row under that preset, expanded when it first shows, with the CLI's issues and fix in its preview; it opens nothing, since the preset may be a downloaded copy. The node shows when the project's hooks or any preset have something to show, and the check that skips the CLI run for a config with no `lifecycle` key also lets a `presets` key through.
- **Gate on what the direct command will use.** On 2.4.0 and later, the flows that bypass lifecycle actions read the per-operation input upstream's workflows read, for the same schema or change the plugin's own command uses, instead of `lifecycle actions`:
  - New Change, Propose and Fast-Forward with Direct API read `instructions create --json`, with `--schema` when the user picked a schema, exactly as the plugin then runs `new change`;
  - Archive (every button) reads `instructions archive --change <change> --json`;
  - Bulk Archive reads it once, for the first selected change, as upstream's bulk-archive workflow does;
  - Apply's all-done check takes `change.apply.completed` from the `instructions apply` read it already makes, and the panel's full apply prompt reads `instructions apply` in place of `lifecycle actions`.

  A `lifecycle` there is named in the notice as today, and when the read names a preset, the notice marks each of that preset's actions ("(preset team)"), from the preset's own list in `lifecycle actions`. A `lifecycleError` is an invalid config, worded for the flow at hand: on 2.4 it stops the agent's workflow for changes that use the same preset, not every workflow. Any other failure, such as `preset_collection_missing`, is no notice: the flow runs as the direct command does, and that command then fails with the CLI's error. On 2.3.x the gates keep reading `lifecycle actions`, where there are no presets.
- **New Change still passes a schema in a project with several schemas**, so on 2.4 a change made there uses no preset. A separate change makes New Change keep the project's linked preset. This change's gate reads with whatever schema the flow passes, so it stays right before and after that change.
- **Captures.** `capture-lifecycle.py` gains a `lifecycle-presets/` family on 2.3.0 (the baseline), 2.4.0 and 2.4.1:
  - a preset with actions beside the project's, and with no project block;
  - a preset without lifecycle, and two linked presets;
  - a shared action id, an invalid preset block, and an invalid project block;
  - a first linked preset with no lifecycle, a preset action on `change.apply.completed`, and a preset whose actions have no trigger;
  - a missing collection, and `preset add` refusing an invalid preset block.

  Each case captures `lifecycle actions` (JSON, text, `--at`), `validate --all`, and `instructions create` (with and without `--schema`), `apply` and `archive` for a schema change and a preset change, then the direct `new change` (with and without `--schema`, and the metadata it writes) and `archive` of the preset change.
- **Smoke journeys.** The lifecycle notice journeys add a preset-linked project on the target CLI: Archive's notice names the preset's action and its preset, a preset with an invalid block gives the invalid notice, and the tree shows the preset's row.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `tree-view`: the `Lifecycle actions` node shows linked presets' actions and errors.
- `workflow`: the direct flows name preset actions and preset errors, from the agent's own per-operation read on 2.4.0+.
- `bulk-archive`: the batch notice comes from the same per-operation read.
- `ui-smoke-journeys`: the lifecycle notice journeys cover a preset-linked project.

## Impact

- `util/LifecycleActions` (presets), a reader for the `lifecycle` / `lifecycleError` of `instructions create|archive|apply`, `services/LifecycleGate` (the flow's input, the version split), `util/ApplyState` (the `lifecycle` it already receives), the tool window's lifecycle node and preview, and the five flows' call sites.
- `util/CliCommands` gains `instructions create [--schema]` and `instructions archive --change` builders, catalogued in `CliFlags` (`--schema` on `instructions create` from 2.4.0: 2.3.0 reads it as an artifact read).
- `util/ConfigYaml` gains a `presets` key check for the tree's prefilter; `dialogs/LifecycleNotice` marks preset actions and words a 2.4 invalid config per flow.
- The UI smoke suite's lifecycle journeys.
- Captures under `src/test/resources/fixtures/cli/<v>/lifecycle-presets/`; contract tests that unpin the lifecycle tests from 2.3.0 where a 2.4 capture exists.
- `docs/cli-parity.md` (the `lifecycle actions` and the gate rows), the fixtures README, `CHANGELOG.md`.
