# Proposal

## Why

The plugin names the archive folder and refuses an existing one in a single way, which is OpenSpec 1.8's. But OpenSpec changed both rules across its releases, and the plugin acts on them in three places: its own archive (used with no CLI, or with CLI 1.3 or 1.4), the collision check that Bulk Archive runs before syncing, and the folder name that check predicts. On older releases the plugin can therefore disagree with the CLI the user has installed. The full CLI parity sweep found the gap, and the linked tracker issue records it.

What each release does, read from the released `dist/core/archive.js` and the bulk-archive workflow template:

| Releases | Archive folder name | When an existing target is refused |
|---|---|---|
| 1.3–1.6 | always `<UTC date>-<name>`, so a name that already starts with a date gets a second one | after the main specs are written: the specs change, and the change stays active |
| 1.7 | `<local date>-<name>`; a name that already starts with a date is kept | after the main specs are written |
| 1.8 onward | as 1.7 | before any spec is written |

Bulk Archive's workflow changed too. Through 1.13.0 its template checks the target only at move time, after syncing. From 1.13.1 it blocks, before any spec is written, every selected change whose target exists or that resolves to the same target as another selected change. The template words both cases "Archive directory already exists". It also re-checks just before each move, and records a collision found then as Failed.

On CLI 1.5–1.7, the plugin hands the archive to `openspec archive`, which writes the main specs and then refuses an existing target. Its `--json` refusal doesn't say that specs changed, so today the user is told only that the folder exists.

Today's captures cover the refusal message and the folder name from 1.5.0 onward, but nothing for 1.3 or 1.4. No capture records whether any spec was written before a refusal.

## What Changes

- The archive folder name follows the detected CLI release: the 1.3–1.6 rule (always prefix, UTC date) or the 1.7+ rule (keep a dated name, local date). With no CLI, the plugin follows its target release, 2.2.0.
- The plugin's own archive follows the release's order. On CLI 1.3 and 1.4 it syncs the specs, then refuses an existing target, as those releases do. With no CLI it checks the target first, as 2.2.0 does.
- When the plugin archives a change itself on CLI 1.3/1.4, or the CLI refuses an existing target on 1.5–1.7 with spec sync on, the message leads with the consequence: the main specs were updated, but the change wasn't archived and is still active. It also says to rename or remove the existing archive folder, and before 1.7, where a second sync would be refused, to archive again without syncing.
- Bulk Archive's pre-sync collision check follows the release:
  - below 1.8, no block: each change's own archive decides, which matches the template's move-time failure;
  - 1.8–1.13.0, an early block for an existing target, because `openspec archive` itself refuses before writing from 1.8 (recorded as the basis);
  - from 1.13.1, the template's rule: an existing target, or two selected changes resolving to the same target, are blocked with its wording. The row names the folder and, for a shared folder, the other change. A collision found just before a change's archive shows as Failed.
- Captures:
  - `existing-target-utc`, `existing-target-local`, `existing-target-skip-specs` (both dated folders pre-created) and `already-dated-name` on 1.3.1, 1.4.1, 1.5.0, 1.6.0, 1.7.0 and 1.8.0, plus a change that would write nothing (on 1.6.0 and 1.7.0), run in a time zone whose date differs from UTC. The CLI shows which date it used by which pre-created folder it refuses.
  - Every refused run starts from a fresh project and also records the main specs after the refusal.
  - The bulk-archive template's collision text on 1.7.0, 1.8.0, 1.13.0, 1.13.1 and 2.2.0, committed as fixtures, because CI has no package cache.
  - Contract tests compare the plugin's name, order, spec writes and wording against each capture.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `workflow`: the archive-target requirement follows the detected release's naming rule and refusal order, instead of one rule for every release.
- `workflow`: a CLI refusal of an existing target on 1.5–1.7 with sync says that the specs were updated.
- `bulk-archive`: the pre-sync collision check, including two changes that resolve to the same target, follows the release's rule.

## Impact

- **Code:** `ChangeService` (`archiveTargetName`, `archiveConflict`, `archiveItself`), `BulkArchiveDialog` (its production archiver's `check` and `sync`), and a small release rule beside them.
- **Tests and fixtures:** `scripts/capture-archive-fixtures.py` gains cases, the older releases, a time-zone setting and post-refusal spec captures. `ArchiveMergeContractTest` and the Bulk Archive tests replay them.
- **Docs:** `docs/cli-parity.md` (the archive target row and its *Swept* release) and the feature reference's archive notes.
- **Compatibility:** no platform API change; IntelliJ 2024.2+ unaffected. Behavior changes only for users on CLI 1.3–1.7, and for dated change names.
