## Why

OpenSpec 2.3 adds lifecycle actions: named instructions in the `lifecycle:` block of `openspec/config.yaml`, attached to hooks. The six built-in hooks are handled by OpenSpec's own agent workflows when they create, apply and archive changes; a `custom.*` hook is handled only when something invokes it. The CLI only reports actions; it runs nothing. Upstream gives people one way to see them: `openspec lifecycle actions`, which is read-only.

In the IDE, today, a user who configured actions can't see them. Nothing tells them that the plugin's own New Change, Archive and Bulk Archive skip them, or that a broken block stops the agent's workflows. The decision recorded in the linked tracker entry is a read-only view, for the plugin release that targets 2.3.

## What Changes

- **A "Lifecycle actions" node in the OpenSpec tool window tree.** With a CLI release that has the command (2.3.0+), the tree reads `openspec lifecycle actions --json` when it is rebuilt. It shows `Lifecycle actions · N` after `Changes` (N is the plugin's count of rows: an action attached to two hooks counts twice) only when at least one action is attached to a hook, with one child per hook and one row per action under it.
  - **Order:** the hooks and actions are listed in the CLI's order.
  - **Labels:** each row is labelled exactly as the CLI's text output labels it, `id (mode): title`.
- **The detail is in the preview pane.**
  - **An action:** its hook, id, mode for that hook, title, description and instructions, verbatim. The mode is described as upstream describes it:
    - `auto`: the agent follows its instructions without asking first, and its normal tool permissions still apply;
    - `suggest`: the agent offers it by its title and description and waits for your answer, then follows it only if you accept.
  - **The node:** names the root these actions are configured for, as the CLI reports it, and says:
    - OpenSpec's workflows in your AI agent handle these at their built-in hooks, once its OpenSpec skills come from 2.3 or later;
    - an action on a custom hook is handled only when something invokes that hook;
    - this plugin never runs them, and its New Change, Archive and Bulk Archive skip them.
- **A broken block is one row.** When the CLI refuses the block (`invalid_lifecycle_config`), the node opens when the refusal first shows and holds one warning row. Double-click opens the config file at its `lifecycle:` line. The preview lists each problem and the fix the CLI reported, and says that the agent's workflows stop until the block is fixed, while the plugin's own New Change, Archive and Bulk Archive don't.
- **No new controls.** No Run button, no editing, no menu entry, and no state the CLI lacks (enabled, last run).
- **Captures:**
  - `lifecycle` help on 2.3.0;
  - `lifecycle actions` and `instructions apply` on the store cases, with three new store cases: a declared store with a valid block, a global default store with a valid block, and an unregistered store;
  - one project case whose instructions carry markup.

Not in this change:
- editor completion for the `lifecycle:` keys (upstream publishes no schema, so it would be a second port of the strict reader);
- an Ask the Agent starter that hands off to upstream's setup guidance;
- a pointer from Validate's console or Getting Started to the node: the node itself appears whenever an action is attached to a hook, and the invalid row points to Validate;
- what New Change, Archive and Bulk Archive do when actions are configured, tracked separately (the node's wording follows whatever that decides);
- the `--at <hook>` view.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `tree-view`: a new requirement that the tool window tree shows the configured lifecycle actions read-only, with their detail in the preview pane, and wording on who handles them and that the plugin doesn't.

## Impact

- **Code:**
  - `util/CliCommands` and `util/CliFlags` gain `lifecycle actions --json`, recorded from 2.3.0; the tree's gate reads that range;
  - a reader for the output, beside the other CLI readers;
  - `toolwindow/SpecTreeModel` (four node types with stable ids), `SpecTreeCellRenderer` (icons), `SpecPreviewRenderer` and `OpenSpecToolWindowPanel` (preview routing, double-click, first-load expansion);
  - the invalid row reuses `root/LifecycleConfigLocator`'s file choice.
- **UI:** the tool window tree and preview pane only. No dialog, notification or action presentation changes.
- **CLI:** one extra `lifecycle actions --json` run per tree rebuild, only where the command exists; earlier releases never run it and never show the node.
- **Tests:**
  - contract tests on the captured output, using the CLI's own text output as the label oracle;
  - tree-model, renderer, preview-routing and node-identity tests;
  - a light platform test for the gate, placement and double-click;
  - a uiSmoke journey.
- **Docs:** `docs/feature-reference.md`, `docs/cli-parity.md` (a Readers row and a Known gap for the invalid row's file choice), `CHANGELOG.md`.
- **Compatibility:** IntelliJ 2024.2+ is unaffected: no new platform API or extension point.
