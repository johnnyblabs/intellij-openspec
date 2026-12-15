# Tree View

## Purpose
Tree-based browsing of specs, changes, and archives with icons, tooltips, search, and theme support.

## Requirements

### Requirement: Icons and theme support

The plugin SHALL provide distinct icons per node type with `_dark.svg` variants. Status colors SHALL use `JBColor` with explicit light/dark pairs for proper contrast.

#### Scenario: Theme-aware rendering
- **WHEN** the IDE switches themes
- **THEN** icons SHALL use dark variants and status colors SHALL remain readable

### Requirement: Tooltips

Each tree node SHALL display a contextual tooltip on hover providing non-visible information (file paths, artifact status, requirement counts).

#### Scenario: Tooltip content
- **WHEN** the user hovers over a tree node
- **THEN** a tooltip SHALL appear with contextual metadata

### Requirement: HiDPI support

All UI spacing and HTML text widths SHALL use `JBUI.scale()` for proper rendering on HiDPI/Retina displays.

#### Scenario: Scaled rendering
- **WHEN** the plugin runs on a HiDPI display
- **THEN** all text widths and spacing SHALL scale proportionally

### Requirement: Tree selection drives workflow panel

The tree view SHALL emit change selection events when the user clicks a change node or any descendant of a change node. The tree model SHALL provide a method to resolve the change name from any selected tree node.

#### Scenario: Resolve change name from change node
- **WHEN** the user selects a node representing an active change
- **THEN** the tree model SHALL return the change name for that node

#### Scenario: Resolve change name from child node
- **WHEN** the user selects a node that is a descendant of a change node (e.g., an artifact or spec under the change)
- **THEN** the tree model SHALL walk up the tree and return the parent change name

#### Scenario: Non-change node returns null
- **WHEN** the user selects a node that is not under a change (e.g., main specs, config, archive)
- **THEN** the tree model SHALL return null, indicating no change context

### Requirement: Artifact status badge overlays

The tree SHALL render an artifact's status as a badge overlaid on the node's icon, not a label glyph, on change, change-artifact and missing-artifact nodes only. Spec, requirement, delta-spec-file and config nodes SHALL NOT carry one. The vocabulary SHALL be done, ready, blocked and not-created. Badges SHALL be distinguishable without color alone, theme- and HiDPI-correct, and named in the tooltip. Ready versus blocked SHALL come from the CLI; without it, the tree MAY show done versus not-done.

#### Scenario: Change artifact shows its status badge
- **WHEN** a change's proposal/design/tasks/specs artifact node is displayed and the CLI reports its status
- **THEN** the node's icon SHALL carry a badge indicating done, ready, or blocked

#### Scenario: Missing artifact shows a not-created badge
- **WHEN** a required artifact has not been created
- **THEN** its node SHALL carry a not-created badge

#### Scenario: Spec and requirement nodes are never badged
- **WHEN** a spec node or a requirement node is displayed
- **THEN** it SHALL NOT carry any status, completion, or coverage badge

#### Scenario: Status is named in the tooltip
- **WHEN** the user hovers over a badged node
- **THEN** the tooltip SHALL name the status (for example "Complete", "Ready to generate", or "Blocked by: …")

#### Scenario: CLI unavailable degrades gracefully
- **WHEN** the OpenSpec CLI is unavailable
- **THEN** artifact badges MAY collapse ready/blocked to a single not-done badge, and the tree SHALL NOT fabricate a ready-versus-blocked distinction

### Requirement: Change node status rollup

A change node SHALL carry a done badge when all its artifacts are complete, and a distinct archive-ready badge when, in addition, every task is done (a non-zero total, all completed). It SHALL show its task progress as `X/Y` in its label when a tasks artifact exists. The rollup SHALL use only client-owned state reported by the CLI and SHALL NOT invent a lifecycle state. Archive-ready SHALL be presented as a recommendation, never as a gate.

#### Scenario: Apply-ready change shows a done badge
- **WHEN** all of a change's artifacts are complete
- **THEN** the change node SHALL carry a done badge

#### Scenario: Task progress shown on the change node
- **WHEN** a change has a tasks artifact with counted checkboxes
- **THEN** the change node's label SHALL include the completed/total task count

#### Scenario: Change with all artifacts complete and all tasks done shows the archive-ready badge
- **WHEN** all of a change's artifacts are complete and its tasks artifact has a non-zero task count with every task done
- **THEN** the change node SHALL carry the archive-ready badge instead of the done badge, distinguishable from it by shape and not by color alone
- **AND** its label SHALL keep the `X/Y` count and add an "all tasks done" text cue after it

#### Scenario: Apply-ready change with open tasks keeps the done badge
- **WHEN** all of a change's artifacts are complete but at least one task is not done, or the change has no counted tasks
- **THEN** the change node SHALL carry the done badge, not the archive-ready badge, and its label SHALL NOT carry the "all tasks done" cue

