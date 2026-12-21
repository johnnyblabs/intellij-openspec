# Validation

## Purpose
Built-in validation of OpenSpec project structure, spec format, config integrity, delta spec correctness, and artifact completeness — with real-time IDE inspections and file watching.

## Requirements

### Requirement: CLI verdict is authoritative when the CLI is available

When the CLI is available and `validate` completes with parseable output, its result SHALL be authoritative for the specs and change deltas it validates: each item's pass/fail SHALL come from its `valid` field. The built-in validator SHALL NOT fail that verdict, and SHALL own `config.yaml` content. When the CLI is unavailable or its run fails, the built-in verdict SHALL apply, never a blind pass.

#### Scenario: Clean CLI is not overridden by the built-in validator
- **WHEN** the CLI is available and reports the project's specs/changes `valid`, but the built-in validator's own spec/change rules would have flagged an ERROR for one of them (any residual stricter-than-CLI rule)
- **THEN** the plugin's whole-project verdict SHALL NOT fail on account of that built-in spec/change ERROR — the CLI verdict is authoritative for specs/changes and the built-in validator's spec/change rules do not contribute to the verdict when the CLI covered them

#### Scenario: Whole-project verdict combines CLI specs/changes with built-in config
- **WHEN** a whole-project validation runs with the CLI available
- **THEN** the merged verdict SHALL be `cli.passed() && builtInConfig.passed()`, and the reported issues SHALL be the union of the CLI's spec/change issues and the built-in validator's `config.yaml` issues

#### Scenario: Config warnings surface but do not fail a clean-CLI verdict
- **WHEN** the CLI reports all specs/changes valid and `openspec/config.yaml` is missing its `schema:` field
- **THEN** the built-in `config-schema-required` WARNING SHALL be surfaced for display alongside the CLI's verdict, and the merged whole-project verdict SHALL pass — config checks are non-failing, so the built-in validator never reds a project the CLI reports clean

#### Scenario: Single-item verdict defers entirely to the CLI
- **WHEN** a single spec or change is validated with the CLI available
- **THEN** the verdict SHALL be the CLI's `valid` result for that item, with no config component merged in

#### Scenario: Failed or unparseable CLI run falls back to the built-in validator
- **WHEN** the CLI is available but the `validate` run throws, exits abnormally, or emits output that is not parseable
- **THEN** the plugin SHALL use the full built-in validator's result as the verdict, not a blind pass

#### Scenario: Verdict parity against captured CLI output
- **WHEN** the captured real CLI `--json` fixture for the default anchor generation (`1.8.0`) is parsed
- **THEN** the plugin's per-item pass/fail SHALL equal each item's `valid` field for every item in the fixture

#### Scenario: Verdict parity is stable across every captured CLI generation
- **WHEN** more than one CLI generation's captured `validate --all --json` over the shared verdict-parity corpus is committed as a fixture
- **THEN** in default mode every captured generation's per-item valid-set SHALL be a subset of the laxest anchor generation's valid-set (currently `1.8.0`), so the plugin — proven to match the anchor — is by transitivity never more restrictive than any captured generation, and any future generation that relaxes a default verdict further than the anchor SHALL fail the guard until the anchor is advanced; under `--strict` every captured generation's valid-set SHALL be a subset of the strict anchor's valid-set (the `1.6.0` map)
- **AND** the guard SHALL surface a vacuous pass as a failure: it SHALL require at least two captured generations including the anchor, SHALL require every captured corpus to carry the identical item-id key set, and SHALL pin the known cross-generation divergence — the `1.8.0` default valid-set SHALL equal the `1.6.0` default valid-set plus exactly the requirements the missing-`SHALL` demotion newly validates — and SHALL likewise pin the known strict divergence — every generation from `1.14.2` on SHALL have a `--strict` valid-set equal to the strict anchor's minus exactly the item whose pre-requirement text archiving would drop, while every earlier captured generation reproduces the strict anchor exactly — so an empty discovery, a classpath regression, a dropped fixture, or a silent collapse or widening of either divergence fails loudly rather than passing on nothing

#### Scenario: Whole-project merge
- **WHEN** a whole-project validation runs with the CLI available
- **THEN** the verdict SHALL be `cli.passed() && builtInConfig.passed()`, and the displayed issues SHALL be the union of the CLI's spec and change issues and the built-in's config issues

#### Scenario: Single target
- **WHEN** a single spec or change is validated with the CLI available
- **THEN** the verdict SHALL be the CLI's alone, with no config component

#### Scenario: Configuration error response
- **WHEN** the CLI answers with a configuration error response
- **THEN** that response SHALL be reported as a failure, not replaced by the built-in verdict (see "Configuration error response is a failed run")

#### Scenario: Durable parity across CLI generations
- **WHEN** the plugin's default verdict is compared with the captured CLI generations
- **THEN** it SHALL match the laxest captured generation (the default anchor, currently 1.8.0), and every generation's default valid-set SHALL be a subset of the anchor's
- **AND** under `--strict`, every generation's valid-set SHALL be a subset of the strict anchor's (the 1.6.0 default map, which `--strict` reproduced on every generation through 1.13)
- **AND** a generation that relaxes a verdict beyond the anchor SHALL surface as a parity failure that prompts advancing the anchor

#### Scenario: Release-gated rules sit outside the anchor guard
- **WHEN** the shared verdict-parity corpus is compared with the laxest anchor generation
- **THEN** the built-in validator SHALL follow the anchor release for that comparison, so rules a later release introduced do not apply there, and those rules SHALL instead be held to each release's own captured verdicts (see "The built-in validator follows a CLI release")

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

### Requirement: Spec format validation

The plugin SHALL validate main specs for structural completeness: requirement blocks, RFC 2119 keywords and scenario format. Its default verdict SHALL NOT exceed the CLI's for the same file. A requirement with no `#### Scenario:` block and a missing requirement block SHALL remain ERROR. A requirement name that exactly repeats an earlier one in the same file SHALL be an ERROR. Requirement headers SHALL match case-insensitively on the header token.

#### Scenario: Missing title heading warns, does not fail
- **WHEN** a spec file has no `# Title` heading and the built-in validator is the verdict
- **THEN** the validator SHALL report a WARNING with code `spec-title-required`, and the file's verdict SHALL NOT fail on that account, because the CLI requires no H1

#### Scenario: Otherwise-valid spec without a title passes
- **WHEN** a spec file has no `# Title` heading but has a requirement block with a SHALL/MUST body line and at least one scenario
- **THEN** the built-in validator SHALL report the `spec-title-required` WARNING and still return a passing verdict (no ERROR), matching the CLI which validates the same file clean

#### Scenario: Missing requirement block
- **WHEN** a spec file has no `### Requirement:` section
- **THEN** the validator SHALL report an ERROR with code `spec-requirement-required`

#### Scenario: SHOULD-only requirement is flagged
- **WHEN** a requirement's body contains `SHOULD` or `MAY` but neither `SHALL` nor `MUST` as a whole word
- **THEN** the validator SHALL report the missing-keyword rule (`spec-rfc-keywords`) as a **WARNING** in default mode and the file's verdict SHALL NOT fail on that account, matching the 1.8 CLI which reports such a body-carrying requirement `valid` in default

#### Scenario: Keyword only inside a code fence is not accepted
- **WHEN** a requirement's only `SHALL`/`MUST` occurrence sits inside a fenced code block
- **THEN** the validator SHALL report the missing-keyword rule (`spec-rfc-keywords`) as a **WARNING** in default mode (the fenced keyword does not satisfy the check after fence masking, but the requirement has a body, so it is advisory in default), matching CLI 1.6 fence masking and the 1.8 default demotion

