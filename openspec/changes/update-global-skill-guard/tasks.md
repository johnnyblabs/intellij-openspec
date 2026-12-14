# Tasks

## 1. Captures

- [ ] 1.1 `capture-update-dry-run-fixtures.py`: add an edited global skill (2.4.0 and 2.4.1), a global skill a different release installed (`unknown`), each with `--dry-run --force`, and first-time setup (`toolSelectionPending`); run each release's own binary
- [ ] 1.2 A new `capture-update-guard.py`: the real non-interactive `update`, `update --force`, and machine-scope and project-scope `init --tools` against an edited global skill, each in a fresh HOME, recording stdout, stderr, the exit code and whether the edit survived
- [ ] 1.3 Capture on 2.4.0 and 2.4.1; record both families in the fixtures README; no capture leaks a machine path

## 2. Reading the plan

- [ ] 2.1 `UpdatePlanParser`: `asks` and `globalSkills` (`write`, `toolSelectionPending`, `changes` with `edit`); malformed fails the plan; `Plan.isEmpty` counts global changes
- [ ] 2.2 `UpdatePlanContractTest`: every captured plan's global changes are read (the 7 `update-global-skills` gaps removed from `KnownGaps`), exact `asks` and `write` per case, the guard decided per case by upstream's rule; parser unit tests for malformed blocks

## 3. The preview

- [ ] 3.1 `UpdatePreviewModel`: the global group with write wording, edit states, the guarded state, the `asks` line and the tool-selection line
- [ ] 3.2 `UpdatePreviewService`: guarded plans route to Terminal / Discard Edits / Cancel; Discard Edits runs the forced dry run off the EDT and shows the forced preview; applying it runs `CliCommands.updateDiscardingEdits()` once; a failed forced dry run reports and runs nothing
- [ ] 3.3 `UpdatePreviewDialog`: the global group rows, the guarded buttons, the forced mode's consent checkbox gating Apply with Cancel default, the Update in Terminal button
- [ ] 3.4 `CliCommands.updateDiscardingEdits` (`update --force`, prompts off); the `--force` catalog entry already exists

## 4. Machine-wide setup

- [ ] 4.1 `ManageAiToolsDialog`: a guard failure on machine-scope `init` keeps the CLI's message and offers to open the terminal with `openspec init`; the guard fragment is matched against the captured failure

## 5. Docs and proof

- [ ] 5.1 `docs/cli-parity.md` `UpdatePlanParser` row, the fixtures README, `CHANGELOG.md`
- [ ] 5.2 `change-review pr`, the mutations through `scripts/mutation-check.py`, `./gradlew build`, and `openspec validate --all --strict`
- [ ] 5.3 The maintainer's uiSmoke run before merge (the dialog changes)
