## ADDED Requirements

### Requirement: The CLI's merge copy keeps a project's preset links

From release 2.4.0, the temporary copy the CLI's merge runs on SHALL give each relative `path:` preset link in the copied config the absolute folder the CLI resolves from the project's own config folder. Nothing else in the config SHALL change, and below 2.4.0 the config SHALL be copied byte for byte.

#### Scenario: A relative link
- **WHEN** a 2.4 CLI is detected and the project's config links a collection as `path: ../../team-presets`, which exists
- **THEN** Sync Specs SHALL show the merge the CLI's archive makes in the project, not a `preset_collection_missing` refusal

#### Scenario: A change with no preset
- **WHEN** that project has a change that names only a schema
- **THEN** its merge SHALL be shown, as the CLI loads every link before any change

#### Scenario: A link to a folder that isn't there
- **WHEN** the config links an absolute path that doesn't exist
- **THEN** Sync Specs SHALL show the CLI's own `preset_collection_missing` refusal, naming that folder

#### Scenario: Before 2.4
- **WHEN** the detected CLI is below 2.4.0
- **THEN** the copied config SHALL be the project's, byte for byte

#### Scenario: A project opened through a symbolic link
- **WHEN** the project is reached through a symbolic link at another depth and its config links `../../team-presets`
- **THEN** the copy's link SHALL name the folder resolved from the project's real path, as the CLI resolves it
