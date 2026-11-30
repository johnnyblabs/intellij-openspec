## MODIFIED Requirements

### Requirement: The skills scope is shown

Manage AI Tools and the OpenSpec Settings page SHALL show one read-only line saying where the project's OpenSpec skills are, as the CLI reads it: in this project, on this machine, or not installed, and SHALL say when `skillsScope: project` is recorded. On a project whose skills are only on the machine, Manage AI Tools SHALL offer, on CLI 2.1.0 or later, to install them into the project for tools the user picks, and SHALL offer no action below 2.1.0.

#### Scenario: Skills in the project
- **WHEN** a tool is set up in the project, by the CLI's own rule (its skills or its command files), and the project is not the home directory
- **THEN** the line SHALL read "Skills: in this project"

#### Scenario: Skills only on the machine
- **WHEN** the project has no skills of its own, and an OpenSpec skill is in any of the folders the CLI reads machine-wide skills from (`~/.agents/skills`, or a tool's own such as `~/.claude/skills`)
- **THEN** the line SHALL read "Skills: on this machine"
- **AND** with CLI 2.1.0 or later, Manage AI Tools SHALL offer "Install into this project"

#### Scenario: A machine folder moved by a tool's variable
- **WHEN** the project has no skills of its own, a variable that moves a tool's machine folder is set in the environment the plugin gives the CLI (`CLAUDE_CONFIG_DIR`, `AUTOHAND_HOME`, `GROK_HOME`, `HERMES_HOME`, `VIBE_HOME` or `REASONIX_HOME`), and an OpenSpec skill is in that moved folder
- **THEN** the line SHALL read "Skills: on this machine", and a skill left only at the folder's default spot SHALL NOT count

#### Scenario: The home folder and the environment are the CLI's
- **WHEN** the machine folders are read
- **THEN** they SHALL be read from the environment the plugin gives the CLI it runs, under the home folder that CLI reads (`HOME` on macOS and Linux, `USERPROFILE` on Windows), with a relative value resolved against the project

#### Scenario: Picking the tools to install into the project
- **WHEN** the user chooses "Install into this project"
- **THEN** a tool list of the detected release's tools SHALL open ticked and ordered as the CLI's own picker is for that project: tools set up in the project by the picker's rule (a skill of the release's in a folder the tool reads, or listed and present; command files don't count) ticked and first, then tools detected in the project or by the installer's checks of the machine and the project, marked as detected, then the rest
- **AND** tools the installer treats as universal SHALL NOT count as detected by its checks
- **AND** detected tools SHALL be ticked only where the CLI's picker ticks them, when the project has no `openspec/` folder and no tool is set up; with `openspec/` present, no detected tool SHALL be ticked, matching the CLI's captured picker
- **AND** a tool's machine marker SHALL be read where the CLI reads it: under the CLI's home folder, moved by its variable (`CLAUDE_CONFIG_DIR`, `CODEX_HOME`, `SARVAM_HOME`, ...), Zed's also under `APPDATA` and `FLATPAK_XDG_CONFIG_HOME` when set, Reasonix's under `%APPDATA%` on Windows, and the absolute paths the CLI checks (`/etc/codex`)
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
