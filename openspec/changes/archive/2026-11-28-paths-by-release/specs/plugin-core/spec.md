## ADDED Requirements

### Requirement: Skill and command paths follow the release

The plugin SHALL look for a tool's skills and command files where the detected CLI release's `init` writes them. A path that changed between releases SHALL follow the detected release. With no CLI detected, the newest release's paths SHALL apply, as before.

#### Scenario: Codex before 1.8
- **WHEN** the CLI is 1.3 to 1.7 and the plugin looks for Codex's explore skill
- **THEN** it SHALL look in `.codex/skills/openspec-explore/SKILL.md`, and from 1.8 in `.agents/skills/openspec-explore/SKILL.md`

#### Scenario: Antigravity before 1.11
- **WHEN** the CLI is older than 1.11 and the plugin looks for Antigravity's explore skill or command
- **THEN** it SHALL look under `.agent/` (`.agent/skills/`, `.agent/workflows/opsx-explore.md`), and from 1.11 under `.agents/`

#### Scenario: Kilo Code before 1.13.2
- **WHEN** the CLI is older than 1.13.2 and the plugin looks for Kilo Code's explore command
- **THEN** it SHALL look in `.kilocode/workflows/opsx-explore.md`, and from 1.13.2 in `.kilo/command/opsx-explore.md`

#### Scenario: Qwen, Kimi and Devin before 1.7
- **WHEN** the CLI is older than 1.7
- **THEN** Qwen's explore command SHALL be `.qwen/commands/opsx-explore.toml` (`.md` from 1.7), Kimi's skills SHALL be in `.kimi/skills/` (`.kimi-code/skills/` from 1.7), and Devin's command SHALL be Windsurf's `.windsurf/workflows/opsx-explore.md` (`.devin/workflows/` from 1.7)

#### Scenario: Trae before 1.6
- **WHEN** the CLI is older than 1.6
- **THEN** Trae SHALL have no command file, as those releases write none

#### Scenario: Every captured release
- **WHEN** `init` is run for each tool on a captured release, with each delivery mode that release has
- **THEN** every explore skill and command file it writes in the project SHALL be the path the plugin gives for that tool on that release, and each path the plugin gives SHALL be one `init` wrote
- **AND** a file it writes in the home directory SHALL be the plugin's for a global-only tool, or one recorded as a deliberate difference (Codex's prompts on 1.3–1.6)
