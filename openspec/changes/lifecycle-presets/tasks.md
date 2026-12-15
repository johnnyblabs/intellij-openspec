# Tasks

## 1. Captures

- [x] 1.1 `capture-lifecycle.py` gains a `lifecycle-presets/` family (and `--presets-only`). Cases:
  - a preset with actions beside the project's block, and alone;
  - a preset without lifecycle, and a preset whose actions have no trigger;
  - two presets, and a first linked preset with no lifecycle;
  - a preset action on `change.apply.completed`;
  - a shared action id, an invalid preset block, and an invalid project block;
  - a missing collection;
  - `preset add` refusing an invalid preset block.

  Each case captures, with `layout.json` taken before any command changes the tree:
  - `lifecycle actions` (JSON, text, `--at change.archive.before`) and `validate --all`;
  - `instructions create` with and without `--schema`, and `instructions apply|archive` for a schema change and a preset change;
  - then the direct `new change` (with and without `--schema`, and the metadata it writes) and `archive` of the preset change.
- [x] 1.2 Capture on 2.3.0 (the baseline), 2.4.0 and 2.4.1
- [x] 1.3 Record the family in the fixtures README; no capture leaks a machine path

## 2. Reading

- [ ] 2.1 `LifecycleActions`: `Listed` gains `presets` (each a name with hooks, or a name with the error's message, issues and fix), in the CLI's order; absent reads as none; a malformed `presets` entry makes the run unavailable, as a malformed hook does
- [ ] 2.2 A reader for `instructions create|archive|apply --json`: `preset`, `lifecycle` (`before`, `completed`) and `lifecycleError`; `ApplyState` keeps `lifecycle` beside `lifecycleError`
- [ ] 2.3 `CliCommands`: `instructions create [--schema]` and `instructions archive --change`, catalogued in `CliFlags` (`--schema` on `instructions create` since 2.4.0)
- [ ] 2.4 `ConfigYaml`: a `presets` key check beside `hasLifecycleKey`
- [ ] 2.5 Contract tests on every captured release, with exact case sets and expected answers taken from sibling captures:
  - the `presets` read equals the text output's `Preset:` blocks; errors are verbatim;
  - the per-operation read equals each `instructions-*.json`;
  - on 2.3.0, `lifecycle actions`' archive titles equal `instructions archive`'s;
  - the new builders' argv equals the captured commands;
  - `ApplyState`'s `completed` titles equal the JSON's;
  - the create read and the direct `new change` agree on the preset (`new-change.openspec.yaml`);
  - the lifecycle tests the linked issue names lose their newest-release pins where a 2.4 capture covers them.

## 3. The gate

- [ ] 3.1 `LifecycleGate`: `prepare` takes the flow's input (a create's schema or null, an archive's change). On 2.4.0+ it reads the per-operation `instructions` answer, and on 2.3.x `lifecycle actions` as today. `lifecycleError` is an invalid config, and any other failure means no notice. When the read names a preset with actions, a second `lifecycle actions` read marks that preset's actions. The reader seam is keyed by the command it runs.
- [ ] 3.2 The call sites pass their input:
  - New Change and Propose: the picked schema;
  - Fast-Forward: its schema;
  - Archive, the panel's Archive and Verify: the change;
  - Bulk Archive: the first selected change.
- [ ] 3.3 `LifecycleNotice`: preset actions marked "(preset <name>)"; a 2.4 invalid config worded for this change or a new change; the full apply prompt's line no longer says "the project's"
- [ ] 3.4 Apply's all-done check takes `completed` from `ApplyState`; the panel's full apply prompt reads `instructions apply`; neither runs `lifecycle actions`
- [ ] 3.5 Platform tests replaying captures through the command-keyed seam. Each asserts exact titles from the capture:
  - New Change with and without a schema;
  - Archive on the preset change and on the schema change;
  - `shared-action-id`: create stopped, create with a schema not stopped, the schema change's archive not stopped;
  - `missing-collection`: no notice;
  - Bulk Archive's order pair: the first selected change decides;
  - Apply running no `lifecycle actions`;
  - the 2.3.0 arm on `lifecycle actions`.

## 4. The tool window

- [ ] 4.1 The prefilter lets a `presets` key through
- [ ] 4.2 The `Lifecycle actions` node:
  - a `Preset: <name>` child per listed preset, after the project's hooks or first when there are none;
  - a preset error as a warning row labelled `Error: <issue>`, which opens nothing, with its preset child expanded when the error first shows;
  - the node shows when hooks or presets have something to show.
- [ ] 4.3 The previews: an action row names its preset; a preset error row lists the CLI's issues and fix and says which flows the agent stops on; the node's preview says presets can add actions
- [ ] 4.4 `LifecycleTreeContractTest` on the 2.4 preset captures, with labels from the captured text output; a platform test for a preset action's preview and the error row opening nothing

## 5. Smoke journeys

- [ ] 5.1 The lifecycle journeys add a preset-linked project on the target CLI: Archive's notice with a marked preset action, the invalid-preset notice, and a `Preset:` row in the tree

## 6. Docs and proof

- [ ] 6.1 `docs/cli-parity.md`:
  - the `lifecycle actions` row and the gate rows, with the 2.4.0 boundary;
  - the bulk-archive difference;
  - the two upstream defect notes, recorded internally;
  - `CHANGELOG.md`.
- [ ] 6.2 `change-review pr`, the mutations through `scripts/mutation-check.py`, the coverage floor ratcheted, `./gradlew build`, and `openspec validate --all --strict`
- [ ] 6.3 The maintainer's uiSmoke run before merge (the tree and the notices change)

## Review

- **Plan gate.**
  - **test-engineer** designed the oracle and the mutation list, and found two capture gaps: a first linked preset with no lifecycle, and a preset action on `change.apply.completed`. Both are now captured.
  - **openspec-guru** found the design on-model. Its findings:
    - New Change passing a schema in a project with several schemas is a separate tracked change;
    - `--schema` on `instructions create` reaches the create read only from 2.4.0;
    - the panel's apply prompt needs its own `instructions apply` read;
    - the invalid notice was over-broad on 2.4;
    - the "every root command" wording was wrong;
    - captures were missing for `new change`, `archive` and a preset with no triggers.

    All of these are folded in. Two upstream defects are recorded in the design.
  - **plugin-ui-specialist:** the tree's prefilter would hide a preset-only project. Its other points are folded in: the preset placement, the expanded error row that opens nothing, the preset origin in the notice, the node's preview, and new smoke journeys.
