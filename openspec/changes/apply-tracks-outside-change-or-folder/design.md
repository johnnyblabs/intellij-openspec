## Context

`TaskFiles` decides which files the CLI tracks a change's tasks in, on two sides: the list side (`list`, the change list's counts) and the apply side (`instructions apply`). The apply side feeds Apply's gate with no CLI (`OpenSpecApplyAction.diskState`, always at the target release), and, at the detected release, the full prompt's tracked files (`TaskProgress.withTrackedFiles`) and the panel's tracked file (`WorkflowActionPanel`). With a CLI detected, Apply's outcome is the CLI's own answer; the plugin's reading only names files. `TaskFiles.resolve` finds the change's schema, then `applySide` reads `apply.tracks` as a glob (from 1.13.2) or as one literal path (`literal`). `literal` keeps only a regular file inside the change, so every case in the proposal comes out as an empty list, read as "blocked, file missing".

`SchemaSpecsArtifact.relativeInside` already ports `relativePathSchema` for the no-CLI New Change.

## Goals / Non-Goals

**Goals:**
- Port, per release, the cases in the proposal: a path field the CLI refuses (from 1.8.0), the `path.join` reading and the empty value before 1.8.0, and a folder at the literal tracked path before 1.13.2.
- Prove each one against captured runs on every release the task-progress script covers.

**Non-Goals:**
- Other reasons the CLI's schema validation fails (a schema that doesn't parse, a non-string `tracks`, a bad `requires`). Only the path rule is in scope.
- Symbolic links that leave the change. From 1.8.0 `resolveArtifactOutputPath` checks canonical paths (`assertPathWithin`, 1.8.0 `utils/file-system.js:95-105`), so apply fails where the plugin follows the link. A link can't be kept in a fixture that a Windows checkout restores, so this is recorded in `docs/cli-parity.md` and tracked separately.
- The workflow panel's own Apply button, which delivers its prompt without consulting the no-answer outcome. That predates this change, changes the panel, and is tracked separately.
- The list side before 1.8.0 for a `generates` outside the change.

## Decisions

**A refused path field is the existing `REFUSED` resolution.** From 1.8.0 an invalid path field fails the whole schema load (1.8.0 `schema.js:23-26`, `resolver.js:169-173`), and no other location takes over. `REFUSED` already gives what the CLI does: `tasks.md` on the list side and no answer on the apply side. So `resolve` returns it when the release is 1.8.0 or later and the schema's `apply.tracks`, or an artifact's `generates` or `template`, is a string that fails `relativeInside`. A field that is missing or not a string isn't checked here (a non-goal). The check covers the project's own schemas (named by the change file or `config.yaml`); the built-in `spec-driven` always passes. A linked preset's schema is different: from 2.4.0 a preset schema that fails to load stops every command in the root (`preset_invalid`, 2.4.1 `core/presets/preset.js:39-41,119-123`), not only its own change. That belongs to the existing recorded gap that the plugin doesn't check a collection's `schema.yaml` is valid (`LinkedPresets`), so it isn't ported here.
*Alternative:* check only `apply.tracks` in `applySide`. That misses a refused `generates` or `template` on another artifact, which stops the CLI's apply run too, and leaves the list side counting the tracked artifact's files.

**Before 1.8.0, `literal` joins as Node's `path.join` does on the platform.** Leading `/` characters are dropped, and on Windows leading `\` too, before joining. So `/todo.md` names `todo.md` in the change, and on macOS and Linux `\todo.md` is a file of that literal name. A `..` segment may leave the change: the containment check applies only from 1.8.0, where the schema check has already refused such values. A drive-letter value follows the platform too: on macOS and Linux `C:\todo.md` is a name in the change, as POSIX `path.join` keeps it; on Windows it is no file, since win32 `path.join` puts it under the change as a path that can't exist. Neither the backslash nor the drive letter is captured on Windows, and that is recorded.

**A detected CLI whose version can't be read doesn't get the path rule.** Such a reading uses the target release's rules, as before, but a refusal the CLI it runs might not make would make the plugin stricter than that CLI. So the 1.8.0 path rule is off there, and the values are joined instead.

**An empty `apply.tracks` before 1.8.0 is no tracking.** Upstream tests `if (tracksFile)`, so `""` behaves like no `apply.tracks`. From 1.8.0 `relativeInside` refuses it (`.min(1)`).

**A folder at the literal path before 1.13.2 gives no answer.** `literal` reports a file, no file, or a folder. Before 1.13.2 a folder becomes `ApplySide.NO_ANSWER`. That includes the pre-1.13.2 literal reading of a glob, as upstream. From 1.13.2 a folder is "no file", as now.

**The no-CLI notice names the schema.** `ApplyGate.noAnswerMessage` with no CLI says OpenSpec "refuses the change file or its schema, or stops on a linked preset". With a CLI the notice already quotes the CLI's error, which names the field, so it is unchanged. `openspec schema validate` also names the field.

**`relativeInside`'s doc is corrected to "from 1.8.0".** It says 1.10.0 today. The New Change port keeps its own floor, so its behaviour doesn't change.

## Risks / Trade-offs

- [A capture contradicts the source reading, for example `list` failing outright on an invalid schema] → The capture decides. Capture is the first group, and the cases sit in their own project, so a release that fails `list` for the whole project can't spoil the existing `tracks` captures.
- [The notice text changes] → One sentence. Under this release's exception it merges on green CI and goes on the checklist for the maintainer's pre-release UI run.
