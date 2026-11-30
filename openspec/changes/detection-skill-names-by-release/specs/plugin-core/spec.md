## ADDED Requirements

### Requirement: 2.x detection counts only the release's skill names

Under 2.x rules, the plugin SHALL count a skill as OpenSpec's only under a name the detected CLI release uses. This applies wherever detection looks for one: a tool's home skills folder (2.0 only), a tool's own skills folder, a listed tool's presence, a tool folder's links into `.agents/skills`, and the tool inferred for an unlisted shared folder. The `openspec` router SHALL count from 2.2.0. With no CLI detected, the newest release's names SHALL apply.

#### Scenario: The router alone for a tool listed with its own files
- **WHEN** the list marks Claude `own-files` and `.claude/skills` holds only the router, as a skill file, a link to `.agents/skills/openspec`, or a link whose target is gone
- **THEN** Claude SHALL NOT show as set up on 2.0.0 to 2.1.1, and SHALL on 2.2.0, matching the CLI's captured verdicts

#### Scenario: The router alone in an unlisted tool's own skills folder
- **WHEN** the list names another tool and a tool's own `skills` detection path holds only the router
- **THEN** the tool SHALL NOT be detected from that folder on 2.0.0 to 2.1.1, and SHALL be on 2.2.0, matching the CLI's captured verdicts

#### Scenario: The router alone in a home skills folder on 2.0
- **WHEN** the detected CLI is 2.0.0 and MiniMax Code's home skills folder holds only the router
- **THEN** MiniMax Code SHALL NOT be detected, as 2.0.0 does not know the router's name

#### Scenario: The router alone in an unlisted shared folder
- **WHEN** no list names a tool and `.agents/skills` holds only the router, in the wording 2.2.0 writes
- **THEN** no tool SHALL be inferred for the folder on any 2.x release, matching the CLI's captured verdicts

#### Scenario: A lock file that records only the router
- **WHEN** no list names a tool, `.agents/skills` holds the router, and `skills-lock.json` records only `openspec` from OpenSpec
- **THEN** no tool SHALL be inferred on 2.1.1, and the `agents` tool SHALL be on 2.2.0, matching the CLI's captured verdicts

#### Scenario: No CLI detected
- **WHEN** no CLI is detected and 2.x rules apply from what is on disk
- **THEN** the router SHALL count as an OpenSpec skill, as on the newest release
