## MODIFIED Requirements

### Requirement: Workflow profile resolution

The plugin SHALL resolve active workflows as the CLI does, from `openspec config list --json` and the detected CLI version, and cache them as a `Set<String>`. For `custom` they SHALL be the stored `workflows` that the release has, with `sync` added from CLI 1.10 when archiving needs it. For any other profile, or none, they SHALL be that release's core set. A CLI whose version is unknown SHALL follow the newest rules; without a CLI, the current core set.

#### Scenario: CLI available
- **WHEN** the plugin resolves the active workflows and the CLI is available
- **THEN** it SHALL read `profile` and `workflows` from `openspec config list --json`, resolve them by the rules below, and cache the result

#### Scenario: CLI unavailable
- **WHEN** the plugin resolves the active workflows and the CLI is not available
- **THEN** it SHALL use the current core set: propose, explore, apply, update, sync, archive

#### Scenario: Cache refresh on profile change
- **WHEN** the user changes the workflow profile in Settings or the status bar widget and applies
- **THEN** the plugin SHALL refresh the cached workflows list

#### Scenario: Core ignores a stored list
- **WHEN** `config list --json` reports `profile: core` together with a `workflows` list, for example a leftover `["propose","explore","apply","archive"]`
- **THEN** the active workflows SHALL be the detected CLI version's core set, not the stored list

#### Scenario: No profile set
- **WHEN** `config list --json` has no `profile`, as on a fresh config, or a profile other than `custom` with no `workflows`
- **THEN** the profile SHALL resolve to core and the active workflows to the detected CLI version's core set

#### Scenario: The core set follows the CLI version
- **WHEN** the resolved profile is core
- **THEN** the active workflows SHALL be `propose, explore, apply, archive` below CLI 1.4.0; `propose, explore, apply, sync, archive` from 1.4.0 below 1.6.0; and `propose, explore, apply, update, sync, archive` from 1.6.0

#### Scenario: Custom keeps its stored list
- **WHEN** `config list --json` reports `profile: custom` and a `workflows` list
- **THEN** the active workflows SHALL be that list, apart from the `sync` rule below and ids the release doesn't have

#### Scenario: A stored id the release doesn't have is left out
- **WHEN** the profile is custom and the stored list names a workflow the detected release has no template for, such as `update` on CLI 1.5.0
- **THEN** that workflow SHALL NOT be active, as the CLI installs nothing for it

#### Scenario: Custom archiving pulls in sync from CLI 1.10
- **WHEN** the profile is custom, the detected CLI is 1.10.0 or later, and the stored list contains `archive` or `bulk-archive` but not `sync`
- **THEN** the active workflows SHALL include `sync`, as the CLI installs it
- **AND** below CLI 1.10.0 the stored list SHALL be used without adding `sync`

#### Scenario: An unknown CLI version follows the newest rules
- **WHEN** the CLI is available but its version could not be read, and the profile is custom with `archive` but not `sync`
- **THEN** the active workflows SHALL include `sync`, as the newest release resolves them

### Requirement: Profile-aware action enablement

Each action's workflow ID SHALL be checked against the active workflows at update time. An action whose workflow is not active SHALL be visible but disabled, with a descriptive tooltip; one whose workflow the detected release doesn't have at all SHALL be hidden. Gating SHALL apply only to preset-conditional actions. View and diff utility actions that return `null` from `getWorkflowId()` are out of scope.

#### Scenario: Workflow enabled in profile
- **WHEN** an action's workflow ID is present in the active workflows set
- **THEN** the action SHALL be enabled (subject to other existing enablement checks)

#### Scenario: Workflow not enabled in profile
- **WHEN** an action's workflow ID is not present in the active workflows set
- **THEN** the action SHALL be visible but disabled with a tooltip indicating how to enable it via Settings

#### Scenario: The release has no such workflow
- **WHEN** an action's workflow is one the detected CLI release doesn't have, such as `update` (Revise Change) before CLI 1.6.0
- **THEN** the action SHALL be hidden, since no profile setting could enable it on that release

#### Scenario: Utility action always enabled
- **WHEN** an action returns `null` for its workflow ID and the project is an OpenSpec project
- **THEN** the action SHALL be enabled regardless of the active profile

#### Scenario: View/diff utility never gated
- **WHEN** a view/diff utility action (e.g., Sync Specs) is evaluated for enablement
- **THEN** workflow gating SHALL NOT apply, even if the active workflow set excludes a string that coincides with the utility's name (e.g., `sync`)

#### Scenario: Non-OpenSpec project
- **WHEN** the project is not an OpenSpec project
- **THEN** all actions SHALL be hidden regardless of workflow ID or profile
