## MODIFIED Requirements

### Requirement: Bulk archive says which lifecycle actions it skips

With CLI 2.3.0+, when the user archives a selection, the plugin SHALL read the archive actions once for the batch: on 2.4.0+ `instructions archive --json` for the first selected change, as the agent's bulk-archive workflow does; on 2.3.x `lifecycle actions --json`. When the archive hooks have actions, or the config is invalid, it SHALL say the batch won't run them, name them or the CLI's problems and fix, and offer to continue, hand off, or cancel.

#### Scenario: Archive actions configured
- **WHEN** the user archives a selection and the CLI lists actions on the archive hooks
- **THEN** before any change is archived, the plugin SHALL name each action by title and say that the agent's bulk-archive workflow runs them for each change and this run doesn't

#### Scenario: Handing the batch to the agent
- **WHEN** the user chooses the handoff, offered as for the other archive flows
- **THEN** the plugin SHALL deliver the workflow's invocation without a selection, since that workflow asks which changes to archive, say so in the notice, archive nothing itself, and close the dialog

#### Scenario: An invalid lifecycle config
- **WHEN** the read reports an invalid lifecycle config (`invalid_lifecycle_config`, or `lifecycleError` on 2.4.0+)
- **THEN** the notice SHALL list the CLI's problems and fix and say that the agent's bulk-archive workflow stops the whole batch until the config is fixed, while this run goes ahead as `openspec archive` does if the user continues

#### Scenario: Nothing configured or no 2.3 CLI
- **WHEN** the CLI lists no action on the archive hooks, no CLI is available, the CLI predates `lifecycle actions`, or the read fails any other way
- **THEN** the batch SHALL run as before, with no notice

#### Scenario: Cancel archives nothing
- **WHEN** the user cancels the notice
- **THEN** no change SHALL be archived and the dialog SHALL stay open with the selection unchanged

#### Scenario: One change's read speaks for the batch
- **WHEN** CLI 2.4.0+ is installed and the selection holds changes that use different presets, or a preset and none
- **THEN** the notice SHALL name the actions the first selected change's read lists, as the agent's bulk-archive workflow applies one read to the whole batch
