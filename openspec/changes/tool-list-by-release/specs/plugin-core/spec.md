## MODIFIED Requirements

### Requirement: Tool list in the shared skills folder

Everywhere the plugin reads `.agents/skills/.openspec-target`, it SHALL read it as the detected CLI release does. Below 1.8 the file SHALL name nothing. On 1.8–1.17 the whole trimmed file SHALL be the `.agents` folder's owner marker. From 2.0.0 it SHALL be a tool list, one tool per line, ids the release lacks skipped; from 2.1.0 ids SHALL go through upstream's aliases. With no CLI it SHALL be read the newest way, without the inference.

#### Scenario: Several tools listed
- **WHEN** the CLI is 2.x and the file holds `claude own-files`, `cursor` and `github-copilot` on separate lines
- **THEN** the list SHALL be `claude`, `cursor` and `github-copilot`, with only `claude` marked as having files of its own

#### Scenario: A 1.x marker
- **WHEN** the CLI is 1.8 to 1.17 and the file holds `codex`
- **THEN** the `.agents` folder's owner SHALL be Codex

#### Scenario: A 1.x marker that names no tool of the shared folder
- **WHEN** the CLI is 1.8 to 1.17 and the file is empty, holds `claude` (whose skills folder is not `.agents`), or holds `claude` and `cursor` on separate lines
- **THEN** the marker SHALL name no tool, and for skill lookup the owner SHALL be inferred as that release infers it: Codex from a skill written in Codex's syntax, otherwise `agents`

#### Scenario: Before 1.8
- **WHEN** the CLI is older than 1.8.0
- **THEN** the file SHALL name no tool, as those releases don't read it

#### Scenario: An alias and an unknown id
- **WHEN** the CLI is 2.1.0 or later, a line names an id upstream maps to another (such as `windsurf`), and another line names an id no tool has
- **THEN** the alias SHALL resolve to its current id and the unknown line SHALL be skipped

#### Scenario: An alias under CLI 2.0
- **WHEN** the CLI is 2.0.x and the file holds `windsurf`
- **THEN** the list SHALL name no tool, as 2.0 resolves no aliases and its registry has no `windsurf`

#### Scenario: Whitespace as the CLI trims it
- **WHEN** the file starts with a byte-order mark or a line ends with a non-breaking space
- **THEN** they SHALL be trimmed, as the CLI trims them

#### Scenario: Tokens under 2.x
- **WHEN** the CLI is 2.x and a tab follows the id on a line
- **THEN** the tab SHALL end the id, as any whitespace separates tokens

#### Scenario: Empty or unreadable list under 2.x rules
- **WHEN** the CLI is 2.x and the file is empty, unreadable, or names no known tool
- **THEN** the owner SHALL be inferred, as upstream does, from the invocation syntax of a skill file that is exactly one an OpenSpec release generated, and then, from 2.1.1, from a `skills-lock.json` recording OpenSpec's skills
- **AND** a skill file a user wrote SHALL NOT decide the owner

#### Scenario: Every reader follows the release
- **WHEN** a CLI is detected and the file is read for detection, set-up status, skill lookup, a workflow's invocation, or the explore prompt
- **THEN** each SHALL read it by that release's rules: on 2.x the list, with the inference when it names no tool; on 1.8 to 1.17 the owner rule that reader's upstream counterpart uses

#### Scenario: No CLI
- **WHEN** no CLI is detected, including when a tool is added without it
- **THEN** the file SHALL be read the newest way, as a list, without the inference
