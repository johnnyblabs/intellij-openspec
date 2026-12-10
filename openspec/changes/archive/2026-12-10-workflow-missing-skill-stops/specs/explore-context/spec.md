## MODIFIED Requirements

### Requirement: Short handoff to an installed explore command or skill

When the explore instructions come from a tool's generated explore command or skill, clipboard and editor-tab delivery SHALL hand off what the user would type to run that tool's explore, plus the topic, instead of the expanded prompt, by upstream's rules: 1.7's on 1.x, 2.x's from 2.0.0, with no CLI the line the files show. With no generated explore file, the expanded prompt SHALL be used, unless the project's router skill comes from 2.3 or later: then Explore SHALL stop.

#### Scenario: A tool with a namespaced command
- **WHEN** a 1.x CLI is detected, the instructions came from Claude Code and its `.claude/commands/opsx/explore.md` exists
- **THEN** the handoff SHALL be `/opsx:explore` followed by the topic

#### Scenario: A tool with a flat command
- **WHEN** a 1.x CLI is detected and the instructions came from a tool whose explore command file is named `opsx-explore`, such as Cursor's `.cursor/commands/opsx-explore.md`
- **THEN** the handoff SHALL be `/opsx-explore` followed by the topic

#### Scenario: A skill only
- **WHEN** the tool has its explore skill but no explore command
- **THEN** the handoff SHALL be `/openspec-explore` followed by the topic, or the tool's own skill prefix where upstream defines one (Kimi Code `/skill:openspec-explore`, Codex `$openspec-explore`)

#### Scenario: A tool that names skills in plain words
- **WHEN** the tool is one upstream names skills for in plain words, because it has no slash surface (Rovo Dev, SourceCraft Code Assistant, GSD)
- **THEN** the handoff SHALL be `Use the openspec-explore skill with "<topic>"`, or `Use the openspec-explore skill.` with no topic

#### Scenario: Leftover commands under a 2.x CLI
- **WHEN** a 2.x CLI is detected and the tool has both its explore skill and a leftover 1.x explore command file
- **THEN** the handoff SHALL name the skill, as 2.x's own hint does, and SHALL use the command only when the tool has no explore skill

#### Scenario: No generated explore file
- **WHEN** the built-in default explore instructions are in use and no OpenSpec router skill from 2.3 or later is found
- **THEN** clipboard and editor-tab delivery SHALL hand off the expanded prompt, as before

#### Scenario: No explore workflow with a 2.3 router
- **WHEN** no tool has the explore workflow and the project's OpenSpec router skill comes from 2.3 or later
- **THEN** agent delivery (clipboard, editor tab, and the copy Direct API makes with no provider set) SHALL copy and open nothing and give the remedy for the cause: choose the workflows first when no OpenSpec profile is saved and the project has skills of its own; add explore to the profile, then Update OpenSpec…, when the saved profile leaves it out; Update OpenSpec… otherwise; with no CLI, that the CLI is needed. Direct API Explore SHALL keep the built-in default

#### Scenario: The notice says what was copied
- **WHEN** the short handoff is copied
- **THEN** the notice SHALL show the copied text and name the tool to paste it into
