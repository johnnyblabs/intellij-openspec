## Why

The plugin asks the same question before every archive of a change with delta specs: Sync and Archive, Archive Without Syncing, or Cancel. Upstream's archive workflow first assesses each capability and asks a different question in two states (2.3.0 `templates/workflows/archive-change.js`; the three-way question exists from 1.13.1, and 1.3.0–1.13.0 already tell an already-synced change apart):

- **Sync-blocked:** a capability with no main spec whose delta has MODIFIED or RENAMED requirements, or has no ADDED requirements and the change doesn't declare `retire_capabilities`. The workflow explains why and offers only "Archive without syncing" or "Cancel".
- **Already synced:** nothing is left to apply. The workflow offers "Archive now", "Sync anyway" or "Cancel". A REMOVED-only delta whose change declares `retire_capabilities` counts as already retired, so already synced.

Captures confirm what Sync and Archive does in each state:
- **Sync-blocked, MODIFIED or RENAMED:** the CLI's archive refuses on every captured release (`archive-<v>/new-cap-modified`, `new-cap-renamed`): "only ADDED requirements are allowed for new specs … Aborted. No files were changed."
- **Sync-blocked, REMOVED-only:** refused with "Spec must have at least one requirement" (new captures `archive-<v>/new-cap-removed-only`, 1.3.0–2.3.0).
- **Already retired:** the same delta with `retire_capabilities` archives with "Specs already in sync" from 1.8.0 (new captures `archive-<v>/new-cap-removed-only-retiring`).
- **Already synced:** a change that is already synced archives harmlessly from 1.7.0. Earlier releases re-apply the delta and refuse it.

So Sync and Archive is a button that can only fail when sync is blocked, and the question misdescribes an already-synced change.

## What Changes

- The archive sync question branches on the change's sync state, as upstream's archive workflow does:
  - **needs sync:** unchanged. "Sync and Archive", "Archive Without Syncing", "Cancel".
  - **sync-blocked:** names each blocked capability and why, then offers "Archive Without Syncing" and "Cancel".
  - **already synced (1.7+):** says a sync would change no main spec, then offers "Archive Now" (archives without syncing, with the same result), "Sync Anyway" and "Cancel".
  - The needs-sync message no longer suggests the deltas may already be merged, since the plugin now knows.
- The plugin applies the question on every release, not only from 1.13.1, because the CLI's archive refuses the blocked shapes on every release.
- The sync preview no longer reports a capability with no main spec as retired ("deletes specs/x/spec.md") when the CLI archives its REMOVED-only delta as already in sync.
- The state comes from the sync preview the three callers (the workflow panel's Archive, the Archive menu action and Verify's Archive) already compute in the background. No extra CLI run.

## Capabilities

### New Capabilities

### Modified Capabilities
- `workflow`: the Archive action's sync question follows the change's sync state.

## Impact

- `dialogs/ArchiveSyncPrompt`, `services/SpecSyncService` (a sync assessment beside `retiringCapabilities`), the three callers (`toolwindow/WorkflowActionPanel`, `actions/OpenSpecArchiveAction`, `actions/OpenSpecVerifyAction`).
- Captures: `fixtures/cli/archive-<v>/new-cap-removed-only` and `new-cap-removed-only-retiring` on every archive release; `scripts/capture-archive-fixtures.py` gains a case `meta` field.
- `docs/cli-parity.md` Known-gaps row and the archive row; `docs/feature-reference.md`; `CHANGELOG.md`.
- UI: a dialog's text and buttons, so the PR waits for the maintainer's uiSmoke run. Bulk Archive is out of scope: its dialog follows the bulk-archive workflow, which has no per-change sync question.
- No platform API change; 2024.2+ support is unaffected.
