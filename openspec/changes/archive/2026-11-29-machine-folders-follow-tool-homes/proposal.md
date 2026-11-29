# Proposal

## Why

From CLI 2.1, OpenSpec reads machine-wide skills from the shared `~/.agents/skills` and from each agent's own machine folder (`readGlobalSkills`, `dist/core/global-skills.js`). When the plugin moves a machine-wide project into the project, it ticks the tools the CLI's picker detects as installed on the machine. Both lists come from the bundled `skills` package (1.8.1 in 2.1.0, 2.1.1 and 2.2.0, the same file in each, `dist/_chunks/remove.mjs`). Some of its folders move with the environment:

| Moved by | Skill folder | Machine marker |
|---|---|---|
| `CLAUDE_CONFIG_DIR`, `AUTOHAND_HOME`, `GROK_HOME`, `HERMES_HOME`, `VIBE_HOME` | `$VAR/skills`, else `~/.<tool>/skills` | `$VAR`, else `~/.<tool>` |
| `REASONIX_HOME` | `$REASONIX_HOME/skills`; else on Windows `%APPDATA%/reasonix/skills` (`~/AppData/Roaming` without `APPDATA`), elsewhere `~/.reasonix/skills` | the same folder without `skills` |
| `CODEX_HOME`, `SARVAM_HOME` | (Codex reads the shared folder) | `$VAR`, else `~/.codex` / `~/.sarvam` |
| `APPDATA`, `FLATPAK_XDG_CONFIG_HOME` | — | Zed also at `%APPDATA%/Zed` and `$FLATPAK_XDG_CONFIG_HOME/zed` |
| what exists | OpenClaw: `~/.openclaw/skills`, else `~/.clawdbot/skills`, else `~/.moltbot/skills`, by which folder exists | — |
| the home folder | every `~` above is `os.homedir()`: `HOME` on macOS and Linux, `USERPROFILE` on Windows | the same |
| `XDG_CONFIG_HOME` | the config-home folders, taken as given: an empty value means the default, but a value of spaces is used as is | the same |
| nothing | — | absolute paths checked on every platform: `/etc/codex` (Codex), `/Applications/ZCode.app`, `/Applications/MiniMax Code.app` |

The plugin ships both lists at their defaults (`openspec/machine-skills-folders.txt`, `openspec/machine-tool-markers.txt`), with only `XDG_CONFIG_HOME` followed, blank counting as unset, and the absolute markers dropped. It reads the variables and the home folder from the IDE process's own environment (`System.getenv`), while the CLI it runs gets the shell environment IntelliJ loads for child processes. And its home folder follows upstream's install rule (`USERPROFILE`, then `HOME`, `dist/core/shared/skill-paths.js`), not the `os.homedir()` these reads use. A relative value resolves against the CLI's working directory, the project. With any of these differing, the scope line ("on this machine") and the install ticks can differ from what the CLI decides.

## What Changes

- **Captures:** the capture scripts run the bundled package with each variable set (and with Windows' platform for Reasonix and Zed), and with OpenClaw's older folders present. They record which entry each one moves.
- **Shipped lists:** an entry can name the variable that moves it and its default, or alternatives by existence. The scripts write that from the captures.
- **Readers:** `HomeSkills.scan`'s machine-folder check and `MachineToolMarkers.installed` resolve each entry as the CLI does: from the environment the plugin gives the CLI (`GeneralCommandLine`'s default), under `os.homedir()`'s home, with relative values against the project, and with the absolute markers kept.
- **Contract tests** replay the captured folders and markers with each variable set.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `plugin-core`: the skills scope line and the install ticks follow the tool variables that move a machine folder.

## Impact

- **Code:** `MachineSkillFolders`, `MachineToolMarkers`, `HomeSkills`, `GlobalSkillsCache`, `InstallToolTicks`, `ManageAiToolsDialog.installIntoProject` (where the environment is read), a read-rule home beside `HomeDirectory`, the home-folder-as-project check, and the saved scope's global config folder (`SavedSkillsScope`, `GlobalConfigPaths`).
- **Scripts and resources:** `scripts/capture-scope-verdicts.py`, `scripts/capture-skills-scope.py`, the two shipped lists, and their fixtures.
- **Docs:** the `docs/cli-parity.md` known gap is closed; the fixture README and the CHANGELOG.
- **Compatibility:** no new platform API beyond the environment IntelliJ already loads for processes. Nothing changes when none of the variables is set.
