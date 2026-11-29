## ADDED Requirements

### Requirement: Sync merges as the detected CLI's archive does

With a CLI detected, sync and the plugin's archive SHALL take each main spec's new content, and any refusal with its reason, from that CLI's own `openspec archive <change> --yes`, run on a temporary copy of the change, its main specs and the project's OpenSpec config. The user's project SHALL NOT be changed by that run. With no CLI, the merge SHALL follow the target release.

#### Scenario: An older CLI
- **WHEN** CLI 1.8.0 is detected and a delta adds a requirement to an existing spec
- **THEN** sync SHALL write the spec byte for byte as 1.8.0's archive writes it, blank lines included

#### Scenario: A refusal
- **WHEN** the detected CLI's archive refuses a delta, such as 1.16.1 for a requirement under `## Deprecated Requirements`
- **THEN** sync SHALL write nothing and SHALL show that release's own reason

#### Scenario: Before 1.5
- **WHEN** the detected CLI is 1.3 or 1.4, which have no `--json`
- **THEN** a refusal SHALL be read from a run that leaves the change in place, its reason from the output line before "Aborted.", and a result from the specs the run wrote

#### Scenario: Removing a capability's last requirement
- **WHEN** a delta removes the last requirement of a capability
- **THEN** sync SHALL show what that CLI's archive does: the spec deleted when the change marks the retirement (1.8 and later), otherwise the release's refusal

#### Scenario: The CLI refuses the change in validation
- **WHEN** the detected CLI's archive refuses the change itself in validation, before merging
- **THEN** sync SHALL run it again with `--no-validate`, SHALL say the result shown skips the CLI's validation and quote its refusal, and SHALL refuse a capability that run would leave with no requirements

#### Scenario: The project is untouched
- **WHEN** the CLI's merge runs for a preview
- **THEN** no file in the project SHALL change, and the change SHALL NOT be archived

#### Scenario: No CLI
- **WHEN** no CLI is detected
- **THEN** sync SHALL merge as the target release does, with the plugin's own merge
