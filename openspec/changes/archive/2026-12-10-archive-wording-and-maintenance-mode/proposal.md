# Proposal

## Why

Archive's action description says it archives the change "and update main specs", but whether the main specs change is the user's choice in the sync prompt: Sync and Archive, or Archive Without Syncing. The Change Deltas pane's legend says what happens "On archive", which is true only when the plugin merges the deltas. OpenSpec 2.3 also adds a note to `openspec archive --help`: an AI agent should use the archive skill, the CLI's deterministic spec merge is in maintenance mode, and existing CLI workflows remain supported. The plugin's Archive, Sync Specs and Bulk Archive run that merge (`openspec archive`), so the stance needs recording, and nothing the plugin says may contradict it. The linked tracker entries record both gaps.

Checking the wording also showed the main spec's Archive action requirement out of date with the code: it names a "Sync First" option that only syncs, where the prompt offers Sync and Archive, which merges and then archives, and it promises post-archive commit, push and tracker updates the plugin doesn't make.

## What Changes

- **Archive's description says syncing is optional.** The action's description (menu tooltip, Search Everywhere, status bar) becomes "Archive a completed change, optionally syncing its specs into the main specs", after upstream's archive workflow (whose description opens "Archive a completed change") and the plugin's own prompt.
- **The delta legend says when it applies.** The Change Deltas pane's line now reads as what the plugin's merge does ("When the plugin merges these deltas: ADDED adds …"): Sync Specs, Sync and Archive and Bulk Archive apply it, Archive Without Syncing doesn't, and an agent's own sync skill merges differently (it keeps scenarios a MODIFIED block leaves out).
- **The Archive action requirement matches the code.** The CLI archives from 1.5 (the plugin archives itself below that, or with no CLI); the prompt's options are Sync and Archive, Archive Without Syncing and Cancel, and Sync and Archive merges and then archives; the prompt appears whenever the change has delta specs; and the post-archive commit, push and tracker steps the plugin never made are dropped.
- **The sync prompt stops calling the deltas unsynced.** It appears for any change with delta specs, including one already synced with Sync Specs, so it says the change has delta specs and that Archive Without Syncing is the choice once they're merged.
- **The maintenance-mode stance is recorded, not surfaced.** `docs/cli-parity.md` records that 2.3 marks the CLI's deterministic merge as maintenance mode (merge unchanged: the `archive-2.3.0` corpus matches 2.2.0's), that the plugin keeps using `openspec archive` as a supported CLI workflow, and that upstream's open question about the merge is the tripwire for `CliArchiveMerge`, `SpecMerge` and the archive corpus at each CLI bump. The UI gains no maintenance-mode wording.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `workflow`: the Archive action requirement. The prompt's options and their effects match the code, the action's description says syncing is optional, and no post-archive commit, push or tracker step is required.
- `spec-viewer`: the Delta operation legend requirement says the legend describes the plugin's merge, not every archive.

## Impact

- **Code:** `plugin.xml` (Archive's description), `toolwindow/SpecPreviewRenderer` (`DELTA_LEGEND`), `dialogs/ArchiveSyncPrompt` (its message).
- **UI-bound:** an action's presentation and the tool window, so the maintainer's uiSmoke run gates the merge.
- **Docs:** `docs/cli-parity.md`, `docs/feature-reference.md` where it echoes either text, `CHANGELOG.md`.
- **Compatibility:** no behavior change on any CLI release; IntelliJ 2024.2+ unaffected.
