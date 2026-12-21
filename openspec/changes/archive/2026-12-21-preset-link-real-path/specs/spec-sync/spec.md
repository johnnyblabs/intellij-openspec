## MODIFIED Requirements

### Requirement: A preset change's metadata follows 2.4

From OpenSpec 2.4.0 a change's metadata may name a linked preset in place of a schema. When the plugin merges such a change itself, it SHALL refuse the whole change, as `openspec archive` does, when the preset isn't linked or can't be read, with the CLI's message and fix. It SHALL honor a `retire_capabilities` marker when the preset is linked and its file is there. Below 2.4.0 it SHALL read the metadata as before.

#### Scenario: A linked preset
- **WHEN** a change's metadata is `preset: team` with `retire_capabilities: true`, the config links `team`, and the followed release is 2.4.0 or later
- **THEN** Sync Specs SHALL retire the capability, as `openspec archive` does

#### Scenario: A preset that isn't linked
- **WHEN** the change names a preset the config doesn't link
- **THEN** every capability of the change SHALL be refused with the CLI's "uses the preset '<name>', which isn't linked" message and its fix, whether or not it retires anything

#### Scenario: A preset that can't be read
- **WHEN** the change's `preset` is empty or not a string
- **THEN** every capability SHALL be refused with "Can't tell which preset the change '<name>' uses." and its fix

#### Scenario: Neither schema nor preset
- **WHEN** the metadata has a marker and neither key, on 2.4.0 or later
- **THEN** the marker's reason SHALL be `schema: schema or preset is required`, after any field's own issue, and before 2.4.0 the earlier release's wording

#### Scenario: The preset wins
- **WHEN** the metadata names a linked preset and an unknown schema
- **THEN** the marker SHALL be honored, as the CLI checks only the preset

#### Scenario: Preset files the plugin can't check
- **WHEN** the change's preset is linked from a repository, or its collection folder or preset file is missing
- **THEN** the marker SHALL NOT be honored, and no reason is given, as for a schema the plugin can't check

#### Scenario: A preset linked from a project opened through a symbolic link
- **WHEN** the project is opened through a symbolic link and the change's preset comes from a relative `path:` link that climbs out of it
- **THEN** the plugin SHALL look for the preset where the CLI does, from the real path of the OpenSpec root, then `openspec/`
