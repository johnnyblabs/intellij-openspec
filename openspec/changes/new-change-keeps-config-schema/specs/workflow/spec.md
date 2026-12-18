## ADDED Requirements

### Requirement: Creating a change keeps the project's schema

When the flows that create a change offer schemas only, the first item SHALL be the default and be preselected. It SHALL name the schema `openspec new change` gives a change with no `--schema`, and pass no `--schema`. That schema SHALL be the config's `schema:` when it is a non-empty string, and `spec-driven` otherwise, read as the CLI reads the config of the root it resolves. The Settings default schema SHALL NOT override it.

#### Scenario: A config schema that isn't listed first
- **WHEN** the project has the schemas `alpha-flow`, `beta-flow`, `spec-driven` and `zeta-flow`, `config.yaml` says `schema: beta-flow`, and no presets apply
- **THEN** the selector SHALL preselect `beta-flow (default)`, list the other schemas after it, and creating the change SHALL run `openspec new change <name>` with no `--schema`, so the change records `beta-flow`

#### Scenario: Another schema
- **WHEN** the user selects `alpha-flow`
- **THEN** the plugin SHALL run `openspec new change <name> --schema alpha-flow`

#### Scenario: A schema the CLI won't use
- **WHEN** `config.yaml` has no `schema:`, or one that is null, empty, a number, a list or a map, or its root isn't a mapping, or it can't be parsed
- **THEN** the default SHALL name `spec-driven`, as the CLI gives the change on every release

#### Scenario: config.yml
- **WHEN** the root has no `config.yaml` and its `config.yml` says `schema: beta-flow`
- **THEN** the default SHALL name `beta-flow`; when it has both, the default SHALL come from `config.yaml` alone, even when that file can't be parsed

#### Scenario: A lifecycle alias before 2.3.0
- **WHEN** `config.yaml` says `schema: beta-flow` beside a `lifecycle:` block holding an alias with no anchor
- **THEN** the default SHALL name `spec-driven` on a CLI below 2.3.0, which can't read the config, and `beta-flow` from 2.3.0

#### Scenario: A schema the CLI will refuse
- **WHEN** the config's schema is a non-empty string that isn't among the schemas listed, such as `missing-flow`, `yes` or `"beta-flow "`, and the root is the project's own
- **THEN** the default SHALL still name it and pass no `--schema`, and the selector SHALL say creating with it will fail, in the CLI's words, `Unknown schema 'missing-flow'. Available: alpha-flow, beta-flow, spec-driven, zeta-flow`, its list sorted as the CLI sorts it

#### Scenario: A project pointing to a store
- **WHEN** the project's `config.yaml` only points to a store whose config says `schema: store-flow`
- **THEN** the default SHALL name `store-flow`, and SHALL NOT be called unknown on a release before 1.9.0, which lists the project's schemas there rather than the store's

#### Scenario: The Settings default schema
- **WHEN** the Settings default schema is `alpha-flow` and the config's schema is `beta-flow`
- **THEN** `beta-flow (default)` SHALL still be preselected, as upstream's workflows preserve the configured default

#### Scenario: A config the plugin hasn't read
- **WHEN** the root the CLI resolves isn't known yet, or its config can't be read from disk
- **THEN** the default SHALL say that OpenSpec chooses, and still pass no `--schema`

#### Scenario: Without the CLI
- **WHEN** the CLI isn't available, `config.yaml` says `schema: beta-flow`, and a change is created with no schema chosen
- **THEN** the plugin's scaffold SHALL record `schema: beta-flow` in the change's `.openspec.yaml`, not the Settings default schema; a name that can't be written as `schema: <name>` and read back the same, such as a blank or space-padded one, SHALL be refused
