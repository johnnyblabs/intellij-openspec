## MODIFIED Requirements

### Requirement: Archive action

The plugin SHALL archive completed changes through the OpenSpec CLI from 1.5, otherwise itself. The action's description SHALL say that syncing the change's specs is optional. A Bulk Archive option SHALL be available when one or more active changes exist, as the bulk-archive workflow accepts a single change. When a change has delta specs, the plugin SHALL ask first whether to sync, as its sync state allows. Archiving SHALL run in a background task, with UI updates dispatched to the UI thread.

#### Scenario: Archive flow
- **WHEN** the user archives a change
- **THEN** the change SHALL be moved to the archive directory, and the plugin SHALL show the result and refresh its views; it SHALL NOT commit, push or update any tracker

#### Scenario: The action's description
- **WHEN** the Archive action's description is shown (its tooltip, Search Everywhere, the status bar)
- **THEN** it SHALL say that the change is archived and that syncing its specs into the main specs is optional, and SHALL NOT promise to update the main specs

#### Scenario: Bulk archive entry point
- **WHEN** one or more active changes exist
- **THEN** a Bulk Archive action SHALL be available in the menu and toolbar

#### Scenario: Archive guard with unsynced delta specs
- **WHEN** the user clicks Archive and the change has delta specs (`hasDeltaSpecs` is true) that a sync would still apply, and no capability is sync-blocked
- **THEN** the plugin SHALL display a confirmation dialog with three options: "Sync and Archive", "Archive Without Syncing", and "Cancel", saying the change has delta specs

#### Scenario: Archive guard with a sync-blocked capability
- **WHEN** the user clicks Archive and a capability with no main spec has a delta with MODIFIED or RENAMED requirements, or REMOVED and no ADDED requirements while the change's retirement of it isn't honored (`retire_capabilities`, from 1.8)
- **THEN** the plugin SHALL name each such capability and why it can't be synced, and offer only "Archive Without Syncing" and "Cancel"

#### Scenario: Archive guard with delta specs already synced
- **WHEN** the user clicks Archive with OpenSpec 1.7 or later (earlier releases re-apply a delta and refuse it), no capability is sync-blocked, and a sync would change no main spec (including a REMOVED-only delta for a capability already retired)
- **THEN** the plugin SHALL say a sync would change no main spec and offer "Archive Now", which archives without syncing, "Sync Anyway", which syncs and archives, and "Cancel"

#### Scenario: Archive guard — Sync First
- **WHEN** the user selects "Sync and Archive" from the archive guard dialog
- **THEN** the plugin SHALL merge the change's delta specs into the main specs and then archive the change

#### Scenario: Archive guard — Archive Without Syncing
- **WHEN** the user selects "Archive Without Syncing" from the archive guard dialog
- **THEN** the plugin SHALL proceed with archiving the change as-is, including its delta specs, without updating main specs (`--skip-specs` when the CLI archives)

#### Scenario: Archive guard — Cancel
- **WHEN** the user selects "Cancel" from the archive guard dialog
- **THEN** the plugin SHALL abort the archive action and take no further action

#### Scenario: Archive without delta specs
- **WHEN** the user clicks Archive and the change has no delta specs (`hasDeltaSpecs` is false)
- **THEN** the plugin SHALL proceed directly with archiving without showing the guard dialog

#### Scenario: No invokeAndWait in archive background task
- **WHEN** the background task executes the archive operation
- **THEN** the archive SHALL run on the background task's thread, and the popover and refresh SHALL be chained in a single `invokeLater` to the UI thread, never `invokeAndWait`

#### Scenario: Archive error reported from invokeLater
- **WHEN** the archive fails or is refused
- **THEN** the failure SHALL be reported from an `invokeLater` on the UI thread: the archive button SHALL be re-enabled and an error notification SHALL be shown

