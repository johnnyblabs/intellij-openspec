## ADDED Requirements

### Requirement: A change folder that is a symbolic link isn't a change

The plugin SHALL NOT treat a folder entry that is a symbolic link as a change, active or archived, on every release, as `openspec list`, `list --archived`, `validate --all` and `archive`'s own chooser skip it. No list, count or chooser SHALL offer it. A real folder reached through a linked project root SHALL still be found.

#### Scenario: A linked active change isn't listed
- **WHEN** `openspec/changes/linked` is a symbolic link to a change folder elsewhere
- **THEN** the tool window, the List action and Explore's context SHALL NOT show `linked`, as `openspec list --json` and `openspec view` omit it on every release

#### Scenario: Validation skips a linked change
- **WHEN** the built-in validator checks every change and `openspec/changes/linked` is a symbolic link
- **THEN** it SHALL NOT validate `linked`, as `openspec validate --all` skips it on every release

#### Scenario: No chooser offers a linked change
- **WHEN** the only active change folder is a symbolic link
- **THEN** Apply, Continue, Verify, Revise, Archive, Bulk Archive and Sync SHALL report that there is no active change, as `archive`'s own chooser lists none and the agent's workflows find none in `openspec list --json`

#### Scenario: A linked archived folder isn't listed
- **WHEN** `openspec/changes/archive/` holds a symbolic link to an archived change folder
- **THEN** the archived list SHALL NOT show it, as `openspec list --archived --json` omits it from 1.14.0, and Getting Started SHALL NOT count it as an archived change

#### Scenario: The changes folder is a link
- **WHEN** `openspec/changes/` itself is a symbolic link to a real folder holding change folders
- **THEN** every change in it SHALL be found, as `openspec list --json` lists the entries of a linked changes folder on every release
