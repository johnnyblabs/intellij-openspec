## Context

Upstream counts tasks in two places, and they differ:
- **`task-progress.js`** is used by `list`, `view` and archive's incomplete-task warning, and read by the bulk-archive template from `list --json`.
  - grammar: 1.3.0, then 1.8.0, then 1.13.1;
  - files: from 1.6.0 the artifact whose `generates` equals `apply.tracks`, else the artifact `tasks`, else `tasks.md`, also when the glob matches nothing.
- **`instructions apply`** gives a `progress` read by the apply and verify workflows.
  - grammar: its own before 1.8.0 (`-[ ] a`, a box with no text and a tab in the box differ from `list`);
  - files: the `apply.tracks` path with no fallback, and a glob's files only from 1.14.0;
  - from 1.14 it adds `taskTrackingConfigured` and `unavailableTrackingFiles`.

The captures (`fixtures/cli/<v>/task-progress/`, 8 releases) show every one of these. The plugin has one counter, `TaskLines` (a 1.13.1 port), over `<change>/tasks.md`, used by the tree, the workflow panel, Verify, Bulk Archive and Apply's no-CLI state. Nothing parses `list --json`'s counts today.

## Decisions

- **With a CLI, the CLI's count, by surface.**
  - The change node and Bulk Archive read `list --json`, one call per refresh, through a new parser of its change entries (`completedTasks`, `totalTasks`, 1.3.0+; 2.x wraps them beside `root`).
  - The workflow panel, Apply and Verify read `instructions apply --json` `progress`, which `ApplyState` already parses. It gains `taskTrackingConfigured` and `unavailableTrackingFiles`, which Verify reports as not applicable and not verified.

  Each surface shows what the CLI shows for the same view, on every release, so no older grammar or file rule is ported.
- **Without a CLI, the target release's rules.** The plugin already follows its target (`openspecTargetVersion`, now 2.3.0) when no CLI is detected (`ValidationRelease.followed`), and so do the counts: `TaskLines` (1.13.1, unchanged) over the target's files, cited from its `dist/utils/task-progress.js` and `commands/workflow/instructions.js`.
  - list-side surfaces use list's choice and fallbacks;
  - apply-side surfaces use every `apply.tracks` match with no fallback.

  When a detected CLI's answer can't be read, the surface shows no count: the target's rules may not be that release's.
- **No `[~]` meaning.** `Task.inProgress()` and Verify's "(N in progress)" go.
- **The watcher** follows the files the no-CLI port counted, or `tasks.md` and the schema's tracked files.

## Risks

- `list --json` is a new CLI run per tree refresh. It runs off the EDT with the tree's other reads, and not at all without a CLI. A failure shows no count.
- A user-global (XDG) schema can define `apply.tracks`. The no-CLI port reads project schemas and the built-ins only. That is recorded: with a CLI, the CLI resolves it.
- The `[~]` scenario keeps its title, "Partial tasks count as not-done": a delta can't rename a scenario. Its text now gives `[~]` no meaning of its own.
