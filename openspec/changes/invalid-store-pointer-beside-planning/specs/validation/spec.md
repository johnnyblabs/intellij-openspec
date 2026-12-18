## ADDED Requirements

### Requirement: The config editor marks a store pointer the CLI ignores

From CLI 1.5.0, a root `store:` key in an `openspec/config.yaml` whose `openspec/` folder has a planning tree SHALL be marked on that key as a WARNING with the CLI's run-time warning for the followed release, without its `Warning:` prefix and naming the file `openspec/config.yaml`. A config-only folder's key SHALL NOT be marked.

#### Scenario: An accepted id beside a planning tree
- **WHEN** the followed release is 2.4.1 and a config beside `openspec/changes/` holds `store: demo`
- **THEN** the editor SHALL mark the key as a WARNING: `openspec/config.yaml declares store 'demo', but this directory is a real OpenSpec root; the declaration is ignored.`

#### Scenario: A refused value gets the CLI's warning for the release
- **WHEN** a config beside `openspec/specs/` holds `store: 42`
- **THEN** the editor SHALL mark the key with `ignoring invalid store: field in openspec/config.yaml (must be a single store id string).` on releases 1.5.0 to 2.3.x, or `(must be a store id, or a map with id and checkout).` from 2.4.0

#### Scenario: A bad map gets the same warning as any refused value
- **WHEN** the followed release is 2.4.1 and a config beside `openspec/changes/` holds a `store:` map with an `extra` key
- **THEN** the editor SHALL mark the key with `(must be a store id, or a map with id and checkout).`, as the CLI prints for every refused value

#### Scenario: A config-only folder is not marked
- **WHEN** the followed release is 2.4.1 and a config-only `openspec/config.yaml` holds `store: demo` or `store: 42`
- **THEN** the editor SHALL NOT mark the key, because the CLI follows the pointer or stops on it there

#### Scenario: Before store pointers the key is not marked
- **WHEN** the followed release is 1.3.0 and a config beside `openspec/changes/` holds `store: demo`
- **THEN** the editor SHALL NOT mark the key

#### Scenario: A store kept at specs is not a planning tree from 1.13.1
- **WHEN** the config's only `specs/` folder holds `.openspec-store/store.yaml` and the config holds `store: demo`
- **THEN** the editor SHALL mark the key on releases 1.5.0 to 1.13.0, and SHALL NOT from 1.13.1, because from 1.13.1 that folder isn't a planning tree

#### Scenario: An unreadable config before 2.3.0 is not marked
- **WHEN** the followed release is 2.2.0 and the config holds `store: demo` beside a `lifecycle:` block the CLI can't parse, next to `openspec/changes/`
- **THEN** the editor SHALL NOT mark the `store:` key; from 2.3.0 it SHALL mark it as an accepted id
