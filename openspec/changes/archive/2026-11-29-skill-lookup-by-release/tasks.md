# Tasks

## 1. Captures

- [x] 1.1 The capture cache verifies every installed file and reinstalls a release on a miss.
- [x] 1.2 `scripts/capture-skill-lookup.py` on 1.6.0, 1.7.0, 1.8.0, 1.10.0, 1.11.0, 1.14.0, 1.17.0, 2.0.0, 2.1.0, 2.1.1 and 2.2.0: per tool, each candidate folder and link shape alone, the tool listed, `own-files` or absent, the marker or none, and MiniMax's home folder. Record `getToolSkillStatus`, the stamp `getToolVersionStatus` reads (each copy stamped), `getConfiguredTools`, and the machine-install mapping (`installerAgent`, `globalDirectories`), plus the file hashes.
- [x] 1.3 Read the captures; adjust the design where upstream differs from the source reading. Found and ported: 2.0.0's list has no link folder; the 2.1+ alias rule (`getConfiguredTools`) drops an unlisted `qoder-cn`, `trae-cn` or `zenflow`. With no CLI, a one-line list naming a tool outside `.agents` reads as 2.x, as 1.x writes the file only as an owner marker (`sharedSkillTargetMarkerPath`). Six existing tests asserted lookups upstream doesn't make; each is rewritten to the release's own verdict on its exact layout.

## 2. Code

- [x] 2.1 `SkillLocator` is assembled from the existing ports (`SkillToolList.listed`, `Detector2x.isListedToolPresent`, `SkillLinkDirs.linkDir`, `DetectionRules`) in upstream's order, with the owner rule, link shapes and alias rule; with no CLI, the release `rulesRelease` picks. A wrong existing port is fixed there.
- [x] 2.2 The home steps: MiniMax's home folder on 1.8–2.0.0; on 2.1+ the folder `globalDirectories()` gives the tool's agent, under `CliMachineEnvironment`; the plugin's other home steps removed.
- [x] 2.3 The callers pass the release and the CLI environment.

## 3. Tests

- [x] 3.1 A contract test per captured release, tool and case: found exactly when upstream counts it, and the copy `getToolVersionStatus` reads.
- [x] 3.2 The callers: Explore's text and the handoff follow the release, and agree with no CLI.
- [x] 3.3 The home steps follow the CLI's machine folders: a capture of `readGlobalSkills` and the agent mapping (`installerAgent`) for each tool, replayed.
- [x] 3.4 Mutations through `scripts/mutation-check.py`: 26, all killed but four equivalent ones, recorded here:
  - **Legacy folders before 1.8:** before 1.8 a tool's legacy folder is its own 1.x folder (`asOf1x`), so adding it repeats one already listed.
  - **An unknown id in the no-CLI rule:** the list reader drops ids the registry doesn't know before the rule sees them.
  - **The machine step in the first pass (handoff, Explore):** it changes nothing, because a machine skill is given only when the project has no skill or command of its own, so no earlier tool can take one while a later tool has a project one.

## 4. Docs and checks

- [x] 4.1 `docs/cli-parity.md`: the inventory row, out of "Not CLI ports"; the deliberate differences (no CLI, the plugin's home steps); the lookup-home note closed. The fixture README and the CHANGELOG.
- [x] 4.2 `./gradlew build` and `openspec validate --all --strict`.

The uiSmoke check of the handoffs and Explore (a skill your CLI doesn't count is no longer used; a machine skill only for a project with none of its own) is deferred, by the maintainer's choice, to the batch run after the last v2.2.0 parity fix and before the release cut. It's tracked on the linked issue.
