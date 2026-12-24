## MODIFIED Requirements

### Requirement: Store root checks and problems

A store root SHALL be used only when the id is registered, `<store>/.openspec-store/store.yaml` names the same id, and `<store>/openspec` is healthy as the followed release judges it. Otherwise the plugin SHALL resolve no root and show the problem with the CLI's code (`unknown_store`, `invalid_store_pointer`, `store_identity_mismatch` or `unhealthy_store_root`) and a fix; a run the CLI fails gives its `context_failed` error. A dedicated checkout follows its own requirement.

#### Scenario: Declared store is not registered
- **WHEN** the project config declares `store: demo` and no store `demo` is registered
- **THEN** the plugin SHALL show an `unknown_store` problem naming the config file, and SHALL NOT show an empty tree as if the project had no specs

#### Scenario: Malformed pointer
- **WHEN** the project config's `store:` value is neither an id nor a map the followed release accepts, or the config does not parse
- **THEN** the plugin SHALL show an `invalid_store_pointer` problem

#### Scenario: Store identity mismatch
- **WHEN** the registered path's `.openspec-store/store.yaml` is missing or names a different id
- **THEN** the plugin SHALL show a `store_identity_mismatch` problem

#### Scenario: Unhealthy store root
- **WHEN** the registered store has no `openspec/` directory or no config file in it
- **THEN** the plugin SHALL show an `unhealthy_store_root` problem

#### Scenario: A store without its planning folders before OpenSpec 1.6.0
- **WHEN** the followed release is older than 1.6.0 and the store's `openspec/` has a config but has no `specs/`, `changes/` or `changes/archive/`
- **THEN** the plugin SHALL show an `unhealthy_store_root` problem; from 1.6.0 the store SHALL resolve

#### Scenario: A planning path that isn't a folder
- **WHEN** `openspec/specs` or `openspec/changes`, or `openspec/changes/archive` when `changes/` is a folder, exists as something other than a folder
- **THEN** the plugin SHALL show an `unhealthy_store_root` problem, except as the next scenario says

#### Scenario: A changes path that is a file before OpenSpec 1.6.0
- **WHEN** the followed release is older than 1.6.0 and the store's `openspec/changes` is a file
- **THEN** the plugin SHALL show the CLI's `context_failed` error, `ENOTDIR: not a directory, stat '<store>/openspec/changes/archive'`, with no fix and no origin prefix

#### Scenario: Every reason the CLI gives
- **WHEN** a store root has more than one problem, such as no config and `specs` as a file
- **THEN** the problem SHALL list every reason in the CLI's order and words, joined by a space
