## ADDED Requirements

### Requirement: Change workflows offer only changes the CLI accepts by name

Apply, Continue, Verify and Revise SHALL NOT offer or run on an active change whose folder name starts with `.`, since `openspec status --change` and `openspec instructions --change`, which their workflows run, refuse that name on every release. Started for a hidden change, or with only hidden active changes, each SHALL say why. Archive, Bulk Archive, Sync Specs and the change list SHALL keep offering it, as `openspec archive` accepts it.

#### Scenario: A hidden change beside others
- **WHEN** `openspec/changes/` holds `.draft` and `add-visible`, and the user chooses Apply, Continue, Verify or Revise from the OpenSpec menu
- **THEN** the plugin SHALL offer `add-visible` and SHALL NOT offer `.draft`

#### Scenario: Only a hidden change
- **WHEN** the only active change is `.draft`
- **THEN** Apply, Continue, Verify and Revise SHALL say there is no change to work on, that `.draft` is hidden and OpenSpec's `status` and `instructions` commands refuse a name starting with a dot, and to rename the folder

#### Scenario: A hidden change chosen in the tree or the workflow panel
- **WHEN** the user starts Apply, Continue, Verify or Revise on `.draft`, from its tree node or with `.draft` selected in the workflow panel
- **THEN** the plugin SHALL say why it can't, SHALL NOT run or hand off the workflow, and SHALL NOT run it on another change instead

#### Scenario: Archive keeps a hidden change
- **WHEN** the user chooses Archive with `.draft` active
- **THEN** `.draft` SHALL still be offered, as `openspec archive .draft` archives it on every release
