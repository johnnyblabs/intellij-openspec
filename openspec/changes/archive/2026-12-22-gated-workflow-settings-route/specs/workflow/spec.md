## ADDED Requirements

### Requirement: The workflow panel's Verify says it is the plugin's readiness check

The workflow panel's Verify SHALL run on every profile and SHALL say it is the plugin's readiness check (completeness, validation, spec sync). When the menu Verify is disabled by the profile, its description SHALL add that the panel's Verify still runs that check. The report SHALL offer the agent's verify handoff only when the verify skill is installed.

#### Scenario: The panel's Verify on the core profile
- **WHEN** the active profile is core and a change's artifacts are complete
- **THEN** the panel's Verify SHALL be enabled, and its tooltip SHALL call it the plugin's readiness check

#### Scenario: The menu Verify on the core profile
- **WHEN** the menu Verify is disabled because the profile is core
- **THEN** its description SHALL say the workflow panel's Verify still runs the readiness check
