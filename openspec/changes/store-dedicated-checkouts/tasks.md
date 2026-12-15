## 1. Captures

- [x] 1.1 `capture-store-root.py`:
  - the map layouts on every captured release;
  - `local-state.json` on every release;
  - on 2.4.0 and 2.4.1: the binding states, the unbound hint's remote (registry and metadata), an unreadable registry, the bound checkout's unreadable metadata, binding field shapes, a relative path, a linked project (`world.json` `links`), `store bind`/`unbind --json` (`bind.json`), and `--store` runs
- [x] 1.2 Fixtures README: the new cases and files

## 2. Resolver

- [x] 2.1 `RootResolver`: `STORE_CHECKOUTS` (2.4.0); `readPointer` reads the map form and its malformed reasons, with 2.4's messages and fixes; 2.3's words below the gate
- [x] 2.2 `RootResolver`: dedicated resolution in upstream's order (store id, nested Git checkout, binding, checkout), each problem with the CLI's code, message, fix and recovery; the unbound fix's registered-checkout hint with its remote (read from the registry entry, else the store metadata); the project compared as a string; a relative path from the start directory
- [x] 2.3 `RootResolution`: `binding` and the declaring project on a root, `recovery` on a problem
- [x] 2.4 `StoreRootContractTest`:
  - replay the new scenarios with message, fix, recovery and binding (null where the capture has none);
  - skip `store-flag-*` runs by an explicit predicate, with a test that they exist and only they are skipped;
  - parser detail compared up to the detail, keyed by scenario;
  - exact per-release scenario sets and a minimum count;
  - the 2.3.0/2.4.0 map boundary;
  - recreate `links`;
  - remove the six `KnownGaps` entries
- [x] 2.5 `RootResolverTest`: the rules no capture reaches (a case or trailing-separator difference in `project`, a `.git` file below the root and one at it, `.local` as a file, duplicate keys in the binding, the 2.3 pointer table)

## 3. Surfaces

- [x] 3.1 `RootProvenance`: a bound root is never local; the label `store <id> (declared, dedicated checkout)`, its tooltip, the banner, and the unbound title
- [x] 3.2 `GettingStartedPanel`: the agent advice and the Copy fix button; the tree hint one line, with the fix in its tooltip (texts in `RootProvenance`); `CliJson.Failed` left alone, as a CLI failure's text doesn't change
- [x] 3.3 `OpenSpecFileUtil.isUnderOpenSpec`: `.local/` excluded on every release; a contract test over `local-state.json`
- [x] 3.4 `OpenSpecRootResolver.Watched`: the declaring project's `.local/` folder and binding file
- [x] 3.5 Tests: `RootProvenanceTest` (label, tooltip, banner, titles, card and hint text), `CopyFixButtonPlatformTest`, `RootWatchTest`, and `StoreRootPlatformTest` (binding and unbinding re-resolve, a checkout in `.local/`, `.local/` files aren't OpenSpec files); the ancestor declaring project in `RootResolverTest`

## 4. Docs

- [x] 4.1 `docs/cli-parity.md`: the resolver row (2.4.0)
- [x] 4.2 `docs/feature-reference.md`: the map form, dedicated checkouts, and the CLI timeout note for a first preset clone
- [x] 4.3 `CHANGELOG.md`: a Fixed entry
- [x] 4.4 Tracker entries filed: the CLI timeout against 2.4's preset preparation, and the config advisory beside a pointer the CLI drops

## 5. Review

- [ ] 5.1 `change-review plan` findings folded in.
  - openspec-guru, the CLI-fidelity audit of the proposal:
    - the `.local/` exclusion isn't gated, since no release reads it (captured on every release);
    - the hint's remote and an unreadable registry, both captured;
    - the binding's field shapes, unreadable metadata in a bound checkout, a linked project, and a relative path, all captured;
    - the project compared as a string;
    - the watch on the declaring project;
    - the label keeps `declared`;
    - the timeout recorded as a 2.4.0 change and filed.
  - plugin-ui-specialist: no "your agent can fix this" claim; the card says to ask an AI agent and copies the CLI's fix; the hint stays one line; the unbound title uses the CLI's "needs its own checkout".
    - Not taken: a notification when a store problem appears, a new surface beyond this port.
    - Deferred: a uiSmoke journey, which needs the 2.4.1 target bump to run.
  - test-engineer PLAN: recovery and binding asserted on every replay; `--store` runs skipped explicitly; unit tests for the uncaptured rules; the mutation list.
  - Not applicable:
    - jetbrains-platform-guru: no new platform API beyond the clipboard (`CopyPasteManager`, long-standing);
    - Direct API provider check: no provider;
    - the workflow ↔ UI parity audit: no workflow-bound action.
- [ ] 5.2 `change-review pr`, mutations through `scripts/mutation-check.py`
- [ ] 5.3 The full build and `openspec validate --all --strict`
