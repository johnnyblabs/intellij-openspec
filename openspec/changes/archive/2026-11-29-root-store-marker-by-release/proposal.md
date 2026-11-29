# Proposal

## Why

The plugin finds the project's OpenSpec root as the CLI does. One rule in that search changed at CLI 1.13.1. From 1.13.1, a `specs/` or `changes/` folder that holds store metadata (`.openspec-store/store.yaml`) is a store kept at that path, not planning content of the `openspec/` above it (`project-config.js` `isPlanningDirectorySync`). On 1.5.0 to 1.13.0 any such folder counts as planning (`isDirectorySync`). The plugin applies the 1.13.1 rule on every release, so on 1.5.0–1.13.0 it can pick a different root than the CLI. For example, it follows a `store:` pointer where the CLI keeps the local tree, or it walks past a directory the CLI stops at.

## What Changes

- Root resolution's planning check follows the release it follows: the store-metadata exclusion applies from 1.13.1, and on 1.5.0–1.13.0 any `specs/` or `changes/` directory counts. Both checks carry it: the disk resolver (`RootResolver`) and the fast in-memory check (`OpenSpecFileUtil`).
- New store-root captures on 1.13.0 and 1.13.1, with store metadata inside `openspec/changes/` or `openspec/specs/`. The layouts: no config, from the project and from a subfolder; a config without a pointer; a registered, an unknown and a malformed `store:` pointer; an outer planning tree above; a plain `specs/` beside it; and the global `defaultStore`. The existing store-root releases gain the same scenarios.

## Capabilities

### New Capabilities

### Modified Capabilities

- `openspec-root-resolution`: the planning check follows the release for a `specs/` or `changes/` folder holding store metadata.

## Impact

- `root/RootResolver.java` and `util/OpenSpecFileUtil.java`: the release gate.
- `scripts/capture-store-root.py`: new scenarios, and the releases 1.13.0 and 1.13.1.
- `fixtures/cli/<v>/store-root/` on 1.5.0, 1.7.0, 1.13.0, 1.13.1, 1.15.0, 2.0.0, 2.1.0, 2.1.1, 2.2.0; `StoreRootContractTest`.
- `docs/cli-parity.md`: the `RootResolver` row, and the known gap closed.
