# Proposal

## Why

Sync Specs, the archive preview and Sync-then-archive write the user's main specs with the plugin's own merge (`SpecMerge`). It follows the release the plugin follows, but it is a port of OpenSpec 1.14.3's merge (`dist/core/specs-apply.js`, `parsers/requirement-blocks.js`), gated only at a few releases. The full CLI parity sweep found the gap, and the linked tracker issue records it. Measured against the released code, the merge's files and the ones it reads (`spec-structure.js`, `code-fence.js`, `markdown-parser.js`) change behaviour at 15 releases from 1.3.1 to 2.1.1, for example:
- 1.7.0 adds nested capabilities, the RENAMED and REMOVED conflict refusal, Purpose carry-over and multiplicity-aware scenario matching;
- 1.9.0 changes the blank lines around every section of an existing spec;
- 1.13.2 keeps the target's line endings;
- 1.16.1 refuses a misplaced requirements section.

The plugin also differs on every release: its misplaced-section rule and wording, a structural check of the main spec it never ported, and CRLF. Porting each boundary in Java would be several large changes, and would drift again at every CLI release.

Upstream's own sync is an agent skill (`sync-specs`) that defers the hard cases to `openspec archive`. So the exact oracle is the detected CLI's archive, `openspec archive <change> --yes`, the command the plugin's own archive runs. It merges, validates the rebuilt specs, retires a capability whose last requirement goes, and refuses what it refuses. `--no-validate` alone would write an empty spec where the real archive deletes it or refuses.

## What Changes

- **With a CLI detected, the CLI computes the merge.**
  - **The copy:** Sync and the archive preview copy the change, the main specs and the project's OpenSpec config into a throwaway folder.
  - **The run:** that release's `openspec archive <change> --yes` runs there, with `--json` from 1.5. Only when the CLI refuses the change itself in validation (`archive_validation_failed`) does it run again with `--no-validate`, and the preview says the merge shown skips the CLI's validation.
  - **What's read back:** the written specs, and the refusal with the release's own reason. The user's project is never touched by the run.
  - **The preview's list of operations** is still the plugin's reading of the delta's headings, as a display. What is written, and what is refused, is the CLI's.
- **With no CLI**, `SpecMerge` (the target release's merge) stays, with its every-release bugs fixed: the misplaced-section rule and wording, the main spec's structural check, and line endings.
- **Captures:** the whole archive case set on 1.3.0 and the 18 releases whose merge code changes (`fixtures/cli/archive-<version>/`), with `--no-validate` runs on every release. A contract test runs each release's captured CLI through the plugin's path and compares the result with the capture.
- **Docs:** the `docs/cli-parity.md` `SpecMerge` row becomes "the CLI's own merge; `SpecMerge` with no CLI", and the known gap is closed.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `spec-sync`: with a CLI detected, sync and the plugin's archive merge as that CLI's `openspec archive` does, by running it; with none, as the target release does.

## Impact

- **Code:**
  - a new service that runs the CLI's merge in a temporary folder;
  - `SpecSyncService`, using it when a CLI is detected;
  - `CliCommands` and `CliFlags` (the archive command line);
  - `SpecMerge` (the every-release fixes).
- **Scripts and fixtures:** `scripts/capture-archive-fixtures.py` (`--no-validate` runs on every release, and the hash of the merge files); `fixtures/cli/archive-<version>/` for 15 new releases.
- **Tests:** a contract test of the CLI-run merge against the captures; `ArchiveMergeContractTest` for `SpecMerge` at the target release.
- **Docs:** the parity row and known gap, the fixture README, the CHANGELOG.
- **Compatibility:**
  - no platform API change;
  - a Sync preview now costs one CLI run, under a second, off the UI thread;
  - on 2.1.1 and later, results are the same as today; on older CLIs, Sync writes what that CLI's archive writes.
