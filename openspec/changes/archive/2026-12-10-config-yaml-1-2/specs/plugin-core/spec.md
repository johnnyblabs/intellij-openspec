## ADDED Requirements

### Requirement: OpenSpec's YAML is read with the CLI's YAML rules

The plugin SHALL read the YAML files OpenSpec parses (`openspec/config.yaml`, a change's `.openspec.yaml`, a store's metadata) as the CLI's parser does: YAML 1.2's core schema, duplicate keys and more aliases than the CLI allows as parse errors, no merge keys, and a tag it can't resolve kept as its string. A `config.yaml` the CLI can't parse SHALL be ignored, as the CLI ignores it.

#### Scenario: Boolean words are strings
- **WHEN** `openspec/config.yaml` sets `context: on` or a rule to `yes`
- **THEN** the plugin SHALL read the strings "on" and "yes", as the CLI does

#### Scenario: A store pointer named like a boolean
- **WHEN** a pointer config sets `store: on`
- **THEN** the plugin SHALL read it as a pointer to the store "on", not as a malformed pointer

#### Scenario: A duplicate key makes the config unparseable
- **WHEN** `openspec/config.yaml` repeats a key outside a 2.3 `lifecycle:` block
- **THEN** the plugin SHALL treat the file as unparseable, as the CLI ignores it

#### Scenario: Too many aliases make the config unparseable
- **WHEN** `openspec/config.yaml` resolves more aliases than the CLI's parser allows
- **THEN** the plugin SHALL treat the file as unparseable

#### Scenario: A merge key is an ordinary key
- **WHEN** `openspec/config.yaml` has `<<: *anchor` in a mapping
- **THEN** the plugin SHALL keep `<<` as a key and SHALL NOT merge the anchored mapping in

#### Scenario: An unknown tag keeps its string
- **WHEN** a value carries a local tag such as `!foo`, or `!!int` on a value that isn't a number
- **THEN** the plugin SHALL read the value's string and keep reading the file
