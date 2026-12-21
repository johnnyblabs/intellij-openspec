## MODIFIED Requirements

### Requirement: Without a CLI, a preset change's tasks are counted with its preset's schema

From release 2.4.0, the plugin's own reading of a change's tracked task files (with no CLI, at the target release; for the workflow panel's tracked-file link, at the detected release) SHALL use the schema the change's linked preset names, from the preset's collection or built in. Where the CLI would stop or refuse the change, it SHALL show no count. Below 2.4.0 it SHALL ignore `preset:`. With a detected CLI that gives no answer, there SHALL be no count, and no reading of the files.

#### Scenario: A preset's schema wins over the change's own
- **WHEN** a change has `schema: spec-driven` and `preset: team`, whose linked collection's `schemas/team-flow/` tracks `todo.md`
- **THEN** the plugin SHALL count `todo.md`, not `tasks.md`

#### Scenario: A preset naming a built-in schema
- **WHEN** a change's own schema tracks `todo.md` and its preset names `spec-driven`, which its collection doesn't define
- **THEN** the plugin SHALL count `tasks.md`

#### Scenario: A collection's own schema of a built-in name
- **WHEN** a preset names `spec-driven` and its collection has `schemas/spec-driven/schema.yaml`
- **THEN** the plugin SHALL use the collection's schema, and without that file the built-in one

#### Scenario: A preset that can't be resolved
- **WHEN** a change names a preset that no link in the config uses, or its `preset:` is empty or not text
- **THEN** the change node SHALL count `tasks.md`, as `list` does, and the workflow panel, Apply and Verify SHALL show no count, as `instructions apply` refuses the change

#### Scenario: A change file the CLI can't read
- **WHEN** a change's `.openspec.yaml` has neither `schema:` nor `preset:`, an empty `schema:`, or a schema name no schema has, on a release from 1.4.0
- **THEN** the change node SHALL count `tasks.md`, and the workflow panel, Apply and Verify SHALL show no count, as `instructions apply` refuses the change

#### Scenario: A linked preset that doesn't load
- **WHEN** any link is malformed or its collection is missing, or any linked preset has no file, sets a field a preset can't have, or names a schema neither its collection nor the CLI has, in exact case
- **THEN** the plugin SHALL show no count for any change in the project, since the CLI stops every command that reads the project's changes

#### Scenario: A git collection not downloaded yet
- **WHEN** a `repo:` link's commit isn't in the CLI's data folder
- **THEN** the plugin SHALL show no count, since only the CLI can download it

#### Scenario: Before presets
- **WHEN** the target release is below 2.4.0 and a change has `preset:`
- **THEN** the plugin SHALL count the files of the change's own `schema:`, as those releases ignore `preset:`

#### Scenario: The workflow panel's tracked file with a CLI
- **WHEN** a 2.4 CLI is detected and a change's preset tracks `todo.md`
- **THEN** the workflow panel's link to the change's task file SHALL open `todo.md`, whatever the target release

#### Scenario: A detected CLI that gives no answer
- **WHEN** a CLI is detected and its `instructions apply` fails, its answer can't be read, or it answers with an error
- **THEN** Apply SHALL show no count, as the workflow panel and Verify do, and SHALL NOT count the change's files itself; what it does next is the Apply action's

#### Scenario: A project opened through a symbolic link
- **WHEN** the project is opened through a symbolic link and a relative `path:` link climbs out of it, such as `../../team-presets`
- **THEN** the plugin SHALL resolve the link from the real path of the OpenSpec root, then `openspec/`, as the CLI does, and SHALL NOT resolve it from the path as opened
