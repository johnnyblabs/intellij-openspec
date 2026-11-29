## MODIFIED Requirements

### Requirement: The empty workflow panel points custom profiles at more workflows

When no change is active, the workflow panel's "No changes yet" card SHALL say "More workflows are in the OpenSpec menu." if the active profile is `custom` and includes a workflow outside the core set that has a menu action, and SHALL list those workflows in its tooltip. It SHALL say nothing more on the core profile.

#### Scenario: Custom profile with more workflows
- **WHEN** the active profile is `custom` and includes `continue` and `verify`
- **THEN** the card SHALL show the hint, and its tooltip SHALL name continue and verify

#### Scenario: Core profile
- **WHEN** the active profile is `core`, or `custom` with only core workflows
- **THEN** the card SHALL show only "No changes yet.", Propose a change and Explore an idea first

#### Scenario: Workflows with no menu action are left out
- **WHEN** the active profile is `custom` and its workflows beyond core are only `onboard` or `sync`, which have no menu action
- **THEN** the card SHALL NOT show the hint, and the tooltip SHALL never name them
