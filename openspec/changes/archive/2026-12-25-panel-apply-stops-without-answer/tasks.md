# Tasks

## 1. One read

- [x] 1.1 Move the refusal reading (envelope, `ownError`, `errorLine`) to `util/CliRefusal`; `OpenSpecApplyAction` uses it
- [x] 1.2 Add `TaskProgress.applyAnswer` (counts, refusal, error, cliDetected, stateMissing) from one run; `applyCounts` returns its counts

## 2. Decision and panel

- [x] 2.1 Add `ApplyGate.panelStop`
- [x] 2.2 In `WorkflowActionPanel.onApplyTasks`, read `applyAnswer` once and stop with `panelStop`'s message before `lastPrompt` is set or anything is delivered: `workflowFound` false on the full-prompt path, whether one was found in Direct API, looked up once before the stop

## 3. Tests

- [x] 3.1 Plain tests for `panelStop`: every combination, the messages from `ApplyGate`'s builders and one literal word for word each
- [x] 3.2 `CliRefusalTest` (plain): the envelope, `✖ Error:` and `× Error:`, a crash with an error line but no `✖ Error:`, exit 0. `ApplyAnswerContractTest` (`@CliFixtureSuite`): `TaskProgress.answerFrom(run)` and `diskApplyAnswer` over the captured `tracks-paths` apply runs, the exact set of releases (1.4.0 refusal on stderr, 1.7.0/1.8.0 `p-tracks-outside` exit 0 then the envelope, 1.13.1/1.13.2 `p-tracks-folder` refusal then exit 0)
- [x] 3.3 Platform test `ApplyNoAnswerPanelTest`: no CLI with the captured refused schema; a captured refusal; an unreadable answer (`CliException`) with and without `tasks.md`; Direct API with a workflow found, and with none (refusal notice first; unreadable without `tasks.md` the no-answer notice); the short handoff reads no answer; exactly one `instructions apply` run per click; no `openspec/` folder goes on. "Nothing delivered": no `lastPrompt`, no editor tab, the clipboard sentinel unchanged, no watcher, one warning with the text
- [x] 3.4 Fix the existing panel tests that relied on delivering without an answer (`ApplyPromptInputsPanelTest`, `ApplyMissingWorkflowPanelTest`)

## 4. Gates and docs

- [x] 4.1 PR gates and mutations; record any survivor
- [x] 4.2 `docs/cli-parity.md`: drop the panel sentence and label from the Known-gaps row, record the unreadable-answer fallback as a deliberate difference; CHANGELOG entry; add this change to the v2.4.0 uiSmoke list

## Notes

- Mutations: 22 run through `scripts/mutation-check.py`, 20 killed. Two survivors are equivalent:
  - a stop with no `openspec/` folder: `OpenSpecFileUtil.openspecPath` falls back to `<base>/openspec`, so the branch is reached only by a project with no base path, which has no panel change to apply; a missing folder is read by the disk path, which `ApplyNoAnswerPanelTest` covers;
  - a stop where the tracked files can't be counted: `TaskFiles.count` returns null only for a null list, which returns earlier, so the count is never null there.
- The `× Error:` form (a terminal without Unicode, as on Windows) has no capture; `CliRefusalTest` and `ApplyActionStateTest` cover it with the symbol alone.

