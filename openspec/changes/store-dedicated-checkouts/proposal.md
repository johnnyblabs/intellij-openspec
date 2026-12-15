# Proposal

## Why

OpenSpec CLI 2.4.0 adds a second shape for a project config's `store:` key, and a checkout bound to one project directory (`dist/core/project-config.js` `parseStoreDeclaration`, `dist/core/root-selection.js` `resolveDedicatedStoreRoot`, `dist/core/store/binding.js`):
- `store:` may be a map, `{id, checkout: shared|dedicated}`. Parsing is strict: an unknown key, a non-string id or another `checkout` value is `invalid_map`, and the `non_string` reason is reworded.
- `checkout: dedicated` resolves the store through `openspec/.local/store-checkout.yaml`, which `openspec store bind` and `unbind` write. The binding records the store, the checkout and the project directory it was made for.
- New problem codes: `store_checkout_unbound`, `store_checkout_binding_invalid` and `store_checkout_project_mismatch`. Each carries a `recovery` (`agent` or `user`) that says who may act on the fix.
- `openspec/.local/` is the CLI's local state. The folder ignores itself, and the CLI never counts it as planning: under a planning root, `list` and `validate --all` don't see a checkout kept there.
- Every `--json` root gains `binding`, the binding file a dedicated root came from.

2.4.1 changes none of this.

The plugin's `RootResolver` is the 2.3 port, so on 2.4 it goes wrong in several places:
- **Malformed pointers.** It refuses every map with 2.3's `non_string` words. Three captured store-root scenarios already differ on 2.4.0, and are recorded as known gaps.
- **Map pointers.** It shows `invalid_store_pointer` for a valid map, where the CLI resolves the store.
- **Dedicated checkouts.** It resolves none of them, and shows no binding problem.
- **Checkouts in `.local`.** A checkout cloned into `openspec/.local/<id>` lies inside the project, so the tree and banner treat the store as the project's own root. With a planning root, inspections reach files in `.local/`, which the CLI never reads.
- **Watching the binding.** The resolver doesn't watch the binding file, so binding or unbinding a checkout leaves the old root in place.

## What Changes

- **The pointer follows the release.** From 2.4.0 the resolver reads `store:` as `parseStoreDeclaration` does: an id, or a strict map with an optional `checkout`. Each malformed reason (`unparseable`, `non_string`, `invalid_map`) gets 2.4's message and fix. Below 2.4.0 nothing changes: a map is `non_string` in 2.3's words.
- **Dedicated checkouts resolve as the CLI resolves them.** The resolver checks, in upstream's order:
  - the store id;
  - a nested Git checkout between the project directory and the declaring project (`store_checkout_project_mismatch`);
  - the binding file: missing (`store_checkout_unbound`, with the registered checkout as a hint), unreadable, for another store, made for another directory;
  - the bound checkout: missing, not a store, another store's, or unhealthy (`store_checkout_binding_invalid`).

  Messages and fixes are the CLI's, word for word. A resolved dedicated root carries its binding file.
- **Recovery is shown.** A problem keeps the CLI's `recovery`. The Getting Started card shows the CLI's message, says to ask an AI agent to create the checkout and run `openspec store bind` when the recovery is `agent`, and offers **Copy fix** with the CLI's fix word for word. An unbound store is titled as needing its own checkout. The tree hint stays one line.
- **A dedicated checkout is named.** The Browse tree's root label reads `OpenSpec · store <id> (declared, dedicated checkout)`. Its tooltip gives the checkout and the binding file. The editor banner names this project's own checkout of the store. This holds even when the checkout is inside the project, under `openspec/.local/`.
- **`openspec/.local/` isn't planning.** On every release, files under the resolved root's `.local/` folder are not OpenSpec files to the plugin's inspections, annotators and line markers. No CLI release reads them.
- **Binding changes re-resolve.** The resolver watches the declaring project's `openspec/.local/` folder and binding file.
- **Captures.** `capture-store-root.py` gains:
  - the map layouts on every captured release;
  - the binding states, `store bind`/`unbind --json` (`bind.json`) and `--store` runs, on 2.4.0 and 2.4.1;
  - the CLI's view of `.local/` (`local-state.json`) on 2.3.0, 2.4.0 and 2.4.1.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `openspec-root-resolution`: the store map form, dedicated checkouts, their problems and recovery, the dedicated label and banner, `.local/` excluded, and binding changes picked up.

## Impact

- **Code:**
  - `root/RootResolver`, `RootResolution` (binding, recovery), `RootProvenance`, `OpenSpecRootResolver` (watches);
  - `toolwindow/GettingStartedPanel` (the card's text and Copy fix), `toolwindow/SpecTreeModel` (the hint);
  - `coordination/StoreEntry` (the registry's `remote`);
  - `util/CliJson` (recovery on a failure);
  - `util/OpenSpecFileUtil` (`.local/`).
- **Tests:** `StoreRootContractTest` over the new scenarios with messages, fixes, recovery and binding; a contract test over `local-state.json`; provenance, watch and file-classification tests; the six `KnownGaps` entries removed.
- **Docs:** `docs/cli-parity.md` (the resolver row), `CHANGELOG.md`, the fixtures README, and the user docs on store roots.
