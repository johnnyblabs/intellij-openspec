## MODIFIED Requirements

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
