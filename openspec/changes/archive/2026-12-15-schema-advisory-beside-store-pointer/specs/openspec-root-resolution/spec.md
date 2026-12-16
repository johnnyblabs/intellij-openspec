## MODIFIED Requirements

### Requirement: Every surface uses the resolved root

The spec tree, the changes list, validation, archive, Sync Specs, the workflow panel, Explore's context, new-change creation, file icons and inspections SHALL read and write artifacts under the resolved root. Project initialization SHALL keep writing the local `<project>/openspec`. When `<project>/openspec` has a planning tree, the resolved root SHALL be the project, so behavior SHALL be unchanged.

#### Scenario: The tree shows the store's specs
- **WHEN** the project declares a registered store that has specs and changes
- **THEN** the spec tree and changes list SHALL show the store's specs and changes

#### Scenario: Built-in validation reads the store
- **WHEN** the project resolves to a store and validation runs without a CLI
- **THEN** the built-in validator SHALL validate the store's changes and specs

#### Scenario: Sync Specs writes into the store
- **WHEN** the user syncs a change in a store project
- **THEN** the merged main spec SHALL be written under `<store>/openspec/specs`

#### Scenario: Unchanged without a store
- **WHEN** the project has a local `openspec/` with specs and changes
- **THEN** every surface SHALL read the same paths as before this change

#### Scenario: A pointer-only config is not nudged to add a schema
- **WHEN** the followed release is 1.5.0 or later, and `<project>/openspec/config.yaml` declares `store: demo` and no `schema:`, and that `openspec/` folder has no planning shape
- **THEN** the config inspection SHALL NOT suggest adding a `schema` field, because the CLI follows the pointer and the store's config governs the schema

#### Scenario: A pointer beside a planning tree is nudged to add a schema
- **WHEN** `<project>/openspec/config.yaml` declares any `store:` value and no `schema:`, and that `openspec/` folder has a `specs/` or `changes/` folder the followed release counts as planning (from 1.13.1, not one holding `.openspec-store/store.yaml`)
- **THEN** the config inspection SHALL suggest adding a `schema` field, because the CLI ignores the pointer there and defaults the schema to `spec-driven`

#### Scenario: A pointer the CLI can't follow in a config-only folder is not nudged
- **WHEN** the followed release is 1.5.0 or later, and a config-only `openspec/config.yaml` declares a `store:` value the CLI can't follow (malformed for that release, an unregistered id, or an unbound dedicated checkout), and no `schema:`
- **THEN** the config inspection SHALL NOT suggest adding a `schema` field, because the CLI stops with its own error rather than defaulting the schema

#### Scenario: Before stores, a store key is nudged
- **WHEN** the followed release is earlier than 1.5.0, and `openspec/config.yaml` declares `store:` and no `schema:`
- **THEN** the config inspection SHALL suggest adding a `schema` field, because that release ignores the key and defaults the schema

#### Scenario: Init writes locally
- **WHEN** the user initializes OpenSpec in a project
- **THEN** the plugin SHALL create the local `<project>/openspec`, never a store tree
