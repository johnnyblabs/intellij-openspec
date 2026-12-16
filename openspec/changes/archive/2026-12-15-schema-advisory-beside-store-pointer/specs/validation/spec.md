## ADDED Requirements

### Requirement: The config editor flags a schema value the CLI can't use

A root `schema:` in `openspec/config.yaml` whose value isn't a non-empty string SHALL be flagged on that key as a WARNING with the CLI's warning, word for word: `Invalid 'schema' field in config (must be non-empty string)`, wherever the config parses. The missing-schema advisory SHALL NOT be shown for that config.

#### Scenario: An empty schema is flagged as the CLI warns
- **WHEN** a config beside a `changes/` folder holds `schema: ""`
- **THEN** the editor SHALL flag the key with `Invalid 'schema' field in config (must be non-empty string)` as a WARNING, and SHALL NOT show the missing-schema advisory

#### Scenario: A schema with no value or a number is flagged
- **WHEN** a config beside a `changes/` folder holds `schema:` with no value, or `schema: 3`
- **THEN** the editor SHALL flag the key with the same warning

#### Scenario: A followed pointer's local schema is flagged as doctor warns
- **WHEN** the followed release is 1.5.0 or later and a config-only `openspec/config.yaml` holds `schema: ""` and `store: demo`
- **THEN** the editor SHALL flag the schema with the same warning, because `openspec doctor` reads the local config and prints it
