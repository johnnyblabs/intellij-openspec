## ADDED Requirements

### Requirement: Creating a change without the CLI completes the project

When the plugin creates a change itself (no CLI), it SHALL also complete the resolved root as `openspec new change` does from 1.5.0: create `openspec/specs/` and `openspec/changes/archive/`, and write `openspec/config.yaml` as `schema: spec-driven` when neither `config.yaml` nor `config.yml` exists. It SHALL write nothing unless the change is created, and SHALL NOT write a schema chosen for the change into the config.

#### Scenario: A project with no config and no folders
- **WHEN** New Change runs with no CLI in a project whose `openspec/` holds only `changes/`
- **THEN** the change SHALL be created, with `openspec/specs/`, `openspec/changes/archive/`, and `openspec/config.yaml` holding `schema: spec-driven`, as `new change` leaves them from 1.5.0

#### Scenario: A schema chosen for the change
- **WHEN** New Change with no CLI creates a change with a project schema `alt` in a project with no config
- **THEN** the change's `.openspec.yaml` SHALL name `alt` and the written `config.yaml` SHALL hold `schema: spec-driven`, as `new change --schema alt` writes them

#### Scenario: A config.yml already exists
- **WHEN** the project has `openspec/config.yml` and no `config.yaml`
- **THEN** no `config.yaml` SHALL be written, and the folders SHALL still be created

#### Scenario: A project with only a config
- **WHEN** the project's `openspec/` holds only `config.yaml`
- **THEN** `openspec/changes/`, the change, `openspec/specs/` and `openspec/changes/archive/` SHALL be created, and the config SHALL be left as it was

#### Scenario: A followed store
- **WHEN** the project follows a healthy store whose `openspec/` has a config but no `specs/` or `changes/archive/`
- **THEN** the change, `specs/` and `changes/archive/` SHALL be created in the store, and the project's own `openspec/` SHALL be left as it was, as `new change` does from 1.6.0

#### Scenario: A refused name changes nothing
- **WHEN** the change name or the schema is refused, or a change of that name already exists
- **THEN** no folder or config SHALL be created, `openspec/changes/` included

#### Scenario: Before 1.5.0
- **WHEN** the followed release is before 1.5.0
- **THEN** only `openspec/changes/` (when missing) and the change SHALL be created, as 1.3.0 to 1.4.x create them
