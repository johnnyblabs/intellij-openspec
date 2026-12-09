## ADDED Requirements

### Requirement: Lifecycle actions are shown read-only

Where the installed CLI has `lifecycle actions` (2.3.0+), the tool window tree SHALL show the actions its `--json` output reports, under a `Lifecycle actions` node, by hook in the CLI's order. The plugin SHALL NOT run, edit or add state to them, and SHALL say that the agent's OpenSpec workflows handle them and that the plugin's New Change, Archive and Bulk Archive skip them.

#### Scenario: Configured actions are listed by hook
- **WHEN** the CLI reports at least one hook with actions
- **THEN** the tree SHALL show a `Lifecycle actions` node after `Changes`, with one child per hook and one row per action, in the CLI's order and labelled as the CLI's text output labels them

#### Scenario: No hooks, no node
- **WHEN** the CLI reports no hooks, because the config has no `lifecycle:` block, an empty one, or actions that no trigger attaches to a hook
- **THEN** the tree SHALL show no `Lifecycle actions` node

#### Scenario: Releases without the command, or no CLI
- **WHEN** no CLI is available, the installed CLI predates `lifecycle actions`, or its version can't be read
- **THEN** the plugin SHALL NOT run `lifecycle actions` and SHALL show no `Lifecycle actions` node

#### Scenario: An action's detail
- **WHEN** the user selects an action row
- **THEN** the preview pane SHALL show its hook, id, mode for that hook, title, any description, and its instructions verbatim, with `auto` described as followed by the agent without asking first within its normal tool permissions, and `suggest` as offered by the agent by its title and description, which waits for the user's answer and follows it only if they accept

#### Scenario: What the node says
- **WHEN** the user selects the `Lifecycle actions` node
- **THEN** the preview pane SHALL name the root the actions are configured for, as the CLI reported it, and SHALL say that the agent's OpenSpec workflows handle them at their built-in hooks once its OpenSpec skills come from 2.3 or later, that an action on a custom hook is handled only when something invokes that hook, that the plugin never runs them, and that its New Change, Archive and Bulk Archive skip them

#### Scenario: A store's actions
- **WHEN** the root the CLI reports is a store
- **THEN** the actions shown SHALL be those the CLI lists for that store, and the node SHALL name the store's root as the CLI reported it

#### Scenario: A block the CLI refuses
- **WHEN** `lifecycle actions` answers with `invalid_lifecycle_config`
- **THEN** the node SHALL be expanded when the refusal first shows and hold a single warning row; activating it SHALL open the config file at its `lifecycle:` line when the file is found; and its preview SHALL list each problem and the fix the CLI reported, and say that the agent's workflows stop until the block is fixed

#### Scenario: Any other failure
- **WHEN** `lifecycle actions` fails in any other way, including an error about the root, or its output can't be read
- **THEN** the tree SHALL show no `Lifecycle actions` node, and the rest of the tree SHALL build as before

#### Scenario: Nothing to run
- **WHEN** the `Lifecycle actions` node or any of its rows is shown
- **THEN** no link, menu entry or double-click on it SHALL run, edit, enable or disable an action