#### Scenario: Keyword only in the requirement header is flagged
- **WHEN** a requirement's only `SHALL`/`MUST` occurrence sits in the `### Requirement:` header line and its body has prose without either keyword
- **THEN** the validator SHALL report a targeted `spec-rfc-keyword-in-header` diagnostic as a **WARNING** in default mode, offering a quick-fix to move the keyword onto a body line, and the file's verdict SHALL NOT fail on that account in default, matching the 1.8 CLI

#### Scenario: Requirement with no body prose is an error
- **WHEN** a main-spec requirement has a `#### Scenario:` block but no body prose at all between its `### Requirement:` header and the first scenario
- **THEN** the validator SHALL report the missing-keyword rule (`spec-rfc-keywords`) as an **ERROR**, failing the file's verdict in both default and strict modes, matching the 1.8 CLI which still errors on a body-less requirement

#### Scenario: Requirement without a scenario is an error
- **WHEN** a main-spec requirement (outside a change delta) has a SHALL/MUST body line but no `#### Scenario:` block
- **THEN** the validator SHALL report an ERROR with code `spec-scenario-required`, and the file's verdict SHALL fail, matching the CLI which reports such a requirement `valid:false`

#### Scenario: Scenario header only inside a code fence is an error
- **WHEN** a requirement's only `#### Scenario:` header sits inside a fenced code block (so the requirement is effectively scenarioless after fence masking)
- **THEN** the validator SHALL report the `spec-scenario-required` ERROR, applying CLI 1.6 fence-aware scenario counting

#### Scenario: Scenario missing WHEN or THEN is informational only
- **WHEN** the built-in validator follows a release below 1.16.0 and a `#### Scenario:` block is missing a `WHEN` clause, a `THEN` clause, or both
- **THEN** the validator SHALL report an INFO with code `spec-scenario-clauses` and the file's verdict SHALL be unaffected, because those releases perform no clause-structure validation

#### Scenario: Verdict parity with the 1.6 CLI on demoted main-spec rules
- **WHEN** a main spec that the captured real 1.6.0 CLI reports `valid` (e.g. one that is untitled, or has a clauseless scenario, but no ERROR-class problem) is validated by the built-in validator in default mode
- **THEN** the built-in validator SHALL also report it passing, so the plugin's fallback verdict matches the CLI's `valid` flag for every such case

#### Scenario: Duplicate requirement name in a main spec is an error
- **WHEN** a main spec declares two `### Requirement:` headers with the same name and the built-in validator is the verdict
- **THEN** the validator SHALL report an ERROR with code `spec-duplicate-requirement`, anchored on the second declaration's line and naming the first declaration's line, and the file's verdict SHALL fail, matching the 1.8 CLI which reports such a spec `valid:false`

#### Scenario: A name repeated three times flags the later two
- **WHEN** a main spec declares the same `### Requirement:` name three times
- **THEN** the validator SHALL report exactly two `spec-duplicate-requirement` ERRORs — one on the second occurrence and one on the third — each referencing the first declaration's line, matching the 1.8 CLI which emits N−1 errors for N occurrences

#### Scenario: Requirement names differing only by case are not duplicates
- **WHEN** a main spec declares two `### Requirement:` headers whose names differ only in letter case (for example `Works` and `works`)
- **THEN** the validator SHALL NOT report a `spec-duplicate-requirement` error, because the 1.8 CLI's duplicate match is case-sensitive and reports the file `valid` on that account

#### Scenario: Duplicate detection does not apply to change delta specs
- **WHEN** a change delta spec repeats a `### Requirement:` name across its `## ADDED`/`## MODIFIED` sections (or within one section)
- **THEN** the built-in validator SHALL NOT emit a `spec-duplicate-requirement` error for the delta spec, because that main-spec rule is scoped to `openspec/specs/**`; the CLI's separate delta-consistency checks are not reimplemented in the fallback, keeping the fallback no more restrictive than the CLI on delta specs

#### Scenario: Title and clause severities
- **WHEN** a main spec has no `# Title` heading
- **THEN** that SHALL be a WARNING (`spec-title-required`)
- **WHEN** a scenario lacks a `WHEN` or `THEN` clause and the release followed is below 1.16.0
- **THEN** that SHALL be an INFO (`spec-scenario-clauses`); from 1.16.0 the step check applies instead

#### Scenario: RFC keyword severity follows the body
- **WHEN** a requirement body has prose but no whole-word `SHALL` or `MUST`
- **THEN** the issue SHALL be a WARNING (`spec-rfc-keywords`, or `spec-rfc-keyword-in-header` when the keyword sits only in the header), re-promoted under a strict run
- **WHEN** a requirement has no body prose at all
- **THEN** it SHALL remain an ERROR (`spec-rfc-keywords`)

#### Scenario: Fenced code is masked
- **WHEN** keyword or scenario presence is evaluated
- **THEN** fenced code blocks SHALL be masked, so a keyword appearing only in a fence does not satisfy the check

#### Scenario: Header-only keyword quick-fix
- **WHEN** the only keyword sits in the requirement header
- **THEN** a targeted diagnostic SHALL direct the author to move it onto a body line, with a quick-fix offered

#### Scenario: Duplicate requirement names
- **WHEN** a name repeats N times in one file
- **THEN** the later N-1 occurrences SHALL each be flagged, referencing the line of the first declaration and anchored on the occurrence's line
- **AND** this rule SHALL NOT apply to change delta specs, whose names legitimately recur across sections

### Requirement: Per-run strict validation

Strict validation SHALL be a per-invocation choice, mirroring `validate --strict`, with no persisted strict preference. A separate `OpenSpec.ValidateStrict` action SHALL select it, and the default Validate SHALL stay non-strict. A strict run SHALL be threaded as a per-invocation boolean, never stored on a shared service. A strict run SHALL never be silent.

#### Scenario: Strict is a per-run action, not a persistent setting
- **WHEN** the user wants strict validation
- **THEN** they SHALL invoke the `OpenSpec.ValidateStrict` action (toolbar dropdown, menu, or Find Action); there SHALL be no persistent "strict validation" setting anywhere

#### Scenario: Default Validate is non-strict
- **WHEN** the user invokes the default `OpenSpec.Validate`
- **THEN** the run SHALL use the CLI/plugin default verdict (warnings do not fail), with no `--strict` passed to the CLI

#### Scenario: Strict passes --strict to the CLI when present
- **WHEN** a strict run executes with the CLI available
- **THEN** the CLI invocation SHALL include `--strict`, the console SHALL echo `openspec validate --all --strict`, and the verdict SHALL come from each item's `valid` field

#### Scenario: CLI-absent strict flips the verdict on warnings
- **WHEN** a strict run executes with the CLI absent and the built-in fallback produces a result whose only issues are WARNINGs
- **THEN** the verdict SHALL flip to FAILED only if at least one WARNING is in the CLI-mirroring strict-warning set for the release followed (a warning that release also emits and fails on under `--strict`) — the missing-`SHALL`/`MUST` warning (`spec-rfc-keywords`/`spec-rfc-keyword-in-header`) on every release, the too-long warning (`spec-requirement-too-long`) from 1.14.1, the scenario step warning (`spec-scenario-steps`) from 1.16.0, and the MODIFIED growth warning (`delta-modified-too-long`) from 2.1.1; a fallback whose WARNINGs are each either a plugin-invented lint the CLI never emits (`spec-title-required`, `change-artifact-missing`, `change-schema-incompatible`, `delta-removed-fields`) or a condition the CLI reports as an ERROR rather than a warning (`delta-spec-sections`) SHALL PASS, because the plugin MUST NOT be more restrictive than the CLI
- **AND** when a flip does occur, the warning issues SHALL remain labeled WARNING (not re-severity-ed), and the result SHALL disclose that strict counted the warnings as failures

