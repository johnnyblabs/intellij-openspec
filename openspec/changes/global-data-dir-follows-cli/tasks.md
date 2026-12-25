# Tasks

## 1. Capture

- [x] 1.1 Add `scripts/capture-global-data-dir.py`: each release's `getGlobalDataDir`, with options (from 1.4.0) and as a real run calls it, under 32 POSIX and Windows cases, plus the function's sha256
- [x] 1.2 Capture it on every fixture release (1.3.0 to 2.4.1) and document it in `fixtures/cli/README.md`

## 2. Port

- [x] 2.1 Add `CliMachineEnvironment.globalDataDirString()` and `globalDataDir()`: upstream's branches with truthiness for `XDG_DATA_HOME` and `LOCALAPPDATA`, the `<home>/AppData/Local` fallback on Windows, and ports of Node's `path.posix.join` and `path.win32.join`
- [x] 2.2 Add `CoordinationPaths.of(CliMachineEnvironment)` and `resolve(cwd)`; route `resolve(env, windows, home)` through it; a result the platform can't hold reads where nothing is
- [x] 2.3 Pass the project as the folder the CLI runs in from every reader that has one, and read the root resolver's config file and data dir from one environment
- [x] 2.4 Move `CliRunner`'s preset check to the shared rule over the run's environment
- [x] 2.5 Confirm every caller runs off the UI thread

## 3. Tests

- [x] 3.1 `GlobalDataDirContractTest`: every release and case, the port's string equal to the release's own (1.3.0: the branch, its joins being the host's), and the function's hash per form
- [x] 3.2 `CoordinationPathsCrossPlatformTest`: each branch by name on both legs, as strings, and as paths on the host they belong to
- [x] 3.3 `DataDirFollowsCliEnvironmentTest`: `resolve()` and the root resolver's inputs read the CLI's environment, and a relative data dir resolves in the project; `CoordinationPaths` joins the source guard's readers
- [x] 3.4 `DataDirInProjectPlatformTest` and `ApplyPresetDataDirOnDiskTest`: each reader that passes the project (coordination, user schemas, task-file readings, Apply's no-CLI answer through a git preset downloaded in the data dir) reads a relative data dir in the project; the preset check reads it in the run's folder

## 4. Review and documentation

- [x] 4.1 Run the PR review gates and the mutations; record survivors
- [x] 4.2 Update `docs/cli-parity.md` (the data-folder row and the remaining gaps) and `CHANGELOG.md`

## Notes

- Mutations: 28 run through `scripts/mutation-check.py`, 26 killed (the Apply action's call site after `ApplyPresetDataDirOnDiskTest` was added). Two survivors are equivalent:
  - counting a third leading separator in the join guard: the loop after it counts the same separators, so the result is the same, as in Node's own `win32.join`;
  - skipping a third separator before a UNC server name in the normalizer: after the join guard no value reaching it starts with three separators.
- The capture runs each release's own rule on any host, so the Windows branches and joins are compared with real output; what a Windows machine adds (Node's `os.homedir` there, how it resolves a root-relative or trailing-space folder) is recorded in `docs/cli-parity.md`.

