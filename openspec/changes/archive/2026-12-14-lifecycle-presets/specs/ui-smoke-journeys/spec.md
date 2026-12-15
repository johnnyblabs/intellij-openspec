## MODIFIED Requirements

### Requirement: Lifecycle notices have smoke journeys

The smoke suite SHALL drive the notice that flows running OpenSpec directly show for configured lifecycle actions, on the target CLI, and for presets on the newest captured CLI 2.4.0 or later, in a journey-scoped project and home. It SHALL assert that each notice appears and that Cancel leaves the project unchanged, and SHALL save a screenshot of each notice for review.

#### Scenario: Configured actions
- **WHEN** the project attaches actions to the archive, create and apply hooks and the suite runs Archive, Bulk Archive, New Change, Apply at all-done and Propose with Direct API
- **THEN** it SHALL assert each flow's notice names the actions and offers the tool's workflow, that Cancel archives or creates nothing and leaves an open dialog open, and that Apply at all-done hands the change to the apply workflow

#### Scenario: An invalid lifecycle config
- **WHEN** the project's lifecycle block is invalid and the suite runs Archive
- **THEN** it SHALL assert the notice says the config is invalid, offers no handoff, and that Cancel archives nothing

#### Scenario: Actions from a linked preset
- **WHEN** on the newest captured CLI 2.4.0 or later, the project links a preset collection in the journey's home whose preset has archive actions, and the suite runs Archive on a change that uses that preset
- **THEN** it SHALL assert the notice names the preset's action marked with the preset's name, and that Cancel archives nothing

#### Scenario: A preset the CLI can't use
- **WHEN** on the same CLI the preset a change uses has an invalid `lifecycle:` block, and the suite runs Archive on that change
- **THEN** it SHALL assert the notice says the config is invalid and that Cancel archives nothing

#### Scenario: A preset in the tree
- **WHEN** on the same CLI the project links a preset with actions
- **THEN** it SHALL expand `Lifecycle actions`, assert a `Preset: <name>` row shows, and select one of its actions