#### Scenario: Missing-keyword warning flips a strict fallback verdict
- **WHEN** a strict run executes with the CLI absent and the built-in fallback's only issue on an otherwise-valid main spec is a body-carrying requirement lacking `SHALL`/`MUST` (a `spec-rfc-keywords` WARNING)
- **THEN** the default-mode verdict SHALL pass but the strict-mode verdict SHALL FAIL, because the missing-keyword warning is in the CLI-mirroring strict-warning set, matching the 1.8 CLI which reports that spec `valid` in default and `valid:false` under `--strict`

#### Scenario: CLI-absent strict does not flip on a plugin-invented lint warning
- **WHEN** a strict run executes with the CLI absent and the built-in fallback's only issue on an otherwise-valid item is a plugin-invented lint WARNING (e.g. `change-artifact-missing` on a change with no `tasks.md`, or `spec-title-required` on a title-less spec) that the real CLI reports strict-valid
- **THEN** the strict fallback verdict SHALL PASS for that item, matching the CLI's strict verdict

#### Scenario: Strict discloses itself in the summary
- **WHEN** a strict run completes
- **THEN** the summary notification title SHALL read `Validate (strict)`; a warnings-only failure SHALL append `— strict: warnings count as failures` after the `failed (…)` summary, preserving the `failed (` token

#### Scenario: One-time migration notice for a prior strict-on user
- **WHEN** the plugin upgrades and detects that the removed persistent `strictValidation` setting had been enabled
- **THEN** it SHALL show a single one-time notification directing the user to the per-run `Validate (Strict)` action, then never show it again; a user on the default (off) SHALL see no notice

#### Scenario: Built-in fallback under strict
- **WHEN** the CLI is absent and a strict run is requested
- **THEN** the fallback SHALL fail on any ERROR, and on a WARNING only when it is in the CLI-mirroring strict set for the release followed: the missing-`SHALL`/`MUST` warnings (`spec-rfc-keywords`, `spec-rfc-keyword-in-header`), `spec-requirement-too-long` from 1.14.1, `spec-scenario-steps` from 1.16.0, and `delta-modified-too-long` from 2.1.1
- **AND** every other built-in non-config WARNING SHALL NOT fail the strict verdict, and config guidance SHALL stay non-failing

#### Scenario: Strict run output
- **WHEN** a strict run completes
- **THEN** the summary notification SHALL be titled `Validate (strict)`, a warnings-only failure SHALL append `— strict: warnings count as failures`, and the console SHALL echo the `--strict` command
- **AND** the literal `passed (` and `failed (` summary tokens SHALL be preserved

### Requirement: Change validation

The plugin SHALL validate each active change's `.openspec.yaml` for schema compatibility. A schema is recognized when it appears in the union of the built-in set and the CLI-runtime set from `SchemaService.listSchemas()`. Two plugin-invented lints SHALL always be non-failing WARNINGs: `change-artifact-missing` and `change-proposal-required`. Neither SHALL be escalated to ERROR, nor fail a strict run.

#### Scenario: Proposal required
- **WHEN** a change has no `proposal.md`
- **THEN** the validator SHALL report a non-failing WARNING with rule `change-proposal-required` — never an ERROR and never flipping a strict verdict, because the real CLI validates a proposal-less change that has a valid delta as valid (it resolves changes by directory existence, not by requiring `proposal.md`), so failing on it would make the plugin more restrictive than the CLI it wraps

#### Scenario: Required artifacts for version
- **WHEN** the declared version requires specific artifacts and a change is missing one
- **THEN** the validator SHALL report a WARNING with rule `change-artifact-missing` — always a non-failing WARNING, never escalated to ERROR by a persistent setting and never flipping a strict verdict, because the CLI never emits it

#### Scenario: Change schema incompatible with project version
- **WHEN** a change's `.openspec.yaml` declares a schema that is neither in the built-in fallback set nor in `SchemaService.listSchemas()`
- **THEN** the validator SHALL report a WARNING with rule `change-schema-incompatible`. The warning text SHALL list the known-set and indicate CLI status so the user understands why a custom-forked schema might not be visible.

#### Scenario: Custom-forked schema accepted for change when CLI lists it
- **WHEN** the user has forked a custom schema via `openspec schema fork` AND a change's `.openspec.yaml` declares that custom schema
- **THEN** the validator SHALL NOT report `change-schema-incompatible`

