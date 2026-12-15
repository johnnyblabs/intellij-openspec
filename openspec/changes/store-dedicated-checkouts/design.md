# Design

## Context

2.4.0 changes root resolution in three files of the CLI package (`dist/`):
- **`core/project-config.js`.** `parseStoreDeclaration` reads `store:`. It takes an id, or a map whose only keys are `id` (a string) and `checkout` (`shared` or `dedicated`). Anything else is `invalid_map`, and a value that is neither a string nor a map is `non_string`. `storePointerProblem` and the new `storePointerFix` give each reason's message and fix.
- **`core/root-selection.js`.**
  - `resolveDeclaredStoreRoot` sends a dedicated pointer to `resolveDedicatedStoreRoot`.
  - A failure that carries a `recovery` passes through without the "Declared in" prefix; the others are rewrapped as before.
  - `checkStoreCheckout` classifies a checkout with `inspectRegisteredStore`.
  - `toRootOutput` adds `binding`.
- **`core/store/binding.js`.**
  - `readStoreCheckoutBindingSync` returns `none` when the file is missing or `openspec/.local` is a file (ENOENT, ENOTDIR). It returns `unreadable` for any other read error, a parse error (its first line), or a missing `store`, `path` or `project`, and `ok` otherwise.
  - `findNestedGitCheckoutSync` finds a `.git` entry (file or folder) between the start directory and the project root, the root excluded.

`resolveDedicatedStoreRoot`, in order:
1. `validateStoreId`. Its error has no recovery, so it gets the "Declared in" prefix (captured: `map-dedicated-invalid-store-id`).
2. `assertNotNestedGitCheckout` → `store_checkout_project_mismatch`, recovery `user`.
3. No binding → `store_checkout_unbound`, recovery `agent`. The fix names the registered checkout's canonical path and remote when the store is registered (the registry entry's `remote`, else the store metadata's). An unreadable registry drops the hint.
4. Unreadable binding, another store, or another project directory → `store_checkout_binding_invalid`, recovery `user`. The project test is a plain string comparison of `binding.project` with the canonical project root.
5. `checkStoreCheckout`. The checkout may be missing, without metadata, another store's, unhealthy, or have unreadable metadata. All of these are `store_checkout_binding_invalid`, with the problem in the message. A healthy checkout is the root (`declared`, with the store id and binding).

The store doesn't need to be registered.

Every captured run is in `fixtures/cli/<v>/store-root/`; 2.4.0 and 2.4.1 are byte-identical.

## Decisions

### Gate on 2.4.0

`RootResolver.STORE_CHECKOUTS = "2.4.0"`, judged against the followed release, as every other store rule is. Below it, `readPointer` keeps 2.3's rules and words. A map is `non_string` ("the store key must be a single store id string"), as the captured `map-*` scenarios show on 1.5.0 through 2.3.0.

### The pointer carries its checkout

`Pointer` gains `checkout` (`null`, `shared` or `dedicated`) and a malformed reason of `invalid_map`. Messages and fixes come from one table keyed by reason and release.

### Dedicated resolution is a port, not a model

`RootResolver.resolveDedicated` follows the order above. It shares `inspectStore`'s identity and health checks with the registered path, because upstream's `checkStoreCheckout` and `inspectRegisteredStore` share one inspection. The problem wording is `checkStoreCheckout`'s.

- **Copied text.** Every message and fix is copied from `dist/core/root-selection.js` and kept as a formatted constant beside its code, as the existing store messages are.
- **Unreadable binding files.** The message carries the reader's own detail:
  - Node's `EISDIR: illegal operation on a directory, read` for a folder;
  - the YAML parser's first line for a parse error;
  - the CLI's `it needs store, path, and project` for missing fields.

  The plugin's YAML library words parse errors differently, so the contract test compares those messages up to the detail, as it already does for store metadata.
- **No-binding cases.** A missing binding file, and an `openspec/.local` that is a file, are both "none", as ENOENT and ENOTDIR are upstream.
- **`.git` entries.** The nested-checkout walk tests `Files.exists(dir/.git)`, so a `.git` file (a worktree or submodule) counts as `existsSync` does.
- **Exact comparisons.** The project check compares `binding.project` with the canonical project root as strings (`!==` upstream), not as `Path`s, which would ignore case on Windows and trailing separators.
- **Binding fields.** The file is read with the CLI-parity YAML loader (`CliYaml`), so duplicate keys fail as they do upstream. An empty file, a non-map, or a `store`, `path` or `project` that isn't a non-empty string gives "it needs store, path, and project".
- **Relative paths.** A relative `path:` in a hand-edited binding resolves against the CLI's working directory upstream. The plugin's CLI runs start in the project directory, so it resolves there.
- **Unreadable metadata in a bound checkout** is `store_checkout_binding_invalid` ("has unreadable store metadata: …"), never the registered path's `context_failed`.
- **The hint's remote.** The unbound fix names `(remote: <url>)` from the registry entry's `backend.remote`, else the store metadata's `remote`; a metadata read failure means none. An unreadable registry drops the whole hint. `RootResolver.readRegisteredCheckout` reads the registry entry itself, as the coordination listing's `StoreEntry` has no remote.

