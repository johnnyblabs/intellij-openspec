# Tasks

## 1. Captures

- [x] 1.1 `scripts/capture-store-root.py`: the `marker` phase (store metadata in `changes/` and `specs/`; no config, from a subfolder; a config without a pointer; a registered, unknown and malformed pointer; below a planning tree; beside a plain `specs/`) and the default store beside it; the releases 1.13.0 and 1.13.1; captured on all nine store-root releases.

## 2. Code

- [x] 2.1 `RootResolver`: the planning check gated at 1.13.1 by the followed release, in the nearest walk and the local-versus-pointer choice.
- [x] 2.2 `OpenSpecFileUtil`: the fast check follows the same gate.

## 3. Tests

- [x] 3.1 `StoreRootContractTest` replays the new scenarios on every captured release, 1.13.0 and 1.13.1 required.
- [x] 3.2 The fast check against the resolver on each side of 1.13.1: end to end on 1.13.0 (the local tree, no resolution) and 1.13.1 (the declared store and its changes); a missing release is the target's rule.
- [x] 3.4 Review findings: the root is re-resolved when a store marker appears (a new platform test); an unreadable release stays local, as the store sources do; the fast check reuses the resolver's marker path and skips the service lookup on a disposed project; the 1.13.0 test checks the resolver too; no CLI is tested end to end; a content root's `openspec/` is recorded as a deliberate difference.
- [x] 3.3 Mutations through `scripts/mutation-check.py`: 9 run, 9 killed (the gate both ways, a missing release, the boundary, `||` to `&&`, the walk's and the pointer choice's release, the fast check's gate and release).

## 4. Docs and checks

- [x] 4.1 `docs/cli-parity.md`: the `RootResolver` row's captures and release changes, the known gap removed; the fixture README; the CHANGELOG.
- [x] 4.2 `./gradlew build` and `openspec validate --all --strict`.
