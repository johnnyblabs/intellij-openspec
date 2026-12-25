# Design

## Context

`CoordinationPaths.resolve(env, windows, home)` holds the plugin's copy of upstream's `getGlobalDataDir`, and `resolve()` feeds it `System::getenv`, `SystemInfo.isWindows` and `user.home`. `CliMachineEnvironment` models what the CLI the plugin runs sees: the environment from `EnvironmentUtil.getEnvironmentMap()`, the platform, Node's `os.homedir()`, and the working folder. It already holds the config-folder rule (`globalConfigDir`, via `GlobalConfigPaths`). `CliRunner`'s preset check builds its own data folder from the run's effective environment.

## Goals / Non-Goals

**Goals:**
- One data-folder rule, upstream's, over the CLI's environment, used by every reader.
- The Windows fallback, truthiness for both variables, and Node's joins.

**Non-Goals:**
- No change to the folders under the data folder (`stores/`, `worksets/`, `schemas/`, the preset cache).
- No capture on a Windows machine. The `global-data-dir` capture runs each release's rule with Windows inputs, which covers the branches and the joins; it can't show Node's `os.homedir` on Windows, how Windows resolves a root-relative path, or its case-insensitive environment.
- The store and workset folders: upstream builds them with `FileSystemUtils.joinPath`, which on a base that isn't a Windows path turns `\` into `/`. The plugin keeps `Path.resolve` there; the two differ only for a backslash in a POSIX `XDG_DATA_HOME`, recorded in `docs/cli-parity.md`.
- The home folder rule (`CliMachineEnvironment.homedir`) stays as it is. An empty `USERPROFILE` may be the empty home in Node rather than unset; that is inferred, can't be captured here, and is recorded.
- No change to how the CLI's environment is found (`EnvironmentUtil`).

## Decisions

**The rule lives in `CliMachineEnvironment`.** It is the class that answers "what does the CLI see": its home is Node's `os.homedir()`, its joins are Node's `path.join`, and a relative path resolves against its working folder. `globalDataDir()` sits beside `globalConfigDir()`. `CoordinationPaths.of(CliMachineEnvironment)` wraps it, so the collection folders keep their one definition. Alternative: fix `CoordinationPaths.resolve(env, windows, home)` alone. Rejected: it would keep a second home rule (`user.home` where Node reads `HOME` or `USERPROFILE`) and its own joins.

**Truthiness, not trimming.** Upstream tests each variable with `if (value)`: an empty value is unset, a value of white space is used as given. The plugin does the same. A value of white space gives a relative folder (`path.join(" ", "openspec")`), which resolves against the folder the CLI runs in.

**The string first, the path last.** `globalDataDirString()` returns upstream's string, joined by a port of Node's `path.posix.join` or `path.win32.join` (normalize included), so the contract test compares it with each release's own string, a Windows one too, on any host. `globalDataDir()` turns it into a path against the working folder. A string this platform can't hold as a path is read where nothing is (`<cwd>/.openspec-data-path-unreadable/openspec`), as `GlobalConfigPaths` does for the config file.

**The project is the working folder.** The CLI runs in the project, so a relative data dir resolves there. Every reader that has a project passes it: the coordination readers, the user-schema lookup, task-file presets, Apply's no-CLI answer and the root resolver's inputs, which also read the config file from the same environment. `resolve()` with no argument stays for readers with no project and uses the IDE's folder.

**`resolve()` reads the CLI's environment.** `resolve(cwd)` is `of(CliMachineEnvironment.current(cwd))`. The test form `resolve(env, windows, home)` stays and goes through the same rule (a `null` home is the empty one), so its tests cover the real code. `CliMachineEnvironment.setCurrentForTest` lets a test give the CLI an environment the test JVM doesn't have, so a reader that went back to the IDE's own environment would fail.

**`CliRunner`'s preset check keeps the run's effective environment.** It already reads the environment of the command it starts, which is the most exact source; it moves to the shared rule (`CliMachineEnvironment` over that environment), so it gets the Windows fallback and the joins too.

**Threading.** `EnvironmentUtil.getEnvironmentMap()` may wait for the login shell's environment. Each reader already runs off the UI thread: the coordination and store refreshes, the root resolver and its VFS watches, the task-file reading (the panel's Apply runs the CLI's apply command just before), New Change's no-CLI schema lookup, and the preset check. None is added on the UI thread.

## Risks / Trade-offs

- [A Dock-started IDE on macOS whose shell sets `XDG_DATA_HOME`] → the plugin now reads the folder the CLI uses, which is the fix; until now it read `~/.local/share/openspec`. Nothing is migrated or written.
- [Windows not captured] → recorded in `docs/cli-parity.md`; tests drive the Windows branch through the parameterized form on every host.
