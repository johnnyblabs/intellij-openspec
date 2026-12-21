## MODIFIED Requirements

### Requirement: Apply action

The plugin SHALL deliver the change to the selected tool's apply workflow. A tool without it SHALL get a full-context prompt, unless the project's router skill comes from 2.3 or later: then Apply SHALL stop and say how to get the workflow. The Apply action SHALL gate on the apply state the CLI reports, or with no CLI on `tasks.md`. At all-done it SHALL hand off only for `change.apply.completed` actions and a tool with the workflow, else report completion and any invalid lifecycle config.

#### Scenario: Prompt assembly
- **WHEN** Apply is triggered outside Direct API, the selected tool has no apply workflow, and no OpenSpec router skill from 2.3 or later is found
- **THEN** the plugin SHALL assemble context from all change artifacts and deliver via the user's preferred method

#### Scenario: A missing apply workflow stops with a 2.3 router
- **WHEN** Apply is triggered outside Direct API, the selected tool has no apply workflow, and the project's OpenSpec router skill comes from 2.3 or later (it has no `without-skills` reference)
- **THEN** the plugin SHALL deliver nothing and say that the apply workflow is missing

#### Scenario: Why the workflow is missing
- **WHEN** Apply stops because no apply workflow is available to it, in any delivery mode
- **THEN** the notice SHALL give the remedy for the cause: set the selected tool up (Manage AI Tools…) or pick a tool that has it, when another tool has it in clipboard or editor-tab delivery; choose the workflows first, when no OpenSpec profile is saved and the project has skills of its own, because Update alone would save a profile without it; add it to the profile, then Update OpenSpec…, when the saved profile leaves it out; Update OpenSpec… otherwise; and with no CLI, that the OpenSpec CLI is needed

#### Scenario: Handoff to the apply workflow
- **WHEN** Apply is triggered and the selected tool has the apply workflow, outside Direct API
- **THEN** the plugin SHALL deliver the workflow's invocation for the change instead of the full prompt

#### Scenario: Every task done, with completion actions
- **WHEN** the user runs the Apply action on a change the CLI reports `all_done`, the CLI (2.3.0+) lists actions on `change.apply.completed`, and a tool has the apply workflow
- **THEN** the plugin SHALL hand the change to that tool's apply workflow, which reports completion and handles those actions, and SHALL NOT stop with the archive notice

#### Scenario: Every task done, otherwise
- **WHEN** the user runs the Apply action on a change whose tasks are all done, no action is set on `change.apply.completed` or no tool has the apply workflow, and the lifecycle config isn't reported invalid
- **THEN** the plugin SHALL show the notice that every task is complete and the change can be archived, and deliver nothing

#### Scenario: Every task done, with an invalid lifecycle config
- **WHEN** the user runs the Apply action on a change the CLI reports `all_done`, and the CLI (2.3.0+) reports an invalid lifecycle config
- **THEN** the plugin SHALL deliver nothing and show a warning with the CLI's completion instruction, its lifecycle error and fix, and that the agent's OpenSpec 2.3 create, apply and archive workflows stop until the config is fixed, whether or not a tool has the apply workflow

#### Scenario: Blocked as the CLI blocks it
- **WHEN** the CLI reports the change `blocked`, because an artifact its apply requires is missing, the files the schema tracks are missing, or no task can be read from them
- **THEN** the plugin SHALL say what to finish first, in the CLI's terms, and deliver nothing

#### Scenario: A schema that keeps its tasks outside tasks.md
- **WHEN** the CLI reports the change `ready` and it has no `tasks.md`, because its schema tracks another file or none
- **THEN** the plugin SHALL hand the change to a tool's apply workflow, or, when no tool has one, say the change needs it, and SHALL NOT deliver the full prompt, which is built on `tasks.md`

#### Scenario: The CLI's answer can't be read
- **WHEN** a CLI is detected but its apply run fails, its answer can't be read, or it answers with an error
- **THEN** the plugin SHALL NOT count the change's files itself. Where the CLI answers with its own error (in its JSON from 1.5.0, its `✖ Error:` line before), the plugin SHALL show the CLI's message and deliver nothing. Otherwise it SHALL hand the change to a tool's apply workflow, which asks the CLI itself, else deliver it when it has `tasks.md`, else say that OpenSpec gave no apply state, with the CLI's error line when it gave one, and SHALL NOT say the change has no tasks

#### Scenario: The full prompt leaves out apply actions
- **WHEN** the plugin delivers its own full prompt and the CLI (2.3.0+) lists actions on `change.apply.before` or `change.apply.completed`, or reports an invalid lifecycle config
- **THEN** the plugin SHALL say that the prompt doesn't carry those actions and that the agent's apply workflow does, naming each action by title, or say that the agent's apply workflow stops until the config is fixed

#### Scenario: With no CLI, a change OpenSpec would refuse
- **WHEN** no CLI is detected and the plugin's own reading finds a change OpenSpec would refuse or stop on
- **THEN** the plugin SHALL deliver nothing and hand nothing off, and say that OpenSpec would give no apply state, without naming a command to run
