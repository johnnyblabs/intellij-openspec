## MODIFIED Requirements

### Requirement: Config validation

The plugin SHALL validate `openspec/config.yaml` for structural correctness, applying only rules that mirror upstream's contract. Config validation SHALL be display-only and non-failing: it SHALL NOT emit ERROR-severity issues or fail any verdict. The file SHALL be optional, and it SHALL check only the `schema`, `context` and `rules` fields upstream defines.

#### Scenario: Config absent is accepted
- **WHEN** `openspec/config.yaml` does not exist
- **THEN** the validator SHALL return a clean `ValidationResult` (passed=true, zero issues). This mirrors upstream's `// No config is OK` behavior — the file is augmentation, not a precondition.

#### Scenario: Config parsed successfully
- **WHEN** `openspec/config.yaml` exists and is valid YAML
- **THEN** the validator SHALL proceed with field-level checks

#### Scenario: Config with unknown fields parsed successfully
- **WHEN** `openspec/config.yaml` contains fields not recognized by the Java model
- **THEN** the parser SHALL ignore unknown fields and extract known fields normally

#### Scenario: Config with type mismatches parsed leniently
- **WHEN** an `openspec/config.yaml` field has a YAML type that does not match the expected Java type (e.g., array where string expected)
- **THEN** the parser SHALL skip the mismatched field and use its default value

#### Scenario: Config parse failure returns defaults
- **WHEN** `openspec/config.yaml` is malformed YAML that cannot be parsed at all
- **THEN** the parser SHALL return a default empty config, SHALL record that the file is unparseable together with the first line of the parser's message, and SHALL log at debug level without showing an IDE notification

#### Scenario: Missing schema is a non-failing warning
- **WHEN** `openspec/config.yaml` exists but has no `schema` field (or `schema` is empty), and doesn't link presets on a 2.4.0 or later release
- **THEN** the validator SHALL report a single **INFO advisory** with rule `config-schema-required`, SHALL NOT report `config-field-required` for the same field, and the result SHALL pass. It is an advisory, not a WARNING or ERROR — `openspec validate` is clean on a missing schema (it defaults to `spec-driven`), so a warning would be stricter than the CLI.

#### Scenario: Schema value invalid for version
- **WHEN** the CLI is available and supports schema management, AND the `openspec/config.yaml` `schema` value is neither in the built-in fallback set (`VersionSupport.V1_2.getValidSchemas()`) nor in the CLI-runtime set from `SchemaService.listSchemas()`
- **THEN** the validator SHALL report a WARNING with rule `config-schema-invalid`. The warning text SHALL list the known-set and indicate CLI status so the user understands why a custom-forked schema might not be visible. The check runs only when the known-set is authoritative (see the CLI-unavailable scenario).

#### Scenario: Built-in schema accepted regardless of CLI state
- **WHEN** the `openspec/config.yaml` `schema` value is one of the built-in fallback set (currently `"spec-driven"` or `"workspace-planning"`)
- **THEN** the validator SHALL NOT report `config-schema-invalid` regardless of whether the CLI is available

#### Scenario: Custom-forked schema accepted when CLI lists it
- **WHEN** the CLI is available and supports schema management, AND the user has run `openspec schema fork spec-driven my-team-flow` so `SchemaService.listSchemas()` returns a `SchemaInfo` with name `"my-team-flow"`, AND an `openspec/config.yaml` declares `schema: my-team-flow`
- **THEN** the validator SHALL NOT report `config-schema-invalid`

#### Scenario: Custom-forked schema with no CLI falls back to built-ins
- **WHEN** the CLI is unavailable (or below the 1.3.0 floor) AND an `openspec/config.yaml` declares a non-built-in schema like `my-team-flow`
- **THEN** the validator SHALL NOT report `config-schema-invalid` — the known-set is non-authoritative (it collapses to the built-in floor and cannot see project-local forks), so the check is skipped rather than warn on a schema the real CLI accepts. Schema recognition resumes when the CLI is present to supply the authoritative set.

#### Scenario: Typo schema name continues to warn
- **WHEN** the CLI is available and supports schema management, AND the `openspec/config.yaml` `schema` value is a typo of a built-in (e.g., `"spec-drivenn"`) — not in built-ins AND not in the CLI-runtime list
- **THEN** the validator SHALL report `config-schema-invalid` — the authoritative-known-set gate does not mask a genuine typo when the CLI supplies the real set

#### Scenario: Version field absent is accepted
- **WHEN** `openspec/config.yaml` has no `version` field (or `version` is empty)
- **THEN** the validator SHALL NOT report any issue. The `version` key is plugin-internal — it is not in upstream's Zod schema and is silently stripped if present at all. `VersionSupport.fromString(null)` defaults to V1_2 so the plugin's runtime behavior is unaffected.

#### Scenario: Version value unrecognized
- **WHEN** the `version` value is set and does not match any known config-format version in `VersionSupport.allVersions()`
- **THEN** the validator SHALL NOT report any issue. `version` is plugin-internal and the CLI never reads it — `openspec validate` is clean for any value — so warning on an unrecognized value would be stricter than the CLI. `VersionSupport.fromString` routes any value (including legacy `1.0.0`/`1.1.0`) to the V1_2 baseline.

