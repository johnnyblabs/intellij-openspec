## MODIFIED Requirements

### Requirement: Adding a tool keeps the project's skills scope

With CLI 2.1.0 or later, adding a tool from Manage AI Tools, or configuring one the CLI doesn't install for the machine, SHALL give the project scope through `OPENSPEC_SKILLS_SCOPE=project`, without `--scope`, when the project has skills of its own, or none anywhere and no saved scope says `global`. Otherwise it SHALL leave the choice to the CLI. From 2.4.1 a config recording `skillsScope: project` SHALL count as the project keeping its skills.

#### Scenario: A project that keeps its own skills
- **WHEN** a tool is set up in the project, by the CLI's own rule (its skills or its command files), the CLI is 2.1.0 or later, and the user adds Cursor
- **THEN** the plugin SHALL run `init --tools cursor` with `OPENSPEC_SKILLS_SCOPE=project` and without `--scope`, so CLI 2.4.1 doesn't record the scope in the config

#### Scenario: A project using the machine's skills
- **WHEN** the project has `openspec/` and no skills of its own, one of the CLI's machine skill folders holds OpenSpec skills, the CLI is 2.1.0 or later, and the user adds Cursor
- **THEN** the plugin SHALL run `init --tools cursor` without `--scope` and without `OPENSPEC_SKILLS_SCOPE`

#### Scenario: An older CLI
- **WHEN** the CLI is 2.0.0 and the user adds Cursor
- **THEN** the plugin SHALL run `init --tools cursor` with no `--scope`, as 2.0 rejects it and ignores the variable

#### Scenario: The home folder as a project
- **WHEN** the project is the home directory, the CLI is 2.1.0 or later, and the user adds or configures Cursor
- **THEN** the plugin SHALL run `init --tools cursor` without `--scope`, as the CLI would
- **AND** when the CLI refuses ("This is your home folder, where the global skills live"), the plugin SHALL show that refusal as the failure, and SHALL NOT retry with another scope

#### Scenario: A saved machine scope
- **WHEN** no OpenSpec skills are installed anywhere, `OPENSPEC_SKILLS_SCOPE` or the CLI's global config saves the scope `global`, the CLI is 2.1.0 or later, and the user adds Cursor
- **THEN** the plugin SHALL run `init --tools cursor` without `--scope`, so the saved choice applies

#### Scenario: A project that records its skills choice
- **WHEN** the project's config records `skillsScope: project`, the project has no skills of its own, OpenSpec skills are installed on the machine or a saved scope says `global`, and the CLI is 2.4.1 or later
- **THEN** Manage AI Tools SHALL NOT say a tool installs for the machine, as that CLI's `init` installs into the project
- **AND** adding Cursor SHALL run `init --tools cursor` with `OPENSPEC_SKILLS_SCOPE=project` and without `--scope`
- **AND** with CLI 2.4.0 or earlier the plugin SHALL decide as before, as those releases' `init` doesn't read the setting

### Requirement: Recorded skills scope is read, never written

The plugin SHALL read `skillsScope` from the project's OpenSpec config as the team's recorded choice: `project` or `global`. A missing key SHALL mean no recorded choice. Any other value SHALL be flagged in the `config.yaml` editor with CLI 2.1's warning and treated as no recorded choice. The plugin's own code SHALL NOT write `skillsScope`. Only Install into this project SHALL run `init --scope project`, which CLI 2.4.1 records; the plugin SHALL say so before and after.

#### Scenario: A recorded project scope
- **WHEN** `openspec/config.yaml` holds `skillsScope: project`, as CLI 2.1 writes it
- **THEN** the plugin SHALL read the recorded choice as project

#### Scenario: No key
- **WHEN** `openspec/config.yaml` has no `skillsScope`, as CLI 1.x and 2.0 always leave it
- **THEN** the plugin SHALL read no recorded choice, and the config SHALL load without a warning

#### Scenario: An unknown value
- **WHEN** `openspec/config.yaml` holds `skillsScope: team`
- **THEN** the `config.yaml` editor SHALL flag the value as CLI 2.1 does: `Invalid 'skillsScope' field in config (must be "project" or "global")`
- **AND** the plugin SHALL read no recorded choice, and SHALL still load the config's other fields

#### Scenario: Never written
- **WHEN** the plugin initializes a project, adds or configures a tool, or saves Settings, on any release
- **THEN** `skillsScope` in the project's OpenSpec config SHALL NOT be added, changed or removed

#### Scenario: Install says it will be recorded
- **WHEN** the CLI is 2.4.1 or later, the user opens Install into this project, the config's `skillsScope` doesn't read `project` (an alias resolved), and the config doesn't point to a store from an `openspec/` without a `specs/` or `changes/` planning folder
- **THEN** the tool list SHALL say that OpenSpec will save `skillsScope: project` in the config file it edits (`config.yaml`, else `config.yml`), for the team to commit, and that the file may be reformatted

#### Scenario: Install reports the CLI's line
- **WHEN** Install's `init` finishes and prints that it saved the choice, couldn't save it, or skipped it for a store
- **THEN** the result SHALL show that line as the CLI printed it, the save with an action that opens the config file and the other two as warnings, and the config file SHALL be refreshed in the IDE
- **AND** when a tool fails, the CLI saves nothing and prints no such line, and the result SHALL show only the failure
