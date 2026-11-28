# Design

## Context

See proposal.md (Why) for the per-release rules. Where they apply in the plugin today:

- `ChangeService.archiveTargetName(name, date)` always uses the 1.7+ rule (keep a dated name, local date).
- `ChangeService.archiveConflict(name)` predicts the folder with that rule and checks whether it exists, both on disk and in the VFS.
- `ChangeService.archiveItself` runs with no CLI or with CLI 1.3/1.4. It calls `archiveConflict` before `SpecSyncService.computeSync`/`applySync`, so it always refuses before writing: the 1.8+ order.
- `BulkArchiveDialog`'s production `Archiver.check` and `Archiver.sync` call `archiveConflict` before any sync, on every release. Neither checks for two selected changes that resolve to the same folder.
- With CLI 1.5 or later, `archiveWithCli` delegates to `openspec archive`, so the CLI applies its own name and order. Nothing changes on that path.

The release comes from `CliDetectionService.getDetectedVersion()`. It is `null` with no CLI, which means the target release, 2.2.0.

## Goals / Non-Goals

**Goals:**
- One place that answers, for a release, three questions: how the archive folder is named, whether the target is checked before any spec is written, and whether Bulk Archive blocks changes that share a folder.
- The plugin's own archive and Bulk Archive's early check use those answers, so they behave like the detected CLI.
- Captured proof for every boundary (1.3.1, 1.4.1, 1.6.0, 1.7.0, 1.8.0 and the existing 1.14.3+), including the spec files after a refusal.

**Non-Goals:**
- The `openspec archive` path on CLI 1.5+: the CLI already decides.
- Other archive refusals (validation, merge errors). The merge-by-release gaps are tracked separately.
- The archive lock file (`.openspec-archive.lock`, 1.8+): it guards against concurrent archives, and the plugin's own archive never runs alongside another.

## Decisions

### 1. An `ArchiveRules` value per release

A small final class in `services/`, built from a release string (`null` means the target release). It has three methods:
- `targetName(change, clock)`: below 1.7, the UTC date plus `-` plus the name, always. From 1.7, the local date, and a name that already starts with `YYYY-MM-DD-` is kept.
- `checksTargetFirst()`: true from 1.8.
- `blocksSharedTarget()`: true from 1.13.1, the release whose bulk-archive template adds step 3d (an existing target, or two changes resolving to the same one, are Blocked before any spec is written). Also true with no CLI.
- `bulkWording()`: the template's "Archive directory already exists" from 1.13.1; below that, the archive's own "Archive '<folder>' already exists.".

The boundaries live next to the methods, each with the `dist/` evidence in a comment, and the contract tests pin them.

*Alternative:* gate on `VersionSupport`. Rejected: `VersionSupport` is the config-format axis pinned at 1.2.0, not the CLI axis.

### 2. `archiveTargetName` and `archiveConflict` take the release

- `archiveTargetName(change)` and `archiveConflict(change)` read the detected version.
- A static `archiveTargetName(change, date, release)` overload keeps the contract tests' sentinel-date approach. The UTC-or-local choice is made by the caller passing a `Clock`, so tests can set a clock whose UTC and local dates differ.
- The existing two-argument static overload stays as the target-release form. The existing tests use it.

### 3. The plugin's own archive orders the steps by `checksTargetFirst()`

- **True** (no CLI, the only case of 1.8+ reaching this path): unchanged. Check the target, sync, move.
- **False** (CLI 1.3/1.4): sync when asked, then check the target. On a collision, throw `ArchiveRefusedException` with the CLI's message and, when specs were written, a second line saying the main specs were updated and the change is still active.

*Why copy a behavior that leaves specs written:* the plugin defers to the user's CLI. A user on 1.4 who archives from the terminal gets exactly this result, and the plugin's archive must not differ from the CLI's for the same project. The consequence must be visible, so the message names it. The refusal is surfaced as now: a notification, the change left in place, and the tree refreshed.