#### Scenario: No required-field enforcement beyond schema
- **WHEN** `openspec/config.yaml` exists and is missing any field other than `schema` (e.g. `context`, `rules`, `version`, `profile`)
- **THEN** the validator SHALL NOT report `config-field-required` for that field. `config-field-required` is no longer emitted; the only required-field rule is `config-schema-required`, covering the sole field upstream's Zod requires. `context` and `rules` are optional and `version`/`profile` are plugin-internal extensions.

#### Scenario: Profile field absent is accepted
- **WHEN** `openspec/config.yaml` has no `profile` field (or `profile` is empty)
- **THEN** the validator AND the config inspection SHALL NOT report any issue. Upstream does not read `profile` (it is the global workflow profile, not a project config field), and the plugin has no reader for it; its absence is never a config issue.

#### Scenario: Empty PSI element during config inspection
- **WHEN** `findElementAt()` or `getFirstChild()` returns a zero-length PSI element during config validation
- **THEN** the inspection SHALL walk up via `getParent()` to find a non-empty ancestor and use it for the problem descriptor

#### Scenario: Legacy config-format version 1.0.0 routes to V1_2 baseline
- **WHEN** a `config.yaml` declares `version: 1.0.0` (the legacy V1_0 baseline, removed from `VersionSupport`)
- **THEN** `VersionSupport.fromString("1.0.0")` SHALL return `V1_2`, and the validator SHALL apply V1_2's required-field and required-artifact rules. No crash; no NPE on a missing enum value.

#### Scenario: Legacy config-format version 1.1.0 routes to V1_2 baseline
- **WHEN** a `config.yaml` declares `version: 1.1.0` (the legacy V1_1 baseline, removed from `VersionSupport`)
- **THEN** `VersionSupport.fromString("1.1.0")` SHALL return `V1_2`, and the validator SHALL apply V1_2's rules

#### Scenario: Current and newer config-format versions resolve correctly
- **WHEN** a `config.yaml` declares `version: 1.2.0`, `1.2.99`, `1.3.0`, or `1.4.x`
- **THEN** `VersionSupport.fromString` SHALL return `V1_2` for all (V1_2 is the only baseline; future format versions will add their own enum entries when they change the config-format shape)

#### Scenario: Malformed config is a non-failing warning
- **WHEN** `openspec/config.yaml` exists and is not valid YAML, and the built-in validator owns the verdict (the CLI is absent, or its run fell back)
- **THEN** the validator SHALL report exactly one WARNING with rule `config-unparseable`, located at `config.yaml`, whose message carries the parser's reason, and the result SHALL pass in default mode and SHALL NOT flip under `--strict`

#### Scenario: Unreadable config is a non-failing warning
- **WHEN** `openspec/config.yaml` exists but cannot be read
- **THEN** the validator SHALL report exactly one WARNING with rule `config-unreadable`, located at `config.yaml`, and the result SHALL pass in default mode and SHALL NOT flip under `--strict`

#### Scenario: Non-mapping YAML is not a parse failure
- **WHEN** `openspec/config.yaml` is valid YAML whose top level is a scalar or a list
- **THEN** the validator SHALL NOT report `config-unparseable` or `config-unreadable`

#### Scenario: Unreadable or unparseable file
- **WHEN** the file cannot be read or is not valid YAML and the CLI response does not report it
- **THEN** the built-in check SHALL report a single WARNING (`config-unreadable` or `config-unparseable`) carrying the reason, which SHALL NOT fail the verdict
- **AND** the 1.16 failure SHALL be mirrored only through the CLI's configuration error response

#### Scenario: Non-mapping YAML
- **WHEN** the YAML parses to a scalar or a list
- **THEN** it SHALL NOT be reported as a parse failure, because upstream parses it without error

#### Scenario: Missing schema advisory
- **WHEN** the `schema` field is missing or empty
- **THEN** a single INFO advisory (`config-schema-required`) SHALL be raised, never a WARNING or ERROR

#### Scenario: Schema recognition is authoritative
- **WHEN** a `schema` value is checked
- **THEN** it SHALL be checked only when the CLI is available and supports schema management, so the known set reflects project forks; otherwise the check SHALL be skipped

#### Scenario: Internal and lenient fields
- **WHEN** `version` or `profile` appears, or an unrecognized field or type mismatch appears
- **THEN** no issue SHALL be raised, and parsing SHALL be lenient

#### Scenario: Project initialized and never customized
- **WHEN** a project was initialized with `openspec init` and never customized
- **THEN** validation SHALL produce zero config-related issues

#### Scenario: Linked presets stand in for the schema
- **WHEN** the followed release is 2.4.0 or later and `openspec/config.yaml` has no `schema` but links presets
- **THEN** neither the validator nor the config inspection SHALL report `config-schema-required`, since a new change takes the first linked preset's schema, not `spec-driven`

## ADDED Requirements

### Requirement: A preset change's schema isn't cross-checked

When the followed release is 2.4.0 or later and a change's metadata names a preset, the validator SHALL NOT check the change's `schema` against the known schemas, since the CLI takes the preset's schema and checks no `schema:` beside it.

#### Scenario: A preset beside an unknown schema
- **WHEN** a change's metadata is `preset: team` and `schema: no-such-schema` on 2.4.0 or later
- **THEN** the validator SHALL NOT warn that the schema isn't recognized
