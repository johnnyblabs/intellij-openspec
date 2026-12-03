## MODIFIED Requirements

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

#### Scenario: An edited shared skill a 2.x release wrote
- **WHEN** on CLI 2.0.0 or later the plan updates a shared `SKILL.md` in `.agents/skills/`, the router's `openspec/SKILL.md` included, that CLI 2.0.0, 2.1.0, 2.1.1, 2.2.0 or 2.3.0 wrote and the user then edited, so it is in neither upstream's released set nor the captured 2.x set
- **THEN** the preview SHALL name that file in the warning, because the update overwrites it and keeps no copy
- **AND** on CLI 2.0.0, whose plan also notes the edited skill, the file SHALL be named in the warning as well as in that note

#### Scenario: A file reached through a former tool folder's link
- **WHEN** CLI 2.0.0 plans to delete a skill file through a per-skill link in a former tool folder such as `.kimi/skills/`
- **THEN** the preview SHALL judge the shared copy at its own path, which the same plan rewrites, and SHALL NOT name the linked path

#### Scenario: Unedited files
- **WHEN** every file the plan deletes or updates in a skill folder is a released OpenSpec file (one in upstream's released set, or a skill file a 2.x release writes into the shared folder, as captured from that release), or still equals the project's shared copy apart from upstream's per-tool front-matter difference
- **THEN** the preview SHALL show no warning, and Apply SHALL depend only on the plan's failures

#### Scenario: Unreadable file
- **WHEN** a skill-folder file the plan deletes can't be read
- **THEN** the preview SHALL name it in the warning

### Requirement: The update preview covers the CLI 2.2 router skill

From CLI 2.2.0 the update plan also writes the `openspec` router skill and its `references/` files. The preview SHALL show a tool folder's router entry as a link where the CLI writes a link, and SHALL warn about an edited router file the update would overwrite, as it does for the workflow skills. A router file the plan deletes, such as the reference 2.3.0 no longer generates, SHALL be at risk only when the user edited it.

#### Scenario: Router link shown as a link
- **WHEN** a 2.2.0 plan adds `.claude/skills/openspec` with no file extension
- **THEN** the preview SHALL show it as a link to `.agents/skills/openspec`

#### Scenario: Edited router reference at risk
- **WHEN** a 2.2.0 plan overwrites a router file the user edited, such as `.agents/skills/openspec/references/answers.md`
- **THEN** the preview SHALL list it among the edited files the update would replace

#### Scenario: Dropped router reference as a release wrote it
- **WHEN** a 2.3.0 plan for a project set up by 2.2.0 deletes `.agents/skills/openspec/references/without-skills.md` as 2.2.0 wrote it
- **THEN** the preview SHALL NOT list it among the edited files

#### Scenario: Edited dropped router reference at risk
- **WHEN** a 2.3.0 plan deletes `.agents/skills/openspec/references/without-skills.md` after the user edited it
- **THEN** the preview SHALL list it among the edited files the update would delete
