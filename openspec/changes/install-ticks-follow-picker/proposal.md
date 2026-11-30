# Proposal

## Why

"Install into this project" opens a tool list in place of the CLI's own `init` picker, and then runs `init --tools <ticked> --scope project`. The plugin ticks every tool it finds in the project and on the machine, and the preferred AI tool too. The CLI's picker doesn't. It ticks detected tools only in a first-time setup (`!extendMode && configuredToolIds.size === 0`, `dist/core/init.js:609`). Once `openspec/` exists, it ticks only the tools set up in the project, and lists the detected ones first, unticked. Captures through a pseudo-terminal on 2.1.0, 2.1.1 and 2.2.0 show this.

The plugin also differs in what it counts:
- **Set up:** the picker counts upstream's `getToolStates`, not the set-up status Manage AI Tools shows. A command file doesn't count, and both tools sharing a folder do.
- **Detected:** the picker also counts the installer's checks in the project: `.jazz`, `.replit`, `.promptscript`, `agent/` with an `eve` dependency, and `data/skills`.
- **Detection rules:** the plugin used the disk's rules and the newest skill names, not the installed CLI's, and listed Amazon Q, which 2.x doesn't have.

The linked tracker entry tracks this.

## What Changes

- The list is ticked and ordered as the CLI's picker is for that project:
  - tools set up in the project, by upstream's `getToolStates` rule, are ticked and listed first;
  - tools detected in the project or installed on the machine come next, labelled "(detected)";
  - the rest follow.
- Detected tools are ticked only where the picker ticks them: a project with no `openspec/` folder and no tool set up.
- **The preferred AI tool is no longer ticked.** The CLI has no such concept. The tool still appears, and the user ticks it as any other.
- Detection for the list follows the installed CLI's release: its rules, its skill names and its tools.
- The installer's project checks join the marker list: `project` and `projectDependency:<name>` markers, captured with the machine ones.
- The list's explanation says that detected tools are listed first and marked, so an empty list with Install disabled isn't a dead end.
- New captures: `scripts/capture-install-picker.py` runs `openspec init --scope project` in a pseudo-terminal and records each layout and what the picker selects and lists first. The ten layouts cover a machine-wide project, one with a tool set up, first-time setups with and without a set-up tool and with the installer's project checks, a router-only lock file, the installer's project checks, a shared-folder pair, a tool the list names with no skill, and a command file alone. `capture-skills-scope.py` now probes the installer's project paths too.
- The known gap in `docs/cli-parity.md` is closed. `docs/feature-reference.md` describes the new ticks.

## Capabilities

### New Capabilities

### Modified Capabilities

- `plugin-core`: the "Picking the tools to install into the project" scenario follows the CLI's picker: what is ticked, in what order, and by which release's detection.

## Impact

- `services/InstallToolTicks.java`: ticks, order and labels, with a port of `getToolStates` built on `Detector2x`.
- `services/MachineToolMarkers.java`, `CliMachineEnvironment.java`, `openspec/machine-tool-markers.txt`: the project markers and the `eve` dependency check.
- `dialogs/InstallToolListDialog.java`: the "(detected)" label.
- `dialogs/ManageAiToolsDialog.java`: passes the CLI version, and stops passing the preferred tool.
- `fixtures/cli/<v>/install-picker/` on 2.1.0, 2.1.1 and 2.2.0, with a contract test.
- The diff touches `dialogs/`, so the PR waits for the maintainer's uiSmoke run.
- No new platform API, so IntelliJ 2024.2+ compatibility is unaffected.
