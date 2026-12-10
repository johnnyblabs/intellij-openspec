## ADDED Requirements

### Requirement: Bulk archive says which lifecycle actions it skips

With CLI 2.3.0+, when the user archives a selection, the plugin SHALL read `lifecycle actions --json` once for the batch. When `change.archive.before` or `change.archive.completed` has actions, or the lifecycle config is invalid, it SHALL say before the run that the batch won't run them, name them or list the CLI's problems and fix, and offer to continue, hand off to the agent's bulk-archive workflow when a tool has it, or cancel.

#### Scenario: Archive actions configured
- **WHEN** the user archives a selection and the CLI lists actions on the archive hooks
- **THEN** before any change is archived, the plugin SHALL name each action by title and say that the agent's bulk-archive workflow runs them for each change and this run doesn't

#### Scenario: Handing the batch to the agent
- **WHEN** the user chooses the handoff, offered as for the other archive flows (the selected tool outside Direct API, any detected tool under it)
- **THEN** the plugin SHALL deliver the workflow's invocation naming the selected changes, archive nothing itself, and close the dialog

#### Scenario: An invalid lifecycle config
- **WHEN** `lifecycle actions` answers with `invalid_lifecycle_config`
- **THEN** the notice SHALL list the CLI's problems and fix and say that the agent's bulk-archive workflow stops the whole batch until the config is fixed, while this run goes ahead as `openspec archive` does if the user continues

#### Scenario: Nothing configured or no 2.3 CLI
- **WHEN** the CLI lists no action on the archive hooks, no CLI is available, the CLI predates `lifecycle actions`, or the command fails any other way
- **THEN** the batch SHALL run as before, with no notice

#### Scenario: Cancel archives nothing
- **WHEN** the user cancels the notice
- **THEN** no change SHALL be archived and the dialog SHALL stay open with the selection unchanged
