# Tasks

## 1. Captures

- [x] 1.1 Add `lifecycle` and `lifecycle actions` to `scripts/capture-help-sweep.py`'s commands and re-capture its help for 2.3.0. Earlier releases record the command as missing, the way the sweep records others. Check that only the new help files and the index change.
- [x] 1.2 In `scripts/capture-lifecycle.py` (design Captures):
  - add `lifecycle actions` (JSON and text) and `instructions apply --json` to the store commands;
  - add the store cases `store-with-valid-block`, `global-default-store-with-valid-block` and `unknown-store`;
  - add the project case `markup-instructions`.

  Re-run 2.2.0 and 2.3.0. Keep only the new files: re-captured existing files differ only in `durationMs`, and are restored. Record them in the fixtures README, and add `markup-instructions` to `LifecycleValidateContractTest.CASES` and its verdict sets.
- [x] 1.3 Read the new captures before any code, and confirm against the design:
  - the root each store case reports (`declared`, `global_default`, `nearest`);
  - that a store's own valid block is listed;
  - that a pointer with a block is `invalid_lifecycle_config`;
  - that `unknown-store` and `pointer-syntax-error-with-block` give root envelopes;
  - that `instructions apply` reports the same root as `lifecycle actions` in each store case;
  - that 2.2.0 has no command.

  If any differs, revise the spec's store scenario and D2 first.

## 2. Command and reader

- [x] 2.1 Add `CliCommands.lifecycleActions()` (`lifecycle actions --json`) and the `CliFlags` entry from 2.3.0, as `CONTRIBUTING.md` "Passing a CLI command or flag" says. The builder's `@OfferedOn` names the reader's floor constant, which the tree's gate also uses (design D1). Verify `CliFlagTableContractTest` and `CliFlagLiteralHygieneTest` pass.
- [x] 2.2 Add the `LifecycleActions` reader (design D3). Verify it with a `@CliFixtureSuite` contract test over every 2.2.0 and 2.3.0 `lifecycle/` and `lifecycle-store/` case, fed each case's stdout, stderr and exit code from the capture:
  - **Listed:** hooks, ids, modes, titles, descriptions and instructions are read from the capture's JSON, in its order, never retyped;
  - **Empty:** `hooks: []` for `unconfigured`, `empty-block`, `null-block` and `actions-without-triggers`;
  - **Invalid:** for every refused block, the messages equal the capture's `status[].message` in order (`many-problems` has six);
  - **Unavailable:** for `unknown-store`, `pointer-syntax-error-with-block`, the 2.2.0 baseline, and truncated or malformed output.

  An exact-set guard and a minimum count cover the cases.

  In `LifecycleConfigLocatorContractTest`, for every `Invalid` capture (store cases included), rebuild the layout, map the sanitized paths onto the test's root, and assert that the file `LifecycleConfigLocator` picks for the plugin's view of that root is the path named in the envelope's `fix`. For `store-pointer-yml`, the file name in the invalid row's text comes from that file too.

## 3. Tree and preview

- [x] 3.1 Add the node types, labels, stable ids and icons (design D4) to `SpecTreeModel`, `TreeNodeData`'s ids and `SpecTreeCellRenderer`. Verify:
  - **Labels:** a pure builder test where `ok`'s hook and row labels equal, in order, the hook headers and numbered rows parsed from `ok/lifecycle-actions.txt` (the CLI's own text);
  - **Counts:** the group label's count equals the number of rows;
  - **Empty:** `unconfigured` gives no node;
  - **Invalid:** a refused block gives the group with one invalid row, with the text for a found file and for none, and a tooltip with the first message and "and N more" for `many-problems`;
  - **Unavailable:** gives no node;
  - **Identity:** cases (in `LifecycleTreeContractTest`, beside the other lifecycle node tests), where the ids don't change when a mode, title or count does, and `start-issue` under two hooks gives two ids;
  - **Icons:** `SpecTreeCellRendererTest` cases with plain icons, and the warning icon on the invalid row.
