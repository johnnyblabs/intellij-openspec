## ADDED Requirements

### Requirement: The config editor flags a schema value the CLI can't use

Where the CLI reads a project's own `openspec/config.yaml` (no `store:` key, a release before 1.5.0, or a planning shape beside it), a root `schema:` whose value isn't a non-empty string SHALL be flagged on that key as a WARNING with the CLI's warning, word for word: `Invalid 'schema' field in config (must be non-empty string)`. The missing-schema advisory SHALL NOT be shown for that config. Where the CLI follows a pointer instead, nothing SHALL be flagged.

#### Scenario: An empty schema is flagged as the CLI warns
- **WHEN** a config beside a `changes/` folder holds `schema: ""`
- **THEN** the editor SHALL flag the key with `Invalid 'schema' field in config (must be non-empty string)` as a WARNING, and SHALL NOT show the missing-schema advisory

#### Scenario: A schema with no value or a number is flagged
- **WHEN** a config beside a `changes/` folder holds `schema:` with no value, or `schema: 3`
- **THEN** the editor SHALL flag the key with the same warning

#### Scenario: A followed pointer's local schema is not flagged
- **WHEN** the followed release is 1.5.0 or later and a config-only `openspec/config.yaml` holds `schema: ""` and `store: demo`
- **THEN** the editor SHALL NOT flag the schema, because the CLI follows the pointer and never reads the local schema
