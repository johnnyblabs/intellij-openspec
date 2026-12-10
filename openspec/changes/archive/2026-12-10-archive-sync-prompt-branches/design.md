## Context

`ArchiveSyncPrompt.choose(project, change, hasDeltaSpecs, retiring)` asks one three-button question. Its three callers each compute `SpecSyncService.retiringCapabilities(change)` off the EDT first. That call runs `computeSync`, the full sync preview: per capability, the original main spec, the projected one, the parsed operations, warnings, refusals and whether it retires. With a CLI detected, the merge is the CLI's own archive run on a copy (`CliArchiveMerge`); otherwise it is the plugin's port (`SpecMerge`).

Upstream's archive workflow (2.3.0 `archive-change.js`, step 4) assesses each capability with a delta:
- A missing main spec with MODIFIED or RENAMED requirements is **sync-blocked**.
- A missing main spec with only REMOVED requirements is **already retired**, so already synced, when the change declares `retire_capabilities`. Otherwise it is **sync-blocked**.
- A missing main spec with ADDED requirements **needs sync** (a new spec).
- Otherwise the workflow compares the delta with the main spec.

Then it asks one of three questions. The captures show the CLI's archive enforcing the same outcomes. The sync-blocked shapes are refused on every release, and the retired shape is "already in sync" from 1.8.0, the release that introduced `retire_capabilities`.

## Decisions

- **One assessment, from the preview the callers already compute.** `SpecSyncService.assess(change)` returns `SyncAssessment(state, blocked, retiring)`:
  - `state` is `NEEDS_SYNC`, `BLOCKED` or `ALREADY_SYNCED`;
  - `blocked` is each blocked capability with its reason;
  - `retiring` is what `retiringCapabilities` returns today.

  It replaces the callers' `retiringCapabilities` call, so the CLI runs no more than today.
- **Blocked is upstream's shape rule, not "the merge refused".** A capability is blocked when it has no main spec and its operations hold a MODIFIED or RENAMED requirement, or hold REMOVED and no ADDED ones while the merge refuses them (the retirement isn't honored: no marker, or a release before 1.8). Reasons use the workflow's own words: "only ADDED requirements can create a new main spec", "there is no main spec to remove from".
  - Other refusals (a conflict, a missing requirement) stay "needs sync". Upstream offers Sync there too, and the CLI's refusal is then reported, as today.
  - **Deliberate difference:** a delta whose requirements the merge can't read at all (for example an ADDED header hidden in front matter or an unclosed fence) is "no ADDED" to the workflow, so blocked there. The captures (`new-cap-purpose-front-matter`, `new-cap-purpose-unclosed-fence`) show the CLI refusing it in validation instead, with or without a sync, so the plugin leaves it as "needs sync" and the archive reports the CLI's own message.
- **Every release, not only 1.13.1+.** The workflow's three-way question starts at 1.13.1, but the CLI's archive refuses the blocked shapes on every release (`specs-apply.js`), so the plugin asks the same question on every release.
- **Already synced means a sync changes nothing, from 1.7.** Every capability's projected spec equals its original, none is refused, and none retires. A missing main spec counts only in the retired REMOVED-only case. Below 1.7 the release re-applies an applied delta and refuses it (`ArchiveRules.reappliesWrittenDeltas`), so nothing reads as already synced there and the sync fails as the CLI's does. Checked against the captures: from 1.7 the CLI reports "Specs already in sync" for exactly these.
- **A capability never written isn't retired.** With a CLI, the preview marked a REMOVED-only capability with no main spec as retired, because the run left no spec. The question then said it deleted a file that doesn't exist. `fromCli` now retires only a capability whose main spec existed.
- **Buttons.**
  - **Already synced** ("Specs Already Synced"): "Archive Now" (the default; archives with `--skip-specs`, the same disk result as the CLI's own archive of it), "Sync Anyway" (syncs, then archives) and "Cancel".
  - **Blocked** ("Sync Blocked"): each blocked capability and its reason (at most five, then "and N more"), "fix the delta specs, then archive again", and two buttons: "Archive Without Syncing" and "Cancel", the default.
  - **Needs sync** ("Archive With Delta Specs"): the same buttons. The message no longer says to choose Archive Without Syncing if the deltas were already merged, since the plugin now knows.

  `choose` still returns `TRUE`, `FALSE` or `null`, so `ArchiveDispatch` is unchanged.
- **Bulk Archive is unchanged.** The bulk-archive workflow has no per-change sync question. It syncs each change and records a refusal as Failed, which the dialog already does.

## Risks

- On a CLI that can't run, the preview is the plugin's merge for the followed release. The shape rule and the "no change" rule hold there too, because they read the preview, not the CLI's text.
- Below 1.8, `retire_capabilities` doesn't exist. The marker is not declared there (`RetirementMarker`), so a REMOVED-only new capability is blocked, as the CLI's archive refuses it.
