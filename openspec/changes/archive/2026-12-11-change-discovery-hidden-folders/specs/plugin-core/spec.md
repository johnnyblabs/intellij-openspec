## ADDED Requirements

### Requirement: Change folders are found as the CLI finds them

The plugin SHALL find a project's change folders by the CLI's rule for each use. The change list SHALL keep an active folder whose name starts with `.`, as `openspec list` does. The archived list SHALL drop an archived folder whose name starts with `.`, as `openspec list --archived` does. The built-in validator's run over every change SHALL skip a hidden active folder, and before 1.6.0 one with no `proposal.md`, as `openspec validate --all` does. The `archive` folder SHALL never be a change.

#### Scenario: A hidden active change is listed
- **WHEN** `openspec/changes/` holds a folder named `.draft`
- **THEN** the tool window and the List action SHALL show `.draft` as an active change, as `openspec list --json` lists it on every release

#### Scenario: A hidden archived folder is not listed
- **WHEN** `openspec/changes/archive/` holds a folder named `.trash` beside an archived change
- **THEN** the List action with no CLI SHALL list the archived change and SHALL NOT list `.trash`, as `openspec list --archived --json` drops it from 1.14.0 and the CLI's archived-change discovery drops it on every release

#### Scenario: Validation skips a hidden active change
- **WHEN** the built-in validator checks every change and `openspec/changes/` holds a folder named `.draft`
- **THEN** it SHALL NOT validate `.draft`, as `openspec validate --all` skips it on every release

#### Scenario: Before 1.6.0 validation skips a change with no proposal
- **WHEN** the built-in validator follows a release before 1.6.0 and an active change has no `proposal.md`
- **THEN** it SHALL NOT validate that change, as that release's `validate --all` skips it; from 1.6.0 it SHALL validate it

#### Scenario: A named hidden change is still validated
- **WHEN** the user validates the change `.draft` by name
- **THEN** it SHALL be validated, as `openspec validate .draft --type change` validates it on every release

#### Scenario: Hidden entries in the archive don't make a project used
- **WHEN** `openspec/changes/archive/` holds only hidden entries, such as a `.DS_Store` file, and there is no active change
- **THEN** Getting Started SHALL treat the project as having no changes
