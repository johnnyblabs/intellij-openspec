## MODIFIED Requirements

### Requirement: Lifecycle config issues open the config file

When a whole-project CLI run reports the `config` item with id `lifecycle`, Validate SHALL show its issues at the config file the CLI read for that item, chosen from the root that run reports, and an issue the CLI attributes to a linked preset's file at that file, each with a link to the line of its top-level `lifecycle` key. With no CLI, the built-in validator SHALL NOT check the `lifecycle:` block. The item SHALL add only its issues to the error and warning counts.

#### Scenario: A broken block links to the root's config file
- **WHEN** a whole-project run on CLI 2.3 or later reports the `lifecycle` config item with errors, and the run's root is not a declared store
- **THEN** each error SHALL be listed under the root's `openspec/config.yaml` (or `config.yml` when only that exists), with a link that opens the file at the top-level `lifecycle` key's line

#### Scenario: A block beside a declared store's pointer links to the pointer's config
- **WHEN** the run's root is a store declared by a pointer in the project's config, and that config has a top-level `lifecycle` key, even one with no value
- **THEN** the item's error SHALL be listed under the pointer's config file, at that key's line, because that is the file the CLI names

#### Scenario: A global default store is read as its own root
- **WHEN** the run's root is the global default store and its config's `lifecycle:` block is broken
- **THEN** the errors SHALL be listed under the store's config file

#### Scenario: Same file, one heading
- **WHEN** a whole-project run also reports built-in config issues for the file the lifecycle issues are listed under
- **THEN** the console SHALL list both under one heading for that file

#### Scenario: No line found
- **WHEN** the config file exists but its top-level `lifecycle` key's line can't be determined
- **THEN** the issues SHALL be listed under that file with no line link, and the file heading SHALL still open the file

#### Scenario: No file found
- **WHEN** the config file the CLI read can't be found on disk
- **THEN** the issues SHALL be listed as plain text under `config/lifecycle`, as for any CLI item without a file

#### Scenario: A valid block reports nothing
- **WHEN** the run reports the `lifecycle` config item as valid
- **THEN** Validate SHALL show no issue for it, and the run's verdict SHALL come from the other items

#### Scenario: Counts are issue counts
- **WHEN** the run reports the `lifecycle` config item
- **THEN** the balloon and the console count line SHALL count its issues by severity, like any other issue, and SHALL NOT count the item itself

#### Scenario: The built-in validator doesn't check the block
- **WHEN** a project's `lifecycle:` block is broken and validation runs with no CLI
- **THEN** the built-in validator SHALL report no issue for the block, because the block's strict reader belongs to the CLI

#### Scenario: Releases before 2.3
- **WHEN** a CLI release before 2.3 validates a project whose config holds a `lifecycle:` block
- **THEN** no `lifecycle` config item SHALL be reported, and Validate's result SHALL be the same as it is today for that release

#### Scenario: A linked preset's problem links to the preset's file
- **WHEN** a whole-project run on CLI 2.4 or later reports a `lifecycle` issue the CLI prefixes with a linked preset's name and file
- **THEN** the issue SHALL be listed under that preset file, with a link to its top-level `lifecycle` key's line and the CLI's message unchanged, and SHALL NOT be listed under the project's config; when the CLI names the file by its path in a downloaded collection's repo, or the file can't be found on disk, it SHALL be listed as plain text under `config/lifecycle`

#### Scenario: An action in both a preset and the project
- **WHEN** the run reports that an action is defined in both a linked preset and the project's config
- **THEN** the issue SHALL be listed under the project's config file, at its `lifecycle` key's line, because the clash is in that file too
