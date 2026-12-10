# Design

## Context

Upstream, by surface (2.3.0):
- **`openspec archive --help`:** "Archive a completed change and update main specs", with `--skip-specs` to skip the spec update, and a new closing note: "When working with an AI agent, use the archive skill. The CLI's deterministic spec merge is in maintenance mode. Existing CLI workflows remain supported." The help links upstream's open design question about the merge.
- **The archive and bulk-archive workflows** (`templates/workflows/archive-change.js`, `bulk-archive-change.js`): "Archive a completed change in the experimental workflow" (every release, 1.3.0 to 2.3.0) and "Archive multiple completed changes at once"; syncing is a question the workflow asks, with a separate branch for a change already synced. Upstream's sync (`openspec-sync-specs`) is an agent merge that keeps scenarios a MODIFIED block leaves out; the CLI's merge (`specs-apply.js`) replaces the whole requirement.
- **The merge itself** is unchanged: the `archive-2.3.0` corpus (65 cases) matches `archive-2.2.0` apart from version stamps and timings.

Plugin today:
- `plugin.xml` describes Archive as "Archive the current change and update main specs". The command is the CLI's, but the plugin's action asks first (`ArchiveSyncPrompt`: Sync and Archive, Archive Without Syncing, Cancel), so for the action the phrase overpromises.
- `SpecPreviewRenderer.DELTA_LEGEND` opens with "On archive:"; the plugin applies deltas with the CLI's merge (`CliArchiveMerge`) or its port (`SpecMerge`) in Sync Specs, Sync and Archive and Bulk Archive.
- `ArchiveSyncPrompt` appears whenever the change has delta specs (`hasDeltaSpecs` doesn't know whether they were synced) and says they "haven't been synced".
- The main spec's Archive action requirement still names "Sync First" (sync only) and post-archive commit, push and tracker updates; the code has had Sync and Archive since the sync question reached the menu and Verify, and has never committed or pushed.

## Goals / Non-Goals

**Goals:** Archive's description and the legend say no more than the plugin does; the maintenance-mode stance is on record with a tripwire; the spec matches the code.

**Non-Goals:**
- A maintenance-mode notice, badge or setting in the UI. The note is upstream's advice to agents; the plugin's Archive is a supported CLI workflow, and the agent route is already offered where it matters (the lifecycle notice hands off to the archive workflow).
- Changing how anything merges. `CliArchiveMerge` runs the CLI's own `archive` on a copy and `SpecMerge` ports the target release; both follow upstream as before.
- Bulk Archive's description ("Archive multiple changes at once with conflict detection"): it promises no spec update, and its conflict order is the bulk-archive workflow's.

## Decisions

**1. Archive's description follows the workflow, plus the prompt.** "Archive a completed change, optionally syncing its specs into the main specs." The workflow's own description opens "Archive a completed change", and the plugin's prompt makes syncing a choice; the CLI command's "and update main specs" is true of the command but not of the action, which can pass `--skip-specs`. Kept under the platform's description length so the tooltip doesn't wrap twice.

**2. The legend describes the plugin's merge.** "When the plugin merges these deltas: ADDED adds the requirement to the main spec · …". Sync Specs, Sync and Archive and Bulk Archive apply it, Archive Without Syncing doesn't. "When synced" was rejected: upstream's sync is the agent's `openspec-sync-specs` merge, which keeps scenarios a MODIFIED block leaves out, so the legend's MODIFIED line would be wrong for a change an agent synced. The four operations match `specs-apply.js` on every supported release (MODIFIED drops unlisted scenarios; from 1.14.0 the CLI refuses such a block instead of dropping them).

**3. Record the stance in the parity inventory, not the UI.** `docs/cli-parity.md` gains, on the archive-merge port row, the 2.3.0 release note ("help marks the deterministic merge as maintenance mode; merge unchanged") and a Known-gaps-style watch entry: if upstream drops or changes the deterministic merge or `openspec archive`, `CliArchiveMerge`, `SpecMerge` and the archive corpus are the exposed surface, re-checked at every CLI bump.

**4. The prompt says what it knows.** Its title becomes "Archive With Delta Specs". It appears for any change with delta specs, so it says the change has delta specs, that Sync and Archive merges them, and that Archive Without Syncing is the choice when they're already in the main specs, instead of calling them unsynced. Telling an already-synced change apart, as upstream's archive workflow does, is not attempted here, nor the sync-blocked case upstream offers only Archive Without Syncing and Cancel for: both need captures of what the CLI does first, recorded as a follow-up.

**5. The spec follows the code.** The Archive action requirement is rewritten to the CLI floor (1.5), the prompt's real options, effects and trigger, and drops the commit, push and tracker steps. Scenario titles stay (archive can't drop or rename a scenario of a kept requirement), so "Archive guard — Sync First" keeps its title and describes Sync and Archive.

## Risks / Trade-offs

- **[The description is longer]** → It stays one line; the menu shows only the action's text.
- **[Upstream later drops the deterministic merge]** → The tripwire entry names what to re-check; no behavior depends on the maintenance-mode note today.