- [x] 3.2 Build the node in `buildModel` after `Changes`, behind the gate (design D1). Verify with a light platform test that injects the CLI runner and detection, and records each invocation:
  - with an available 2.3.0 CLI, the node follows `Changes`;
  - with no CLI and with 2.2.0, `lifecycle actions` is never invoked (the detected versions taken from the fixtures' `version.txt`);
  - a throwing or unreadable run still builds `Changes` as before;
  - on first load the node is collapsed, but expanded when it holds the invalid row; a collapse survives a rebuild (`TreeRefreshStateTest`'s style).
- [x] 3.3 Render the preview for each new node type (design D5), and route it in `SpecPreviewRenderer.classify` and the panel's selection snapshot. Verify:
  - **Group node:** names the root and its source in words, for each captured source, and for `implicit`, `store` and an unknown value with input derived from a capture with `source` replaced in code, and carries the sentence on who handles the actions and that the plugin and its New Change, Archive and Bulk Archive don't;
  - **Action:** every field from the capture; `auto` and `suggest` each with its meaning;
  - **Markup:** `markup-instructions`' instructions are escaped and verbatim;
  - **Unknown mode:** the CLI's value with no meaning (input derived from `ok/`'s JSON in code, marked as a forward-compatibility probe);
  - **Custom hook:** the custom-hook note, which says "handled", never that the action "runs";
  - **Invalid row:** every message, then the consequence text;
  - **Routing:** a `PreviewSelectionSnapshotTest`-style case for each type, not the empty state;
  - **Links:** no rendered link runs or edits an action.
- [x] 3.4 Double-click the invalid row to open the config file (design D6), handled before the hint branch. Verify with a light platform test, pumping events, that the caret is on the `lifecycle:` line:
  - **Root config:** the root's config, for a project-root case;
  - **Store pointer:** the pointer's config, for a declared store with a pointer block;
  - **No file:** nothing opens.

  Also check that double-click on a group, hook or action row opens nothing, and that `contextMenuFor` gives the new types no entries.
- [x] 3.5 Check whether an edit to a store pointer's own `config.yaml` rebuilds the tree, and whether CLI detection finishing after the first build does (design D7). Add the missing rebuild, with a test, for each that doesn't.

## 4. Docs

- [x] 4.1 `docs/cli-parity.md`:
  - a Readers-of-CLI-output row for `lifecycle actions --json` (reader, captures, contract test);
  - a Known gap: the invalid row's file comes from the plugin's root resolution (design D6).

  Verify `DocumentationHygieneTest` passes.
- [x] 4.2 `docs/feature-reference.md`: describe the node, who handles the actions, and that nothing shows when no action is attached to a hook or the command can't answer. Add a `CHANGELOG.md` Unreleased line. Check `README.md` and `docs/marketplace-page.md` for a tool-window description that should mention it.

## 5. Integration

- [x] 5.1 Add a uiSmoke journey on its own project. Use the cached CLI at the target release (`cachedCli(targetCliVersion())`) with `ok/`'s config copied in, so the result doesn't depend on the host CLI. Leave the shared demo project alone. It checks:
  - the node is present and collapsed;
  - it expands;
  - selecting an action (on the EDT) shows its instructions;
  - with the captured `bad-mode/config.yaml` copied in, double-click on the invalid row (dispatched on the EDT, not a robot click) opens `config.yaml`;
  - with no block, the node is absent.

  It runs in the maintainer's local uiSmoke (written and compiled here; not yet run).
- [x] 5.2 Decide with the maintainer whether the screenshot tour gains a shot of the node. If it does, take it from its own seeded project state, so the existing shots aren't retaken, and keep `docs/marketplace-page.md` and `docs/marketplace/listing.json` in step. Decided: no new shot for this change.
- [x] 5.3 Run `./gradlew test cliFixtureTest` and `openspec validate --all --strict`; both pass.
- [x] 5.4 Try it in the sandbox IDE (`lifecycle-testdrive`) with CLI 2.3.0 and `ok/`'s block:
  - the node lists the hooks and actions;
  - an action's preview reads as the design says;
  - a broken block shows the expanded warning row, which opens the config file.

## Review before the PR

The PR gates (CLI-fidelity audit of the code, test-engineer audit, code review, IntelliJ platform review, and a UI review of the icons) found no blocker. Fixed from their findings:
- a refused block that first appears in a later build (after CLI detection, or when the block breaks mid-session) opens on its own, not only on the first load;
- the wording on who handles actions, and on what a refused block stops, holds only once the agent's OpenSpec skills come from 2.3 or later (2.2's skills carry no lifecycle steps); both sentences say so;
- the invalid row's preview shows the CLI's own fix, which names the file the CLI read;
- the run is skipped when every config the CLI could read the block from reads cleanly with no `lifecycle` key;
- a detection result rebuilds the tree only when it can change the node (to or from a CLI with the command, or between two such releases);
- the group label is `Lifecycle actions · N`, since the CLI's text header puts the root's path in parentheses;
- a CLI whose version can't be read is named in the spec's no-node scenario;
- the double-click resolves the config off the EDT (a store's config may not be in the VFS yet) and navigates with the project's disposal as its expiry;
- icons: a pin for a hook and a note for an action, in place of the `<>` and circled "p" that read as code symbols (the bulb was passed over: the toolbar's bulbs mean Explore and Ask the Agent);
- the planning-root store case gained a change, so its `instructions apply` capture answers from that root;
- tests now reach the production root conversion (`SpecTreeModel.invalidConfigFile`, against the CLI's `fix` on every refused store layout), a real double-click event, the file-change predicate, hook and invalid preview routing, and the skip check on disk; timed waits wait on build counts, and the uiSmoke journey checks the node disappearing rather than a timed absence; malformed-output probes are derived from the captured run.

Kept: two rebuilds started close together can each run `lifecycle actions`; the generation guard keeps the newer result (design Risks).

Mutations: 44 run through `scripts/mutation-check.py`, all killed, including the six the test audit expected to survive before the fixes.

## Workflow follow-up

- `change-review pr` before the PR. The plan review's mutations to run then, each with the test that must kill it:
  - reader: any envelope read as `Invalid` (`unknown-store`); `Invalid` keeps only the first message (`many-problems`); hooks or actions sorted; `description` required;
  - catalog and gate: `since` moved to 2.2.0 (`CliFlagTableContractTest`); the gate bypassed (no-invocation test);
  - labels and ids: the label reordered to `title (mode)` (text-output oracle); the count counts hooks, not rows; the mode put into an action's id, or ids falling back to the label (`TreeNodeIdentityTest`);
  - tree: the build's catch removed (throwing runner); the node added before `Changes`; an empty `Listed` adds the node; the node joins first-load expansion; the invalid row no longer expands; the invalid row's two texts swapped;
  - preview: escaping removed (`markup-instructions`); `auto` and `suggest` meanings swapped; an unknown mode falls back to a known meaning; the group disclaimer, the custom-hook note or the invalid row's consequence dropped; `declared` and `global_default` words swapped; `classify` gives the empty state for the new types;
  - double-click: the line dropped from the editor descriptor; the locator given the project base instead of the resolved root.
- After archive, close the linked tracker entry.
