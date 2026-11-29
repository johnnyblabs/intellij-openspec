# Proposal

## Why

Before an OpenSpec 2.x `update`, the plugin previews the CLI's own plan (`openspec update --dry-run --json`). It groups the shared skills, the replaced tool-folder copies and the 1.x command files, shows each tool-folder link, and names files OpenSpec can't confirm as its own before they're lost. `UpdateMigration` classifies the plan's changes. Until now the captures that check it were 1.17.0 projects updated by each 2.x release. The full CLI parity sweep found three things nothing captured, and the linked tracker issue records them. Captures on 2.0.0, 2.1.1 and 2.2.0 now show what upstream does:

| Case | What upstream does | What the plugin did |
|---|---|---|
| A project last set up by 1.13.1 for Kilo Code, or by 1.6.0 for Qwen | The plain plan deletes the old `.kilocode/workflows/opsx-*.md` or `.qwen/commands/opsx-*.toml` files, tagged `openspec`, when every one is unedited. One edited file holds the whole cleanup back (note `legacy-artifacts`) until `--force`. Since 1.17.0, `legacy-cleanup.js` lists every 1.x release's command paths. | It showed the deletes as ordinary changes, outside the command-files group, because its command-file list held only the newest 1.x paths. |
| A skill of the user's own at an OpenSpec name in `.agents/skills/` | 2.0.0 keeps it, through a `keep <name>` line in the tool list (`readKeptSharedSkills`, `dist/core/shared-skill-target.js`). From 2.1.0 that is gone and the plan overwrites the skill without a note (captured on 2.1.1 and 2.2.0; for 2.1.0 inferred from the source, which has no `readKeptSharedSkills`). | No warning: a shared skill without `generatedBy` counted as "can't judge". |
| Per-skill links in a former tool root (`.kimi/skills/` into `.agents/skills/`) | 2.0.0 deletes through the links, then rewrites the shared copies. From 2.1.0 a linked source is skipped (2.1.0 `migration.js:181`). Nothing is lost that the plan doesn't also rewrite at the shared path. | Correct by result: the shared copy is judged at its own path. |

## What Changes

- **Captures** with `scripts/capture-update-migration-fixtures.py`, which gains a seed release per case and a case filter. The new cases run on 2.0.0, 2.1.1 and 2.2.0, the offline releases; 2.1.1 has 2.1.0's rules.
  - `kilocode-1131`, `kilocode-1131-edited`, `qwen-160` and `qwen-160-edited`;
  - `former-root-link` and `former-root-link-edited` (Kimi);
  - `shared-own-skill`, beside 2.0.0's.
- **The command-file list** is built from every 1.x release's command paths (the release-aware `AiToolRegistry.commandPath`), in each tool's folder and its former one.
- **The at-risk rule:** a shared-folder `SKILL.md` that isn't a released file and lacks the `metadata.author: openspec` every release writes is at risk.
- **Contract tests** replay the new cases against each plan and what the applied update did, with the case list guarded exactly.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `cli-update`:
  - the migration preview counts a 1.x command file of any 1.x release as a command file;
  - the at-risk warning names a skill of the user's own in the shared folder.

## Impact

- **Code:** `UpdateMigration.commandPaths()` and its shared-folder at-risk rule.
- **Scripts and fixtures:** the capture script, and `fixtures/cli/<v>/update-migration/<case>/` for the new cases.
- **Tests:** the update-migration contract tests.
- **Docs:** the `docs/cli-parity.md` `UpdateMigration` row, the fixture README, the CHANGELOG.
- **Compatibility:** no platform API change. The preview changes for projects with old Kilo Code or Qwen command files, and for a shared folder holding a skill of the user's own.
