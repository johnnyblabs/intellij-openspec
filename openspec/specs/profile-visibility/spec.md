# Profile Visibility

## Purpose
Profile-aware action enablement — disabling actions whose workflow is not in the active workflow profile (`core` or `custom`), with tooltip guidance.

## Requirements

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

### Requirement: Workflow ID mapping

Each workflow-bound action SHALL declare its workflow ID via a `getWorkflowId()` method. Utility actions that do not map to a workflow — including view/diff utilities like Sync Specs, Validate, and List that are not appropriate to gate on workflow membership — SHALL return `null`.

#### Scenario: Workflow action declares ID
- **WHEN** a workflow-bound action (e.g., Fast-Forward, Continue, Verify, Bulk Archive, Propose, Explore, Apply, Archive) is queried for its workflow ID
- **THEN** it SHALL return the corresponding workflow string (e.g., `"ff"`, `"continue"`, `"verify"`, `"bulk-archive"`, `"propose"`, `"explore"`, `"apply"`, `"archive"`)

#### Scenario: Utility action has no workflow ID
- **WHEN** a utility action (Init, Validate, List, Refresh, Update, ManageTools, SetupWizard, Sync Specs) is queried for its workflow ID
- **THEN** it SHALL return `null`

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

### Requirement: Active workflow profile status bar widget

The plugin SHALL provide a status bar widget that displays the name of the currently active OpenSpec workflow profile. The widget SHALL be available only when the project is an OpenSpec project (using the same check applied to action enablement). Clicking the widget SHALL open a list popup of the available presets for one-click switching.

#### Scenario: Widget displays active profile in OpenSpec project
- **WHEN** the user opens an OpenSpec project
- **THEN** the IDE status bar SHALL display a widget showing the active workflow profile name (e.g., "OpenSpec: core" for core, "OpenSpec: custom · 8 workflows" for custom)

#### Scenario: Widget hidden in non-OpenSpec project
- **WHEN** the user opens a project that is not an OpenSpec project
- **THEN** the status bar widget SHALL NOT be displayed

#### Scenario: Widget click opens profile picker
- **WHEN** the user clicks the status bar widget
- **THEN** a list popup SHALL appear listing the active profile (selected), the other available preset, a non-selectable static discovery cue pointing at the CLI's `openspec config profile` interactive picker, an "Edit in Settings" link, and an "About profiles" docs link

#### Scenario: CLI unavailable
- **WHEN** the OpenSpec CLI is not available
- **THEN** the widget SHALL display the fallback profile name with a muted/fallback indicator and a tooltip explaining the CLI is not detected

#### Scenario: Switching profile from widget triggers post-switch update prompt
- **WHEN** the user switches profile via the status bar widget popup
- **THEN** the plugin SHALL invoke the same post-switch flow used by the Settings panel, including the prompt to run `openspec update`

### Requirement: Action text suffix for profile-disabled actions

When `OpenSpecBaseAction.update()` disables an action because its workflow is not in the active profile, the action's display text SHALL be suffixed with "(custom)" so the user understands the gating reason without hovering for a tooltip.

#### Scenario: Disabled-by-profile action suffixed
- **WHEN** an action is disabled because its workflow is not in the active profile
- **THEN** the action's display text SHALL include the suffix " (custom)"

#### Scenario: Enabled action not suffixed
- **WHEN** an action's workflow IS in the active profile
- **THEN** the action's display text SHALL NOT include any profile suffix

#### Scenario: Action disabled for non-profile reasons
- **WHEN** an action is disabled by a check unrelated to profile (e.g., non-OpenSpec project, missing prerequisite)
- **THEN** the action's display text SHALL NOT include the "(custom)" suffix

### Requirement: Active profile name exposed by service

`WorkflowProfileService` SHALL expose the name of the active workflow profile in addition to the active workflows set, so UI surfaces (status bar widget, settings, future tool window header) can display the profile name without re-querying the CLI.

