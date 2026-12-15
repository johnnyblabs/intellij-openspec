## ADDED Requirements

### Requirement: Change metadata reads a preset

The plugin SHALL read a change's `preset` from its `.openspec.yaml` as read-only metadata, as it reads the other newer keys, with no warning and no validation gate of its own.

#### Scenario: A preset change
- **WHEN** a change's `.openspec.yaml` is `preset: team` with no `schema`
- **THEN** its metadata SHALL carry the preset `team` and no schema, and no warning SHALL be shown
