## MODIFIED Requirements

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

## ADDED Requirements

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
