# Design

## Context

`ChangeService.getChangesFromDir` reads each change's `.openspec.yaml` and, when `ChangeMetadataParser` reports it malformed, posts a warning ("`.openspec.yaml` parse error in '<change>': <problem>") through `OpenSpecNotifier`, which doesn't de-duplicate. `getActiveChanges()` runs it on every call. Callers include the tool window's tree and workflow panel on each refresh, and `OpenSpecBulkArchiveAction.update` on each action update (on the background update thread), so one malformed file produces a stream of identical balloons. `update` only needs to know whether the list is empty.

Upstream has no notification: `openspec validate` and `status` report a malformed file when run. The warning and its frequency are the plugin's own, so no CLI rule constrains this change.

## Goals / Non-Goals

**Goals:**
- A malformed file's warning appears once, and again when the file's content changes while still malformed, or when it breaks again after being fixed.
- Bulk Archive's enablement reads no metadata.

**Non-Goals:**
- Changing the warning's text, or where else a malformed file is reported (Validate keeps its own findings).
- Caching the change list.

## Decisions

**Remember the warned content per file.** `ChangeService` (a project service) keeps a `ConcurrentHashMap<String, String>` from the metadata file's path to the text it last warned about. A malformed read warns only when the map holds different text for that path, then records it. Each read of a folder forgets that folder's files it didn't find malformed this time (fixed, unreadable or gone), so a later break, or a broken file that comes back after a branch switch, warns again. A suppressed repeat still logs at debug level. The map is per project and lives as long as the service: reopening the project warns again, which is right, since the user may have forgotten.

*Alternative: de-duplicate in `OpenSpecNotifier`.* That would change every notification's behaviour. Rejected.

*Alternative: a time window.* A balloon every few seconds is still noise, and a time window hides a real re-break. Rejected.

**`hasActiveChanges()`.** It returns whether the changes folder has a subfolder other than `archive`, by the predicate `getChangesFromDir` uses (`isChangeDir`), without reading `.openspec.yaml`. `OpenSpecBulkArchiveAction.update` uses it.

## Risks / Trade-offs

- [A user dismisses the balloon and forgets] → The file stays malformed and Validate still reports it; editing the file and saving another malformed version warns again.
- [The rule in `hasActiveChanges()` drifts from `getChangesFromDir`] → Both call `isChangeDir`, and a test checks they agree.
- [Every refresh still reads and parses each change's metadata] → Only the warning is de-duplicated. Caching the parse is a larger change, out of scope here.
- [An archived malformed file warns once more under its archive path] → It is a different file location, read by the archived list; it warns once there.
