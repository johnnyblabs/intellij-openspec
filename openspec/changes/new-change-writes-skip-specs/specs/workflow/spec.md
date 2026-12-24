## ADDED Requirements

### Requirement: Creating a change without the CLI marks a schema with no specs

From 1.10.0, a change the plugin creates itself (no CLI) SHALL get `skip_specs: true` after `created:` in its `.openspec.yaml` when its schema has no artifact whose `generates`, as a normalized POSIX path, starts with `specs/`. The schema SHALL be found as `new change` finds it: the project's schemas, then the user's, then the built-in ones, the first with a `schema.yaml` deciding. A schema it can't read there, or whose artifact list or `generates` paths upstream refuses, SHALL get no marker.

#### Scenario: A project schema with no specs artifact
- **WHEN** New Change with no CLI on 1.10.0 or later creates a change whose project schema's artifacts generate nothing under `specs/`
- **THEN** the change's `.openspec.yaml` SHALL hold `schema:`, `created:` and `skip_specs: true`, as `new change` writes it

#### Scenario: A path that normalizes to specs
- **WHEN** an artifact generates `./specs/**/*.md` or `specs\**\*.md`
- **THEN** no `skip_specs` SHALL be written, as the CLI counts both as specs

#### Scenario: Specs below another folder
- **WHEN** the only specs-like artifact generates `notes/specs/**/*.md`
- **THEN** `skip_specs: true` SHALL be written

#### Scenario: The config's schema, or the user's
- **WHEN** no schema is chosen and the config names a schema with no specs artifact, or the schema with no specs artifact is only in the user's global schemas
- **THEN** `skip_specs: true` SHALL be written

#### Scenario: A project schema shadows the user's
- **WHEN** the project's schema of that name has a specs artifact and the user's doesn't
- **THEN** no `skip_specs` SHALL be written, as the project's schema is the one `new change` reads

#### Scenario: The built-in schema
- **WHEN** the change uses `spec-driven`
- **THEN** no `skip_specs` SHALL be written

#### Scenario: Before 1.10.0
- **WHEN** the followed release is before 1.10.0
- **THEN** `.openspec.yaml` SHALL hold only `schema:` and `created:`, as 1.3.0 to 1.9.x write it
