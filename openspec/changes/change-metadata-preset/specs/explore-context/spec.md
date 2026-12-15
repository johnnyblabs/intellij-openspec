## ADDED Requirements

### Requirement: Active changes name their preset

When the followed release is 2.4.0 or later, the Active Changes section SHALL name a change's preset, when its metadata has one, in place of its schema.

#### Scenario: A preset change
- **WHEN** a change's metadata names the preset `other`, with or without a schema
- **THEN** its heading SHALL read `<change> (preset other)`

#### Scenario: A schema change
- **WHEN** a change's metadata names only a schema
- **THEN** its heading SHALL name the schema, as before
