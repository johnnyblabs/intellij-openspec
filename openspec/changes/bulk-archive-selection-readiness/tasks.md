# Tasks

## 1. Code

- [x] 1.1 `BulkArchiveDialog.ChangeRow`: unselected at first; task counts loaded with the artifact status (`ApplyPromptBuilder.readTaskCounts`, shared with the tool window), after saving open editors.
- [x] 1.2 Columns: checkbox, Change, Artifacts, Tasks (warning icon, accessible name and tooltip on an incomplete change), Result, conflict; the dialog 650×380; the Result renderer colours by prefix.
- [x] 1.3 Select all above the table: an action listener sets every row; each selection change keeps it in step, enables Archive Selected while a row is ticked and every status has loaded (not after the run starts), and runs the conflict check once. Select all is disabled when the run starts.
- [x] 1.4 A static readiness helper: ready (complete DAG, tasks done or none), incomplete (anything else, including unreadable or loading), the cell texts, and the warning lines in the workflow's wording.
- [x] 1.5 The question in `doOKAction`, through a `Question` seam over `Messages.showDialog`: the incomplete list (at most 8 lines), the consent sentence when a change has open tasks, Archive All N / Archive K Ready (Skip Incomplete) (when K > 0) / Cancel (default; Esc too); ready-only unticks and marks the rest "Skipped: incomplete"; the finishing notification counts skipped changes.

## 2. Tests

- [x] 2.1 Row defaults: unselected; OK disabled at construction.
- [x] 2.2 The readiness helper (`@CliFixtureSuite`), from captured status (`1.6.0/status-complete.json`, `status.json`, a blocked artifact) and real task files (`1.13.2/task-markers`, `task-grammar`, expected counts from that capture's `list.json`): open tasks, incomplete or blocked artifacts and an unreadable status are incomplete; no tasks is ready; the cell texts; the warning line equals the template's example line.
- [x] 2.3 The question, through the seam (title, options, default) and once through `Messages` with `TestDialogManager`: Archive All archives every selected change; Archive K Ready archives the ready ones and shows "Skipped: incomplete" in the Result column; Cancel archives nothing and leaves the run unstarted; an all-ready selection is never asked; the message names each incomplete change; with no ready change there are two options.
- [x] 2.4 Select all ticks and unticks every row and follows the rows; Archive Selected follows the selection and waits for every status; both are fixed once the run starts; Select all's mnemonic and accessible name; the Tasks cell's icon, tooltip and accessible name; the Result colours; the "and N more" cap and plurals; an unreadable tasks file.
- [x] 2.5 Fix the tests that assumed pre-selection: `testOkComesBack…` ticks its row and proves the failing check ran; the row-defaults test; the status text expectations.
- [x] 2.6 The template's selection lines: `scripts/capture-bulk-archive-template.py` writes `selection.txt` and captures 1.13.2 too; `BulkArchiveTemplateContractTest` checks the stable lines on every release, and the 1.7.0 routing, the 1.13.1 Blocked-stays-Failed clause and the 1.13.2 task status on both sides of their boundaries.
- [x] 2.7 Mutations through `scripts/mutation-check.py`: 28 over selection, Select all, the OK state, the question's routing, default and text, the Result and Tasks cells, readiness and the shared task counter. All 28 killed (two after adding tests for a fully unticked selection after the run and a failing task count).

## 3. Docs and checks

- [x] 3.1 `docs/cli-parity.md`: the selection row, and the recorded differences (task source by release, an unreadable status, blocked changes after the question, no question for an all-ready selection). `docs/feature-reference.md`'s Bulk Archive row. The fixture README. CHANGELOG under Fixed.
- [x] 3.2 `./gradlew build` and `openspec validate --all --strict` on the branch.
