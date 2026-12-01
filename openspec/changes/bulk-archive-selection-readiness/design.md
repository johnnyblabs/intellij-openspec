# Design

## Context

OpenSpec's `bulk-archive` workflow template (`dist/core/templates/workflows/bulk-archive-change.js`):
- **Step 2, selection.** Every release says "Do NOT auto-select. Always let the user choose", offers "All changes", and allows any number of selections. What each option shows changes: the schema through 1.13.1, and from 1.13.2 the "name and task status from the list output".
- **Step 3b, task counts.** The source changes by release:
  - 1.3.0: `tasks.md`;
  - 1.4.0–1.13.1: the schema's tracked task files, with only `x`/`X` counting as done from 1.13.1;
  - 1.13.2+: `openspec list --json` (`totalTasks`, `completedTasks`). A failed lookup stops the whole batch.
- **Step 6, the table** (unchanged since 1.3.0). A change with incomplete artifacts or tasks is marked "Warn", with a line under "Warnings:", e.g. "add-verify-skill: 1 incomplete artifact, 3 incomplete tasks". Ready means done artifacts and done tasks; "Ready*" is ready with a resolved conflict.
- **Step 7, the question** (labels unchanged since 1.3.0). It asks "Archive N changes?" with "Archive all N changes", "Archive only N ready changes (skip incomplete)" and "Cancel", and "make[s] clear they'll be archived with warnings". From 1.7.0 the routing is spelled out: Cancel archives nothing; ready-only proceeds with the `Ready`/`Ready*` changes and records the rest as Skipped. From 1.13.1, Blocked changes are recorded as Failed, not Skipped.

The workflow moves folders itself, so "with warnings" is only its message. The plugin instead runs `openspec archive <c> --yes --json`. Without `--yes`, the CLI refuses a change with open tasks in JSON mode (`archive_tasks_incomplete`) and asks "N incomplete task(s) found. Continue?" in a terminal. `--yes` passes that stop. The CLI never checks artifact completeness. Verify models the same soft gate as `ArchiveReadiness.IN_PROGRESS`.

`BulkArchiveDialog` starts every row selected (`ChangeRow.selected = true`). It shows "<done>/<total> complete" for artifacts in a 100-pixel Status column that also carries the run's result. It sets `ChangeRow.allComplete` and never reads it, and it has no task status and no question.

## Goals / Non-Goals

**Goals:**
- Selection as the workflow does it: nothing selected at first, Select all, any number.
- Artifacts, tasks and an incomplete marker on each row.
- The workflow's question when the selection holds incomplete changes, with its three outcomes. It is the user's consent for what `--yes` passes.

**Non-Goals:**
- Counting tasks the way each release does. The dialog uses the counter every surface uses (`tasks.md`); following each release's task source is tracked separately for all surfaces. Recorded in `docs/cli-parity.md`.
- Finding blocked changes before the question. Blocked targets are checked when the run starts, as now.
- The order, conflicts and blocked targets, which are already ported.

## Decisions

**Columns.** The columns are: checkbox; Change; Artifacts ("4/4"); Tasks ("3/5", "No tasks", or "?" while loading or when unreadable); Result (empty until the run, then Archiving, Done, Failed: …, Blocked: …, Skipped: incomplete); and the conflict icon. An incomplete change shows `AllIcons.General.Warning` in its Tasks cell, with an accessible name and tooltip saying what is incomplete. The dialog widens from 550×350 to 650×380. The Result renderer colours by prefix, not by substring, so "done" inside other text can't turn green.

**Select all.** A `JBCheckBox` "Select &all" sits above the table.
- **Clicks:** an action listener (user clicks only) stops any cell edit, sets every row, and fires one table change.
- **After any selection change** (a row's tick or Select all): the checkbox is ticked only while every row is ticked; **Archive Selected** is enabled while any row is ticked and every row's status has loaded (`setOKActionEnabled`, untouched once the run has started); and the conflict check runs once, so Select all doesn't start one check per row. Select all is disabled when the run starts.

**Readiness.** A change is ready when its artifact DAG is complete and its tasks are all done, or it has no tasks. "No tasks" counting as ready is inferred: the template only says to note "No tasks", and the CLI's archive raises no task warning at zero. A change whose status can't be read counts as incomplete; the question names it ("status couldn't be read"). Archive Selected waits until every row's status has loaded, so a row still loading never reaches the question. The workflow (1.13.2+) stops the batch instead; recorded. Tasks come from `ApplyPromptBuilder.readTaskCounts`, now shared with the tool window's tree, read with the artifact status on the same background pass. Open editors are saved before that pass, as the archive saves them, so a task ticked in an unsaved `tasks.md` counts. A static helper computes readiness, the cell text, and the warning lines in the workflow's wording ("1 incomplete artifact, 3 incomplete tasks", singular and plural as the template's example).

**The question.** In `doOKAction`, when any selected change is incomplete, `Messages.showDialog(getContentPanel(), message, "Archive N Changes?", options, cancelIndex, Messages.getWarningIcon())`:
- **The message** lists each incomplete change and what's incomplete, at most 8 lines then "and N more". It adds "Incomplete changes are archived as they are." and, when one has open tasks, "Changes with open tasks are archived even though OpenSpec would otherwise stop and ask."
- **The options:** **Archive All N**, **Archive K Ready (Skip Incomplete)** (omitted when K is 0) and **Cancel**. Cancel is the default; Esc counts as Cancel.
- **Outcomes:** Archive K Ready (Skip Incomplete) unticks the incomplete rows, marks them "Skipped: incomplete" and runs the rest; the conflict line is recomputed for the smaller set. Cancel archives nothing and leaves the dialog as it was.

A selection with no incomplete change runs at once, as today. The workflow always asks; pressing Archive Selected after ticking rows is the user's choice here. Recorded. The consent sentence about OpenSpec's stop appears only when an incomplete change has open tasks. The finishing notification counts skipped changes ("2/5 changes archived, 3 skipped (incomplete)").

The question goes through a small `Question` seam: the production one calls `Messages.showDialog` over the dialog (over the project when the dialog has no content panel, as in a headless test). Tests record the title, options and default from the seam, and one test goes through the real call with `TestDialogManager`. Tests answer the question through `TestDialogManager.setTestDialog`, so the production call is exercised.

## Risks / Trade-offs

- [Users used to everything pre-ticked must now tick] → Select all is one click, and it is what the workflow asks.
- [Task counts read only `tasks.md`] → The same count as the tool window, Apply and Verify, so the dialog agrees with them. On a schema with other task files, the row can read ready while `openspec archive` finds open tasks that `--yes` then passes; recorded, and fixed with the other surfaces.
- [A blocked change counts as ready in the question] → The run still blocks it and shows "Blocked"; it is never archived.
- [One more dialog] → It appears only when an incomplete change is selected, which is the case the workflow asks about.
