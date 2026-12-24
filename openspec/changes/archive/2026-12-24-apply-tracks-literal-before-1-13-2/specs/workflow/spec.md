## MODIFIED Requirements

### Requirement: The full apply prompt follows the CLI's apply answer

When Apply delivers the plugin's own full prompt and the detected CLI's `instructions apply` answer can be read, the prompt SHALL include the files that answer lists in `contextFiles`, in its order, its `instruction`, and the files the CLI tracks tasks in, and SHALL name those tracked files where it says to mark tasks. With no CLI, or no readable answer, the prompt SHALL keep the change's design, specs and tasks.

#### Scenario: Files from contextFiles
- **WHEN** the full apply prompt is built and the CLI's answer lists `contextFiles`
- **THEN** the prompt SHALL include each listed file under its artifact id, in the order given, including the proposal, and no other file of the change except the tracked task files

#### Scenario: A release that gives one path per artifact
- **WHEN** a `contextFiles` value is one path, possibly a glob such as `specs/**/*.md` (1.3.0), instead of a list
- **THEN** the prompt SHALL include the files it matches, with `**/` matching zero or more folders

#### Scenario: A listed file can't be read
- **WHEN** a file the answer lists no longer exists or can't be read
- **THEN** the prompt SHALL name it as not included rather than drop it silently

#### Scenario: OpenSpec's apply instruction
- **WHEN** the answer carries `instruction`
- **THEN** the prompt SHALL include it as OpenSpec's apply instruction and say that project context and guidance don't replace it

#### Scenario: A custom schema's tracked file
- **WHEN** the CLI tracks the change's tasks in a file other than `tasks.md`, named by the tasks' `sourcePath` (from 1.14.0) or before that by the schema's `apply.tracks`
- **THEN** the prompt SHALL include that file's tasks once, and its closing step, the save-path hint and the panel's messages SHALL name that file, not `tasks.md`

#### Scenario: Blocked or all done
- **WHEN** the answer's `state` is `blocked` or `all_done`
- **THEN** the closing step SHALL tell the agent to follow OpenSpec's instruction and SHALL NOT tell it to implement or mark tasks

#### Scenario: No task tracking
- **WHEN** the CLI reports no task tracking for the change
- **THEN** the closing step SHALL tell the agent to follow the instruction and SHALL name no file to mark tasks in

#### Scenario: No CLI or no readable answer
- **WHEN** no CLI is detected, or its answer can't be read
- **THEN** the prompt SHALL include the change's design, specs and tasks and name `tasks.md`, as before

#### Scenario: A glob in apply.tracks before 1.13.2
- **WHEN** the detected CLI is older than 1.13.2 and the schema's `apply.tracks` is a glob such as `work/*.md`
- **THEN** the prompt and the panel SHALL treat it as one file of that exact name, as that release does, and SHALL NOT name the files the glob matches; from 1.13.2 they SHALL name every file it matches
