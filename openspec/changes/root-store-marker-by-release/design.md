# Design

## Context

Upstream decides whether an `openspec/` has a planning shape in `classifyOpenSpecDir` (`core/project-config.js`). Root selection uses that check in two places: the nearest walk, where a directory qualifies by a planning shape or a config file, and the choice between a local tree and a `store:` pointer. On 1.5.0–1.13.0 the check is `isDirectorySync(specs) || isDirectorySync(changes)`. From 1.13.1 it is `isPlanningDirectorySync`, which excludes a directory holding `.openspec-store/store.yaml`. Before 1.5.0 there is no store and no root resolution to follow.

The plugin has two copies of the check, both ungated:
- `RootResolver.hasPlanningShape`: the disk resolver, which already receives the followed release in `Inputs.followedRelease`;
- `OpenSpecFileUtil.hasPlanningShape`: the fast in-memory check from the project directory.

## Goals / Non-Goals

**Goals:**
- Both checks follow the release: the exclusion from 1.13.1, a plain directory check before.
- Captures on both sides of 1.13.1, replayed by `StoreRootContractTest`.

**Non-Goals:**
- Other root rules. The pointer from 1.5.0 and `defaultStore` from 1.7.0 are already gated and captured.

## Decisions

1. **One gate, one constant.** `RootResolver` holds the release (`STORE_FOLDERS_EXCLUDED = "1.13.1"`) and `excludesStoreFolders(release)`. With no release, the target's rule applies: the folder is excluded. This differs from the pointer and default-store gates, where a missing release turns the rule off. In production the release is never missing (`ValidationRelease.followed` falls back to the target), so this only fixes the meaning.
2. **The fast check follows the same release.** `OpenSpecFileUtil` reads the project's followed release (`ValidationRelease.followed`) and applies the same gate. It is a shortcut taken only when the check passes, so with any disagreement the resolver's answer must be the CLI's. Both checks are tested on each side of 1.13.1.
3. **Captures.** `scripts/capture-store-root.py` gains a `marker` phase, plus one default-store scenario. Each scenario's answer, captured, before 1.13.1 → from 1.13.1:
   - store metadata in `changes/` with no config, from the project and from a subfolder: `nearest` → no root;
   - store metadata in `specs/`: `nearest` → no root;
   - a registered `store:` pointer beside it: `nearest`, with the "declaration ignored" warning → the declared store;
   - an unknown or malformed pointer beside it: silent `nearest` → `unknown_store` or `invalid_store_pointer`;
   - an outer planning tree above it: the inner folder → the outer;
   - a config without a pointer, or a plain `specs/` beside it: `nearest` on both sides;
   - the global `defaultStore`: `nearest` → `global_default`.

   They run on every store-root release, now with 1.13.0 and 1.13.1. The contract test replays every scenario on its release, and checks that the layouts really differ across 1.13.1.
4. **Not ported, so not gated.** Upstream's other uses of the check (the init guard, doctor's pointer checks, `store register`, the declaring-root lookup behind `status`) have no plugin counterpart.

## Risks / Trade-offs

- The layout is rare: the recommended `~/openspec/<id>` layout whose id is `specs` or `changes` (upstream's words), above a project, or such a store inside a project's `openspec/`. The change only matters there; every other layout resolves the same on every release.
