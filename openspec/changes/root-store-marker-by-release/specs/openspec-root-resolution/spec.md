## ADDED Requirements

### Requirement: A store kept at specs or changes follows the CLI release

From CLI 1.13.1, the plugin SHALL NOT count a `specs/` or `changes/` directory holding `.openspec-store/store.yaml` as planning content of the `openspec/` above it, judged against the release it follows. Before 1.13.1, or with a release that can't be read, any `specs/` or `changes/` directory SHALL count. For the project directory's `openspec/`, the disk resolver and the in-memory check SHALL agree.

#### Scenario: Store metadata in changes, from 1.13.1
- **WHEN** the followed release is 1.13.1 or later, and `<project>/openspec` has no config and only a `changes/` directory holding `.openspec-store/store.yaml`
- **THEN** that `openspec/` SHALL NOT qualify, and with nothing else qualifying no root SHALL resolve

#### Scenario: Store metadata in changes, before 1.13.1
- **WHEN** the followed release is 1.13.0 and the layout is the same
- **THEN** the resolved root SHALL be the project with source `nearest`

#### Scenario: A store pointer beside store metadata
- **WHEN** `<project>/openspec` has a config declaring a registered store and a `changes/` directory holding store metadata
- **THEN** the plugin SHALL resolve the declared store on 1.13.1 and later, and the project with source `nearest` before 1.13.1

#### Scenario: The default store beside store metadata
- **WHEN** the global `defaultStore` names a registered store and the project's only `openspec/` holds store metadata in `changes/`
- **THEN** the plugin SHALL resolve the default store on 1.13.1 and later, and the project with source `nearest` before 1.13.1
