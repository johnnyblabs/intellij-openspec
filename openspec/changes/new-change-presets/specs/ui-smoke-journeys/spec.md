## ADDED Requirements

### Requirement: Creating a change with linked presets has a smoke journey

The smoke suite SHALL drive New Change in a journey-scoped project that links two presets, on the newest captured CLI 2.4.0 or later. It SHALL assert the selector lists the presets first with the first preselected, that creating with it records the first preset in the change's `.openspec.yaml`, and SHALL save a screenshot of the dialog.

#### Scenario: New Change keeps the preset
- **WHEN** the project links `team` then `other` and the user creates a change in New Change without changing the selection
- **THEN** the suite SHALL assert the selector shows `team` as the default and the created change records `preset: team`
