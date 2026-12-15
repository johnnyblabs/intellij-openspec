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

- [x] 5.1 `change-review plan` findings folded in.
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
- [x] 5.2 `change-review pr`, mutations through `scripts/mutation-check.py`
  - openspec-guru, the CLI-fidelity audit of the code:
    - fixed: inspections, annotators and line markers didn't consult `.local/` (they check file names only), so the CHANGELOG's claim was false. They now share `OpenSpecFileUtil.isLocalState`, and a platform test runs the spec inspection on both sides;
    - fixed: a `.local/` the user can't read was read as no binding, which tells the agent to create a checkout. The CLI reports it unreadable (recovery `user`); captured as `binding-folder-unreadable` and replayed with the same permission;
    - fixed: a `recovery: user` fix is written for an agent ("Stop and tell the user"). The card and tooltip now give the user the next step, and Copy Fix is offered only for an agent's problem;
    - fixed: the tooltip says "not tracked by this project's version control" only for a checkout in `.local/`, where bind writes the `.gitignore`; the docs say Git ignores `.local/<id>` once bound; the unbound hint no longer repeats itself; the advice mentions binding an existing checkout (not the registered one);
    - fixed: the metadata path in a checkout problem is joined and normalized, as `path.join` does;
    - not fixed, recorded: the unbound hint reads the registry leniently, where upstream validates the whole registry and drops the hint on any schema error (an empty or non-string `remote`, an id that isn't kebab-case). Only the Copy Fix text differs, and only for a registry the CLI itself wouldn't write.
  - generic code review:
    - fixed: a project opened through a link (or `/tmp` for `/private/tmp`) missed binding events, because the watched `.local` was canonical; the project's own `.local` now keeps the IDE's spelling (`localStateFolder`);
    - fixed: with a parent folder declaring the checkout and no `.local` yet, that folder's children weren't loaded, so its creation raised no event;
    - the `.local/` inspection finding, as above.
  - intellij-code-reviewer: no platform findings. Not covered by a test: an external `openspec store bind` creating `.local/` (the platform test writes through the VFS); left to the manual run with uiSmoke.
  - test-engineer AUDIT: the card's Copy Fix and the hint's tooltip now tested from a real resolution; the parent-folder watch roots and the `.local` boundary unit-tested; the binding's one-line YAML error checked to its closing `).`; the fixtures README's stale known-gap line fixed. `bind.json` stays evidence only.
  - Mutations: 29 through `scripts/mutation-check.py`, 27 killed. `unbound-no-watch-project` survived until `RootResolverTest` asserted an unbound result's project (then killed). `yaml-error-full` was equivalent: `CliYaml` already gives a parse error's first line, so `RootResolver`'s own trim was removed.
- [x] 5.3 The full build and `openspec validate --all --strict`