*Alternative:* keep the safer 1.8 order on every release and record a deliberate difference. Rejected under the project's rule that the CLI's behavior decides a divergence. The CLI-fidelity audit of the proposal confirmed the reading: with `--yes`, 1.3/1.4 print the spec updates, "Specs updated successfully.", then `✖ Error: Archive '<name>' already exists.`, exit 1. With `--skip-specs` they write nothing first.

### 3a. The consequence is said first, and on the CLI path too

A refusal of an existing target after specs were written leads with the consequence: "The main specs were updated, but '<change>' was not archived and is still active." Then comes the CLI's own message, unchanged, then a next step: "Rename or remove the existing archive folder, then archive again." It doesn't suggest renaming the change, which upstream has no operation for. Before 1.7, when the specs were written, the step says to archive again **without syncing**: those releases re-apply a delta already in the main spec, and the merge refuses it (`1.6.0 specs-apply.js:228-229`, captured as `existing-target-already-applied` on 1.3.1–1.6.0). From 1.7 the delta is skipped as already in sync, so the plain step works. Bulk Archive always syncs, so below 1.7 such a change is finished from the single Archive action. The line appears in two cases:
- the plugin's own archive on 1.3/1.4 with sync, when the sync wrote something;
- `archiveWithCli` on 1.5–1.7, when the refusal's code is `archive_target_exists`, sync was on, and the plugin's own sync check (`computeSync`) shows at least one result with changes, the same test `archiveItself` uses. Upstream writes only then: it skips a change with no delta specs (`1.5.0 archive.js:307`), and 1.7 also skips a spec whose counts are all zero (`1.7.0 :426-439`). The `--json` refusal carries no `specsUpdated`, so the plugin infers the write from the release, the request and that check. Task 1.4 confirms the inference with a capture before this ships, including a change with no deltas.

The surface stays the existing refusal notification. Making reasons visible beyond a tooltip, and changing the end-of-run summary level, belong to the notification redesign tracked separately.

### 4. Bulk Archive's early check follows the release

The basis differs by range, and `docs/cli-parity.md` records it:
- Below 1.8: no early block. The template from 1.3.0 to 1.13.0 has the guardrail "If archive target exists, fail that change but continue with others" (`1.3.0 bulk-archive-change.js:239`, `1.8.0 :318`): a move-time failure after the sync. The plugin runs each change's own archive, which on 1.5–1.7 also refuses after writing, so this range is in line with the template. Only the 1.3/1.4 path through the plugin's own archive is the plugin's code, and it follows those releases' order (decision 3).
- 1.8–1.13.0: an early block for an existing target. The template has no early check in this range, but each change's `openspec archive` refuses before writing from 1.8, so blocking early gives the same disk state. The wording is the archive's.
- From 1.13.1: the template's step 3d, for both an existing target and a shared target, with its wording plus the folder name, and for a shared target the other change's name.

Implementation:
- `Archiver.check(changeName)` adds the target conflict only when `checksTargetFirst()` is true.
- A new `checkSelection(List<String>)` default method returns each change's problems, adding the shared-target block when `blocksSharedTarget()` holds. The dialog's pre-run pass calls it once.
- `Archiver.sync(changeName)`, the re-check just before each change, is gated on `checksTargetFirst()` too, so 1.5–1.7 never refuse before the CLI runs. Where it runs, it reports a collision found then as **Failed**, not Blocked, as the template's step 8c does.
- The template's wording stays verbatim; the folder name and, for a shared target, the other change's name are appended after it.

Two template differences are out of scope and tracked separately: the template orders conflicting changes by implementation evidence while the dialog runs in selection order, and it works with one change where the action needs two.

### 5. Captures

