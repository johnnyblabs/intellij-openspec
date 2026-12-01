## MODIFIED Requirements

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
