# Bulk Archive

## Purpose
Multi-change archive with conflict detection and sequential spec sync.

## Requirements

### Requirement: Bulk archive dialog

The plugin SHALL provide a dialog listing all active changes with checkboxes, artifact and task completion, and conflict indicators. As the bulk-archive workflow does, no change SHALL be selected at first, a Select all option SHALL select every change, and before archiving incomplete changes the plugin SHALL name them and ask whether to archive all of them or only the ready ones.

#### Scenario: Change listing
- **WHEN** the user opens the Bulk Archive dialog
- **THEN** the dialog SHALL display each active change, unselected, with a checkbox, name, artifact completion (e.g., "4/4"), task completion (e.g., "3/5", or "No tasks"), and a conflict icon if applicable
- **AND** Archive Selected SHALL be disabled until a change is selected

#### Scenario: Select all
- **WHEN** the user ticks Select all
- **THEN** every change SHALL be selected, and unticking it SHALL deselect every change

#### Scenario: Empty state
- **WHEN** no active changes exist
- **THEN** the dialog SHALL display a message indicating no changes are available

#### Scenario: Incomplete change warning
- **WHEN** a change has incomplete artifacts or tasks, or its status can't be read
- **THEN** the dialog SHALL show a warning indicator next to that change

#### Scenario: Incomplete changes are confirmed before archiving
- **WHEN** the user archives a selection that includes incomplete changes
- **THEN** the plugin SHALL name each incomplete change and what is incomplete, say that changes with open tasks are archived without OpenSpec's own stop, and offer to archive all of them, only the ready ones when any are ready, or cancel, with cancel as the default
- **AND** a change left out because it is incomplete SHALL show "Skipped: incomplete", cancelling SHALL archive nothing, and a selection with no incomplete change SHALL archive without asking

### Requirement: Conflict detection

The plugin SHALL detect when multiple selected changes have delta specs targeting the same capability and display a warning.

#### Scenario: Overlapping capabilities detected
- **WHEN** two or more selected changes have delta specs under `specs/<capability>/` for the same capability name
- **THEN** the dialog SHALL highlight the conflicting changes and list the overlapping capabilities

#### Scenario: The order is shown
- **WHEN** selected changes share a capability
- **THEN** the conflict warning SHALL name, on a line of its own, the order the selected changes will be applied in, oldest first, as the workflow's status table states its resolution
- **AND** the order SHALL be a forecast made before the run's checks: a change the run then finds blocked SHALL be left out of the run and shown as blocked

#### Scenario: No conflicts
- **WHEN** no selected changes share delta spec capabilities
- **THEN** the dialog SHALL show no conflict warnings

#### Scenario: Conflict is non-blocking
- **WHEN** conflicts are detected
- **THEN** the user SHALL still be able to proceed with archiving (conflicts are warnings, not errors)

### Requirement: Bulk archive runs sequentially with spec sync and always completes

The plugin SHALL archive the selected changes one at a time, off the UI thread, oldest first by `created` date. With OpenSpec CLI 1.5 or later it SHALL sync and archive each change in one `openspec archive <name> --yes --json` call; otherwise it SHALL sync each change's delta specs, then archive it itself. Each row's status SHALL update as the run progresses. When the run ends, successfully or not, the plugin SHALL post a summary and re-enable the OK button.

#### Scenario: Successful batch archive
- **WHEN** the user confirms the bulk archive
- **THEN** each selected change SHALL be synced (if it has delta specs) and archived in order, and its row SHALL show "Archiving..." then "Done" while the dialog is open

