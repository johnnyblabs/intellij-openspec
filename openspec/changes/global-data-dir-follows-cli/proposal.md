# Proposal

## Why

The plugin reads OpenSpec's global data folder for the store registry, git preset downloads and the user's own schemas. It finds that folder by its own copy of upstream's `getGlobalDataDir` (`dist/core/global-config.js`). That function takes no arguments at 1.3.0 (`:47-65`). From 1.4.0 it takes `{env, platform, homedir}` options and joins with `path.win32` or `path.posix` by platform (`:39-64`, the same function through 2.4.1). The branches are the same in both forms, and every upstream caller passes no options, so a real run behaves alike. The copy diverges in four ways:

- **Windows with `LOCALAPPDATA` unset.** Upstream falls back to `~/AppData/Local/openspec` (1.3.0 `:60-61`, 2.4.1 `:59-60`). The plugin falls back to `~/.local/share/openspec`, a folder the CLI never uses there.
- **A value made only of white space.** Upstream tests `XDG_DATA_HOME` and `LOCALAPPDATA` for truthiness (`if (xdgDataHome)`, `if (localAppData)`), so only an empty value is skipped. The plugin skips a blank one too (`isBlank`).
- **The joins.** Upstream joins with Node's `path.join` for the platform: on Windows that writes `\`, reads `/` as `\` and resolves `..`. The plugin joins with the host's `Path`.
- **Which environment.** The plugin reads the IDE process's environment (`System::getenv`). The CLI runs with the environment the plugin gives it, which `CliMachineEnvironment` models and which the global config file is already read by. On macOS an IDE started from the Dock may lack a variable the shell sets.

Every reader of the data folder inherits these: the store registry, preset downloads, and the user schemas New Change reads with no CLI. On a machine where they differ, the plugin reads a store registry or a schema the CLI doesn't, or misses one it does.

The linked tracker issue records the finding from a reading of the source. This change captures it: each release's own `getGlobalDataDir` is run under 32 environment cases on every captured release, the Windows ones included (from 1.4.0 its options form joins with `path.win32`, which gives real Windows strings on any host).

## What Changes

- The global data folder is resolved by upstream's rule, from the CLI's environment, platform and home (`CliMachineEnvironment`):
  - `$XDG_DATA_HOME/openspec` when the variable is set and not empty;
  - else on Windows `%LOCALAPPDATA%/openspec` when set and not empty, else `<home>/AppData/Local/openspec`;
  - else `<home>/.local/share/openspec`.
- Paths are joined as Node's `path.posix.join` or `path.win32.join` joins them. A relative result (an empty home, or an `XDG_DATA_HOME` of only white space) resolves against the folder the CLI runs in, the project, as the plugin already does for the global config folder. A result this platform can't hold as a path (Java's Windows paths refuse a segment ending in a space) is read where nothing is, as the config file already is.
- A new capture, `global-data-dir`, records each release's answer for every case, and a contract test compares the port with it.
- Every reader of the data folder uses that one rule: the coordination and store readers, the root resolver, preset downloads, task-file presets and the user schemas.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `cross-platform-verification`: the data-folder resolver follows upstream on every platform, including Windows with no `LOCALAPPDATA` and a value of only white space, and reads the CLI's environment.

## Impact

- `coordination/CoordinationPaths` gains a resolver over `CliMachineEnvironment`. Its no-argument `resolve()` reads the CLI's environment instead of the IDE process's.
- `services/CliMachineEnvironment`: the data-folder rule, beside its config-folder rule.
- Callers: `CoordinationService`, `RootResolver.Inputs.host`, `TaskFiles.Reading`, `SpecSyncService`, `OpenSpecApplyAction`, `TaskProgress`, `CliRunner`'s preset check. Each passes its project as the folder the CLI runs in.
- New capture script `scripts/capture-global-data-dir.py` and fixtures `fixtures/cli/<v>/global-data-dir/`.
- Threading: the CLI's environment can need the login shell's, so each reader keeps reading off the UI thread.
- No UI or text changes. IntelliJ 2024.2 and later stay supported; no new platform API.
