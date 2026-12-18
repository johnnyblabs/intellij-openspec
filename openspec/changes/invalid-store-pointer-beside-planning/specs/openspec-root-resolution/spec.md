## MODIFIED Requirements

### Requirement: An ignored store pointer is shown

When the project's config has a `store:` key that the followed release reads but the project's own planning tree wins, the plugin SHALL show a hint in the Browse tree saying the store is ignored and why. For a value the release refuses, the hint SHALL give the CLI's reason for that release. The plugin SHALL notify once when that state begins, and again only when it turns from an accepted value to a refused one or back.

#### Scenario: Pointer next to a local planning tree
- **WHEN** `openspec/config.yaml` declares `store: demo` and `openspec/changes/` exists in the project
- **THEN** the tree SHALL show a hint that store `demo` is ignored because the project has its own `openspec/` tree

#### Scenario: Notified once
- **WHEN** the ignored-pointer state begins and the tree then refreshes several times
- **THEN** the plugin SHALL show one notification about it, not one per refresh

#### Scenario: A refused value next to a local planning tree
- **WHEN** the followed release is 1.5.0 or later, `openspec/changes/` exists, and `openspec/config.yaml` holds `store: 42`
- **THEN** the tree SHALL show a hint that the store key can't be used and is ignored, with the CLI's reason: `the store key must be a single store id string` before 2.4.0, `the store key must be a store id, or a map with id and checkout` from 2.4.0

#### Scenario: A map the release refuses
- **WHEN** the followed release is 2.3.0, `openspec/specs/` exists, and the config holds a `store:` map with `id: demo`
- **THEN** the tree SHALL show the refused-value hint, because a map is accepted only from 2.4.0

#### Scenario: A bad map from 2.4.0
- **WHEN** the followed release is 2.4.1, `openspec/changes/` exists, and the config holds a `store:` map with `id: demo` and `checkout: other`
- **THEN** the hint SHALL give the CLI's reason `a store map needs an id, and may only add checkout set to 'shared' or 'dedicated'`

#### Scenario: A refused value is notified once
- **WHEN** the refused-value state begins, and the value is then edited to another refused value
- **THEN** the plugin SHALL show one notification, not two

#### Scenario: Turning from accepted to refused is notified
- **WHEN** the config holds `store: demo` beside `openspec/changes/`, and is then edited to `store: 42`
- **THEN** the plugin SHALL show a second notification, for the refused value

#### Scenario: The notification opens the config at the key
- **WHEN** the user chooses the notification's Open config.yaml action
- **THEN** the plugin SHALL open `openspec/config.yaml` with the caret on the `store:` key

#### Scenario: Before store pointers nothing is shown
- **WHEN** the followed release is 1.3.0 and a config beside `openspec/changes/` holds `store: 42` or `store: demo`
- **THEN** the tree SHALL show no ignored-pointer hint and the plugin SHALL NOT notify, because that release doesn't read the key

#### Scenario: An unreadable config before 2.3.0 is not a refused pointer
- **WHEN** the followed release is 2.2.0, `openspec/changes/` exists, and the config holds `store: demo` beside a `lifecycle:` block the CLI can't parse
- **THEN** the tree SHALL show no ignored-pointer hint, because the CLI reports the whole config as unreadable instead; from 2.3.0 the same config SHALL get the accepted-value hint
