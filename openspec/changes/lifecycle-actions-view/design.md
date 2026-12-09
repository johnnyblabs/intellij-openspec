## Context

See proposal.md for the why. Current state:

- **The tree.**
  - `toolwindow/SpecTreeModel.buildModel` builds the tree off the EDT (`OpenSpecToolWindowPanel.refreshAsync`), with hint rows and `Changes` under the root.
  - It already runs the CLI during a build: `openspec status --json` once per change, through `ArtifactOrchestrationService.getArtifactStatus`, when `CliDetectionService.isAvailable()`.
  - Node identity is `TreeNodeData.getPathElementId`. An unknown type falls back to `"artifact:" + label`.
  - `SpecTreeCellRenderer.iconForType` is an exhaustive switch.
  - Selection renders the preview through `SpecPreviewRenderer.classify`. A node with no file path renders the empty state.
  - Double-click opens a node's file, or runs a hint's action (`handleHintAction`, which knows only `Changes` and the root). `contextMenuFor` builds a node's menu.
- **Refresh.** The tree rebuilds on VFS changes under the resolved `openspec/` and when `OpenSpecRootResolver` publishes a new root.
- **Upstream 2.3.0.**
  - **The command:** `openspec lifecycle actions [--at <hook>] [--json] [--store <id>]`, "read-only; runs nothing" (`dist/cli/index.js:764-777`).
  - **Its output:** `{root: {path, source, store_id?}, hooks: [{hook, actions: [{id, mode, title, description?, instructions}]}]}`.
  - **Hooks:** come from triggers only, and are ordered by their first trigger. Actions follow trigger order (`commands/lifecycle.js:81-85`). An action with no trigger isn't listed (`actions-without-triggers/` gives `hooks: []`).
  - **Mode:** is per trigger, so one action can sit under two hooks with different modes (`ok/`'s `start-issue`).
  - **Title:** falls back to the id. Description is optional (`core/lifecycle.js:144-156`).
  - **Text labels:** the text output prints `N. id (mode): title` (`commands/lifecycle.js:17`).
  - **A refused block:** exit 1 with one `status` entry per problem, each with code `invalid_lifecycle_config`, a `message` and a `fix` naming the config file (`commands/lifecycle.js:57-63`; `many-problems/` has six).
  - **A root that can't be resolved:** the command answers with that root's envelope (`invalid_store_pointer`, `unknown_store`).
  - **Releases:** 2.2.0 has no command (exit 1, empty stdout, `unknown command 'lifecycle'` on stderr).
- **Who handles them.**
  - The six built-in hooks are "the built-in hooks OpenSpec's own skills invoke" (`lifecycle.js:17`): propose, new-change, apply, archive and bulk-archive.
  - A `custom.*` hook is handled only when "the calling agent or orchestrator" invokes it (`lifecycle.js:5-6`).
  - `handling` (`lifecycle.js:166-184`):
    - `suggest`: offer the action by its title and description, then stop and wait for the user, and follow it only if they accept;
    - `auto`: "follow its instructions without asking first. Your normal tool permissions still apply."
  - Under `lifecycleError` the agent's create, apply, archive and bulk-archive workflows stop. `new change` and `archive` never read the block, so the plugin's own direct actions skip actions and don't stop.

## Goals / Non-Goals

**Goals:**
- Show what the CLI reports, in its order, terms and labels, with nothing added.
- Make it impossible to read the view as "the plugin runs these", as "the plugin's own New Change and Archive honour them", or as "every listed action will run".

**Non-Goals:**
- Editor completion or a schema for the `lifecycle:` keys.
- An Ask the Agent starter for setting up an action.
- A pointer from Validate's console to the node.
- Changing what New Change, Archive and Bulk Archive do when actions are configured (tracked separately). This change's wording describes today's behaviour, and that follow-up updates it.
- The `--at <hook>` form, and the readers of `instructions`' `lifecycle` fields (tracked separately).

## Decisions

**D1. Read it with the CLI, during the tree build, gated on the catalog.**
- **The command:** `CliCommands.lifecycleActions()` builds `lifecycle actions --json`. `CliFlags` records the command from 2.3.0, held by `CliFlagTableContractTest` against the captured help.
- **When it runs:** `SpecTreeModel` runs it once per build, off the EDT, only when the CLI is available and its detected version is at least `LifecycleActions.CLI_FLOOR`. The builder's `@OfferedOn` names the same constant, so `CliArgsVersionMatrixTest` holds it against every captured release's help, as for every other gated command.
- **Failure:** a failed run never fails the build.
- **Detection:** a detection result rebuilds the tree when it can change the node: it moves to or from a CLI with the command, or between two such releases. The first result counts when it has the command, since the first build may have run before detection finished.
- **Skipping the run:** the run is skipped when every config the CLI could read the block from (the resolved root's, the project's own) reads as YAML events and has no top-level `lifecycle` key: the CLI would list no hooks. A file whose events can't be read never skips it.
- *Alternative:* read `config.yaml` ourselves. Rejected: upstream's reader is strict and CLI-owned, and the plugin deliberately doesn't read the block (`ConfigYaml`).

**D2. No `--store`.** The plugin runs the CLI from the project's base path and never passes `--store`, as for `validate`. The CLI then resolves the root it resolves for every other command, a store pointer and the global default store included. Without `--store`, `instructions apply` reports the same root and block; a capture holds that (task 1.2).
- **Naming the root:** the node names the output's `root`, not the plugin's own resolution.
- **Wording:** it says "the actions configured for `<root>`", not "what your agent will do". An agent told to use another store passes `--store`, and may read another block.

**D3. A pure reader, contract-tested.** A `LifecycleActions` reader beside the other CLI readers turns a run into:
- `Listed(root, hooks)`: hooks and their actions in the CLI's order;
- `Invalid(messages, fix)`: every `status` entry is `invalid_lifecycle_config`; the messages are kept in order, with the first entry's `fix`;
- `Unavailable`: anything else, including the root envelopes, other envelopes, unreadable or truncated output, and missing fields.

It keeps `description` optional and `mode` a string. A mode the plugin doesn't know is shown as the CLI's value, with no description. No disk or platform access.

**D4. Tree shape and identity.**
- **The node:** a `LIFECYCLE` group node after `Changes`, labelled `Lifecycle actions · N`, where N is the number of action rows: the plugin's own count, which the CLI doesn't print, so an action attached to two hooks counts twice. A middle dot, not parentheses: the CLI's text header puts the root's path in parentheses after "Lifecycle actions". The feature reference says so.
- **Hooks:** one `LIFECYCLE_HOOK` child per hook, labelled with the hook name.
- **Actions:** one `LIFECYCLE_ACTION` row per action under a hook, labelled `id (mode): title`, as the CLI's text output labels it, even when the title is the id.
- **Empty:** `Listed` with no hooks adds nothing.
- **Invalid:** `Invalid` adds the group node, labelled `Lifecycle actions`, with one `LIFECYCLE_INVALID` row.
  - **Its text:** "Lifecycle configuration is invalid. Double-click to open <file name>" when a file is found (D6), else "Lifecycle configuration is invalid. Run Validate for details."
  - **Its tooltip:** the first message, followed by "and N more" when the CLI reported several.
- **Unavailable:** adds nothing.
- **Identity:** explicit path-element ids keep selection and expansion across rebuilds: `lifecycle`, `lifecycle-hook:<hook>`, `lifecycle-action:<hook>/<id>`, `lifecycle-invalid`. The count, mode and title stay out of them.
- **Icons:** plain platform icons: a folder with a gear for the group (`Nodes.ConfigFolder`), a pin for a hook (`General.Pin`, a fixed point actions attach to), a note for an action (`General.Note`, a written instruction; not a run icon, and not the bulb the toolbar uses for Explore and Ask the Agent), and the warning icon on the invalid row. Text carries the mode and the problem, never the icon or colour alone.
- **Expansion:** the group node starts collapsed. It opens when the invalid row first appears, whether on the first load, after CLI detection, or when the block breaks mid-session. While the refusal stays, a collapse is kept.
- **Menus:** the new types get no context-menu entries.

**D5. Preview text.** The group node:

> These are the lifecycle actions configured for `<root.path>` (`<source in words>`). OpenSpec's workflows in your AI agent handle them at their built-in hooks when it creates, applies or archives a change, once the agent's OpenSpec skills come from OpenSpec 2.3 or later (`openspec update` refreshes them). An action on a custom hook is handled only when something invokes that hook. This plugin never runs them. Its New Change, Archive and Bulk Archive skip them too.

The skills clause is there because skills generated by 2.2 carry no lifecycle steps (2.2.0 `dist/core/templates/workflows/apply-change.js`, `archive-change.js`): with a 2.3 CLI and 2.2 skills, listed actions are never handled. Upstream's skills carry no version stamp, so the plugin can't tell which case a project is in.

- **Source in words:** the project's own `openspec/` (`nearest`), no OpenSpec root found, the working directory (`implicit`; the node can't appear then, as there is no config to read), a store the project declares (`declared`), the global default store (`global_default`), a store named on the command line (`store`). Any other value is shown as given.
- **An action:** its hook, id, "mode for this hook", and the meaning of the mode:
  - `auto`: "the agent follows its instructions without asking first; its normal tool permissions still apply";
  - `suggest`: "the agent offers it by its title and description and waits for your answer, then follows it only if you accept".

  Then its title, the description when present, and the instructions verbatim (escaped, not rendered as markdown).
