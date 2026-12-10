## MODIFIED Requirements

### Requirement: Apply action

The plugin SHALL deliver the change to the selected tool: the tool's apply workflow when it has one, otherwise a full-context prompt (proposal, specs, design, tasks). The Apply action SHALL gate as the CLI's apply state does: on the artifacts the schema's apply requires and on the files its apply tracks, not on `tasks.md` by name. When every tracked task is done it SHALL hand off when the apply workflow is available, and otherwise say the change is ready to archive.

#### Scenario: Prompt assembly
- **WHEN** Apply is triggered and the selected tool has no apply workflow
- **THEN** the plugin SHALL assemble context from all change artifacts and deliver via the user's preferred method

#### Scenario: Handoff to the apply workflow
- **WHEN** Apply is triggered and the selected tool has the apply workflow, outside Direct API
- **THEN** the plugin SHALL deliver the workflow's invocation for the change instead of the full prompt

#### Scenario: Every task done, workflow available
- **WHEN** the user runs the Apply action on a change whose tracked files hold at least one task, all ticked and all readable, and the apply workflow is available
- **THEN** the plugin SHALL hand the change off as for any other apply, so the agent reports completion and handles any `change.apply.completed` actions, and SHALL NOT stop with the archive notice

#### Scenario: Every task done, no workflow
- **WHEN** the user runs the Apply action on a change whose tracked files hold at least one task, all ticked and all readable, and the apply workflow isn't available
- **THEN** the plugin SHALL show the notice that every task is complete and the change can be archived, and deliver nothing

#### Scenario: Blocked as the CLI blocks it
- **WHEN** an artifact the schema's apply requires is missing, the schema tracks files and none match, or no task can be read from the tracked files
- **THEN** the plugin SHALL say what to finish first and deliver nothing, as the CLI reports the change `blocked`

#### Scenario: A schema without task tracking
- **WHEN** the change's schema tracks no files and the artifacts its apply requires are complete
- **THEN** the Apply action SHALL NOT refuse for want of `tasks.md`, and SHALL deliver as for any other apply

#### Scenario: The full prompt leaves out apply actions
- **WHEN** the plugin delivers its own full prompt and the CLI (2.3.0+) lists actions on `change.apply.before` or `change.apply.completed`, or reports an invalid lifecycle config
- **THEN** the plugin SHALL say that the prompt doesn't carry those actions and that the agent's apply workflow does, naming each action by title, or say that the agent's apply workflow stops until the config is fixed

## ADDED Requirements

### Requirement: Flows that run OpenSpec directly say which lifecycle actions they skip

With CLI 2.3.0+, before New Change, Propose or Fast-Forward with Direct API, or any Archive (the action, the panel's button, Verify's) runs, the plugin SHALL read `lifecycle actions --json`. When the hooks the flow bypasses have actions, it SHALL name them, say they won't run, and offer the agent's workflow when a tool has it, or continue. It SHALL NOT run, order or enforce an action.

#### Scenario: Archive with archive actions configured
- **WHEN** the user archives a change from the Archive action, the workflow panel or Verify, and the CLI lists actions on `change.archive.before` or `change.archive.completed`
- **THEN** before archiving, the plugin SHALL name those actions by title, say that archiving here doesn't run them, and offer to continue, to hand the change to the agent's archive workflow when a tool has it, or to cancel

#### Scenario: Creating a change with create actions configured
- **WHEN** the user runs New Change, or Propose or Fast-Forward with Direct API, and the CLI lists actions on `change.create.before` or `change.create.completed`
- **THEN** before the change is created, the plugin SHALL name those actions by title, say that creating it here doesn't run them, and offer to continue, to hand off to the agent's matching workflow (new change, propose or fast-forward) when a tool has it, or to cancel

#### Scenario: Which tool a handoff goes to
- **WHEN** the notice offers a handoff
- **THEN** it SHALL offer it for the preferred AI tool when that tool has the workflow, else for the first tool that has it, as Verify finds its workflow, and SHALL deliver it as the delivery mode delivers a handoff, copied for the user to paste under Direct API

#### Scenario: The handoff is not the same as continuing
- **WHEN** the notice offers both
- **THEN** it SHALL NOT present them as equivalent: the agent's workflow may do more than the plugin's action, such as starting the first artifact after creating a change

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
