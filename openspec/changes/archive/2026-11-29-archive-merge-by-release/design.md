# Design

## Context

- **`SpecSyncService.computeSync`** reads each delta and its main spec, and calls `SpecMerge.merge(..., release, marker)` for the followed release (`ValidationRelease.followed`). Sync writes the results; the archive preview shows them.
- **Upstream's sync is an agent skill** that defers edge cases to `openspec archive` (2.2.0 `sync-specs.js:95,146`). The plugin's own archive runs `openspec archive <change> --yes` (`CliCommands`).
- **What the validated archive adds** to `--no-validate`'s merge: it validates the change, validates each rebuilt spec, and retires a capability whose last requirement goes (2.2.0 `archive.js:77-102`). Under `--no-validate`, removing the last requirement writes an empty spec, on 1.3.0, 1.8.0 and 2.2.0 alike (probes).

## Decisions

1. **The CLI computes the merge when one is detected.**
   - **The copy:** in a temporary folder `<tmp>`, `<tmp>/openspec/` holds the resolved root's:
     - `config.yaml`;
     - `schemas/`;
     - the whole `specs/` tree, nested included;
     - `changes/<change>/`, its `.openspec.yaml` included.

     How it's copied:
     - byte for byte from disk, as `openspec archive` reads it and as Sync reads the main spec and the delta (unsaved editor text would make the preview's before and after disagree);
     - symlinks not followed;
     - other changes and the archive folder left out, so a dated target can't collide.

     The CLI takes the first ancestor with an `openspec/` holding `specs/` or `changes/` as the root, ahead of `defaultStore` and `store:` (2.2.0 `root-selection.js:293-296`). So running from `<tmp>` targets the copy.
   - **The run:**
     - `openspec archive <change> --yes`, adding `--json` from 1.5, from `<tmp>`;
     - the plugin's usual CLI environment (telemetry and the update check off);
     - global data not isolated, since user schemas resolve from it;
     - built through `CliCommands` and recorded in `CliFlags`.
   - **Validation refusals:** when the CLI refuses the change itself in validation (`archive_validation_failed` from 1.5; before 1.5 the validation failure the human output reports), it runs again with `--no-validate`. The preview says the merge shown skips the CLI's validation.
   - **Reading the result:**
     - **Success** (exit 0, and the change moved into `changes/archive/`): each capability's spec in the copy, written, unchanged or deleted.
     - **Refusal:** nothing written, and the reason. From 1.5 it is `status[0].message`. Before 1.5 a refusal exits 0 with the change left in place, and the reason is the line before `Aborted. No files were changed.`.
     - **Thrown errors:** printed `✖ Error:`, they are the CLI's errors.
   - **The paths in messages** are rewritten from the copy's to the project's, the `/var` and `/private/var` forms included.
   - **Clean-up:** the folder is deleted in `finally` (a plain file walk, so the contract test needs no platform classes), cancellation included. It never enters the VFS.
2. **The retirement marker override** (`computeSync(change, marker)`) is written into the copy's `.openspec.yaml`, so the CLI decides with the marker the user is about to add (the validated run is the one that reads it).
3. **The preview's operations stay the plugin's reading** of the delta's headings. That's a display; what is written, deleted or refused is the CLI's. Warnings come from the CLI's `warnings` from 1.7; 1.5 and 1.6 report none.
4. **`CliRunner`** gets a run with a working directory, and cancellation: `waitFor` in 100 ms steps with `ProgressManager.checkCanceled()`, destroying the process on cancel. The two Sync tasks become cancellable.
5. **With no CLI, `SpecMerge`** is the target release's archive. It gets the fixes the audit found on every release:
   - the misplaced-section rule (`/\brequirements?$/i`), its text and its order;
   - the main spec's structural check (a delta header, a requirement outside `## Requirements`, a duplicate requirement), with upstream's text and order (2.2.0 `spec-structure.js:30,48,62`, `specs-apply.js:300`);
   - the line endings: from 1.13.2 the archive writes an existing spec back with its own (`matchLineEnding`, 2.2.0 `specs-apply.js:1101`). The first capture read the specs as text, which turned CRLF into LF and hid this; the captures now write bytes.

   New cases capture each, on every release.
6. **Captures and tests:** the whole case set is captured on 1.3.0 and every boundary release, with the human `--no-validate` run before 1.5.
   - **Real CLI:** a `cliMatrix` contract test (the real CLI from the capture cache) drives the plugin's CLI-merge path with each release and compares it with the captured runs. It gives one test per release, with every difference listed.
   - **The temporary copy:** platform tests cover it through a fake launcher.
7. **Behaviour to explain in the UI:** on 1.3–1.6 an already synced change is refused on archive ("already exists"). That is the CLI's answer; the preview shows its reason.

## Risks

- **Cost:** about 0.5 to 1 seconds per run. Bulk Archive pays it per selected change, in sequence, as it does today for its checks.
- **A CLI that can't start** (old Node, no CLI binary) falls back to `SpecMerge` with one notice, never silently.
