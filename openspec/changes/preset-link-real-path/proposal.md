## Why

The CLI finds the root from the real working directory and canonicalises it (already on 2.3.0), then reads `openspec/config.yaml` under it without resolving `openspec/` itself. From 2.4.0 it resolves a relative `path:` preset link from that folder. The plugin's own reading of linked presets, used for task counts with no CLI, resolves the link from the `openspec/` folder as the project was opened. For a project opened through a symbolic link, a link that climbs out of the project (`../../team-presets`) then names a different folder, and the plugin can count another schema's files, or stop or count where the CLI does the opposite.

## What Changes

- `LinkedPresets.read` resolves relative links from the folder the CLI uses: the real path of the OpenSpec root, then `openspec`. The rule moves from `CliArchiveMerge` into `LinkedPresets` as `configDir`, so the archive merge copy and the task counts share it.
- The plugin's check of a change's preset for its own spec sync and the built-in validator (`SpecSyncService.presetVerdict`) had the same gap, and resolves links by the same rule.
- A new task-progress capture on 2.3.0, 2.4.0 and 2.4.1 runs the CLI from a symbolic link to the project at another depth, with the real collection beside the project and a decoy beside the link.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `verify-workflow`: a preset change's tasks are counted with links resolved from the project's real folder.
- `spec-sync`: a change's preset is looked for where the CLI looks, from the project's real folder.

## Impact

- `util/LinkedPresets` (`configDir`, used by `read`), `services/CliArchiveMerge` and `services/SpecSyncService.presetVerdict` (use it).
- `scripts/capture-task-progress.py` (`preset-symlinked-project`), `TaskProgressPresetTest`, `CliArchiveMergeTest`.
- `docs/cli-parity.md` (the linked-preset reader's row), fixtures README, CHANGELOG.
