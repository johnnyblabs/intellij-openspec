# Tasks

## 1. Captures

- [x] 1.1 A new `capture-update-guard.py`: for each case, the dry run and then the real non-interactive command in the same fresh project and HOME, recording the plan, the output, the exit code and whether the machine's skill folders changed. Cases: an untouched earlier install (`definite`), a project that keeps its own skills, an edited skill, an unverifiable one, a user-added file in an older skill folder (`delete`, `unknown`), the edited skill with `update --force`, beside a switch preview, and with machine- and project-scope `init`
- [x] 1.2 Capture on 2.4.0 and 2.4.1; record the family in the fixtures README; no capture leaks a machine path

## 2. Reading the plan

- [x] 2.1 `UpdatePlanParser`: `asks` and `globalSkills` (`write`, `toolSelectionPending`, `changes` with `edit`); malformed fails the plan; `Plan.isEmpty` counts global changes
- [x] 2.2 `UpdatePlanContractTest`: every captured plan's global changes, `asks`, `write` and `toolSelectionPending` are read exactly (the 7 `update-global-skills` gaps removed from `KnownGaps`); malformed blocks built from a capture fail the plan; `UpdateGuardContractTest` holds the guard and the wording to the real runs' outcomes

## 3. The preview

- [x] 3.1 `UpdatePreviewModel`: the global group with write wording, edit states, the guarded state, the `asks` line and the tool-selection line
- [x] 3.2 `UpdatePreviewService`: the decision is a choice (Apply, Cancel, Terminal, Discard Edits); guarded plans route to Terminal / Discard Edits / Cancel, and Apply on one is refused; Discard Edits runs the forced dry run off the EDT and shows the forced preview; applying it runs `CliCommands.updateDiscardingEdits()` once; a failed forced dry run reports and runs nothing
- [x] 3.3 `UpdatePreviewDialog`: the global group rows, the guarded buttons, the forced mode's consent checkbox gating Apply with Cancel default, the Update in Terminal button
- [x] 3.4 `CliCommands.updateDiscardingEdits` (`update --force`, prompts off); the `--force` catalog entry already exists

## 4. Machine-wide setup

- [x] 4.1 `ManageAiToolsDialog`: a guard failure on machine-scope `init` keeps the CLI's message and offers to open the terminal with `openspec init`; the guard fragment is matched against the captured failure

## 5. Docs and proof

- [x] 5.1 `docs/cli-parity.md` `UpdatePlanParser` row, the fixtures README, `CHANGELOG.md`
- [ ] 5.2 `change-review pr`, the mutations through `scripts/mutation-check.py`, `./gradlew build`, and `openspec validate --all --strict`
- [ ] 5.3 The maintainer's uiSmoke run before merge (the dialog changes)

## Review

- Plan gate:
  - The CLI-fidelity audit found that the guard applies only to a direct refresh, the plan with the `global-skills` note. A switch or setup preview lists the machine-wide skills as an alternative, and its update succeeds even with an edited skill (`switch-edited`). The wording and consent now use the CLI's own words. The revised plan was re-audited and matches upstream exactly.
  - test-engineer moved the oracle to the real runs: each guard case pairs its plan with the real command's exit code and whether the machine's skills changed. The decision became a choice with a terminal seam.
  - plugin-ui-specialist set the button order (Update in Terminal is the default on a guarded plan), the forced plan's title and Apply label, and the accessible names.
- Also fixed: the legacy-cleanup review's terminal fallback said it copied the command without copying it. Both hand-offs now share `OpenSpecTerminalLauncher.launchOrCopy`.