`scripts/capture-archive-fixtures.py` changes:
- **Releases:** 1.3.1, 1.4.1, 1.5.0, 1.6.0, 1.7.0 and 1.8.0, plus a re-capture of the existing sets. `archive.js` is byte-identical between 1.3.0 and 1.3.1 and between 1.4.0 and 1.4.1, which the fixture README records.
- **Human-only below 1.5:** there is no `--json`, so `exit.txt` comes from the human run, and no `archive.json` is written. The contract tests branch on that.
- **A fresh project for every run:** the human and `--json` runs each get their own copy, so neither sees the other's spec writes.
- **Which date names the folder:** the case `existing-target` becomes two cases. `existing-target-utc` pre-creates `<UTC date>-c1`, and `existing-target-local` pre-creates `<local date>-c1`. On 1.3–1.6 the UTC case refuses and the local one archives; from 1.7 the reverse. The CLI proves the rule; the script assumes nothing.
- **Dates must differ:** runs set `TZ=Pacific/Kiritimati` (UTC+14) through the isolated environment. The script aborts when the local and UTC dates are equal, or when either changes during the run. `version.txt` records both, and the sanitizer uses the `<LOCAL_DATE>` and `<UTC_DATE>` placeholders.
- **`existing-target-skip-specs`:** an archive with `--skip-specs` into an existing target. It pre-creates both the UTC-dated and the local-dated folder, so it refuses on every release whichever rule names the target. Nothing is written before the refusal on any release.
- **Spec state after a refusal:** every refused run records `<cap>/main-after-refusal.md`, or an `unchanged` marker.
- **The bulk-archive template:** a new `scripts/capture-bulk-archive-template.py` copies the template's target lines (the step 3d block, the move-time check and the target-name rule) into `fixtures/cli/bulk-archive-template/<version>/collision.txt`, for 1.7.0, 1.8.0, 1.13.0, 1.13.1 and 2.2.0. CI has no package cache, so a test reading the cache would skip there and prove nothing.

## Risks / Trade-offs

- **[Specs written before a refusal on 1.3/1.4]**: a user can end up with updated specs and an active change. That is the CLI's own result, and the message says so. Mitigation: the notification names the updated specs.
- **[A clock on the date boundary]**: a run near midnight could name the folder with a different date than the test expects. Mitigation: the tests pass a fixed `Clock`, and the captures record both dates.
- **[The plugin's clock and the CLI's can name different days]**: Bulk Archive predicts the folder with the JVM's zone, and the CLI names it with Node's `TZ` at move time. Across midnight, or with the two zones set differently, the early check can block a change the CLI would archive, or miss one. `openspec archive` stays authoritative on every path that runs it, so the cost is a wrong early Blocked, not a wrong archive. Not captured.
- **[A run that crosses midnight]**: the bulk-archive template computes each target once (step 3d) and moves to it. The dialog computes it at check time and again at each change's re-check, and `openspec archive` names its own folder when it runs. A run over midnight can therefore miss a shared folder that only appears with the new date. The CLI's own refusal still prevents a wrong archive.
- **[A non-JSON refusal on 1.5–1.7]**: the consequence line depends on the refusal's `archive_target_exists` code. A refusal that reaches the plugin only through stderr (malformed `--json`) carries no code, so it gets neither the lead nor the hint. The plugin always passes `--json`, so this needs a broken CLI.
- **[The sync check on 1.5–1.7 costs a second merge]**: deciding the lead runs the plugin's sync check before the CLI. It runs only on CLI 1.5–1.7 with sync on; a check that fails is treated as "nothing written", and the CLI still runs.
- **[No warning before 1.3–1.7 write the specs]**: the plugin could see the folder exists before it runs the archive, and warn that the specs will be written anyway. It doesn't: the order is the CLI's, and the refusal message says what happened. Whether to add a pre-run notice is a separate UX decision.
- **[A test clock in UTC hides the date rule]**: a clock fixed in `ZoneOffset.UTC` gives the same local and UTC dates, so a swapped rule would pass. Mitigation: the new tests use the instant `2026-10-17T12:00Z` in `Pacific/Kiritimati`, whose local date is 2026-10-18.
- **[Re-capturing existing fixtures changes their placeholders]**: `<DATE>` becomes `<LOCAL_DATE>` or `<UTC_DATE>`. Mitigation: re-capture every `archive-<version>` set in the same change and update `ArchiveMergeContractTest`'s sentinel swap. A diff of the re-captured fixtures must show only the placeholder change.
