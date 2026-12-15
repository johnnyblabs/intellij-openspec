## MODIFIED Requirements

### Requirement: Inline FF input form

The WorkflowActionPanel SHALL display an inline Fast-Forward input form when the user activates FF, containing a description textarea, an optional name override text field, and the creation selector (visible only when multiple schemas exist or presets are linked), which picks a preset or schema as New Change's does.

#### Scenario: FF input form display
- **WHEN** the user runs the Fast-Forward toolbar button or the OpenSpec > Fast-Forward menu action
- **THEN** the panel SHALL switch to the FF_INPUT card showing the description textarea, name override field, and creation selector (if applicable)

#### Scenario: FF input validation
- **WHEN** the user clicks "Go" with an empty description
- **THEN** the panel SHALL display a validation error and prevent submission

#### Scenario: FF input cancel
- **WHEN** the user clicks "Cancel" on the FF input form
- **THEN** the panel SHALL return to the previous card (NO_CHANGES or PIPELINE) without creating a change

#### Scenario: FF keeps the linked preset
- **WHEN** the project links presets on CLI 2.4.0 or later and the user submits the form without changing the selection
- **THEN** the panel SHALL run `openspec new change <name>` with neither `--preset` nor `--schema`
