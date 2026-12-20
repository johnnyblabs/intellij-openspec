## Why

OpenSpec 2.4.1 records the team's skills choice from `init`. When `init --scope project` sets up at least one tool, it writes `skillsScope: project` into the project's OpenSpec config, a committed file, and prints `Saved "skillsScope: project". Commit openspec/config.yaml to share this choice with your team.` (`rememberProjectSkillsAndReport`, `core/init.js`). The CLI rewrites the whole file through its YAML library, so its formatting can change (captured: `schema: spec-driven  # ours` becomes `schema: spec-driven # ours`). Only the `--scope` flag triggers this: `OPENSPEC_SKILLS_SCOPE=project` alone installs in the same place and records nothing ("Machine defaults … don't choose a scope for the team"). 2.4.0 records nothing.

In 2.4.1, `init`'s own choice of scope (`resolveSkillScope`) also reads that setting (`keepsProjectSkills`) before `OPENSPEC_SKILLS_SCOPE` and the global config.

The plugin passes `--scope project` from four places:
- Initialize, with the detected tools;
- Manage AI Tools' **Install into this project**;
- Manage AI Tools' **Add**, and **Configure** through the same command, when the project keeps its own skills or has none anywhere.

On 2.4.1 each would edit the committed config without a word. Only Install is the user choosing project scope; the others are the plugin's own default. The plugin's prediction of where `init` installs (`installsForMachine`, `addArgs`, `SavedSkillsScope`) also ignores the saved setting, so on 2.4.1 a project that records `skillsScope: project` but has no skills yet is shown as installing for the machine, and the CLI installs into the project.

## What Changes

- **Only Install records the choice.** Initialize, Add and Configure give the project scope through `OPENSPEC_SKILLS_SCOPE=project` alone, without `--scope`. That installs in the same place on every release from 2.1.0 (captured on 2.1.0, 2.4.0 and 2.4.1) and never edits the config. Install into this project keeps `--scope project`: the user chose to keep the skills in the project.
- **Install says it first.** On 2.4.1 and later, the Install tool list says that OpenSpec will save `skillsScope: project` in the config file the CLI edits (`config.yaml`, else `config.yml`), for the team to commit, and that the file may be reformatted. It says nothing when:
  - the setting already reads `project`, an alias included;
  - the config points to a store and `openspec/` has neither `specs/` nor `changes/`, where the CLI skips the save;
  - the release is below 2.4.1.
- **Install reports what happened.** The result shows the CLI's own line: the save and the file to commit, the reason it couldn't save (a `skillsScope` with an anchor or alias whose value isn't `project`, a config that can't be written), or the skip for a store. The save comes with **Open config file**; the other two are warnings. The config is refreshed in the IDE. A run where a tool fails saves nothing, and the result shows only the failure.
- **Follow the saved setting.** From 2.4.1, `skillsScope: project` in the project's config, read as the CLI reads it (`config.yaml`, else `config.yml`; exactly `project`; a file that doesn't parse records nothing), sends `init` to the project before the environment and the global config. Manage AI Tools' rows and Add's command follow it. `SavedSkillsScope` and `OpenSpecConfig` are corrected to say so.

## Notes

- **Update** doesn't record the setting from the plugin on 2.4.0 or 2.4.1: the CLI saves it only when it can prompt, and the plugin runs `update` with prompts off.
- **A recorded setting in the home folder:** 2.4.1 has no home-folder exception for it, so `init` there installs into the folder. Manage AI Tools already runs a plain `init` in the home folder and lets the CLI decide.
- **The CLI's skip and couldn't-save lines** end "Update may ask again". They are shown as the CLI prints them; it refers to `openspec update` run in a terminal.

## Capabilities

### Modified Capabilities
- `plugin-core`: "Adding a tool keeps the project's skills scope" gives the scope through the environment, and follows a saved project setting from 2.4.1. "Recorded skills scope is read, never written" says Install's 2.4.1 `init` records it, and that the plugin says so before and after.

## Impact

- `util/CliCommands.java` (an `init` that gives the project scope through the environment only), `services/SavedSkillsScope.java`, `services/AiToolDetectionService.java` (`installsForMachine`), `dialogs/ManageAiToolsDialog.java` (`addArgs`, the Install result), `dialogs/InstallToolListDialog.java` (the notice), `scaffolding/ScaffoldingService.java` (Initialize), `dialogs/SkillsScopeLine.java` (`config.yml`), `model/OpenSpecConfig.java` (Javadoc).
- Captures: `scripts/capture-skills-scope.py` gains an `init-records` group on 2.4.0 and 2.4.1.
- `docs/cli-parity.md` (a port row for the saved scope), `CHANGELOG.md`.
- UI: Manage AI Tools' Install list and its result, so the PR waits for the maintainer's uiSmoke run.
