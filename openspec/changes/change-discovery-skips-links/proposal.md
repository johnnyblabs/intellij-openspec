## Why

OpenSpec never discovers a change folder that is a symbolic link. `list`, `view`, `validate --all` and `--changes`, `archive`'s own chooser and `list --archived` all filter on `Dirent.isDirectory()`, which is false for a link, on every release from 1.3.0 to 2.4.1. Only a command given the name follows the link: `status` and `instructions` accept it, and `validate` or `show` accept it with `--type change`. The agent's workflow skills choose a change from `openspec list --json`, so they reach a linked change only when the user names it.

The plugin's change discovery follows the link, so the tool window, the List action, the built-in validator's run over every change, Getting Started and every workflow chooser show a change the CLI never lists. From 1.8.0 `archive` refuses a linked change before any write (`archive_change_symlink`); before 1.8.0 it syncs the specs, then moves the link itself, which leaves a broken link in the archive.

A symbolic link can also sit at the name a change archives to. From 1.8.0 `archive` refuses any link there before writing a spec (`lstat`); before 1.8.0 it writes the specs, then refuses a link that resolves ("already exists") and fails to move onto a broken one (`ENOTDIR`), leaving the change active either way. The plugin's own archive (no CLI, or CLI 1.3 or 1.4) and Bulk Archive's early check test the target with a check that follows links on disk, and the plugin's archive moves the change into the archive before renaming it, so a link at the name it didn't count would leave the change in the archive under its old name.

## What Changes

- Change discovery skips a change folder that is a symbolic link, active or archived, on every release: the tool window, the List action, the built-in validator's run over every change, Getting Started, Explore's context and every chooser (Apply, Continue, Verify, Revise, Archive, Bulk Archive, Sync, the workflow panel's selector).
- The archive target check counts any link at the target as taken, on every release; the refusal keeps the release's order (before any spec write from 1.8.0 and with no CLI, after it before 1.8.0). Before 1.8.0 the plugin's refusal of a broken link says "already exists" where the CLI reports `ENOTDIR`: a recorded wording difference.
- New captures: the linked change by name (`validate`, `show`, with and without `--type change`), `validate --changes`, `archive` of the linked change (on 1.8.0 as well, for the refusal), an archived link, a linked changes folder, and a link at an archive target, live and broken.
- `docs/cli-parity.md`: the recorded difference becomes the rule.

## Capabilities

### New Capabilities
<!-- none -->

### Modified Capabilities
- `plugin-core`: a change folder that is a symbolic link isn't a change.
- `workflow`: a link at the archive target counts as taken.

## Impact

- `services/ChangeService` (`isChangeDir`, `existingArchiveTarget`), `services/ArchiveRules`.
- `scripts/capture-change-discovery.py`, `fixtures/cli/<v>/change-discovery/`.
- `ChangeDiscoveryContractTest` and the archive target tests, replayed on a real filesystem.