#### Scenario: Service returns active profile name
- **WHEN** any consumer calls `getActiveProfileName()` on `WorkflowProfileService`
- **THEN** the service SHALL return the name of the currently active workflow profile (or the fallback name when CLI is unavailable)

### Requirement: Active workflows publicly readable from service

`WorkflowProfileService` SHALL expose the active workflows set publicly so UI surfaces (status bar widget label and tooltip, Settings panel Config Profile section) can read the cached set without re-querying the CLI.

#### Scenario: Service exposes active workflows
- **WHEN** any consumer calls `getActiveWorkflows()` on `WorkflowProfileService`
- **THEN** the service SHALL return the cached set of active workflow IDs

### Requirement: Diff detection on workflow refresh

`WorkflowProfileService.refresh()` SHALL detect whether the active workflows set has changed since the previous refresh, enabling future consumers to react to external changes. v1 does not consume the diff signal; the requirement establishes the API surface so a follow-up change can add notifications without re-architecting the service.

#### Scenario: Refresh detects unchanged workflows
- **WHEN** `refresh()` runs and the resolved workflows set equals the previously cached set
- **THEN** the service SHALL record no change and consumers querying the diff signal SHALL receive false

#### Scenario: Refresh detects changed workflows
- **WHEN** `refresh()` runs and the resolved workflows set differs from the previously cached set
- **THEN** the service SHALL record the change and consumers querying the diff signal SHALL receive true

### Requirement: User documentation for workflow profiles

The plugin SHALL ship user documentation of the project-profile versus workflow-profile split, when to use core or custom, what custom enables, the two-step profile change (`openspec config profile`, then `openspec update`), and how the profile-aware UI works. It SHALL frame core and custom as different in scope, not as an upgrade.

#### Scenario: Documentation page exists and is reachable from UI
- **WHEN** the documentation is published
- **THEN** there SHALL be a docs page on workflow profiles, AND the status bar widget popup AND the Settings panel context help SHALL link to it

#### Scenario: Rationale for core
- **WHEN** a reader chooses between core and custom
- **THEN** the documentation SHALL state the AI-context-preservation rationale for core

### Requirement: Active workflows follow a CLI version change

When CLI detection reports a version different from the one the active workflows were resolved for, including the CLI appearing or disappearing, the plugin SHALL re-resolve the active workflows off the EDT, so action gating follows the new CLI without reopening the project. A detection that reports the same version SHALL NOT re-resolve them.

#### Scenario: CLI upgraded during a session
- **WHEN** the active workflows were resolved for CLI 1.5.0 on the core profile and detection then reports CLI 1.6.0
- **THEN** the active workflows SHALL be re-resolved to the 1.6.0 core set, which includes `update`, and actions gated on `update` SHALL become enabled

#### Scenario: Same version detected again
- **WHEN** detection reports the version the active workflows were already resolved for
- **THEN** the active workflows SHALL NOT be re-resolved

#### Scenario: CLI removed during a session
- **WHEN** detection reports that the CLI is no longer available
- **THEN** the active workflows SHALL be re-resolved to the current core set, as when the CLI is unavailable at startup

### Requirement: A profile-disabled action names how to enable it

When an action is disabled because its workflow isn't in the active profile, its description SHALL name Customize workflows… in the OpenSpec → Settings… action as the step that enables it, and on the core profile SHALL say the profile becomes custom. On the tool window toolbar the description SHALL show as the button's tooltip. The action SHALL stay disabled.

#### Scenario: Core profile
- **WHEN** Verify is disabled because the active profile is core
- **THEN** its description SHALL say to add it with Customize workflows… in OpenSpec → Settings…, that the profile becomes custom, and Verify SHALL stay disabled

#### Scenario: Custom profile
- **WHEN** Verify is disabled because the custom profile doesn't list it
- **THEN** its description SHALL say to add it with Customize workflows… in OpenSpec → Settings…

#### Scenario: The named action exists
- **WHEN** the description names OpenSpec → Settings…
- **THEN** that SHALL be the text of the plugin's Settings action, which is enabled in any open project
