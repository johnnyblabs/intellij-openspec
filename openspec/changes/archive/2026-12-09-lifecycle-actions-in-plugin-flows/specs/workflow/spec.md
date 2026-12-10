## MODIFIED Requirements

### Requirement: Apply action

The plugin SHALL deliver the change to the selected tool: the tool's apply workflow when it has one, otherwise a full-context prompt (proposal, specs, design, tasks). The Apply action SHALL gate on the apply state the CLI reports, or with no CLI on `tasks.md`. When every task is done it SHALL hand off only when the project sets `change.apply.completed` actions and a tool has the apply workflow, and otherwise say the change can be archived.

#### Scenario: Prompt assembly
- **WHEN** Apply is triggered and the selected tool has no apply workflow
- **THEN** the plugin SHALL assemble context from all change artifacts and deliver via the user's preferred method

#### Scenario: Handoff to the apply workflow
- **WHEN** Apply is triggered and the selected tool has the apply workflow, outside Direct API
- **THEN** the plugin SHALL deliver the workflow's invocation for the change instead of the full prompt

#### Scenario: Every task done, with completion actions
- **WHEN** the user runs the Apply action on a change the CLI reports `all_done`, the CLI (2.3.0+) lists actions on `change.apply.completed`, and a tool has the apply workflow
- **THEN** the plugin SHALL hand the change to that tool's apply workflow, which reports completion and handles those actions, and SHALL NOT stop with the archive notice

#### Scenario: Every task done, otherwise
- **WHEN** the user runs the Apply action on a change whose tasks are all done, and no action is set on `change.apply.completed` or no tool has the apply workflow
- **THEN** the plugin SHALL show the notice that every task is complete and the change can be archived, and deliver nothing

#### Scenario: Blocked as the CLI blocks it
- **WHEN** the CLI reports the change `blocked`, because an artifact its apply requires is missing, the files the schema tracks are missing, or no task can be read from them
- **THEN** the plugin SHALL say what to finish first, in the CLI's terms, and deliver nothing

#### Scenario: A schema that keeps its tasks outside tasks.md
- **WHEN** the CLI reports the change `ready` and it has no `tasks.md`, because its schema tracks another file or none
- **THEN** the plugin SHALL hand the change to a tool's apply workflow, or, when no tool has one, say the change needs it, and SHALL NOT deliver the full prompt, which is built on `tasks.md`

#### Scenario: The CLI's answer can't be read
- **WHEN** a CLI is available but its apply state can't be read
- **THEN** the plugin SHALL read `tasks.md` as it does with no CLI

#### Scenario: The full prompt leaves out apply actions
- **WHEN** the plugin delivers its own full prompt and the CLI (2.3.0+) lists actions on `change.apply.before` or `change.apply.completed`, or reports an invalid lifecycle config
- **THEN** the plugin SHALL say that the prompt doesn't carry those actions and that the agent's apply workflow does, naming each action by title, or say that the agent's apply workflow stops until the config is fixed

## ADDED Requirements

### Requirement: Flows that run OpenSpec directly say which lifecycle actions they skip

With CLI 2.3.0+, before New Change, Propose or Fast-Forward with Direct API, or any Archive (the action, the panel's button, Verify's) runs, the plugin SHALL read `lifecycle actions --json`. When the hooks the flow bypasses have actions, it SHALL name them, say they won't run, and offer the agent's workflow when a tool has it, or to go ahead here. It SHALL NOT run, order or enforce an action.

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
- **WHEN** no CLI is available, the installed CLI predates `lifecycle actions`, or the command fails in any way other than reporting an invalid lifecycle config
- **THEN** the flow SHALL run as before, with no notice

#### Scenario: An invalid lifecycle config
- **WHEN** one of these flows starts and `lifecycle actions` answers with `invalid_lifecycle_config`, whichever hooks the problems concern
- **THEN** the notice SHALL list the CLI's problems and fix, say that the agent's workflow stops until the config is fixed and that the flow here goes ahead as the direct `openspec` command does, and offer to continue or cancel

#### Scenario: The notice doesn't stand in for the agent's read
- **WHEN** the notice offers the agent's workflow
- **THEN** it SHALL NOT say or imply that the agent acts on what the plugin read; the agent reads its own instructions

#### Scenario: Continuing changes nothing else
- **WHEN** the user chooses to continue from the notice
- **THEN** the flow SHALL run exactly as it would with no actions configured
