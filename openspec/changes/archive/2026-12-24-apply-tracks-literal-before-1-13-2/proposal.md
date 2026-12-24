## Why

Before OpenSpec 1.13.2, `instructions apply` reads a schema's `apply.tracks` as one literal path: it joins it to the change folder and checks that file exists (1.13.1 `dist/commands/workflow/instructions.js:401-402`). From 1.13.2 it reads every file the value matches as a glob (`resolveArtifactOutputs`, 1.13.2 `:404`). The plugin expands the glob on every release. With a 1.3.0–1.13.1 CLI and a glob in `apply.tracks`, the CLI finds no tracked file and reports the change blocked, but the plugin names the glob's files as the tracked ones: Apply's full prompt includes them as the files to mark tasks in, and the panel watches the first of them.

## What Changes

- When the plugin works out which files the CLI tracks for apply at a detected release before 1.13.2, it reads `apply.tracks` as one path, as that release does. A file with that exact name is tracked; otherwise none is, and the panel watches `tasks.md` as it does for any tracked file that doesn't exist.
- From 1.13.2, and with no CLI (the target release), the glob is expanded as before.
- Task counts don't change: with a CLI they are the CLI's, and with none the target release's.
- A capture of a glob `apply.tracks` that no artifact generates, on the releases either side of 1.13.2, proves both readings.

## Capabilities

### New Capabilities

### Modified Capabilities

- `workflow`: the full apply prompt names the tracked files the detected release would read, including a glob `apply.tracks` before 1.13.2.

## Impact

- `util/TaskFiles` (the apply side's file choice by release), used by `services/TaskProgress.withTrackedFiles` and `toolwindow/WorkflowActionPanel.trackedTaskFile`.
- A new case in `scripts/capture-task-progress.py`, recaptured on its releases.
- `docs/cli-parity.md` rows for task counting and the apply prompt.
