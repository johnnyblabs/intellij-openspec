# Proposal

## Why

The Bulk Archive dialog differs from OpenSpec's `bulk-archive` workflow at the selection step:
- **No auto-selection.** Every release from 1.3.0 to 2.2.0 says "Do NOT auto-select. Always let the user choose", with an option for "All changes". The dialog starts with every row ticked.
- **Incomplete changes.** Every release's status table warns about a change with incomplete artifacts or tasks ("add-verify-skill: 1 incomplete artifact, 3 incomplete tasks"). Before archiving, it asks "Archive all N changes", "Archive only N ready changes (skip incomplete)" or "Cancel". From 1.7.0 the workflow spells out the routing: Cancel archives nothing, and ready-only records the rest as Skipped. From 1.13.2 the selection also shows each change's task status. The dialog shows only an artifact count and archives incomplete changes without a word. The plugin's own spec already asks for an incomplete-change warning, which the dialog never shows.
- **Consent.** The plugin archives each change with `openspec archive --yes`, which passes the CLI's own "incomplete tasks, continue?" stop. So the dialog is the only place the user can agree to archive unfinished work, and today it doesn't ask.

## What Changes

- **Nothing ticked at first.** Rows start unticked. A **Select all** checkbox ticks or unticks every row, as the workflow's "All changes" option does. **Archive Selected** is disabled until a change is ticked.
- **Artifacts and tasks.** The table shows each change's artifacts ("4/4") and tasks ("3/5", or "No tasks") in their own columns, with a warning icon on an incomplete change. Tasks are counted as the tool window counts them. Run results (Archiving, Done, Failed, Blocked, Skipped) get their own column.
- **A question before archiving incomplete changes.** When the selection includes incomplete changes, **Archive Selected** first names each one and what's incomplete. It says that changes with open tasks will be archived even though OpenSpec would otherwise stop and ask. It offers **Archive All N**, **Archive K Ready (Skip Incomplete)** (when any are ready) and **Cancel**, with Cancel as the default. A change left out this way shows "Skipped: incomplete". A selection with no incomplete change archives without the extra question.
- **Recorded differences** (`docs/cli-parity.md`):
  - The dialog counts tasks in `tasks.md` on every release, where the workflow reads the schema's tracked task files (1.4.0+) or `openspec list --json` (1.13.2+). This is the count every plugin surface uses, and fixing it for all of them is tracked separately.
  - A change whose status can't be read counts as incomplete and is named in the question, where 1.13.2+ stops the whole batch.
  - Blocked changes are found when the run starts, after the question, so the question's "ready" count can include one the run then blocks.
  - A selection with no incomplete change archives without a question, where the workflow always asks "Archive N changes?". Pressing Archive Selected after ticking the rows is that choice.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `bulk-archive`: "Bulk archive dialog" starts with nothing selected, offers Select all, shows artifacts and tasks, and asks before archiving incomplete changes.

## Impact

- `dialogs/BulkArchiveDialog`: row defaults, the Select all checkbox, the Artifacts, Tasks and Result columns, the question before the run, the "Skipped" result.
- Tests: readiness from captured status and real task files, the question's three outcomes through the platform's test dialog, Select all, the columns, and the template's selection lines.
- A UI change: the PR goes into v2.2.0's single uiSmoke run.
- Docs: `docs/cli-parity.md`, `docs/feature-reference.md`, CHANGELOG under Fixed.
