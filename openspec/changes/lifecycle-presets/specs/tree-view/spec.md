## MODIFIED Requirements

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
