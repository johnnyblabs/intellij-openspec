## 1. Captures

- [x] 1.1 `capture-lifecycle.py --new-change-only`: `new-change-presets/` on 2.3.0, 2.4.0 and 2.4.1 (one project, two linked presets, the default on a collection-only schema, beside a project schema; `lifecycle actions`; the config `preset add` writes; a store pointer, and a pointer that links presets itself); documented in the fixtures README
- [x] 1.2 Contract test over the family on every captured release: the `.openspec.yaml` and `change.preset`/`schema` each flag combination gives, the two refusals' codes, 2.3.0's unknown option, that `schemas --json` never lists the collection's schema, and the store pointer's default
- [x] 1.3 `CapturedLifecycleCli` replays this family: `--preset`, its schema and `new change`, and still throws on anything uncaptured

## 2. Catalog and config

- [x] 2.1 `CliFlags`: `--preset` on `new change` and `instructions`, from 2.4.0
- [x] 2.2 A creation selection type (default, preset, schema); `CliCommands.newChange` and `createInstructions` take it; `CliCommandsTest` pins each command line
- [x] 2.3 `ConfigYaml.linkedPresetNames`: the `use` names of the root `presets` list in order, flow and block style; nothing for a value it can't read; tested against the captured `config.yaml` files, including the one `preset add` writes, with the first name checked against the captured `new change` default
- [x] 2.4 Read the names from the root `OpenSpecRootResolver` resolves (a store for a pointer project), via `RootResolver.configFileOf`

## 3. The creation selector

- [x] 3.1 `SchemaChoice`: a pure builder (presets, `presets` key present, schemas, release, CLI available, Settings default) giving the items, the preselection and the notice, as the design's table says; item values with labels; "Preset or schema:" label, accessible name "Schema"; the tooltip
- [x] 3.2 The notice when presets won't apply (below 2.4.0, or no CLI)
- [x] 3.3 `NewChangeDialog`, `ProposeChangeDialog` and the FF form use it (the FF form drops its own combo; its notice in the status line, restored after a run); `createInput` adds `preset: <name>` for a non-default preset; `OpenSpecNewChangeAction`, `OpenSpecProposeAction` and the FF path pass the selection to `new change`, and the lifecycle gate's create read gets the same flag
- [x] 3.4 Tests (`CreationOptionsTest`, `NewChangePresetSelectorTest`, the FF case in `ProposeRunPanelTest`): each flow's command line for the default, another preset and a schema; the single-schema project with presets; the Settings default schema; the notice on 2.3.0 and without the CLI; the gate's argv

## 4. Docs

- [x] 4.1 `docs/cli-parity.md`: the creation selector vs `choosePresetForNewChange`, and the four divergences (the no-CLI scaffold, the gate's matching-flag read, FF's choice, the handoff's preset hint)
- [x] 4.2 `CHANGELOG.md`: a Fixed entry

## 5. Smoke

- [x] 5.1 uiSmoke journey 21 (`newChangeKeepsTheProjectsLinkedPreset`): New Change in a project linking two presets keeps the first

## 6. Review

- [x] 6.1 `change-review plan` findings folded in: test-engineer PLAN (two capture/harness gaps, the pure builder, the mutation list), openspec-guru (names from the CLI-resolved root including stores, the unreadable-key fallback, the undetected-release wording, labels in upstream terms, three divergences, more captures), plugin-ui-specialist (label and accessible name, item labels, one shared builder for the FF form, the notice outside the selector's visibility). The revised design was re-checked by openspec-guru: F1–F6 confirmed, and the handoff hint is recorded as a divergence, with the uncaptured `repo:` download noted. Not applicable: jetbrains-platform-guru (no new platform API), the Direct API provider check (no provider code). Out of scope and tracked separately: with no presets, the Settings schema overrides `config.yaml`'s `schema:`
- [x] 6.2 `change-review pr`, mutations through `scripts/mutation-check.py`: 28 of 28 killed (the test-engineer's 23 and one per rule the review fixes added; two first survived, M5 "presets without CLI" and M16 "the action's scaffold drops the schema", until their tests used a 2.4 release without the CLI and a schema other than the Settings default). Findings fixed:
  - an empty or bare `presets:` counted as linked (`ConfigYaml.linksPresets`, captured on every release);
  - a root still resolving made the selector offer schemas only, opting out of a preset (now a no-flag default on 2.4+);
  - the FF form gathered its inputs on the EDT, where reading the schemas can run the CLI (now off the EDT);
  - a preset chosen with the CLI gone at creation was dropped by the scaffold (now an error);
  - a one-item selector was shown; the FF notice didn't wrap; the tooltip named the wrong file for a store; the notice understated what a preset carries;
  - intellij-code-reviewer: the read used the deprecated `ReadAction.compute` (now `runReadAction`); the FF form's refresh could land out of order or reset the user's pick (now a generation counter, keeping the pick when still offered); the panel no longer gathers on the EDT at construction;
  - tests: the scaffold's exact schema, the unreadable `presets` key, the `config.yml` fallback, the notice rows on screen, the FF notice, and the empty/bare captures.

  Kept, with the reason: with an undetected release, presets linked and only one schema, no flag is passed and a 2.4 CLI applies the default preset, while the notice speaks of a schema; rare, and the target release decides. `LifecycleGate.prepare(project, flow, String)` still reads a create flow's string as a schema: the platform tests use it, and every production create flow calls `prepareCreate`. The store pointer is checked by the contract test (the store's first link is the CLI's default) and resolved by `OpenSpecFileUtil.getOpenSpecRoot`, whose store resolution has its own tests; no platform test points a project at a registered store here.
- [x] 6.3 Full build and `openspec validate --all --strict`
- [x] 6.4 The maintainer's uiSmoke run before merge: green, after journey 21 read the selector's selection from the combo (a closed combo's painted value isn't visible text)
