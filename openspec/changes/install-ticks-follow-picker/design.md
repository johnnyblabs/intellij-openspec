# Design

## Context

Upstream's `getSelectedTools` (`dist/core/init.js:596-690`) is the same on 2.1.0, 2.1.1 and 2.2.0. It works like this:
- It takes `getAvailableTools` for the project and adds every tool whose installer agent is found on the machine (`detectAgents`, not `universal`).
- `preSelected` is `configured || (shouldPreselectDetected && detected)`, where `shouldPreselectDetected` is `!extendMode && no tool configured`, and `extendMode` means `openspec/` exists.
- It sorts configured tools first, then detected ones, then the rest. The sort is stable over `getToolsWithSkillsDir()`.
- It labels unticked rows "(configured)" or "(detected)".

`InstallToolTicks.rows` ticks the project's detected tools (under `DetectionRules.fromDisk`), the machine markers and the preferred tool. It orders ticked tools first.

## Goals / Non-Goals

**Goals:**
- The list's ticks and order equal the picker's on every captured layout and release.
- The list's detection uses the installed CLI's rules and skill names.

**Non-Goals:**
- The picker's search box, paging and "Select at least one tool" text. The plugin's list is a confirm step with its own controls, and Install is already disabled with nothing ticked.
- The "(refresh)" suffix the picker shows on a ticked set-up tool. The ticks and order carry the meaning.
- The plugin's other uses of its set-up status. Only this list follows the picker's `getToolStates`.

## Decisions

**Set-up tools are a port of `getToolStates`, not the plugin's set-up status.** The picker's `configured` set is `getToolStates` (`dist/core/shared/tool-detection.js:151-160`): a skill of the release's in one of the tool's folders (`getToolSkillStatus` over `skillDirsForTool`), or the tool listed and present (`isListedToolPresent`). The set-up status Manage AI Tools shows mirrors `getConfiguredTools`, which also counts command files and drops one of two tools sharing a folder. The captures show both differences: `extend-commands-only` ticks nothing, and `extend-alias-pair` ticks Qoder and Qoder CN. The port reuses `Detector2x.skillDirsForTool` and `isListedToolPresent`, which are already contract-tested, under the CLI's release.
- *Alternative: the plugin's set-up status.* It disagrees with the picker on the two captured layouts. Rejected.

**The installer's project checks become markers.** The picker's detected set is `getAvailableTools` plus the installer's `detectAgents({cwd})`, and those agents also check folders in the project (`skills` 1.8.1). `capture-skills-scope.py` now probes those paths as it probes the home ones: it creates each path alone, plus the `eve` dependency the `agent/` check needs. `capture-machine-homes.py` ships them as `project` and `projectDependency:<name>` markers. `MachineToolMarkers.installed` reads them against the CLI's working directory, and its only caller is this list.

**`openspec/` decides first-time setup**, as `validate` sets `extendMode` from `directoryExists(openspecPath)` (`init.js:404`). It must be a folder, so a file named `openspec` doesn't count. A config-only `openspec/` that points at a store counts, because it is a folder. The check is on the project root, as the CLI runs there.

**Only the release's tools are listed.** `acceptedBy(tool, cli)` filters the registry, which is upstream's `getToolsWithSkillsDir()` in the same order. On 2.x that drops Amazon Q. The captured header count ("(87 available)") is asserted against the list's length.

**Detection takes the CLI's release, on one reading of the tool list.** One `Detector2x.Context` for the release feeds both `Detector2x.detect` (`getAvailableTools`) and `Detector2x.isSetUpForPicker` (`getToolStates`), beside the other `tool-detection.js` ports, with the CLI's home folder. With no CLI (the action needs 2.1+, so only while one is re-detected), the plugin's target release applies: a 2.x release, so its tools, rules and names, never 1.x's.

**The preferred tool tick is dropped, not kept as a recorded difference.** The project's rule is that the plugin mirrors the CLI's concepts, and the CLI has no preferred tool. The tool stays in the list, in its order.

## Risks / Trade-offs

- [Branches the captures don't reach] → three are argued from source and unit-tested, not captured: the legacy-folder migration init runs between reading the detected tools and the set-up ones (`init.js:130` against `:145-153`), a config-only `openspec/` that points at a store (the folder exists, so it is extend mode), and an `openspec` file (not a folder, so first-time).
- [The marker list is the newest release's] → 2.1.0, 2.1.1 and 2.2.0 all bundle `skills` 1.8.1, so their checks are the same. The parity row says to re-check when that changes.
- [The absolute markers are read from the real disk] → the capture refuses to run on a machine that has one, and the contract test skips there.

- [Users who relied on the pre-ticks now tick by hand] → the detected tools are listed first and labelled, as in the picker, and Install stays disabled until one is ticked.
- [The pseudo-terminal capture depends on the picker's rendering] → the parser reads only the `Selected:` line and each row's `[x]`/`[ ]` mark, name and label, and it fails loudly if the picker never shows. It is recaptured with each release.