### Problems keep their recovery

- `RootResolution.Problem` gains `recovery` (`agent`, `user`, or null). Dedicated problems are not given the "Declared in" prefix when they carry a recovery, as upstream rewraps only problems without one.
- `CliJson.Failed` is left alone: a CLI failure's text stays message plus fix, so nothing would read a recovery there.

### Showing an agent recovery

A dedicated problem's fix is written to an agent ("Create a new, separate checkout … If you cannot create it, stop and tell the user."; "Stop and tell the user. …"). Upstream's skills follow an `agent` fix and stop on a `user` one (`dist/core/templates/workflows/project-root.js`). The CLI prints only the message in human mode, so showing the fix at all is the plugin's choice, made because the fix is the only place the CLI says what to do. The plugin keeps the CLI's words and doesn't claim an agent is running:
- **The tree hint** stays one line: the title and the CLI's message, with the fix in its tooltip. The texts live in `RootProvenance` beside the other root sentences.
- **The Getting Started card** shows the message and then, for `agent`, "Ask your AI agent to create the checkout and run `openspec store bind <path>`. Copy its instructions below." It has a **Copy fix** button that copies the CLI's fix verbatim. For `user` it shows the message and the fix verbatim, with the same button.
- **`CliJson.Failed.display()`** (notifications and logs) keeps message plus fix, unchanged.
- **Titles depend on the code:** `store_checkout_unbound` reads "OpenSpec store '<id>' needs its own checkout", using the CLI's own words; every other problem keeps "can't be used".

The plugin runs no agent and offers no bind action. Binding is the CLI's, done by the agent or the user, and the plugin re-resolves once the binding file appears.

### A dedicated checkout is named

A root with a binding is never "local" to `RootProvenance`, wherever it lies, because the project's version control doesn't track it: the CLI's `.local/` ignores itself, and a checkout elsewhere is another repository.
- **Label:** `OpenSpec · store demo (declared, dedicated checkout)`. Upstream's `source` is still `declared`, so the label keeps it.
- **Tooltip:** "Specs live in <openspec dir>, this project's own checkout of store 'demo' (bound in <binding file>), not tracked by this project's version control. Commit changes from the store's own repository."
- **Banner:** "This file is in this project's own checkout of OpenSpec store 'demo'. Commit changes from the store's own repository."

The banner doesn't say "outside this project", which isn't true of a checkout under `.local/`. `Snapshot.outsideProject` is true for such a root, so the banner shows. That also keeps the writing-access rule, which only grants what the platform would otherwise prompt for.

### `.local/` is the CLI's state, not planning

On every release, `OpenSpecFileUtil.isUnderOpenSpec` is false for a file under `<resolved openspec>/.local/`. It drives the spec and scenario annotators, line markers and the spec and delta inspections, so none of them reaches a store clone kept there. A planning root with such a clone is the captured `plocal` case: `list --specs` and `validate --all` count only the project's own spec.

No release of the CLI reads `.local/`: its listings walk only `specs/` and `changes/` (captured `local-state.json` on 2.3.0, 2.4.0 and 2.4.1). So the exclusion isn't gated; including those files was the plugin's divergence. The tree and changes list read only `specs/` and `changes/`, so they never reached `.local/`.

### Binding changes re-resolve

`OpenSpecRootResolver.Watched` also matches, for the project that declares the store (the nearest qualifying directory, which may be an ancestor of the IDE's base folder):
- its `openspec/.local`;
- its binding file, `openspec/.local/store-checkout.yaml`.

`RootResolution` records the declaring project for that, as the resolver already found it.

So `store bind`, `unbind`, or a deleted `.local/` re-resolves the root. A bound checkout outside the project is the resolved root and is already watched recursively. A nested Git checkout appearing is picked up on the next refresh, as an ancestor's change is today.

### Not in this change

- **`--store` resolution.** The plugin never resolves a root with `--store`; it starts from the project directory. The `store-flag-*` captures are evidence for the parity row only, and the contract test skips them.
- **A bind or unbind action.** Upstream leaves checkout creation to the agent and records it with `store bind`. A plugin action would be a new surface, so it would need its own change if wanted.
- **The CLI timeout and preset clones.** From 2.4.0 every command prepares the root's linked presets first (`preparePresetsForRoot`). A git preset's first clone may take up to `GIT_TIME_LIMIT_MS` (120 s, `dist/core/presets/git.js`), while the plugin's CLI runs time out at 30 s. That is a preset matter, not a store one, and it is inferred, not captured. It is documented in the user docs' troubleshooting note and filed as its own tracker entry. `preparePresetsForRoot` is new in 2.4.0, and `GIT_TIME_LIMIT_MS` is at `dist/core/presets/git.js:12`.
- **The config advisory beside an invalid pointer.** `ConfigValidationInspection` skips the missing-schema advisory whenever `store` is present, even for a pointer the CLI drops with a warning (a map below 2.4.0, an `invalid_map` from it). That predates this change and is left for a follow-up.
