## Why

When the plugin answers for Apply itself, it reads every unusual `apply.tracks` value as "the tracked file is missing" and reports the change blocked. That happens when no CLI is detected, and for the files the prompt and the panel name at the detected release. The CLI behaves differently, and the difference depends on the release:

- **From 1.8.0**, a schema whose `apply.tracks`, an artifact's `generates` or its `template` is empty or absolute, has a `..` segment or holds a NUL fails schema validation (`relativePathSchema`, 1.8.0 `dist/core/artifact-graph/types.js:3-34`, unchanged to 2.4.1). `instructions apply` then gives no answer, and `list` counts the top-level `tasks.md` (`task-progress.js` catches the error).
- **Before 1.8.0**, the value is joined to the change folder (`path.join`, 1.7.0 `dist/commands/workflow/instructions.js:280`). An absolute value lands inside the change, and a `..` value reads the file outside it when one exists there. An empty value is no tracking (`if (tracksFile)`, 1.7.0 `:279`).
- **A folder at the tracked path**, before 1.13.2: `existsSync` is true, then `readFile` fails with EISDIR and the run fails (1.13.1 `:402-404`, 1.7.0 `:281-283`). From 1.13.2 a literal output that isn't a file is no output (`resolveArtifactOutputs`, 1.13.2 `core/artifact-graph/outputs.js:96`), so the change reads as missing, as the plugin already says.

## What Changes

- From 1.8.0, a schema with a path field the CLI refuses (including an empty one) is read as a schema the CLI refuses. With no CLI, Apply then shows its no-answer notice instead of calling the change blocked, and the change list counts `tasks.md`. For a detected release, the full prompt and the panel name no tracked file.
- Before 1.8.0, `apply.tracks` is joined to the change as Node's `path.join` joins it. An absolute value names a file inside the change. A `..` value names the file it reaches outside the change. An empty value means no task tracking.
- Before 1.13.2, a folder at the tracked path gives no apply answer. From 1.13.2 it still reads as a missing file. With a detected CLI, Apply's own outcome is the CLI's answer, so these rules decide only which files the prompt and the panel name.
- The no-CLI notice names the schema among the causes: "it refuses the change file or its schema, or stops on a linked preset".
- New captures on every release the task-progress script covers prove each case. Where a capture contradicts the source reading above, the capture decides.

## Capabilities

### New Capabilities

### Modified Capabilities

- `workflow`: Apply, its full prompt and the panel follow the release's rules for an `apply.tracks` path outside the change, a path field the CLI refuses, and a folder at the tracked path.

## Impact

- `util/TaskFiles` (the apply and list sides' file choice by release), used by `actions/OpenSpecApplyAction`, `services/TaskProgress` and `toolwindow/WorkflowActionPanel`. The path check reuses `SchemaSpecsArtifact.relativeInside`, the port of `relativePathSchema`.
- A new `tracks-paths` project in `scripts/capture-task-progress.py`, captured on its releases.
- `docs/cli-parity.md`: the Known gaps row for this is resolved, or narrowed to what the captures leave open. `CHANGELOG.md` gets an entry.
- `actions/ApplyGate.noAnswerMessage`: one sentence of the no-CLI notice changes. No other UI changes. No platform API change, so 2024.2 support is unaffected.
