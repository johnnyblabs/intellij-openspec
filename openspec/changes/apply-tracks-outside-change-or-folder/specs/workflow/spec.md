## ADDED Requirements

### Requirement: Apply reads the tracked path by the release's path rules

When the plugin works out Apply's answer or its tracked files itself, it SHALL read the schema's `apply.tracks` and its other path fields as the detected release does, or the target release with no CLI. Where that release gives no apply answer, the plugin SHALL NOT report the change blocked and SHALL name no tracked file to the agent.

#### Scenario: A path field the CLI refuses, from 1.8.0
- **WHEN** the release is 1.8.0 or later and the schema's `apply.tracks`, or any artifact's `generates` or `template`, is empty or absolute, has a `..` segment or holds a NUL
- **THEN** the plugin SHALL give no apply answer, and the change list SHALL count the change's top-level `tasks.md`

#### Scenario: No CLI and a schema OpenSpec refuses
- **WHEN** no CLI is detected and the target release refuses the change's schema
- **THEN** Apply SHALL show its no-answer notice, which SHALL name the schema among the possible causes, and SHALL deliver nothing

#### Scenario: An absolute apply.tracks before 1.8.0
- **WHEN** the release is older than 1.8.0 and `apply.tracks` is absolute, such as `/todo.md`
- **THEN** the plugin SHALL track that path joined to the change folder, `todo.md` inside the change

#### Scenario: An apply.tracks outside the change before 1.8.0
- **WHEN** the release is older than 1.8.0 and `apply.tracks` has a `..` segment that leaves the change folder
- **THEN** the plugin SHALL track the file that path reaches when it exists, and report the tracked file missing when it doesn't

#### Scenario: An empty apply.tracks before 1.8.0
- **WHEN** the release is older than 1.8.0 and `apply.tracks` is empty
- **THEN** the plugin SHALL read the change as having no task tracking

#### Scenario: A folder at the tracked path before 1.13.2
- **WHEN** the release is older than 1.13.2 and a folder exists at the literal tracked path
- **THEN** the plugin SHALL give no apply answer, as the CLI's run fails, and the full prompt and the panel's handoff message SHALL name no tracked file

#### Scenario: A folder at the tracked path from 1.13.2
- **WHEN** the release is 1.13.2 or later and a folder exists at the literal tracked path
- **THEN** the plugin SHALL report the tracked file missing, as before
