## ADDED Requirements

### Requirement: From CLI 2.3 the lifecycle block is read apart from the config

From CLI 2.3.0, judged against the release the plugin follows, the plugin SHALL read `openspec/config.yaml` without its top-level `lifecycle:` entries, so a YAML problem confined to them SHALL NOT make the file unparseable for the config reader, the built-in validator's config check or the editor's config inspection. What 2.3.0 still refuses SHALL stay refused. Below 2.3.0 the plugin SHALL read the whole file, as before.

#### Scenario: An alias with no anchor inside the block
- **WHEN** the followed release is 2.3.0 and `config.yaml` sets `schema` and `context` and holds a `lifecycle:` block whose only problem is an alias with no anchor
- **THEN** the plugin SHALL read `schema` and `context` from the file
- **AND** the built-in validator SHALL NOT report that the file is not valid YAML, and the editor SHALL NOT mark a YAML syntax error

#### Scenario: The same file on an older release
- **WHEN** the followed release is 2.2.0 and `config.yaml` is the file above
- **THEN** the plugin SHALL treat the file as unparseable, as 2.2.0 does

#### Scenario: No CLI follows the target release
- **WHEN** no CLI is detected, the plugin targets 2.3.0, and `config.yaml` is the file above
- **THEN** the plugin SHALL read the file as 2.3.0 does

#### Scenario: A syntax error inside the block is still refused
- **WHEN** the followed release is 2.3.0 and the `lifecycle:` block holds a YAML syntax error, such as an unclosed flow sequence
- **THEN** the plugin SHALL treat the file as unparseable

#### Scenario: An alias outside the block to an anchor inside it is refused
- **WHEN** the followed release is 2.3.0 and a key outside the `lifecycle:` block uses an alias or merge key whose anchor is defined inside the block
- **THEN** the plugin SHALL treat the file as unparseable

#### Scenario: Only the top-level key is left out
- **WHEN** the followed release is 2.3.0 and a `lifecycle:` key nested under another key holds an alias with no anchor
- **THEN** the plugin SHALL treat the file as unparseable