#### Scenario: Partial failure
- **WHEN** one change fails to sync or archive, including when the CLI refuses it
- **THEN** its row SHALL show "Failed" with the reason (the CLI's message when the CLI refused), and the remaining changes SHALL still be processed

#### Scenario: Archive order determines sync priority
- **WHEN** two selected changes have conflicting delta specs for the same requirement, and one was created before the other
- **THEN** the older change SHALL be archived first and the newer change after it, whatever their order in the list, so the newer change's spec sync takes precedence unless OpenSpec refuses it, in which case its row SHALL show "Failed"

#### Scenario: Same or missing dates are ordered by name
- **WHEN** two selected changes have the same `created` date, or no valid `YYYY-MM-DD` date
- **THEN** they SHALL be archived in name order, the changes with no valid date after the dated ones, so the later name's spec sync takes precedence

#### Scenario: The dialog can always be closed afterwards
- **WHEN** the archive run ends, including when it stops on an unexpected error
- **THEN** the summary notification SHALL be posted and the OK button SHALL be re-enabled

### Requirement: Change status fills while the dialog is open

Each change's artifact completion status SHALL be shown in the open Bulk Archive dialog as soon as it is computed, not held until the dialog closes. Results that arrive after the dialog has closed SHALL be discarded.

#### Scenario: Status column fills
- **WHEN** the user opens the Bulk Archive dialog
- **THEN** each row's status SHALL change from "loading..." to its artifact completion (e.g. "4/4 complete") while the dialog is open

### Requirement: Changes with a blocking sync result are not archived

Before writing any spec, Bulk Archive SHALL run the spec-sync check for every selected change. A change whose sync reports a blocking problem, such as a MODIFIED or REMOVED target missing from the main spec or a RENAMED entry that is unpaired or names a missing requirement, SHALL NOT be synced or archived; its row SHALL show it as blocked with the reason. The check SHALL run again just before each change is written.

#### Scenario: A change with a missing MODIFIED target is blocked
- **WHEN** a selected change has a MODIFIED delta for a requirement its main spec doesn't contain
- **THEN** that change SHALL NOT be synced or archived, its row SHALL show "Blocked" with the reason, and the other selected changes SHALL still be archived

#### Scenario: Nothing is written before every change is checked
- **WHEN** the user confirms a bulk archive
- **THEN** every selected change SHALL be checked before any spec is written or any change is archived

### Requirement: Archive target collisions follow the release

Before any spec is written, Bulk Archive SHALL block a selected change whose archive folder exists when the release checks the target first (1.8 or later, or no CLI). From 1.13.1, and with no CLI, it SHALL also block every change that resolves to the same folder as another, with the workflow's wording kept verbatim. Below 1.8 it SHALL NOT block, early or just before the archive. Where it checks first, a collision found just before a change's archive SHALL show as Failed.

#### Scenario: Existing target blocked before sync
- **WHEN** CLI 2.2 is detected and a selected change's archive folder already exists
- **THEN** that change SHALL be shown as blocked with "Archive directory already exists", followed by the folder's name, SHALL NOT be synced or archived, and the other changes SHALL still be archived

#### Scenario: Existing target from 1.8 to 1.13.0
- **WHEN** CLI 1.8 to 1.13.0 is detected and a selected change's archive folder already exists
- **THEN** that change SHALL be shown as blocked with the archive's own refusal, "Archive '<folder>' already exists.", before any spec is written

#### Scenario: Two changes resolve to the same folder
- **WHEN** CLI 1.13.1 or later is detected, or no CLI, and two selected changes resolve to the same archive folder
- **THEN** both SHALL be blocked before any spec is written, with the workflow's wording followed by the folder and the other change's name

#### Scenario: Before 1.8 the release decides
- **WHEN** CLI 1.5 to 1.7 is detected and a selected change's archive folder already exists
- **THEN** Bulk Archive SHALL NOT block it, early or just before its archive, and the row SHALL show the CLI's own result for that change

#### Scenario: A collision that appears mid-run
- **WHEN** the release checks the target first, and a selected change passed the early check but its archive folder exists just before its archive runs
- **THEN** its row SHALL show it as Failed with the refusal, and the remaining changes SHALL still be processed

### Requirement: Bulk archive says which lifecycle actions it skips

With CLI 2.3.0+, when the user archives a selection, the plugin SHALL read the archive actions once for the batch: on 2.4.0+ `instructions archive --json` for the first selected change, as the agent's bulk-archive workflow does; on 2.3.x `lifecycle actions --json`. When the archive hooks have actions, or the config is invalid, it SHALL say the batch won't run them, name them or the CLI's problems and fix, and offer to continue, hand off, or cancel.

#### Scenario: Archive actions configured
- **WHEN** the user archives a selection and the CLI lists actions on the archive hooks
- **THEN** before any change is archived, the plugin SHALL name each action by title and say that the agent's bulk-archive workflow runs them for each change and this run doesn't

#### Scenario: Handing the batch to the agent
- **WHEN** the user chooses the handoff, offered as for the other archive flows
- **THEN** the plugin SHALL deliver the workflow's invocation without a selection, since that workflow asks which changes to archive, say so in the notice, archive nothing itself, and close the dialog

#### Scenario: An invalid lifecycle config
- **WHEN** the read reports an invalid lifecycle config (`invalid_lifecycle_config`, or `lifecycleError` on 2.4.0+)
- **THEN** the notice SHALL list the CLI's problems and fix and say that the agent's bulk-archive workflow stops the whole batch until the config is fixed, while this run goes ahead as `openspec archive` does if the user continues

#### Scenario: Nothing configured or no 2.3 CLI
- **WHEN** the CLI lists no action on the archive hooks, no CLI is available, the CLI predates `lifecycle actions`, or the read fails any other way
- **THEN** the batch SHALL run as before, with no notice

#### Scenario: Cancel archives nothing
- **WHEN** the user cancels the notice
- **THEN** no change SHALL be archived and the dialog SHALL stay open with the selection unchanged

#### Scenario: One change's read speaks for the batch
- **WHEN** CLI 2.4.0+ is installed and the selection holds changes that use different presets, or a preset and none
- **THEN** the notice SHALL name the actions the first selected change's read lists, as the agent's bulk-archive workflow applies one read to the whole batch
