## MODIFIED Requirements

### Requirement: Skill lookup across the shared folder, tool folders and the home directory

To find a tool's OpenSpec skill, the plugin SHALL search the folders the detected CLI release counts for that tool (with no CLI, the project's line as its files show it), in that release's order, with its owner, listing, link-shape and alias rules. Releases 1.8 to 2.0.0 count MiniMax Code's home folder too. On 2.1 or later the plugin SHALL then search the machine folder upstream installs the tool's skills to. Explore, Revise, Continue and the panel SHALL use this lookup.

#### Scenario: A folder the detected release doesn't count
- **WHEN** a tool's skill exists only in a folder that the detected CLI release's own set-up check doesn't count for that tool
- **THEN** the lookup SHALL NOT find it, so a handoff never names a skill the CLI doesn't consider installed

#### Scenario: Two copies
- **WHEN** on CLI 2.1 or later a tool's skill exists both in its link folder and in the listed shared folder, as two different files
- **THEN** the lookup SHALL take the copy the CLI's own version check reads first: the link folder's on 2.1 and later

#### Scenario: Skills-only tool on 2.x
- **WHEN** Cursor is listed in the tool list, its skill exists only in `.agents/skills/openspec-explore/SKILL.md`, and the project has no `.cursor` folder
- **THEN** the explore handoff SHALL resolve to Cursor with the invocation `/openspec-explore`

#### Scenario: Linked tool on 2.x
- **WHEN** `.claude/skills/openspec-explore` is a link to `.agents/skills/openspec-explore`
- **THEN** the lookup SHALL find the skill through the link and resolve to Claude Code

#### Scenario: 1.x layout unchanged
- **WHEN** a project holds a 1.x copy of the skill under the tool's own skills folder and no `.agents/skills`
- **THEN** the lookup SHALL find that copy, as before

#### Scenario: Machine-wide skills
- **WHEN** the project has no OpenSpec skill and the home directory holds `.agents/skills/openspec-explore/SKILL.md`, or a tool's linked `.claude/skills/openspec-explore`
- **THEN** on CLI 2.1 or later the lookup SHALL find the skill in the machine folder upstream installs that tool's skills to: `~/.agents/skills` for a tool that reads the shared folder itself, otherwise the tool's own, such as `~/.claude/skills`

#### Scenario: The shared copy is not an unlisted tool's
- **WHEN** on CLI 2.x `.agents/skills/.openspec-target` lists only Cursor, and the shared skill exists
- **THEN** the lookup SHALL NOT resolve the skill to another tool, including a tool whose own folder is `.agents`, so a handoff never names a tool the project didn't set up
