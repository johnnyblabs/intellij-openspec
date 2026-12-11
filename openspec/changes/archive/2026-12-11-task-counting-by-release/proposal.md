## Why

The plugin counts a change's tasks with OpenSpec 1.13.1's task-line rules on every release, and reads only `tasks.md`. Upstream counts tasks in `dist/utils/task-progress.js` (used by `list`, `view` and archive), and its rules changed by release:
- **1.3.0:** a task is `- [ ]` or `* [ ]` at the start of the line, with a space after the bullet; `[x]` or `[X]` is done.
- **1.6.0:** the files counted are every file the schema's `apply.tracks` matches, not only `tasks.md`.
- **1.8.0:** indented tasks, and no space required after the bullet.
- **1.13.1:** `+` and ordered (`1.`) bullets, any single-character mark (`[~]`), empty boxes (`[]`), and a link guard (`- [x](url)` is not a task).
- Before 1.8.0, `instructions apply` uses a parser of its own; from 1.8.0 it shares the counter. From 1.14.0 apply reads every file `apply.tracks` matches.

So on 1.3.0–1.12.x the plugin over-counts, and under a custom schema from 1.6.0 it counts the wrong file. It also reports "N in progress" for `[~]`. Upstream's own source says OpenSpec "does not adopt `[~]` or any other marker's meaning", so that count is a concept the CLI lacks.

New captures (`fixtures/cli/<v>/task-progress/`, on 1.3.0, 1.5.0, 1.6.0, 1.7.0, 1.8.0, 1.13.0, 1.13.1 and 2.3.0) pin each rule with `list --json` and `instructions apply --json`. They cover the 1.13.2 grammar and marker trees replayed, one change per edge line, and five custom-schema layouts. They also show that `list` and apply count differently: apply uses its own grammar before 1.8.0, reads `apply.tracks` without `list`'s fallbacks, and reads a glob's files only from 1.14.

## What Changes

- **With a CLI, every surface shows the CLI's own count, on every release:**
  - the tree's change nodes and Bulk Archive use `list --json` `completedTasks`/`totalTasks`, the counter `list`, `view` and archive's incomplete-task warning use, and the one the bulk-archive template reads;
  - the workflow panel, Apply and Verify use `instructions apply --json` `progress`, which upstream's apply and verify workflows read. From 1.14, Verify honours `taskTrackingConfigured` (not applicable) and `unavailableTrackingFiles` (not verified).
- **Without a CLI**, the plugin counts as its target release (2.3.0) does; when a detected CLI's answer can't be read, it shows no count. That's 1.13.1's grammar (`TaskLines`, unchanged) over the files 2.3 counts:
  - for the list-side surfaces: the artifact whose `generates` equals `apply.tracks`, else the artifact `tasks`, else `tasks.md`, including when the glob matches nothing;
  - for apply: every file `apply.tracks` matches, with no fallback.

  Releases before 2.3 are reached only through their CLI, so no older grammar is ported.
- **"In progress" goes.** A `[~]` task is incomplete, with no count of its own.
- **The workflow panel's file watcher** follows the tracked files, not only `tasks.md`.

## Capabilities

### New Capabilities

### Modified Capabilities
- `verify-workflow`: task counts are the CLI's own (`list` or apply's `progress`, by surface), else OpenSpec 2.3's; no in-progress count.

## Impact

- A parser for `list --json`'s change counts and a `CliCommands` entry for it; `util/ApplyState` (progress, `taskTrackingConfigured`, `unavailableTrackingFiles`); `util/TaskLines` (`inProgress` removed); `services/ApplyPromptBuilder` (`countTasks`/`readTaskCounts`), `toolwindow/SpecTreeModel`, `toolwindow/WorkflowActionPanel`, `services/VerificationService`, `dialogs/BulkArchiveReadiness`, `util/ApplyState.fromTasks`.
- New script `scripts/capture-task-progress.py`, and its captures; contract tests replay them.
- `docs/cli-parity.md` (the task-lines row's captures and releases); `docs/feature-reference.md` (Verify's wording); `CHANGELOG.md`.
- UI: the tree's counts, the panel's label and Verify's finding text, so the PR waits for uiSmoke.
- No platform API change; 2024.2+ support is unaffected.
