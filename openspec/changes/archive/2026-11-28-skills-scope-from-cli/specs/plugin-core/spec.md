## MODIFIED Requirements

### Requirement: Adding a tool keeps the project's skills scope

With CLI 2.1.0 or later, adding a tool from Manage AI Tools, or configuring one the CLI doesn't install for the machine, SHALL pass `--scope project` when the project has OpenSpec skills of its own, or has none anywhere and no saved scope says `global`. Otherwise it SHALL pass no scope and leave the choice to the CLI. Below 2.1.0 it SHALL pass the same arguments as before.

#### Scenario: A project that keeps its own skills
- **WHEN** a tool is set up in the project, by the CLI's own rule (its skills or its command files), the CLI is 2.1.0 or later, and the user adds Cursor
- **THEN** the plugin SHALL run `init` with `--tools cursor --scope project`

#### Scenario: A project using the machine's skills
- **WHEN** the project has `openspec/` and no skills of its own, one of the CLI's machine skill folders holds OpenSpec skills, the CLI is 2.1.0 or later, and the user adds Cursor
- **THEN** the plugin SHALL run `init --tools cursor` without `--scope` and without `OPENSPEC_SKILLS_SCOPE`

#### Scenario: An older CLI
- **WHEN** the CLI is 2.0.0 and the user adds Cursor
- **THEN** the plugin SHALL run `init --tools cursor` with no `--scope`

#### Scenario: The home folder as a project
- **WHEN** the project is the home directory, the CLI is 2.1.0 or later, and the user adds or configures Cursor
- **THEN** the plugin SHALL run `init --tools cursor` without `--scope`, as the CLI would
- **AND** when the CLI refuses ("This is your home folder, where the global skills live"), the plugin SHALL show that refusal as the failure, and SHALL NOT retry with another scope

#### Scenario: A saved machine scope
- **WHEN** no OpenSpec skills are installed anywhere, `OPENSPEC_SKILLS_SCOPE` or the CLI's global config saves the scope `global`, the CLI is 2.1.0 or later, and the user adds Cursor
- **THEN** the plugin SHALL run `init --tools cursor` without `--scope`, so the saved choice applies

### Requirement: The skills scope is shown

Manage AI Tools and the OpenSpec Settings page SHALL show one read-only line saying where the project's OpenSpec skills are, as the CLI reads it: in this project, on this machine, or not installed, and SHALL say when `skillsScope: project` is recorded. On a project whose skills are only on the machine, Manage AI Tools SHALL offer, on CLI 2.1.0 or later, to install them into the project for tools the user picks, and SHALL offer no action below 2.1.0.

#### Scenario: Skills in the project
- **WHEN** a tool is set up in the project, by the CLI's own rule (its skills or its command files), and the project is not the home directory
- **THEN** the line SHALL read "Skills: in this project"

#### Scenario: Skills only on the machine
- **WHEN** the project has no skills of its own, and an OpenSpec skill is in any of the folders the CLI reads machine-wide skills from (`~/.agents/skills`, or a tool's own such as `~/.claude/skills`)
- **THEN** the line SHALL read "Skills: on this machine"
- **AND** with CLI 2.1.0 or later, Manage AI Tools SHALL offer "Install into this project"

#### Scenario: Picking the tools to install into the project
- **WHEN** the user chooses "Install into this project"
- **THEN** a tool list SHALL open with ticks set as the CLI's own picker sets them for a project with no configured tools: each tool detected in the project, and each tool the CLI detects as installed on the machine, except the "Other / Universal" entry
- **AND** the preferred AI tool SHALL also be ticked
- **AND** confirming SHALL run `init --tools <ticked ids> --scope project`, and confirming SHALL NOT be possible with no tool ticked

#### Scenario: Cancelling the tool list
- **WHEN** the user closes the tool list without confirming
- **THEN** no command SHALL run and nothing in the project or the home directory SHALL change

#### Scenario: Skills on the machine, older CLI
- **WHEN** the project's skills are only on the machine (in `~/.agents/skills/`, as the older CLI has no machine scope of its own) and the CLI is 2.0.x or 1.x
- **THEN** the line SHALL say the skills are installed for this machine, Manage AI Tools SHALL offer no install action, and the plugin SHALL NOT prompt to configure tools

#### Scenario: A recorded choice
- **WHEN** `openspec/config.yaml` holds `skillsScope: project`
- **THEN** the line SHALL also say the choice is recorded in `openspec/config.yaml`

#### Scenario: The line is read off the UI thread
- **WHEN** Manage AI Tools or Settings opens
- **THEN** the home directory SHALL be read off the UI thread, as the home-directory skills already are

#### Scenario: The home folder as a project
- **WHEN** the project is the home directory and its `.agents/skills/` holds OpenSpec skills
- **THEN** the line SHALL read "Skills: on this machine", as the CLI never counts the home folder's skills as a project's own

#### Scenario: The verdict is the CLI's
- **WHEN** the line is read for any layout the CLI was run on
- **THEN** with CLI 2.1.0 or later, "in this project" SHALL equal the CLI's own verdict that the project has skills of its own, and "on this machine" its verdict that machine-wide skills exist, for that release