#### Scenario: Why the lints are non-failing
- **WHEN** the lints are considered
- **THEN** they SHALL stay non-failing, because the CLI never emits them: it does not check artifact-file presence, and it resolves changes by directory, not by a required `proposal.md` (upstream #1182)

### Requirement: workspace-planning schema acceptance

The plugin SHALL accept `workspace-planning` as a valid workflow schema for projects on schema-version baseline V1_2 or later, alongside the original `spec-driven` schema. Projects on V1_0 or V1_1 SHALL continue to accept only `spec-driven`, because `workspace-planning` was introduced upstream in OpenSpec CLI 1.4.x.

#### Scenario: workspace-planning accepted under V1_2
- **WHEN** a project declares `version: 1.2.x` (or any version that resolves to `VersionSupport.V1_2`) and a change's `.openspec.yaml` declares `schema: workspace-planning`
- **THEN** the validator SHALL NOT report `change-schema-incompatible`

#### Scenario: spec-driven still accepted under V1_2
- **WHEN** a project declares `version: 1.2.x` and a change's `.openspec.yaml` declares `schema: spec-driven`
- **THEN** the validator SHALL NOT report `change-schema-incompatible`

#### Scenario: workspace-planning rejected under V1_0
- **WHEN** a project declares `version: 1.0.x` (resolving to `VersionSupport.V1_0`) and a change's `.openspec.yaml` declares `schema: workspace-planning`
- **THEN** the validator SHALL report a WARNING with rule `change-schema-incompatible`

#### Scenario: workspace-planning rejected under V1_1
- **WHEN** a project declares `version: 1.1.x` (resolving to `VersionSupport.V1_1`) and a change's `.openspec.yaml` declares `schema: workspace-planning`
- **THEN** the validator SHALL report a WARNING with rule `change-schema-incompatible`

### Requirement: Delta spec validation

The plugin SHALL validate delta spec files: section headings, removal metadata, scenario coverage and rename FROM/TO structure. It SHALL discover delta specs recursively under `specs/`, matching the CLI, and report a regular `spec.md` directly at the `specs/` root as a misplaced-delta ERROR. A change whose schema requires specs and has no delta SHALL get a no-deltas ERROR, suppressed for `skip_specs: true` from CLI 1.7.0. INFO issues SHALL never affect the verdict.

#### Scenario: Missing delta sections
- **WHEN** a delta spec file under a change's `specs/` directory has no ADDED, MODIFIED, REMOVED, or RENAMED sections
- **THEN** the validator SHALL report a WARNING with code `delta-spec-sections`

#### Scenario: Removed requirement missing metadata
- **WHEN** a REMOVED requirement block is missing a **Reason** field or a **Migration** field (recognizing both the `**Reason:**` colon-inside and `**Reason**:` colon-outside bold forms)
- **THEN** the validator SHALL report a WARNING with code `delta-removed-fields`
- **AND** the validator SHALL NOT report this as an ERROR, because Reason/Migration are an OpenSpec authoring convention only — the upstream `@fission-ai/openspec` client validates REMOVED blocks by name and does not require these fields, so the plugin must not be stricter than the client it wraps

#### Scenario: Added requirement missing scenario
- **WHEN** an ADDED requirement block has no `#### Scenario:` section
- **THEN** the validator SHALL report an ERROR with code `delta-requirement-scenario`

#### Scenario: Modified requirement missing scenario
- **WHEN** a MODIFIED requirement block has no `#### Scenario:` section with updated content
- **THEN** the validator SHALL report an ERROR with code `delta-requirement-scenario`

#### Scenario: Non-canonical header in a delta section gets an INFO hint
- **WHEN** an ADDED or MODIFIED section contains a level-3 header that is not a named `### Requirement:` header (e.g. `### Implementation notes`, or a nameless `### Requirement:`)
- **THEN** the validator SHALL report an INFO-severity issue with code `delta-skipped-header` anchored to that header's line, and the file's verdict SHALL be unaffected by it

#### Scenario: Renamed section missing FROM/TO
- **WHEN** a `## RENAMED Requirements` section has a `FROM:` line carrying the requirement header with no `TO:` line after it, or a `TO:` line with no `FROM:` before it, as OpenSpec's reader pairs them
- **THEN** the validator SHALL report an ERROR with code `delta-renamed-fields` and OpenSpec's message (`RENAMED FROM: "<name>" has no matching TO: line. Write each rename as a FROM: line followed immediately by its TO: line.`)

#### Scenario: An empty RENAMED section is not an error
- **WHEN** a `## RENAMED Requirements` section contains no `FROM:` or `TO:` line at all (it is empty, or holds only HTML-comment guidance such as a freshly scaffolded delta), and the built-in validator or the delta IDE inspection evaluates it
- **THEN** neither SHALL report `delta-renamed-fields` for that section, matching the OpenSpec client, which reports a change `valid:true` when its delta has an empty RENAMED section beside a parsed ADDED requirement — so the fallback is never more restrictive than the client

#### Scenario: Renamed section with valid FROM/TO
- **WHEN** a `## RENAMED Requirements` section contains one or more `FROM:`/`TO:` pairs carrying the requirement header (non-bullet form, or bulleted with `-`, and from CLI 1.13.0 also `*` or `+`)
- **THEN** the validator SHALL NOT report `delta-renamed-fields` or `delta-spec-sections` for that file

#### Scenario: Star- or plus-bulleted RENAMED pair is accepted, matching CLI 1.13
- **WHEN** a `## RENAMED Requirements` section's only pair is written with `*` or `+` bullets (e.g. ``* FROM: `### Requirement: Old` `` followed by ``* TO: `### Requirement: New` ``), the followed release is 1.13.0 or later, and the built-in validator or the delta IDE inspection evaluates it
- **THEN** neither SHALL report `delta-renamed-fields`, matching CLI 1.13.0+, which parses every CommonMark bullet marker and reports such a change `valid:true` — so the fallback is never more restrictive than the client

#### Scenario: Verdict parity with the 1.6 CLI
- **WHEN** the verdict-parity corpus (specs and delta files exercising the keyword, fence, scenario, and skipped-header rule classes) is validated by the plugin and by the captured real 1.6.0 CLI output
- **THEN** the plugin's per-case valid/invalid verdict SHALL match the CLI's `valid` flag for every case

#### Scenario: Delta spec at the specs root is a misplaced-delta error
- **WHEN** a change has a regular file named exactly `spec.md` directly at its `specs/` root (no capability directory), and the built-in validator is the verdict
- **THEN** the validator SHALL report an ERROR with code `delta-spec-misplaced`, matching the CLI which reports such a change `valid:false` because a root-level delta is dropped on apply/archive, and the file's verdict SHALL fail

#### Scenario: Delta nested under a capability path is discovered and validated
- **WHEN** a change's delta lives at `specs/<capability-path>/spec.md`, including a multi-segment path such as `specs/<area>/<capability>/spec.md`
- **THEN** the validator SHALL discover it as a delta and apply the delta structural rules to it (it SHALL NOT be reported as misplaced), matching the CLI which accepts a `spec.md` at any depth of at least one directory below `specs/`

#### Scenario: Change requiring specs with no deltas is an error
- **WHEN** a change whose schema requires specs has no parsed delta entries across its delta `spec.md` files (an empty or missing `specs/` directory, only non-`spec.md` files, or delta files whose sections hold no entries) and does not declare `skip_specs`
- **THEN** the validator SHALL report an ERROR with code `delta-none-found`, matching the CLI which reports such a change `valid:false`

#### Scenario: A skip_specs change with no deltas is not an error
- **WHEN** a change declares `skip_specs: true` in its `.openspec.yaml`, has no delta `spec.md`, and the followed release is 1.7.0 or later
- **THEN** the validator SHALL NOT report a `delta-none-found` error, matching the CLI which treats a `skip_specs` change with no deltas as valid

#### Scenario: A misplaced delta does not also trigger the no-deltas error
- **WHEN** a change's only delta is a misplaced `spec.md` at the `specs/` root
- **THEN** the validator SHALL report the `delta-spec-misplaced` ERROR only, and SHALL NOT additionally report `delta-none-found`, matching the CLI which reports the misplaced issue alone

#### Scenario: A delta file with sections but no entries is an error
- **WHEN** a delta `spec.md` has one or more delta sections but OpenSpec's reader parses no entry from any of them (for example a RENAMED section holding only bare `FROM: Old` / `TO: New` lines)
- **THEN** the validator SHALL report an ERROR with code `delta-no-entries` and OpenSpec's message (`Delta sections <sections> were found, but no requirement entries parsed. Ensure each section includes at least one "### Requirement:" block (REMOVED may use bullet list syntax).`), matching every supported CLI from 1.3.0

#### Scenario: Bare rename lines beside other entries are ignored, not errors
- **WHEN** a delta `spec.md` holds a parsed entry (such as an ADDED requirement) and a RENAMED section with only bare `FROM: Old` / `TO: New` lines
- **THEN** the validator and the delta IDE inspection SHALL report no error for the bare lines, matching every supported CLI, which ignores them and reports the change valid

#### Scenario: Entries recognized as the reader does
- **WHEN** delta entries are read
- **THEN** they SHALL be recognized through the shared merge parser: `### Requirement:` blocks, REMOVED bullets and `FROM:`/`TO:` lines carrying the header
- **AND** a bare `FROM: Old` line SHALL NOT be an entry

#### Scenario: Non-canonical level-3 headers
- **WHEN** an ADDED or MODIFIED section has a level-3 header the parser skips
- **THEN** an INFO issue anchored to its line SHALL hint that a nameless requirement header needs a name, or that other level-3 headers are ignored unless written as `### Requirement: <name>`

#### Scenario: Misplaced root spec file
- **WHEN** a `spec.md` sits directly at the `specs/` root
- **THEN** a misplaced-delta ERROR (`delta-spec-misplaced`) SHALL be raised, and it counts as a delta found, so a change whose only delta is misplaced yields that ERROR alone
- **AND** a `spec.md` at any depth of one directory or more SHALL be validated as a delta

### Requirement: Delta spec IDE inspection

The plugin SHALL provide a real-time IDE inspection for delta spec files, highlighting structural problems as the user edits. For MODIFIED requirements missing scenarios, the inspection SHALL offer a quick-fix that copies the full requirement block from the corresponding main spec. The inspection SHALL guard against zero-length PSI elements by walking up the PSI tree before creating problem descriptors.

#### Scenario: Inspection scope
- **WHEN** a file is located under `openspec/changes/<change>/specs/` and is named `spec.md`
- **THEN** the plugin SHALL apply delta spec inspections to that file

#### Scenario: Inspection highlights problems inline
- **WHEN** a delta spec file has an ADDED requirement missing a scenario
- **THEN** the IDE SHALL display an inline error highlight at the relevant location
- **WHEN** a delta spec file has a REMOVED requirement missing **Reason**/**Migration** metadata
- **THEN** the IDE SHALL display an inline warning highlight (advisory, not an error — see the `delta-removed-fields` rule above)

#### Scenario: Quick-fix for MODIFIED requirement missing scenarios
- **WHEN** a MODIFIED requirement has no `#### Scenario:` section and the requirement exists in the main spec
- **THEN** the inspection SHALL offer a quick-fix that replaces the requirement block with the full content from `openspec/specs/<capability>/spec.md`

#### Scenario: Quick-fix unavailable when main spec missing
- **WHEN** a MODIFIED requirement has no scenarios but no matching requirement exists in the main spec
- **THEN** the inspection SHALL report the error without offering a quick-fix

#### Scenario: Empty PSI element at inspection offset
- **WHEN** `findElementAt()` returns a zero-length PSI element for a problem location
- **THEN** the inspection SHALL walk up via `getParent()` to find a non-empty ancestor element and use it for the problem descriptor

#### Scenario: No non-empty PSI element available
- **WHEN** no non-empty PSI element can be found at or above the target offset
- **THEN** the inspection SHALL skip registering that problem descriptor rather than crashing

### Requirement: Scaffolding content detection

The plugin SHALL distinguish between scaffolding placeholder content and real authored content as a hint only. It SHALL NOT change an artifact's status: the status is the one `openspec status` reports, where an artifact is done when its file exists.

#### Scenario: Placeholder detection
- **WHEN** an artifact file contains only template placeholders or boilerplate headings with no substantive content
- **THEN** the plugin SHALL keep the status `openspec status` reports (DONE) and mark the artifact as looking like an unfilled template, without disabling any action

### Requirement: Artifact file watching

The plugin SHALL auto-detect artifact file changes via VFS listeners and refresh pipeline status after clipboard or editor delivery.

#### Scenario: File save triggers refresh
- **WHEN** a user saves an artifact file after pasting AI-generated content
- **THEN** the plugin SHALL detect the VFS change and update the artifact's pipeline status

### Requirement: Validate from the Project View context menu

The plugin SHALL offer Validate in the Project View context menu, visible only under an `openspec/` directory. It SHALL validate the spec or active change that owns the selection, and the whole project otherwise. It SHALL reuse the shared pipeline scoped to that target, SHALL NOT fabricate a per-file verdict, and SHALL check visibility by path only, with no blocking I/O or CLI call.

#### Scenario: Menu item hidden outside openspec
- **WHEN** the user right-clicks a file that is not under an `openspec/` directory
- **THEN** the Validate OpenSpec menu item SHALL NOT be shown

#### Scenario: Validating a spec from the tree
- **WHEN** the user right-clicks a file under `openspec/specs/<capability>/` and invokes Validate
- **THEN** the plugin SHALL validate that spec (not the whole project) and report the result to the console

#### Scenario: Validating a change from the tree
- **WHEN** the user right-clicks a file under an active change's `openspec/changes/<name>/` and invokes Validate
- **THEN** the plugin SHALL validate that change and report the result

#### Scenario: Non-item selection falls back to whole-project
- **WHEN** the user invokes Validate on a selection under `openspec/changes/archive/`, at the `openspec/` root, or on `config.yaml`
- **THEN** the plugin SHALL validate the whole project rather than fabricating a single-item verdict for a non-validatable target

#### Scenario: Target mapping
- **WHEN** the selection is under `openspec/specs/<capability>/`
- **THEN** that spec SHALL be validated
- **WHEN** it is under `openspec/changes/<name>/` for an active change
- **THEN** that change SHALL be validated
- **WHEN** it is under `openspec/changes/archive/`, at the `openspec/` root, or on a file such as `config.yaml`
- **THEN** the whole project SHALL be validated

### Requirement: Validation result presentation

The plugin SHALL present validation results in the OpenSpec console as a structured report grouped by file. Files with an ERROR SHALL sort before warning-only files, then info-only files, and issues within a group SHALL sort by line. Each reported location SHALL be a link that opens the file at that line. The presentation SHALL NOT add a per-file verdict or any new severity, and the balloon SHALL remain a summary that does not list issues.

#### Scenario: Header states verdict, target, and counts
- **WHEN** a validation run completes for a target (whole project, a change, or a spec)
- **THEN** the console SHALL show a verdict line naming the target (e.g. `Validation FAILED — Change <name>` or `Validation PASSED — <target>`) followed by a count line summarizing the number of errors, warnings, and infos

#### Scenario: Issues grouped by file, errors-first
- **WHEN** a failing result contains issues across multiple files
- **THEN** the console SHALL present each file as a group header with its issues beneath, ordering files that contain an ERROR before warning-only files and info-only files, and ordering issues within a file by line ascending

#### Scenario: Resolvable location is a clickable hyperlink
- **WHEN** an issue carries a file path that resolves to a file on disk and a 1-based line
- **THEN** the console SHALL render that issue's location as a hyperlink that, when clicked, opens the file with the caret at the reported line (mapping the 1-based line to the editor's 0-based position)

#### Scenario: Unresolvable location degrades to plain text
- **WHEN** an issue carries a path that does not resolve to a file on disk (e.g. a CLI-reported `type/id` pseudo-path) or has no usable line
- **THEN** the console SHALL render that issue as plain, still-severity-colored text with no hyperlink, rather than a dead link or an error

#### Scenario: Severity determines color
- **WHEN** issues of differing severity are rendered
- **THEN** ERROR, WARNING, and INFO SHALL each render in a distinct, theme-driven console content type so severity is distinguishable, and no new severity beyond ERROR/WARNING/INFO SHALL be introduced

#### Scenario: Clean pass shows a concise confirmation
- **WHEN** a validation run passes with zero issues
- **THEN** the console SHALL show a concise pass confirmation naming the target and a "no issues" line, rather than an empty or ambiguous block

#### Scenario: Passing-with-warnings still lists the warnings
- **WHEN** a run passes (no errors) but reports one or more warnings or infos
- **THEN** the console SHALL show the pass verdict and count line and still list the warning/info issues grouped by file

#### Scenario: Presentation invents no per-file verdict
- **WHEN** results are grouped under file headers
- **THEN** the file headers SHALL serve only as grouping keys and SHALL NOT display a per-file valid/invalid badge, because the model carries a single result-level verdict and no per-file verdict

#### Scenario: Themed severity rendering
- **WHEN** issues are rendered
- **THEN** each severity SHALL use a distinct, theme-driven console content type, and rendering SHALL run on the UI thread

#### Scenario: Single shared path
- **WHEN** any caller shows validation results (the toolbar Validate, the Project View Validate or a future caller)
- **THEN** it SHALL use the same result-rendering path

### Requirement: Item-less CLI error response is a failed run

When a `validate --json` run returns no `items` array but reports error-severity entries in a top-level `status` array, the plugin SHALL treat the run as failed and fall back to the built-in verdict, never a pass with zero items. A response with an `items` array SHALL keep taking its verdict from each item's `valid` field.

#### Scenario: invalid_item error response does not report PASS
- **WHEN** the CLI's `validate --json` output is the captured 1.13.2 `invalid_item` error response (no `items`, a `status` entry with `"severity":"error"`)
- **THEN** the plugin SHALL NOT report the run as passed, and SHALL use the built-in validator's result as the verdict

#### Scenario: A normal items response is unaffected
- **WHEN** the CLI's `validate --json` output carries an `items` array
- **THEN** the plugin SHALL derive pass/fail from each item's `valid` field exactly as before, regardless of any top-level `status` entries

### Requirement: Unreadable CLI validate output is a failed run

When `validate --json` output cannot be read as a verdict, the plugin SHALL treat the CLI run as failed and use the built-in validator's result as the verdict, as it does when the CLI cannot run. Unreadable output includes malformed or truncated JSON, and a JSON object with neither an `items` array nor an error `status` entry. Such output SHALL NOT be reported as a pass with zero issues.

#### Scenario: Truncated JSON does not pass
- **WHEN** the CLI's `validate --json` stdout begins with `{` but is not complete JSON
- **THEN** the plugin SHALL NOT report the run as passed, and SHALL use the built-in validator's result as the verdict

#### Scenario: A JSON object without a verdict does not pass
- **WHEN** the CLI's `validate --json` stdout is a JSON object with no `items` array and no error `status` entry
- **THEN** the plugin SHALL use the built-in validator's result as the verdict

#### Scenario: Captured no-root response falls back
- **WHEN** the CLI's `validate --all --json` output is the captured 1.14.3 `no_openspec_root` response
- **THEN** the plugin SHALL use the built-in validator's result as the verdict

#### Scenario: A real report with failing items is unaffected
- **WHEN** the CLI exits 1 with an `items` array whose failing items carry ERROR issues
- **THEN** the plugin SHALL take the verdict and issues from the items exactly as before

### Requirement: Configuration error response is a failed run

When the CLI is available and `validate --json` answers with a configuration error (CLI 1.16+: an item-less response whose status code is `unparseable_config` or `unreadable_config`), the plugin SHALL report the run as failed, with one ERROR at `config.yaml` whose text is the CLI's `message` and `fix`. It SHALL NOT merge in the built-in result. Other item-less error responses SHALL keep falling back.

#### Scenario: Unparseable config fails Validate with the CLI's fix
- **WHEN** the CLI's `validate --all --json` output is the captured 1.16.0 `unparseable_config` response
- **THEN** the plugin SHALL report the whole-project run as failed with one ERROR at `config.yaml` whose text contains the captured `message` and `fix`, and SHALL NOT use the built-in validator's verdict

#### Scenario: Unreadable config fails Validate with the CLI's fix
- **WHEN** the CLI's `validate --all --json` output is the captured 1.16.0 `unreadable_config` response
- **THEN** the plugin SHALL report the run as failed with one ERROR at `config.yaml` whose text contains the captured `message` and `fix`

#### Scenario: A single-item or strict run fails the same way
- **WHEN** a single change or spec is validated, or the run is `--strict`, and the CLI answers with a configuration error response (1.16 checks `config.yaml` before every target and in both modes)
- **THEN** the plugin SHALL report that run as failed with the same single ERROR, not with the built-in verdict for the item, and SHALL merge no built-in spec, change or config issues, because the CLI validated nothing else

#### Scenario: Other error responses still fall back
- **WHEN** the CLI answers with any other item-less error response, such as the captured `invalid_item` or `no_openspec_root` response
- **THEN** the plugin SHALL use the built-in validator's result as the verdict, as before

### Requirement: The built-in validator follows a CLI release

The built-in validator SHALL apply each rule a CLI release introduced only when it follows that release or a later one. It SHALL follow the detected CLI's version, the plugin's target release when no CLI is detected, and no release-gated rule when the detected version can't be read. Its verdicts SHALL match each captured release's on the release-parity corpus, except where it is knowingly laxer.

#### Scenario: A detected CLI decides the rules
- **WHEN** CLI 1.15.0 is detected and its validate run fails, so the built-in validator answers
- **THEN** the validator SHALL apply 1.15.0's rules, without the 1.16 step check or the 2.1.1 growth check

#### Scenario: No CLI follows the target release
- **WHEN** no CLI is detected
- **THEN** the validator SHALL follow the plugin's target release

#### Scenario: An unreadable version applies no gated rule
- **WHEN** a CLI is detected but its version can't be read as a release number
- **THEN** the validator SHALL apply none of the release-gated rules

#### Scenario: Verdicts match each captured release
- **WHEN** the built-in validator, following a captured release, validates the release-parity corpus in default and in strict mode
- **THEN** its verdict for every item SHALL equal that release's `valid` flag, except the documented items where the release fails a warning the plugin leaves to the CLI, on which the plugin SHALL pass

### Requirement: Long requirements are flagged from CLI 1.14.1

From release 1.14.1, a main-spec requirement or an ADDED delta requirement whose requirement text is over 500 characters SHALL be a WARNING with code `spec-requirement-too-long`, which fails a strict run. The text SHALL be measured as the CLI measures it: body lines up to the first heading, without blank, fenced or metadata-only lines, trimmed and joined by newlines.

#### Scenario: A long main-spec requirement
- **WHEN** a main-spec requirement's text is 501 characters and the release followed is 1.14.1 or later
- **THEN** the validator SHALL report a `spec-requirement-too-long` WARNING, the default verdict SHALL pass, and a strict run SHALL fail

#### Scenario: Exactly at the limit
- **WHEN** the text is exactly 500 characters
- **THEN** the validator SHALL NOT report it

#### Scenario: A long ADDED requirement
- **WHEN** an ADDED delta requirement's text is over 500 characters
- **THEN** the validator SHALL report a `spec-requirement-too-long` WARNING for that delta

#### Scenario: An older release
- **WHEN** the release followed is below 1.14.1
- **THEN** the validator SHALL NOT report the too-long warning

### Requirement: Scenarios need a trigger and an outcome from CLI 1.16

From release 1.16.0, a `Scenario:`-labeled level-4 block (label in any case) with a body but no trigger (WHEN or GIVEN) or no outcome (THEN) SHALL be a WARNING `spec-scenario-steps`, in main specs and ADDED and MODIFIED deltas. A keyword SHALL count when bolded in any case or as a bare uppercase word on a body line. The header and fenced lines SHALL NOT count; `AND` adds nothing by itself.

#### Scenario: Missing trigger in a main spec
- **WHEN** a main-spec scenario has `- **THEN** y` but no WHEN or GIVEN step, and the release followed is 1.16.0 or later
- **THEN** the validator SHALL report a `spec-scenario-steps` WARNING, the default verdict SHALL pass, and a strict run SHALL fail

#### Scenario: Missing outcome in an ADDED delta
- **WHEN** an ADDED delta requirement's scenario has `- **GIVEN** x` but no THEN step
- **THEN** the validator SHALL report a `spec-scenario-steps` WARNING for that delta

#### Scenario: How a step is written
- **WHEN** a scenario's lines read `- **Given:** x`, `- __when__ y`, `- THEN z`, `- **AND** WHEN a` or `<!-- THEN -->`
- **THEN** each SHALL supply its keyword, while a lowercase bare `when`, an `AND` line with no keyword, a keyword in the scenario header and a keyword inside a fenced block SHALL NOT

#### Scenario: A scenario header with no body
- **WHEN** a scenario header has no body under it
- **THEN** the step check SHALL NOT report it, because that header already fails on its own

#### Scenario: Removed and renamed requirements
- **WHEN** a delta has REMOVED or RENAMED requirements
- **THEN** the step check SHALL NOT apply to them

### Requirement: A MODIFIED requirement that grows too long is flagged from CLI 2.1.1

From release 2.1.1, a MODIFIED requirement whose text is over 500 characters and longer than the main spec's current text SHALL be a WARNING `delta-modified-too-long`, failing a strict run. The current text SHALL be that of the main-spec requirement of that name, or of the one it was renamed from, following rename chains. With no such requirement, or no main spec, there SHALL be no check.

#### Scenario: A short requirement grows past the limit
- **WHEN** a MODIFIED delta replaces a short main-spec requirement with text over 500 characters, and the release followed is 2.1.1
- **THEN** the validator SHALL report a `delta-modified-too-long` WARNING, the default verdict SHALL pass, and a strict run SHALL fail

#### Scenario: An older release
- **WHEN** the same delta is validated following 2.1.0 or earlier
- **THEN** the validator SHALL NOT report the growth warning

#### Scenario: Already long in the main spec
- **WHEN** the main spec's requirement text is already at least as long as the MODIFIED text
- **THEN** the validator SHALL NOT report the growth warning

#### Scenario: A renamed requirement
- **WHEN** a delta renames a short main-spec requirement and MODIFIES it under the new name with text over 500 characters
- **THEN** the validator SHALL compare against the renamed-from requirement and report the growth warning

### Requirement: Delta front matter is left with the change from CLI 2.1.1

From release 2.1.1, a front-matter block at the start of a delta spec SHALL be ignored by the built-in validator. It is front matter only when line 1 is exactly `---`, its first non-comment line looks like a key, and it closes with `---` before any `##` heading or requirement header. The plugin's own merge SHALL never carry front matter into a main spec, from a delta or the main spec.

#### Scenario: A delta that starts with front matter
- **WHEN** a delta spec starts with `---`, `owner: team-a`, `---`, followed by valid delta sections, and the release followed is 2.1.1
- **THEN** the built-in validator SHALL report no issue for the front matter, and the change SHALL validate as it would without it

#### Scenario: Not front matter
- **WHEN** a delta spec starts with ` ---` (indented), or with `---` followed by prose with no key, by a `##` heading before the next `---`, or by no closing `---`
- **THEN** the block SHALL NOT be treated as front matter

#### Scenario: A byte-order mark or CRLF line endings
- **WHEN** the delta starts with a byte-order mark or uses CRLF line endings
- **THEN** the block SHALL be recognized as it would be without them

#### Scenario: Merging a delta with front matter
- **WHEN** the plugin's own merge applies a delta that starts with front matter, or writes to a main spec that starts with it
- **THEN** the merged main spec SHALL NOT receive the delta's front-matter lines, and the main spec's own Purpose SHALL be read past its front matter

### Requirement: Requirements outside delta sections follow the CLI release

From CLI 1.13.1 the plugin SHALL report a `### Requirement:` block outside every delta section, with OpenSpec's message, including one above the first `## ` section. It SHALL be a WARNING, and from 1.16.1 an ERROR under an unrecognized `## ... Requirement(s)` header (`/\brequirements?$/i`). Before 1.13.1 it SHALL NOT be reported. The release is the one the plugin follows.

#### Scenario: Not reported before 1.13.1
- **WHEN** the followed release is 1.13.0 and a delta has a requirement under `## Deprecated Requirements`
- **THEN** the validator SHALL report nothing for it

#### Scenario: A warning on 1.13.1 to 1.16.0
- **WHEN** the followed release is 1.16.0 and the same requirement is validated
- **THEN** the validator SHALL report a WARNING with OpenSpec's message

#### Scenario: An error under a Requirements-like header from 1.16.1
- **WHEN** the followed release is 1.16.1 or later and the section is `## Deprecated Requirement` or `## Deprecated Requirements`
- **THEN** the validator SHALL report an ERROR; under a section such as `## Nonrequirements` or `## Notes` it SHALL stay a WARNING

#### Scenario: Above the first section
- **WHEN** the followed release is 1.13.1 or later and a requirement appears before any `## ` section
- **THEN** the validator SHALL report it as being above the first `## ` section

### Requirement: Rename bullets and skip_specs follow the CLI release

Before CLI 1.13.0 a `*`/`+` bulleted rename or removal line SHALL NOT be read, and before 1.13.1 an unpaired rename SHALL NOT be reported. From 1.7.0 `skip_specs: true` SHALL suppress the no-deltas ERROR, SHALL be an ERROR beside any file under `specs/`, and set in invalid metadata SHALL be an ERROR and not honored. Before 1.7.0 it SHALL mean nothing.

#### Scenario: A star-bulleted rename before 1.13.0
- **WHEN** the followed release is 1.12.0 and a delta's only entries are a `*`-bulleted `FROM:`/`TO:` pair
- **THEN** the validator SHALL give the verdict 1.12.0 gives

#### Scenario: An unpaired rename before 1.13.1
- **WHEN** the followed release is 1.13.0 and a delta has a lone `FROM:` beside an ADDED requirement
- **THEN** the validator SHALL report no unpaired-rename ERROR

#### Scenario: skip_specs beside a delta
- **WHEN** the followed release is 1.7.0 or later and a change declaring `skip_specs: true` has a delta file
- **THEN** the validator SHALL report OpenSpec's conflict ERROR

#### Scenario: skip_specs before 1.7.0
- **WHEN** the followed release is 1.6.0 and a change declaring `skip_specs: true` has no delta
- **THEN** the validator SHALL report the no-deltas ERROR, as 1.6.0 does

### Requirement: Main spec Purpose checks follow the CLI release

A main spec with no Purpose, or an empty one, SHALL get OpenSpec's one ERROR. A Purpose under 50 characters SHALL get OpenSpec's too-brief WARNING. From CLI 1.11.0 a placeholder Purpose (the sentence `openspec archive` writes, or a leading `TBD`/`TODO`) SHALL get OpenSpec's placeholder WARNING instead, detected as the followed release detects it.

#### Scenario: A placeholder Purpose from 1.11.0
- **WHEN** the followed release is 1.11.0 or later and a main spec's Purpose is the archive's "TBD - created by archiving change" sentence
- **THEN** the validator SHALL report OpenSpec's placeholder WARNING and not the too-brief one

#### Scenario: Before 1.11.0
- **WHEN** the followed release is 1.10.0 and the same spec is validated
- **THEN** the validator SHALL report what 1.10.0 reports for it

#### Scenario: No Purpose
- **WHEN** a main spec has no Purpose section, or an empty one
- **THEN** the validator SHALL report OpenSpec's "Spec must have a Purpose section" ERROR and no other issue for that spec

#### Scenario: A closing hash sequence from 1.16.1
- **WHEN** a main spec's Purpose heading is `## Purpose ##`
- **THEN** it SHALL be the Purpose from 1.16.1, and before 1.16.1 the spec SHALL have no Purpose

#### Scenario: A short Purpose
- **WHEN** a main spec's Purpose is shorter than OpenSpec's minimum and is not a placeholder
- **THEN** the validator SHALL report OpenSpec's too-brief WARNING

### Requirement: Lifecycle config issues open the config file

When a whole-project CLI run reports the `config` item with id `lifecycle`, Validate SHALL show its issues at the config file the CLI read for that item, chosen from the root that run reports, and an issue the CLI attributes to a linked preset's file at that file, each with a link to the line of its top-level `lifecycle` key. With no CLI, the built-in validator SHALL NOT check the `lifecycle:` block. The item SHALL add only its issues to the error and warning counts.

#### Scenario: A broken block links to the root's config file
- **WHEN** a whole-project run on CLI 2.3 or later reports the `lifecycle` config item with errors, and the run's root is not a declared store
- **THEN** each error SHALL be listed under the root's `openspec/config.yaml` (or `config.yml` when only that exists), with a link that opens the file at the top-level `lifecycle` key's line

#### Scenario: A block beside a declared store's pointer links to the pointer's config
- **WHEN** the run's root is a store declared by a pointer in the project's config, and that config has a top-level `lifecycle` key, even one with no value
- **THEN** the item's error SHALL be listed under the pointer's config file, at that key's line, because that is the file the CLI names

#### Scenario: A global default store is read as its own root
- **WHEN** the run's root is the global default store and its config's `lifecycle:` block is broken
- **THEN** the errors SHALL be listed under the store's config file

#### Scenario: Same file, one heading
- **WHEN** a whole-project run also reports built-in config issues for the file the lifecycle issues are listed under
- **THEN** the console SHALL list both under one heading for that file

#### Scenario: No line found
- **WHEN** the config file exists but its top-level `lifecycle` key's line can't be determined
- **THEN** the issues SHALL be listed under that file with no line link, and the file heading SHALL still open the file

#### Scenario: No file found
- **WHEN** the config file the CLI read can't be found on disk
- **THEN** the issues SHALL be listed as plain text under `config/lifecycle`, as for any CLI item without a file

#### Scenario: A valid block reports nothing
- **WHEN** the run reports the `lifecycle` config item as valid
- **THEN** Validate SHALL show no issue for it, and the run's verdict SHALL come from the other items

#### Scenario: Counts are issue counts
- **WHEN** the run reports the `lifecycle` config item
- **THEN** the balloon and the console count line SHALL count its issues by severity, like any other issue, and SHALL NOT count the item itself

#### Scenario: The built-in validator doesn't check the block
- **WHEN** a project's `lifecycle:` block is broken and validation runs with no CLI
- **THEN** the built-in validator SHALL report no issue for the block, because the block's strict reader belongs to the CLI

#### Scenario: Releases before 2.3
- **WHEN** a CLI release before 2.3 validates a project whose config holds a `lifecycle:` block
- **THEN** no `lifecycle` config item SHALL be reported, and Validate's result SHALL be the same as it is today for that release

#### Scenario: A linked preset's problem links to the preset's file
- **WHEN** a whole-project run on CLI 2.4 or later reports a `lifecycle` issue the CLI prefixes with a linked preset's name and file
- **THEN** the issue SHALL be listed under that preset file, with a link to its top-level `lifecycle` key's line and the CLI's message unchanged, and SHALL NOT be listed under the project's config; when the CLI names the file by its path in a downloaded collection's repo, or the file can't be found on disk, it SHALL be listed as plain text under `config/lifecycle`

#### Scenario: An action in both a preset and the project
- **WHEN** the run reports that an action is defined in both a linked preset and the project's config
- **THEN** the issue SHALL be listed under the project's config file, at its `lifecycle` key's line, because the clash is in that file too

### Requirement: File headings name the file from its openspec folder

Each file heading in Validate's console report SHALL name the file by its path from the project's resolved `openspec` folder, written `openspec/<path>`. A path outside that folder SHALL be shortened at its first whole `openspec` path segment, never inside a folder name. A path with no such segment, or a CLI pseudo-path, SHALL be shown as it is. The heading's link SHALL still open the full path.

#### Scenario: A parent folder whose name ends in openspec
- **WHEN** the project sits under `/work/intellij-openspec/demo` and `openspec/config.yaml` has an issue
- **THEN** its heading SHALL be `openspec/config.yaml`

#### Scenario: A capability named openspec
- **WHEN** `openspec/specs/openspec/spec.md` has an issue
- **THEN** its heading SHALL be `openspec/specs/openspec/spec.md`

#### Scenario: A store root outside the project
- **WHEN** the resolved `openspec` folder is a store's, outside the project, and a spec in it has an issue
- **THEN** its heading SHALL be `openspec/` followed by the spec's path inside that folder

#### Scenario: A pseudo-path
- **WHEN** an issue carries the CLI pseudo-path `spec/auth`
- **THEN** its heading SHALL be `spec/auth`

### Requirement: A preset change's schema isn't cross-checked

When the followed release is 2.4.0 or later and a change's metadata names a preset, the validator SHALL NOT check the change's `schema` against the known schemas, since the CLI takes the preset's schema and checks no `schema:` beside it.

#### Scenario: A preset beside an unknown schema
- **WHEN** a change's metadata is `preset: team` and `schema: no-such-schema` on 2.4.0 or later
- **THEN** the validator SHALL NOT warn that the schema isn't recognized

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

### Requirement: The config editor marks a store pointer the CLI ignores

From CLI 1.5.0, a root `store:` key in an `openspec/config.yaml` whose `openspec/` folder has a planning tree SHALL be marked on that key as a WARNING with the CLI's run-time warning for the followed release, without its `Warning:` prefix and naming the file `openspec/config.yaml`. A config-only folder's key SHALL NOT be marked.

#### Scenario: An accepted id beside a planning tree
- **WHEN** the followed release is 2.4.1 and a config beside `openspec/changes/` holds `store: demo`
- **THEN** the editor SHALL mark the key as a WARNING: `openspec/config.yaml declares store 'demo', but this directory is a real OpenSpec root; the declaration is ignored.`

#### Scenario: A refused value gets the CLI's warning for the release
- **WHEN** a config beside `openspec/specs/` holds `store: 42`
- **THEN** the editor SHALL mark the key with `ignoring invalid store: field in openspec/config.yaml (must be a single store id string).` on releases 1.5.0 to 2.3.x, or `(must be a store id, or a map with id and checkout).` from 2.4.0

#### Scenario: A bad map gets the same warning as any refused value
- **WHEN** the followed release is 2.4.1 and a config beside `openspec/changes/` holds a `store:` map with an `extra` key
- **THEN** the editor SHALL mark the key with `(must be a store id, or a map with id and checkout).`, as the CLI prints for every refused value

#### Scenario: A config-only folder is not marked
- **WHEN** the followed release is 2.4.1 and a config-only `openspec/config.yaml` holds `store: demo` or `store: 42`
- **THEN** the editor SHALL NOT mark the key, because the CLI follows the pointer or stops on it there

#### Scenario: Before store pointers the key is not marked
- **WHEN** the followed release is 1.3.0 and a config beside `openspec/changes/` holds `store: demo`
- **THEN** the editor SHALL NOT mark the key

#### Scenario: A store kept at specs is not a planning tree from 1.13.1
- **WHEN** the config's only `specs/` folder holds `.openspec-store/store.yaml` and the config holds `store: demo`
- **THEN** the editor SHALL mark the key on releases 1.5.0 to 1.13.0, and SHALL NOT from 1.13.1, because from 1.13.1 that folder isn't a planning tree

#### Scenario: An unreadable config before 2.3.0 is not marked
- **WHEN** the followed release is 2.2.0 and the config holds `store: demo` beside a `lifecycle:` block the CLI can't parse, next to `openspec/changes/`
- **THEN** the editor SHALL NOT mark the `store:` key; from 2.3.0 it SHALL mark it as an accepted id
