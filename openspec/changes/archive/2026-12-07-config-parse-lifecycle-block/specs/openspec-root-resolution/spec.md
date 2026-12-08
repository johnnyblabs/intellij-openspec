## ADDED Requirements

### Requirement: A store pointer beside a lifecycle block resolves from CLI 2.3

From CLI 2.3.0, judged against the release the plugin follows, the plugin SHALL read a project config's `store:` pointer without the config's top-level `lifecycle:` entries, so a YAML problem confined to them SHALL NOT make the pointer malformed. Below 2.3.0 such a config SHALL still give an `invalid_store_pointer` problem.

#### Scenario: Pointer beside a block with an alias that has no anchor
- **WHEN** the followed release is 2.3.0, `openspec/config.yaml` declares `store: demo` beside a `lifecycle:` block whose only problem is an alias with no anchor, and store `demo` is registered and healthy
- **THEN** the plugin SHALL resolve store `demo`

#### Scenario: The same pointer on an older release
- **WHEN** the followed release is 2.2.0 and the project config is the file above
- **THEN** the plugin SHALL show an `invalid_store_pointer` problem
