## ADDED Requirements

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
