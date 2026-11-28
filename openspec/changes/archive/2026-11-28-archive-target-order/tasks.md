# Tasks

## 1. Captures

- [x] 1.1 `scripts/capture-archive-fixtures.py`:
  - a human-only mode below 1.5: `exit.txt` from the human run, no `archive.json`;
  - a fresh project copy for every run (human and `--json`);
  - `TZ=Pacific/Kiritimati` through the isolated environment; abort when the local and UTC dates are equal or change mid-run; both dates in `version.txt`; the `<LOCAL_DATE>` and `<UTC_DATE>` placeholders;
  - after every refused run, `<cap>/main-after-refusal.md` or an `unchanged` marker;
  - cases `existing-target-utc`, `existing-target-local` and `existing-target-skip-specs` (replacing `existing-target`), and `already-dated-name`, each with a delta spec so a pre-refusal write shows; plus `existing-target-no-delta` (a change with no delta specs) on 1.6.0, and `existing-target-already-applied` (deltas already in the main spec) on 1.7.0. `existing-target-skip-specs` pre-creates both dated folders.
- [x] 1.2 Capture on 1.3.1, 1.4.1, 1.5.0, 1.6.0, 1.7.0 and 1.8.0. Re-capture every existing `archive-<version>` set, and check the diff shows only the placeholder and case-name changes. Record the byte-identical `archive.js` pairs (1.3.0/1.3.1, 1.4.0/1.4.1) in the fixture README.
- [x] 1.3 `scripts/capture-bulk-archive-template.py`: the template's target lines for 1.7.0, 1.8.0, 1.13.0, 1.13.1 and 2.2.0, into `fixtures/cli/bulk-archive-template/<version>/`, with a `version.txt` per folder; listed in the fixture README index.
- [x] 1.4 Read every capture's recorded outcomes (exit, message, layout, the spec after refusal) against the proposal's boundaries. In particular, confirm that 1.5–1.7 `--json` refusals with sync wrote the specs. A mismatch reopens the design before code.

## 2. Release rules

- [x] 2.1 `ArchiveRules` (`targetName`, `checksTargetFirst`, `blocksSharedTarget`, `bulkWording`), with the `dist/` evidence beside each boundary.
- [x] 2.2 `ChangeService`:
  - `archiveTargetName` and `archiveConflict` take the detected release, plus the static `(change, date, release)` overload;
  - `archiveItself` orders the steps by `checksTargetFirst()`;
  - the consequence line, first, on a 1.3/1.4 refusal after a sync that wrote, and on a 1.5–1.7 CLI refusal with `archive_target_exists` and sync on; then the CLI's message, then the next step.
- [x] 2.3 `BulkArchiveDialog`'s production archiver:
  - the early target check only where `checksTargetFirst()` holds, worded by `bulkWording()` with the folder name;
  - `checkSelection` blocks changes that share a folder where `blocksSharedTarget()` holds, naming the other change;
  - the pre-run pass uses `checkSelection`;
  - a collision found by the re-check just before a change shows as Failed.

## 3. Tests

- [x] 3.1 `ArchiveMergeContractTest` (cli-fixtures), over the new releases, with the exact case set per release:
  - the folder name per release, the UTC-or-local rule read from which `existing-target-*` case refused;
  - on every refused case, whether the release wrote specs first, against the rule (`ArchiveRulesContractTest`); the plugin's own archive is replayed against the 1.4.1 capture (`ArchiveTargetOrderOnDiskTest`, with sync and without) and with no CLI (`ArchiveTargetOrderTest`);
  - the human-only branch below 1.5;
  - an update to `ArchiveJsonContractTest`, `ArchiveDelegationTest` and `ArchiveDispatchThreadingTest` for the placeholders and the case rename.
- [x] 3.2 `ArchiveRulesContractTest` (cli-fixtures): every boundary derived from the captures. `BulkArchiveTemplateContractTest`: the exact version set (1.7.0, 1.8.0, 1.13.0, 1.13.1, 2.2.0), each `version.txt` equal to its folder; step 3d absent in 1.13.0 and present in 1.13.1 (and 2.2.0); its wording equal to `bulkWording()`.
- [x] 3.3 `ArchiveRulesTest` (plain): each method on each side of each boundary, with the clock at `2026-10-17T12:00Z` in `Pacific/Kiritimati`.
- [x] 3.4 Behavioural tests:
  - on 1.4, under the Kiritimati clock with the folder pre-created under the UTC name, an archive with sync leaves the main spec equal to the capture's `main-after-refusal.md` and the change active; the message leads with the consequence, and the next-step line is asserted exactly;
  - on 1.4 with `--skip-specs`, no consequence line;
  - with no CLI, the spec bytes are unchanged;
  - on 1.6, a CLI refusal fed from the capture leads with the consequence; with `existing-target-no-delta`, and on 1.7 with `existing-target-already-applied`, no consequence line;
  - on 2.2, Bulk Archive (the real `Archiver.forProject`, with a spy on `SpecSyncService`) blocks an existing target and two changes sharing a folder (`2026-01-02-x`, and `x` archived that day), with no sync call;
  - on 1.8.0, an early block worded `Archive '<folder>' already exists.`, with no sync call;
  - on 1.13.0, two changes sharing a folder aren't blocked early: the first archives, the second shows `Failed:`;
  - a folder created between `checkSelection` and the change's own run shows `Failed:`, and the next change still reads `Done`;
  - on 1.6, the CLI runs even though the folder exists (no early block, and no block from the re-check), and the row shows `Failed:` with the CLI's message;
  - pin the CLI version in `BulkArchiveProductionArchiverTest`'s existing block test.
- [x] 3.5 Mutations through `scripts/mutation-check.py`:
  - each boundary moved by one release (1.7, 1.8, 1.13.1), in `ArchiveRules` and as seen through the dialog;
  - the mid-run catch showing `Blocked:`;
  - the consequence line ignoring whether the sync check has changes;
  - the mid-run re-check not gated on the release;
  - UTC and local swapped;
  - the order flipped;
  - the consequence line always on, or always off;
  - `checkSelection` dropped, or the pre-run pass calling `check`;
  - `Archiver.check` ignoring the release;
  - a caller using the release-less `archiveTargetName`.

## 4. Docs and verification

- [x] 4.1 `docs/cli-parity.md`:
  - the archive target row: captures, contract tests, *Swept* 2.2.0;
  - the Bulk Archive basis per range;
  - below 1.8, the template's move-time failure, which the plugin follows (no deliberate difference); the next-step hint recorded as the plugin's own text, since no release sets a `fix` for `archive_target_exists`.

  Also the feature reference's archive notes, and the CHANGELOG (Unreleased, for users on CLI 1.3–1.7, and dated change names).
- [x] 4.2 File the two out-of-scope template differences (conflict order, one-change minimum) as tracker entries. Note the tooltip-only reasons and the summary level on the notification-design issue.
- [x] 4.3 `./gradlew build` and `openspec validate --all --strict`.
