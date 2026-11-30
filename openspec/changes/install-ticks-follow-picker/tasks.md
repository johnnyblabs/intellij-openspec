# Tasks

## 1. Captures

- [x] 1.1 `scripts/capture-install-picker.py`: run `init --scope project` in a pseudo-terminal on 2.1.0, 2.1.1 and 2.2.0 for ten layouts, each recorded with `layout.json`, the CLI version, `openspec/` presence, the tool count, the selection and the first page. Verified: `extend-machine-wide` selects nothing on all three releases, `extend-alias-pair` selects both Qoder tools, `extend-commands-only` selects nothing, `extend-router-lock` selects the universal entry on 2.2.0 only, and `extend-listed-only` selects Cursor from the tool list alone.
- [x] 1.2 `scripts/capture-skills-scope.py` probes the installer's project paths (`agent/` with the `eve` dependency). `scripts/capture-machine-homes.py` ships them as `project` / `projectDependency:<name>` markers. Verified: only `machine-markers.json` changed in the re-captured skills-scope fixtures, and the marker list gained the eight project lines.

## 2. Code

- [x] 2.1 `InstallToolTicks.rows` takes the CLI version. It lists the release's tools. It ticks the tools set up by its `getToolStates` port, plus the detected tools only when `openspec/` is not a folder and nothing is set up. It orders set-up, then detected, then the rest, each in registry order, and marks detected rows. `MachineToolMarkers` and `CliMachineEnvironment` read the project markers. Verified by `InstallToolTicksTest`, one test per branch.
- [x] 2.2 `InstallToolListDialog` shows "(detected)" on an unticked detected row, and its explanation says how detected tools are shown. `ManageAiToolsDialog` passes the CLI version and no longer reads the preferred tool. Verified by `InstallToolListDialogTest`.

## 3. Tests

- [x] 3.1 `InstallPickerContractTest` (cliFixtureTest) replays each captured `layout.json` on each release through `InstallToolTicks.rows`. It asserts the exact case set per release, the ticked tools equal to `selected`, the first page (name, tick, detected mark) equal to the captured one, and the list's length equal to the picker's count. `MachineToolMarkersContractTest` replays the project markers.
- [x] 3.2 Mutations through `scripts/mutation-check.py`, all to be killed:
  - the first-time condition both ways, and `openspec/` presence;
  - the set-up ticks: the listed-present check, the skill-folder check, the release's names;
  - the order, the release filter, and the release passed to detection;
  - the project markers and the dependency check;
  - the detected label.

  Result: 14 run, 14 killed. The listed-present mutation first survived; the `extend-listed-only` capture now kills it.
- [x] 3.3 PR-review findings fixed:
  - the version read moved onto the EDT through one helper, which a behavioural test covers;
  - `hasDependency` reads package.json strictly as `JSON.parse` does (no lenient syntax, a byte-order mark refused, bad bytes replaced), and is tested branch by branch;
  - a null working directory resolves no project marker;
  - a `first-time-project-markers` capture;
  - the explanation's wording, including that init creates a missing `openspec/`;
  - the absolute markers guard the capture and the replay;
  - the marker list's release note in the parity row.

  Further mutations: 8 run, 7 killed. The lenient-parse one was equivalent, since a `JsonReader` is strict by default; its line is removed. Not changed: the list's order past the captured page is pinned per release by `AiToolRegistryContractTest`.

- [x] 3.4 Code-review findings fixed:
  - no CLI falls back to the target release, not the disk's 1.x rules;
  - the CLI's home is passed to the set-up and detection checks;
  - the `getToolStates` port moved into `Detector2x`, on one context shared with detection;
  - package.json is read from the working directory;
  - strings are checked as `JSON.parse` reads them (Gson's default is legacy-strict);
  - one version helper in Manage AI Tools;
  - the CHANGELOG's order wording;
  - the skills-scope capture refuses a dependency-gated check other than eve's.

  Re-run mutations: 10 run, 10 killed, the no-CLI fallback after a new test. Kept: the source check that the install reads the detected version and no preferred tool, since `rows` can no longer take one.

## 4. Docs and checks

- [x] 4.1 `docs/cli-parity.md`: remove the known gap, and add the picker's port and captures to the parity table. `docs/feature-reference.md`: the new ticks. The fixture README. A CHANGELOG entry.
- [x] 4.2 `./gradlew build` and `openspec validate --all --strict` pass on the branch.

## Workflow follow-up

- The PR touches `dialogs/`, so it waits for the maintainer's uiSmoke run.
