# Tasks

## 1. Captures

- [x] 1.1 A new `scripts/capture-machine-homes.py` (one node run per case of the release's own modules): each mover set, edge values, Windows' platform, OpenClaw's older folders, the home folder set, empty, unset and apart from `USERPROFILE`. It is the only writer of both shipped lists, with each entry's mover derived from the cases; `capture-scope-verdicts.py` and `capture-skills-scope.py` keep writing their fixtures.
- [x] 1.2 The same cases cover the machine markers (Codex, Sarvam, Zed's `APPDATA` and Flatpak markers, the absolute markers, reported as existing to `detectAgents` alone).
- [x] 1.3 `readGlobalSkills` verdicts with `CLAUDE_CONFIG_DIR` moved, relative, and a skill left only at the default spot.
- [x] 1.4 The bundled `skills` version and file hashes per release.

## 2. Code

- [x] 2.1 `MachineSkillFolders` and `MachineToolMarkers`: parse the new forms, refuse unknown ones, and resolve against a given environment, platform, home and project root.
- [x] 2.2 The CLI's read-rule home (`os.homedir()`: set, empty, unset; Windows), beside `HomeDirectory`'s install rule, which stays for the 1.x-style home tools' folders only.
- [x] 2.4 The home-folder-as-project check, the saved scope, and the global config folder (also the root resolver's `defaultStore`) read under the same environment and home, through one implementation of `getGlobalConfigDir`.
- [x] 2.3 `HomeSkills.scan`, `GlobalSkillsCache`, `InstallToolTicks` and `ManageAiToolsDialog.installIntoProject` take the environment IntelliJ gives child processes, read on pooled threads.

## 3. Tests

- [x] 3.1 Contract tests replaying the captured folders and markers for each case, with the exact case set per release and the hash check.
- [x] 3.2 The scope verdicts with a moved, relative or default-only Claude folder equal upstream's.
- [x] 3.3 Caller tests: the scope line and the install ticks follow a variable that's set.
- [x] 3.4 A source guard: no `System.getenv` in the readers and their callers.
- [x] 3.6 Verdicts for an empty and an unset `HOME`, `HOME` apart from `USERPROFILE`, and a moved config home.
- [x] 3.5 Mutations through `scripts/mutation-check.py`: 27, 25 killed. Two can't be killed without changing the test JVM's real environment, recorded here:
  - `GlobalSkillsCache`'s test seam falling back to the real environment is test-only code; it is equivalent on a host without OpenSpec skills in its real machine folders.
  - `OpenSpecRootResolver` passing no project as the CLI's working directory matters only for a relative config folder, which needs a real empty `HOME` or relative `XDG_CONFIG_HOME`. The rule itself is covered through `GlobalConfigPaths.configFile(machine)`.

## 4. Docs and checks

- [x] 4.1 `docs/cli-parity.md`:
  - close the known gap;
  - update the row;
  - record that the Windows-only rules are from the source and a faked platform;
  - record that upstream installs under one home rule and reads under another.

  Then the fixture README and the CHANGELOG.
- [x] 4.2 `./gradlew build`, `./gradlew verifyPlugin` and `openspec validate --all --strict`.

The uiSmoke check of Manage AI Tools' scope line and the "Install into this project" ticks is deferred, by the maintainer's choice, to the batch run after the last v2.2.0 parity fix and before the release cut. It's tracked on the linked issue.