#### Scenario: All tasks done but an artifact incomplete is not archive-ready
- **WHEN** every task of a change is done but at least one of its artifacts is not complete
- **THEN** the change node SHALL NOT carry the archive-ready badge or the "all tasks done" cue

#### Scenario: Archive-ready is framed as a recommendation
- **WHEN** the user hovers over an archive-ready change node
- **THEN** the tooltip SHALL name the state first, SHALL present archiving as a suggestion rather than a guarantee, and SHALL point to Verify as the authority on whether archiving would succeed

#### Scenario: No archive-ready state without the CLI's artifact signal
- **WHEN** the OpenSpec CLI is unavailable, so artifact completion cannot be determined
- **THEN** the change node SHALL carry neither the done badge nor the archive-ready badge, even when every task is done, and SHALL still show its `X/Y` count

#### Scenario: Archive-ready is a recommendation
- **WHEN** a change is archive-ready
- **THEN** the condition is the same as the archive open-tasks warning, a combination of client-owned signals
- **AND** archiving MAY still be refused for other reasons, such as spec validation

### Requirement: Changes tree display

The plugin SHALL display a tool-window tree showing the **Changes** section — changes with per-artifact status. Navigation to spec files, archived changes, and `config.yaml` is owned by the **Project View** (which already lists `openspec/**` and opens files into the editor), not a second file-navigation tree in the tool window. The Changes tree auto-refreshes on filesystem changes.

#### Scenario: Tree structure
- **WHEN** the tool window opens on an initialized project
- **THEN** it SHALL show the Changes section (changes with per-artifact status); spec, archived-change, and config files are browsed in the Project View, not a tool-window file tree

#### Scenario: Actionable hints
- **WHEN** no changes exist
- **THEN** a hint node SHALL appear under Changes that triggers Propose on double-click

#### Scenario: Change-node visual hierarchy
- **WHEN** a change node renders in the Changes tree
- **THEN** the change name SHALL be shown in the primary (default) color and the `X/Y` task-completion count as dimmed secondary text — so the count does not compete with the name. No change-status tag is shown: OpenSpec has no change-status concept (active vs archived is directory location), and the invented `[proposed]`/`[applied]` tag is retired.
- **AND** a complete count (`N/N`) SHALL NOT itself be colored as "done": the apply-ready and archive-ready states are conveyed by the node's status icon badge, and archive-ready additionally by a separate "all tasks done" text fragment after the still-dimmed count, so the count text never carries the state on its own

### Requirement: Spec content search

The plugin SHALL provide content search over spec requirement bodies and scenario text via a **Search Everywhere contributor** — so a term occurring only inside a requirement's prose surfaces that spec/requirement and, on selection, opens it in the editor at the requirement. The search SHALL run off the UI thread over the local OpenSpec files without persisting a search index, and SHALL be available during indexing (dumb-aware).

#### Scenario: Content search via Search Everywhere
- **WHEN** the user enters, in Search Everywhere, a term that appears in a requirement's body or scenario text but not in any label
- **THEN** the contributor SHALL surface that requirement, and selecting it SHALL open its spec in the editor at that requirement

#### Scenario: Off-thread, index-free content matching
- **WHEN** content search runs
- **THEN** it SHALL scan the local spec files off the UI thread without persisting an index, and SHALL function during indexing

### Requirement: Tree state survives a refresh

When the Changes tree is rebuilt for any reason, the plugin SHALL preserve the user's selection and expanded nodes. It SHALL match nodes by identity (node type plus change name, artifact id or file path), never by displayed label. It SHALL clear a selection only when that node is gone, and a failed rebuild SHALL leave the existing tree in place.

#### Scenario: Selection and preview survive a refresh
- **WHEN** a node is selected and the tree is rebuilt with that node still present
- **THEN** the same node SHALL be selected after the rebuild and scrolled into view
- **AND** the preview pane SHALL show that node's refreshed content, without showing the empty state in between

#### Scenario: Expansion survives a label change
- **WHEN** a change node is expanded and the tree is rebuilt with that change's task count, or one of its artifacts' labels, changed
- **THEN** the change node SHALL still be expanded after the rebuild

#### Scenario: Selected node no longer exists
- **WHEN** the selected node is absent from the rebuilt tree, for example because its change was archived or renamed
- **THEN** the selection SHALL be cleared, the preview SHALL show the empty state, and the workflow panel SHALL no longer show that change as active

#### Scenario: Failed rebuild keeps the tree
- **WHEN** building the new tree model fails while a tree is already displayed
- **THEN** the existing tree, its selection and its expansion SHALL remain unchanged, and nothing SHALL be shown to the user
- **AND** the plugin SHALL log the failure and retry the rebuild once after a short delay, so a transient failure (such as a file read mid-write) corrects itself without a further file change
- **AND** only when no tree has loaded yet SHALL the error node replace it

### Requirement: Changes is expanded on first load

When the tool window builds the Changes tree for the first time and the project has at least one active change, the plugin SHALL expand the `Changes` node so every change row is visible. A later collapse by the user SHALL be kept when the tree is rebuilt.