- **A hook:** its name and number of actions. A `custom.` hook adds "handled only when something invokes this hook".
- **The invalid row:** every message the CLI reported, the CLI's own fix ("The CLI says: Fix lifecycle: in <file>, ...", which names the file the CLI read), then:

  > Until this is fixed, your agent's OpenSpec workflows stop before creating, applying or archiving a change, once its OpenSpec skills come from OpenSpec 2.3 or later. This plugin's New Change, Archive and Bulk Archive don't check the block.

The preview is routed for these node types even though they have no file path. Nothing in it is a link that runs or changes an action.

**D6. Opening the config for an invalid block.**
- The envelope carries no `root`. The row's file comes from `LifecycleConfigLocator.configFile`, given the root the plugin's resolver reports (path, source, store id from the `OpenSpecRootResolver` snapshot). The line comes from `ConfigYaml.lifecycleKeyLine`.
- When no file is found, the row's text points to Validate and double-click does nothing.
- This is the one place the plugin's own resolution decides. A resolver difference could pick a different file than the one the CLI's `fix` names. It is recorded as a Known gap in `docs/cli-parity.md`.
- *Alternative:* take the path from the envelope's `fix`. Rejected for the product: it is prose. A test still uses it as the oracle for the file the CLI read.

**D7. Refresh.**
- **Covered:** an edit under the resolved `openspec/` already rebuilds the tree, and so does a root change.
- **Possibly not:** an edit to a store pointer's own config, which sits under the project, not the store, and the end of CLI detection after a first build. Task 3.5 checks both and adds a rebuild where one is missing.

