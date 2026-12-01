# Design

## Context

OpenSpec's `bulk-archive` workflow is an agent skill, not a CLI command. Its template (`dist/core/templates/workflows/bulk-archive-change.js`) is in every release from 1.3.0 to 2.2.0. In all of them it says:
- **Selection:** "Allow any number of selections (1+ works, 2+ is the typical use case)".
- **Conflicts.** For a capability two or more selected changes modify, it checks the code for each change and resolves the conflict:
  - only one change implemented: sync that one;
  - both implemented: "apply in chronological order (older first, newer overwrites)";
  - neither: skip the sync and warn.

  Its worked example dates each change by its creation ("Checking add-rest-api (created 2026-01-10)").
- **Showing the result:** the status table states each resolution, for example "Will apply add-oauth then add-jwt (both implemented, chronological order)". The changes are then processed "in the determined order".

The plugin's Bulk Archive (`BulkArchiveDialog.archiveAll`) checks every selected change, then archives the clear ones in the dialog's row order: `ChangeService.getActiveChanges()`, the changes folder's order. Each archive applies its change's deltas on top of the main specs the previous one left, so the last archived change wins a conflict. `OpenSpecBulkArchiveAction.update` enables the action only with two or more active changes.

## Goals / Non-Goals

**Goals:**
- Conflicting changes are applied oldest first, so the newer one's spec wins, whatever the list's order.
- The dialog says that order before the run.
- Bulk Archive is usable with one change.

**Non-Goals:**
- The workflow's check of whether a change is implemented. It is an agent's judgement over the code, which the plugin can't make. The plugin applies every selected change, which is the workflow's "both implemented" branch, and the user deselects a change that shouldn't be synced. This is recorded as a deliberate difference.
- The workflow's other steps. Their order (checking before writing, blocked targets) is already ported.

## Decisions

**Sort the clear rows by `created`, oldest first, before phase 2.**
- **The date:** `ChangeMetadata.getCreated()`, the `YYYY-MM-DD` date that `openspec new change` writes in `.openspec.yaml`, compared as text. That format sorts correctly as text. The template never defines "chronological"; it dates changes by creation in its worked example, so `created` is the plugin's reading of it, recorded as such.
- **A value that isn't `YYYY-MM-DD`** counts as no date, by the rule the plugin's metadata check already uses (`RetirementMarkers.isCreatedDate`). Upstream's schema rejects it, and a value like `1/5/2026` would sort into the wrong place as text. A value YAML reads as a timestamp is already turned into its day when the metadata is read, so it counts as that day.
- **Ties and missing dates:** ordered by change name, the undated changes after the dated ones. The workflow leaves both cases to the agent. The list's order isn't usable: the changes folder's children come back unsorted. Name order is the order `openspec list --sort name` uses.
- **Precision:** `created` is a day. Up to CLI 1.6 it is the UTC date, from 1.7 the local date, so two changes made around midnight can tie or swap. Recorded in the parity row.
- **Scope:** all clear changes are sorted, not only conflicting ones. Changes that share nothing touch different specs, so their order changes no file. One rule is easier to show and to test.

*Alternative: sort only within each conflict group.* That gives the same files, with more code and a harder order to explain. Rejected.

*Alternative: date by the folder's modification time.* It changes on every edit, and upstream names the creation date. Rejected.

**Name the order in the conflict warning.** The warning keeps "Conflicts: <cap> (a, b)", with capabilities separated by "; ", and gets a second line: "Will apply a, then b (oldest first)." The second line lists every selected change that is in a conflict, once, in the run's order, from the same comparator, so the warning and the run can't disagree. The label becomes HTML with a line break between the two; a line wider than the 550-pixel dialog is cut off at its edge, so the label's tooltip carries the whole text. A static `conflictText` builds the text, so it is tested without a dialog. The order is a forecast made before the run's checks: a change the run finds blocked is left out and its row says so, which the spec states.

The table keeps its row order: reordering rows would move checkboxes under the user. Without a conflict the order changes no file, so it isn't shown.

**Enable Bulk Archive with one active change.** `update` checks `!getActiveChanges().isEmpty()`. The dialog already handles one selected change, since the conflict check needs two. The action's description stays as it is. The workflow's own ("Archive multiple completed changes at once") also says "multiple" while accepting one change; the plugin's omits "completed" until the dialog warns about incomplete changes, which is tracked separately.

**Out of scope, tracked separately.** Two older differences from the template that this change doesn't cause: every row starts ticked, where the template says not to auto-select; and the dialog doesn't warn about changes with incomplete tasks, where the template warns and offers to archive only the ready ones.

## Risks / Trade-offs

- [The list's order no longer decides] → Users who relied on archiving in list order now get creation order. Creation order is the workflow's rule for conflicts; the plugin applies it to every change, and the dialog names the order before the run.
- [Same-day changes tie] → `created` has no time, so two changes created on the same day go in name order. The workflow leaves such a tie to the agent; the dialog names the order the plugin will use.
- [The implementation check is not ported] → Recorded in `docs/cli-parity.md`. The conflict line names the changes, and the user can untick one.
