## Why

A registered store resolves only when its `openspec/` folder is healthy (upstream's `inspectOpenSpecRoot`, `dist/core/openspec-root.js`). The rule changed at 1.6.0:

- **1.5.0** (`:93-109`): `specs/`, `changes/` and `changes/archive/` must all be folders, as well as the config file. Each missing one is reported ("Missing openspec/specs/.").
- **From 1.6.0** (1.6.0 `:54-61`, `:101-108`; the same in 2.4.1): only the config is required. `specs/` and `changes/`, and `changes/archive/` when `changes/` is a folder, are refused only when they exist as something other than a folder.

In both, every problem found is reported, joined by a space (`root-selection.js` `inspectRegisteredStore`). The plugin's `RootResolver.healthProblem` applies a partial 1.6.0 rule on every release:
- it doesn't check `changes/archive/`;
- it reports only the first problem;
- it writes "openspec/specs exists but is not a directory." where upstream writes `openspec/specs/`.

When the plugin follows 1.5.0, a store the CLI refuses resolves. On every release, a store whose `changes/archive` is a file resolves, and the problem text differs from the CLI's.

## What Changes

- The store health check follows the release the plugin follows:
  - before 1.6.0 it also requires `specs/`, `changes/` and `changes/archive/` as folders;
  - from 1.6.0 it refuses `changes/archive` that exists as something other than a folder, when `changes/` is a folder.
- The problem lists every reason in upstream's order and wording, joined as the CLI joins them.
- New store layouts in the store-root capture, on 1.5.0, 1.6.0 and the other captured releases:
  - only a config;
  - no `changes/archive/`;
  - `changes/archive` as a file;
  - no config and `specs` as a file.

## Capabilities

### New Capabilities

### Modified Capabilities

- `openspec-root-resolution`: a store root's health follows the followed release, and its problem names every reason the CLI gives.

## Impact

- `root/RootResolver` (`healthProblem`, `healthFailure`, `inspect`, `inspectStore`); `checkStoreCheckout` keeps the 1.6.0 rule, as dedicated checkouts exist only from 2.4.0.
- `scripts/capture-store-root.py` and `fixtures/cli/<v>/store-root/`, with 1.6.0 added to its releases.
- `docs/cli-parity.md`, the resolver's row.