## Captures

- **Help:** `scripts/capture-help-sweep.py` adds `lifecycle` and `lifecycle actions`, re-captured for 2.3.0, with the earlier releases showing the command missing.
- **Store cases:** `scripts/capture-lifecycle.py` adds `lifecycle actions` (JSON and text) and `instructions apply --json` to every store case. It also adds three cases:
  - `store-with-valid-block`: a clean pointer, the store with `ok`'s block, so `declared`;
  - `global-default-store-with-valid-block`: so `global_default`;
  - `unknown-store`: a pointer to an unregistered store, an envelope other than `invalid_lifecycle_config`.
- **A project case:** `lifecycle/` gains `markup-instructions`: a valid block whose instructions carry `<b>`, `&`, a multi-line block, and markdown.
- **Not capturable:** an unknown mode, because the CLI refuses it (`bad-mode`). Its test derives its input from `ok/`'s JSON with one mode replaced in code, as a forward-compatibility probe.

## Risks / Trade-offs

- [One more CLI run per tree rebuild] → A single quick read, off the EDT, only where the command exists and a config may hold a block. The tree already runs one `status` per change. Two rebuilds started close together (a workflow refresh and a file change) can each run it; the generation guard keeps only the newer result. Kept: correct, and cheaper than a cache keyed on every config file the CLI could read.
- [The view is read as "the plugin runs these", or "everything listed will run"] → The node's preview says who handles each kind of hook in its first lines. No row has a control. `auto` is described with upstream's permissions clause.
- [The direct actions' behaviour changes later] → The wording describes today. The tracked follow-up on New Change, Archive and Bulk Archive updates it.
- [A later release adds a mode or hook] → The reader keeps unknown values as text. Only the descriptions of known modes are the plugin's own.
- [The invalid row opens a different file than the CLI read] → D6, recorded as a Known gap. Validate's console, which uses the CLI's own root, stays the place that lists the problems with their file.

## Migration Plan

None. Without the command, and with no CLI, nothing changes.
