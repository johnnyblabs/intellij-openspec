# Proposal

## Why

Manage AI Tools and Settings show where a project's OpenSpec skills are ("in this project", "on this machine", or "not installed"), and Add picks its `--scope` from the same verdict. The plugin worked that verdict out itself. Upstream (2.1.0–2.2.0) decides it with two functions in `dist/core/global-skills.js`, and the plugin differed from them in three ways:

- **Machine skills.** The plugin read only `~/.agents/skills`. Upstream's `readGlobalSkills` reads every folder of its `globalDirectories()`: the shared folder and each agent's own (`~/.claude/skills`, `$XDG_CONFIG_HOME/goose/skills`, 55 in all).
- **The home folder.** The plugin read the home folder, as a project, as "in this project". Upstream's `projectHasOwnSkills` is never true there.
- **A project's own skills.** The plugin looked for skill files. Upstream counts tools set up in the project (`getConfiguredTools`), so command files count too.

Found by the full parity sweep. Tracked in the linked tracker entry.

## What Changes

- **"In this project" is upstream's `projectHasOwnSkills`.** It is never true in the home folder. Otherwise it is true when any tool is set up in the project by the plugin's port of `getConfiguredTools`, project-only.
- **"On this machine" is upstream's `readGlobalSkills`.** It is true when a skill the detected release names is in any of the CLI's machine skill folders. The plugin ships the folder list, captured from the CLI.
- **Set-up rows follow the same rule.** Whether Configure installs for the machine already reads `projectHasOwnSkills`; it now uses the project-only verdict.
- **The home folder is left to the CLI.** There a plain `init` refuses ("This is your home folder, where the global skills live", captured on 2.1.0–2.2.0). Add and Configure run that plain `init` and show the refusal; they don't route around it with `--scope project`, which would write the machine folders every project reads. Before, the plugin passed `--scope project` there.
- **A saved `global` scope is respected.** With no skills anywhere, Add still passes `--scope project` (the plugin's own choice), unless `OPENSPEC_SKILLS_SCOPE` or the CLI's global config saves `global`: then it passes no scope.
- **Below 2.1 nothing changes on the machine side.** The older CLI has no machine scope and no home-folder rule; the line keeps reading `~/.agents/skills` only, and a tool set up in the home folder counts as the project's own.
- **The line drops its folder.** It reads "Skills: in this project" and "Skills: on this machine", since machine skills can be in a tool's own folder.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `plugin-core`: the skills scope shown, and the scope Add passes, follow the CLI's own verdict.

## Impact

- **Code:**
  - `AiToolDetectionService.projectHasOwnSkills` and `skillsScope`;
  - `HomeSkills.holdsAnyOnMachine`, and the new `MachineSkillFolders` with its shipped `openspec/machine-skills-folders.txt`;
  - `ProjectSkillsScope`, `SkillsScopeLine`, and `ManageAiToolsDialog.addArgs`.
- **Fixtures:** `scripts/capture-scope-verdicts.py` runs upstream's functions over every captured layout (`scope-verdict.json`) on 2.0.0–2.2.0, and records `globalDirectories()` (`machine-wide/global-directories.json`).
- **Tests:** `ProjectSkillsScopeContractTest` replays every verdict through the service.
- **UI:** the line's wording. Covered by the release's uiSmoke run.
- **Platform:** none; IntelliJ 2024.2+ support is unaffected.
