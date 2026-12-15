## MODIFIED Requirements

### Requirement: Flows that run OpenSpec directly say which lifecycle actions they skip

With CLI 2.3.0+, before New Change, Propose or Fast-Forward with Direct API, or any Archive runs, the plugin SHALL read the actions for the command it runs: on 2.4.0+ from `instructions create|archive --json` with that command's schema or change, on 2.3.x from `lifecycle actions --json`. When the bypassed hooks have actions, it SHALL name them, say they won't run, and offer the agent's workflow or to go ahead. It SHALL NOT run or enforce an action.

#### Scenario: Archive with archive actions configured
- **WHEN** the user archives a change from the Archive action, the workflow panel or Verify, and the CLI lists actions on `change.archive.before` or `change.archive.completed`
- **THEN** before archiving, the plugin SHALL name those actions by title, say that archiving here doesn't run them, and offer to continue, to hand the change to the agent's archive workflow when a tool has it, or to cancel

#### Scenario: Creating a change with create actions configured
- **WHEN** the user runs New Change, or Propose or Fast-Forward with Direct API, and the CLI lists actions on `change.create.before` or `change.create.completed`
- **THEN** before the change is created, the plugin SHALL name those actions by title, say that creating it here doesn't run them, and offer to continue, to hand off to the agent's matching workflow (new change, propose or fast-forward) when a tool has it, or to cancel

#### Scenario: Which tool a handoff goes to
- **WHEN** the notice offers a handoff
- **THEN** it SHALL offer it for the preferred AI tool when that tool has the workflow, else for the first tool that has it, as Verify finds its workflow, and SHALL deliver it as the delivery mode delivers a handoff, copied for the user to paste under Direct API

#### Scenario: The handoff is not the same as going ahead here
- **WHEN** the notice offers both
- **THEN** it SHALL NOT present them as equivalent: the agent's workflow may do more than the plugin's action, and it handles the actions only once its OpenSpec skills come from 2.3 or later

#### Scenario: What a handoff carries
- **WHEN** a create flow hands off
- **THEN** the handoff SHALL carry the user's name or description, and the change name and schema they chose

#### Scenario: No actions on the bypassed hooks
- **WHEN** the CLI lists no action on the hooks the flow bypasses, including when other hooks have actions
- **THEN** the flow SHALL run as before, with no notice and no extra step

#### Scenario: No 2.3 CLI
- **WHEN** no CLI is available, the installed CLI predates `lifecycle actions`, or the read fails in any way other than reporting an invalid lifecycle config, including a linked preset collection that isn't on this machine
- **THEN** the flow SHALL run as before, with no notice

#### Scenario: An invalid lifecycle config
- **WHEN** one of these flows starts and the read reports an invalid lifecycle config (`invalid_lifecycle_config` from `lifecycle actions`, or `lifecycleError` from `instructions`), whichever hooks the problems concern
- **THEN** the notice SHALL list the CLI's problems and fix, say that the agent's workflow stops until the config is fixed, for every change unless the error is a preset's (below), and that the flow here goes ahead as the direct `openspec` command does, and offer to continue or cancel

#### Scenario: The notice doesn't stand in for the agent's read
- **WHEN** the notice offers the agent's workflow
- **THEN** it SHALL NOT say or imply that the agent acts on what the plugin read; the agent reads its own instructions

#### Scenario: Continuing changes nothing else
- **WHEN** the user chooses to continue from the notice
- **THEN** the flow SHALL run exactly as it would with no actions configured

#### Scenario: A preset's actions on a new change
- **WHEN** CLI 2.4.0+ is installed, the project links presets, and the user creates a change without picking a schema
- **THEN** the notice SHALL name the actions the CLI's create read lists, which include the first linked preset's ahead of the project's; with a schema picked, it SHALL name only those the read with that schema lists

#### Scenario: A preset's actions on archive
- **WHEN** CLI 2.4.0+ is installed and the change being archived uses a preset (`preset:` in its `.openspec.yaml`)
- **THEN** the notice SHALL name the actions the CLI's archive read for that change lists, the preset's included, and a change with no preset SHALL get only the project's

#### Scenario: A preset the CLI can't use
- **WHEN** the flow's read carries `lifecycleError`, and `lifecycle actions` lists an `error` on the preset that read names, because its `lifecycle:` block is invalid or it shares an action id with the project
- **THEN** the notice SHALL treat it as an invalid lifecycle config and say that the agent's workflow stops on it for changes that use that preset, not for every change; a flow whose read uses no preset, or another one, SHALL NOT be stopped by it; when `lifecycle actions` reports the project's own block invalid, or can't be read, the notice SHALL use the general wording

#### Scenario: Which actions come from a preset
- **WHEN** CLI 2.4.0+ is installed and the flow's read names the preset it uses and lists actions
- **THEN** the notice SHALL mark each action that preset's own list in `lifecycle actions` holds on the same hook with the preset's name, and SHALL show the titles unmarked when that list can't be read

#### Scenario: A schema the plugin passes
- **WHEN** the plugin's create flow passes a schema to `new change`, which on 2.4.0+ means the new change uses no preset
- **THEN** the create read SHALL pass the same schema, so the notice names only the actions that command would get
