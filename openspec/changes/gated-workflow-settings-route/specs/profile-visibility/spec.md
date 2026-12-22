## ADDED Requirements

### Requirement: A profile-disabled action names how to enable it

When an action is disabled because its workflow isn't in the active profile, its description SHALL name Customize workflows… in the OpenSpec → Settings… action as the step that enables it, and on the core profile SHALL say the profile becomes custom. On the tool window toolbar the description SHALL show as the button's tooltip. The action SHALL stay disabled.

#### Scenario: Core profile
- **WHEN** Verify is disabled because the active profile is core
- **THEN** its description SHALL say to add it with Customize workflows… in OpenSpec → Settings…, that the profile becomes custom, and Verify SHALL stay disabled

#### Scenario: Custom profile
- **WHEN** Verify is disabled because the custom profile doesn't list it
- **THEN** its description SHALL say to add it with Customize workflows… in OpenSpec → Settings…

#### Scenario: The named action exists
- **WHEN** the description names OpenSpec → Settings…
- **THEN** that SHALL be the text of the plugin's Settings action, which is enabled in any open project