#### Scenario: First load shows the changes
- **WHEN** the tool window first loads a project with at least one active change
- **THEN** the `Changes` node SHALL be expanded and each change row SHALL be visible

#### Scenario: A user's collapse survives a refresh
- **WHEN** the user collapses `Changes` and the tree is then rebuilt
- **THEN** `Changes` SHALL stay collapsed

### Requirement: Lifecycle actions are shown read-only

Where the installed CLI has `lifecycle actions` (2.3.0+), the tool window tree SHALL show the actions its `--json` output reports, the project's and each linked preset's, under a `Lifecycle actions` node, in the CLI's order. The plugin SHALL NOT run, edit or add state to them, and SHALL say that the agent's OpenSpec workflows handle them and that the plugin's New Change, Archive and Bulk Archive skip them.

#### Scenario: Configured actions are listed by hook
- **WHEN** the CLI reports at least one hook with actions
- **THEN** the tree SHALL show a `Lifecycle actions` node after `Changes`, with one child per hook and one row per action, in the CLI's order and labelled as the CLI's text output labels them

#### Scenario: No hooks, no node
- **WHEN** the CLI reports no hooks and no preset with actions or an error, because the config has no `lifecycle:` block, an empty one, or actions that no trigger attaches to a hook, and no linked preset adds any
- **THEN** the tree SHALL show no `Lifecycle actions` node

#### Scenario: Releases without the command, or no CLI
- **WHEN** no CLI is available, the installed CLI predates `lifecycle actions`, or its version can't be read
- **THEN** the plugin SHALL NOT run `lifecycle actions` and SHALL show no `Lifecycle actions` node

#### Scenario: An action's detail
- **WHEN** the user selects an action row
- **THEN** the preview pane SHALL show its hook, id, mode for that hook, title, any description, and its instructions verbatim, with `auto` described as followed by the agent without asking first within its normal tool permissions, and `suggest` as offered by the agent by its title and description, which waits for the user's answer and follows it only if they accept

#### Scenario: What the node says
- **WHEN** the user selects the `Lifecycle actions` node
- **THEN** the preview pane SHALL name the root the actions are configured for, as the CLI reported it, and SHALL say that the agent's OpenSpec workflows handle them at their built-in hooks once its OpenSpec skills come from 2.3 or later, that an action on a custom hook is handled only when something invokes that hook, that the plugin never runs them, and that its New Change, Archive and Bulk Archive skip them; with CLI 2.4.0+ it SHALL also say that linked presets can add actions

#### Scenario: A store's actions
- **WHEN** the root the CLI reports is a store
- **THEN** the actions shown SHALL be those the CLI lists for that store, and the node SHALL name the store's root as the CLI reported it

#### Scenario: A block the CLI refuses
- **WHEN** `lifecycle actions` answers with `invalid_lifecycle_config`
- **THEN** the node SHALL be expanded when the refusal first shows and hold a single warning row; activating it SHALL open the config file at its `lifecycle:` line when the file is found; and its preview SHALL list each problem and the fix the CLI reported, and say that the agent's workflows stop until the block is fixed

#### Scenario: Any other failure
- **WHEN** `lifecycle actions` fails in any other way, including an error about the root or a linked preset collection that isn't on this machine, or its output can't be read
- **THEN** the tree SHALL show no `Lifecycle actions` node, and the rest of the tree SHALL build as before

#### Scenario: Nothing to run
- **WHEN** the `Lifecycle actions` node or any of its rows is shown
- **THEN** no link, menu entry or double-click on it SHALL run, edit, enable or disable an action

#### Scenario: A linked preset's actions
- **WHEN** the CLI (2.4.0+) lists a linked preset with actions
- **THEN** the node SHALL hold a child after the project's hooks, or first when the project has none, labelled as the CLI's text output labels the preset (`Preset: <name>`), with one child per hook and one row per action as for the project's, in the CLI's order, and each action's preview SHALL also name the preset

#### Scenario: A preset the CLI can't use
- **WHEN** the CLI lists a linked preset with an `error`, for an invalid `lifecycle:` block in the preset or an action id the preset shares with the project
- **THEN** that preset's child SHALL be expanded when the error first shows and hold a single warning row, labelled as the CLI's text output labels the error, whose preview lists the CLI's issues and fix verbatim and says that the agent's workflows stop on it for any change or new change that uses this preset; the project's hooks and the other presets SHALL still show, and activating the row SHALL open nothing

#### Scenario: A preset with no actions
- **WHEN** a linked preset has no `lifecycle:` block, or no trigger attaches its actions to a hook, so the CLI leaves it out of `presets`
- **THEN** the tree SHALL show no child for it

#### Scenario: A project whose only actions come from presets
- **WHEN** no config the CLI could read holds a `lifecycle` key but one holds a `presets` key, and a linked preset has actions
- **THEN** the plugin SHALL still run `lifecycle actions` and show the node with that preset's child
