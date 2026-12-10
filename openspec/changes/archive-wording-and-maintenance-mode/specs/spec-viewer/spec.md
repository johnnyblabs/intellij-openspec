## MODIFIED Requirements

### Requirement: Delta operation legend

When the selected change has at least one delta, the Change Deltas pane SHALL show one line saying what the plugin's merge (Sync Specs, Sync and Archive, Bulk Archive) does with each operation: ADDED adds the requirement to the main spec, MODIFIED replaces the whole requirement and so must keep its scenarios, REMOVED deletes it, and RENAMED renames it and keeps its text. The line SHALL NOT say it happens on every archive, since archiving without syncing leaves the main specs as they are.

#### Scenario: A change with deltas
- **WHEN** the selected change has at least one delta
- **THEN** the pane SHALL show the legend once, as what the plugin's merge does

#### Scenario: A change without deltas
- **WHEN** the selected change has no deltas
- **THEN** the pane SHALL NOT show the legend
