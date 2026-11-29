## MODIFIED Requirements

### Requirement: The update preview presents the OpenSpec 2 migration

On CLI 2.0.0 or later, when the plan adds or updates `.agents/skills/.openspec-target` and deletes a tool-folder skill copy or a 1.x command file, the preview SHALL say the update migrates the project to OpenSpec 2. It SHALL group the shared-skill changes, the replaced tool-folder skill copies and the command-file deletes, each as one group regardless of tool, and SHALL show each tool-folder skill link as a link to its shared skill.

#### Scenario: Migration plan from a 1.x project
- **WHEN** the dry run of a project set up by CLI 1.17.0 for Claude and Cursor runs on CLI 2.0.0, 2.1.0 or 2.1.1
- **THEN** the preview SHALL show the migration banner
- **AND** it SHALL list the shared skills, the replaced skill copies and the command files each in its own group, whichever tool value the CLI gave the changes

#### Scenario: A 1.x project that already had a shared folder
- **WHEN** a project set up by CLI 1.17.0 for Claude and Codex is previewed on a 2.x CLI, whose plan updates the existing `.agents/skills/.openspec-target`
- **THEN** the preview SHALL show the migration banner

#### Scenario: Nested command folders
- **WHEN** the plan deletes `.claude/commands/opsx/apply.md` or `.gemini/commands/opsx/apply.toml`
- **THEN** the preview SHALL list it in the command-files group

#### Scenario: Command files of an older 1.x release
- **WHEN** the plan deletes a 1.x command file that only an older 1.x release wrote, such as Kilo Code's `.kilocode/workflows/opsx-apply.md` (up to 1.13.1) or Qwen's `.qwen/commands/opsx-apply.toml` (up to 1.6.0), which the plan lists when every legacy file is unedited
- **THEN** the preview SHALL list it in the command-files group, as for any release's command file

#### Scenario: A tool-folder link
- **WHEN** the plan adds a tool-folder entry such as `.claude/skills/openspec-explore` with no file extension
- **THEN** the preview SHALL show it as a link to `.agents/skills/openspec-explore`

#### Scenario: Not a migration
- **WHEN** the plan neither adds nor updates `.agents/skills/.openspec-target`, or deletes no tool-folder skill copy or command file
- **THEN** the preview SHALL show no migration banner and SHALL group changes by tool as before

#### Scenario: A 1.x CLI moving a former tool folder
- **WHEN** CLI 1.17.0 plans to move a 1.6-era Antigravity project's skills from `.agent/` to `.agents/`, adding the marker and deleting the old copies
- **THEN** the preview SHALL show no migration banner, because the update doesn't move the project to OpenSpec 2

### Requirement: Files OpenSpec can't confirm as its own are named before the update removes them

When the plan deletes or updates a file in an OpenSpec skill folder that OpenSpec can't confirm it generated, the preview SHALL name each such file and warn that the update deletes or overwrites it and keeps no copy. Apply SHALL stay disabled until the user confirms they have backed the files up. The warning SHALL depend on the plan alone, not on whether it is a migration.

#### Scenario: Edited copy on CLI 2.1
- **WHEN** a 1.17.0 project's `.claude/skills/openspec-explore/SKILL.md` has a line the user added and the CLI is 2.1.0 or 2.1.1
- **THEN** the preview SHALL name that file in the warning and SHALL keep Apply disabled until the backed-up confirmation is ticked

#### Scenario: Edited copy on CLI 2.0.0
- **WHEN** the same project is previewed on CLI 2.0.0, whose plan doesn't delete the edited copy
- **THEN** the preview SHALL show no warning

#### Scenario: A project CLI 2.0.0 already migrated
- **WHEN** CLI 2.0.0 kept an edited `.cursor/skills/openspec-explore/SKILL.md` and a 2.1 plan now deletes it
- **THEN** the preview SHALL name that file in the warning

#### Scenario: A file beside a skill
- **WHEN** the plan deletes `notes.md` in a tool folder's `openspec-explore` skill folder
- **THEN** the preview SHALL name that file in the warning, while operating-system junk files SHALL NOT be named

#### Scenario: An overwritten copy
- **WHEN** on CLI 2.1 the plan updates an edited copy that the CLI writes in place of a link, such as Eve's `agent/skills/openspec-explore/SKILL.md`
- **THEN** the preview SHALL name that file in the warning

#### Scenario: A skill of the user's own in the shared folder
- **WHEN** on CLI 2.1 or later the plan updates a `.agents/skills/openspec-<name>/SKILL.md` whose front matter lacks the `metadata.author: openspec` that every OpenSpec release writes
- **THEN** the preview SHALL name that file in the warning, because the update overwrites it without saying so

#### Scenario: A file reached through a former tool folder's link
- **WHEN** CLI 2.0.0 plans to delete a skill file through a per-skill link in a former tool folder such as `.kimi/skills/`
- **THEN** the preview SHALL judge the shared copy at its own path, which the same plan rewrites, and SHALL NOT name the linked path

#### Scenario: Unedited files
- **WHEN** every file the plan deletes or updates in a skill folder is a released OpenSpec file, or still equals the project's shared copy apart from upstream's per-tool front-matter difference
- **THEN** the preview SHALL show no warning, and Apply SHALL depend only on the plan's failures

#### Scenario: Unreadable file
- **WHEN** a skill-folder file the plan deletes can't be read
- **THEN** the preview SHALL name it in the warning
