## MODIFIED Requirements

### Requirement: Archive target directory

When the plugin archives a change itself (no CLI, or a CLI older than 1.5), it SHALL move the change to `openspec/changes/archive/<date>-<name>/`, named and checked by the rules of the detected release (2.2.0's with no CLI). It SHALL create `openspec/changes/archive/` and SHALL NOT create `openspec/archive/`. The folder name it predicts for a collision check SHALL follow the same release's rule.

#### Scenario: Dated archive name
- **WHEN** the user archives change `add-login` on 2026-10-17 with no CLI installed
- **THEN** the change SHALL be moved to `openspec/changes/archive/2026-10-17-add-login/`, using the local date

#### Scenario: A dated name keeps its date from 1.7
- **WHEN** a change named `2026-10-01-add-login` is archived with no CLI, or the predicted name is computed for CLI 1.7 or later
- **THEN** the folder SHALL be `2026-10-01-add-login`, with no second date

#### Scenario: Releases before 1.7 always prefix the UTC date
- **WHEN** the detected CLI is 1.3 to 1.6 and the change is `2026-10-01-add-login`
- **THEN** the folder name SHALL be the current UTC date, a hyphen, then `2026-10-01-add-login`

#### Scenario: Target already exists
- **WHEN** the target folder already exists and the plugin archives with no CLI installed
- **THEN** the archive SHALL be refused with no spec written and the change left active

#### Scenario: Releases before 1.8 write the specs before refusing
- **WHEN** the detected CLI is 1.3 or 1.4, the user archives with spec sync, and the target folder exists
- **THEN** the plugin SHALL apply the spec sync, then refuse the move and leave the change active, and its message SHALL first say that the specs were updated but the change was not archived

#### Scenario: Before 1.7 the retry skips the sync
- **WHEN** a release before 1.7 wrote the specs and then refused an existing target
- **THEN** the message SHALL end by saying to archive again without syncing, because that release's merge would refuse the delta a second time

#### Scenario: Archiving without sync writes nothing
- **WHEN** the detected CLI is 1.3 or 1.4, the user archives without spec sync, and the target folder exists
- **THEN** the archive SHALL be refused with no spec written, and the message SHALL NOT say that specs were updated

#### Scenario: No archive directory yet
- **WHEN** `openspec/changes/archive/` does not exist
- **THEN** the plugin SHALL create it and archive into it, and SHALL NOT create `openspec/archive/`

#### Scenario: Legacy archive still read
- **WHEN** an existing legacy `openspec/archive/` is present
- **THEN** the plugin SHALL still read archived changes from it

### Requirement: Archive delegates to the OpenSpec CLI

With OpenSpec CLI 1.5 or later available, the plugin SHALL archive by running `openspec archive <name> --yes --json`, adding `--skip-specs` when the user archives without syncing. It SHALL report the archived folder on success, and on a non-zero exit SHALL show the CLI's `status[].message` and `fix` and leave the change active. Without a CLI, or with an older one, the plugin SHALL archive itself.

#### Scenario: CLI archives the change
- **WHEN** OpenSpec CLI 1.14 is available and the user archives `add-login`
- **THEN** the plugin SHALL run `openspec archive add-login --yes --json` and report the folder named in its `archivedAs`

#### Scenario: CLI refuses the change
- **WHEN** the CLI exits non-zero with a `status` entry
- **THEN** the plugin SHALL show that entry's `message` and `fix`, and the change SHALL stay active

#### Scenario: A refused target on 1.5 to 1.7 says the specs changed
- **WHEN** CLI 1.5 to 1.7 refuses with `archive_target_exists` while the user archived with spec sync, and the plugin's sync check shows the change would write a spec
- **THEN** the plugin SHALL show the CLI's message, and SHALL first say that the main specs were updated but the change was not archived

#### Scenario: A refused change that would write nothing
- **WHEN** CLI 1.5 to 1.7 refuses with `archive_target_exists` and the change would write no spec (no delta specs, or all already applied)
- **THEN** the plugin SHALL show the CLI's message without saying that specs were updated

#### Scenario: Older or missing CLI
- **WHEN** no OpenSpec CLI is available, or its version is below 1.5
- **THEN** the plugin SHALL archive the change itself, as described in "Archive target directory"
