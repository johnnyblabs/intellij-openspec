## 1. Captures

- [x] 1.1 `capture-lifecycle.py --new-change-only`: `new-change-presets/` on 2.3.0, 2.4.0 and 2.4.1 (one project, two linked presets, the default on a collection-only schema, beside a project schema; `lifecycle actions`; the config `preset add` writes; a store pointer, and a pointer that links presets itself); documented in the fixtures README
- [ ] 1.2 Contract test over the family on every captured release: the `.openspec.yaml` and `change.preset`/`schema` each flag combination gives, the two refusals' codes, 2.3.0's unknown option, that `schemas --json` never lists the collection's schema, and the store pointer's default
- [ ] 1.3 `CapturedLifecycleCli` replays this family: `--preset`, its schema and `new change`, and still throws on anything uncaptured

## 2. Catalog and config

- [ ] 2.1 `CliFlags`: `--preset` on `new change` and `instructions`, from 2.4.0
- [ ] 2.2 A creation selection type (default, preset, schema); `CliCommands.newChange` and `createInstructions` take it; `CliCommandsTest` pins each command line
- [ ] 2.3 `ConfigYaml.linkedPresetNames`: the `use` names of the root `presets` list in order, flow and block style; nothing for a value it can't read; tested against the captured `config.yaml` files, including the one `preset add` writes, with the first name checked against the captured `new change` default
- [ ] 2.4 Read the names from the root `OpenSpecRootResolver` resolves (a store for a pointer project), via `RootResolver.configFileOf`

## 3. The creation selector

- [ ] 3.1 `SchemaChoice`: a pure builder (presets, `presets` key present, schemas, release, CLI available, Settings default) giving the items, the preselection and the notice, as the design's table says; item values with labels; "Preset or schema:" label, accessible name "Schema"; the tooltip
- [ ] 3.2 The notice when presets won't apply (below 2.4.0, or no CLI)
- [ ] 3.3 `NewChangeDialog`, `ProposeChangeDialog` and the FF form use it (the FF form drops its own combo; its notice in the status line, restored after a run); `createInput` adds `preset: <name>` for a non-default preset; `OpenSpecNewChangeAction`, `OpenSpecProposeAction` and the FF path pass the selection to `new change`, and the lifecycle gate's create read gets the same flag
- [ ] 3.4 Tests: each flow's command line for the default, another preset and a schema; the single-schema project with presets; the Settings default schema; the notice on 2.3.0 and without the CLI; the gate's argv

## 4. Docs

- [ ] 4.1 `docs/cli-parity.md`: the creation selector vs `choosePresetForNewChange`, and the three divergences (the no-CLI scaffold, the gate's matching-flag read, FF's choice)
- [ ] 4.2 `CHANGELOG.md`: a Fixed entry

## 5. Smoke

- [ ] 5.1 uiSmoke journey: New Change in a project linking two presets keeps the first

## 6. Review

- [x] 6.1 `change-review plan` findings folded in: test-engineer PLAN (two capture/harness gaps, the pure builder, the mutation list), openspec-guru (names from the CLI-resolved root including stores, the unreadable-key fallback, the undetected-release wording, labels in upstream terms, three divergences, more captures), plugin-ui-specialist (label and accessible name, item labels, one shared builder for the FF form, the notice outside the selector's visibility). Not applicable: jetbrains-platform-guru (no new platform API), the Direct API provider check (no provider code). Out of scope and tracked separately: with no presets, the Settings schema overrides `config.yaml`'s `schema:`
- [ ] 6.2 `change-review pr`, mutations through `scripts/mutation-check.py`
- [ ] 6.3 Full build and `openspec validate --all --strict`
- [ ] 6.4 The maintainer's uiSmoke run before merge
