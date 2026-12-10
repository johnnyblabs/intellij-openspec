## ADDED Requirements

### Requirement: Lifecycle notices have smoke journeys

The smoke suite SHALL drive the notice that flows running OpenSpec directly show for configured lifecycle actions, on the target CLI, in a journey-scoped project and home. It SHALL assert that each notice appears and that Cancel leaves the project unchanged, and SHALL save a screenshot of each notice for review.

#### Scenario: Configured actions
- **WHEN** the project attaches actions to the archive, create and apply hooks and the suite runs Archive, Bulk Archive, New Change, Apply at all-done and Propose with Direct API
- **THEN** it SHALL assert each flow's notice names the actions and offers the tool's workflow, that Cancel archives or creates nothing and leaves an open dialog open, and that Apply at all-done hands the change to the apply workflow

#### Scenario: An invalid lifecycle config
- **WHEN** the project's lifecycle block is invalid and the suite runs Archive
- **THEN** it SHALL assert the notice says the config is invalid, offers no handoff, and that Cancel archives nothing
