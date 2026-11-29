# Design

## Context

- **`MachineSkillFolders`** loads `openspec/machine-skills-folders.txt`, lines of `base<TAB>path` with base `home` or `configHome`. `HomeSkills.scan` checks each folder for OpenSpec skills, which decides "on this machine".
- **`MachineToolMarkers`** loads `openspec/machine-tool-markers.txt`, lines of `base<TAB>path<TAB>tool ids`. `InstallToolTicks` ticks a tool when its marker exists.
- **The scripts** write both lists by running the release's bundled `skills` package under node. `scripts/capture-scope-verdicts.py` writes the folders and `scripts/capture-skills-scope.py` the markers.
- **`HomeDirectory`** follows upstream's install rule (`USERPROFILE ?? HOME`, `dist/core/shared/skill-paths.js`). Upstream uses that rule only in `resolveToolSkillsDir`, for tools with an OpenSpec home folder of their own (the 1.x-style home tools, such as MiniMax Code's `~/.minimax/skills`). Everything 2.1+ puts on the machine goes through the bundled `skills` package, which writes under `os.homedir()`.

## Decisions

1. **One rule set for every release that reads machine skills.** 2.1.0, 2.1.1 and 2.2.0 bundle the same `skills` 1.8.1 file (`remove.mjs` and `xdg-basedir.mjs`, byte-identical). Below 2.1 there is no machine scope (unchanged). The captures record each release's file hash, and a contract test pins that the three match, so a CLI bump that changes them fails instead of silently diverging.
2. **The machine reads follow the CLI's own rules, all of them:**
   - **the environment:** the one the plugin gives the CLI (decision 4);
   - **the home folder:** `os.homedir()`. On macOS and Linux that is `HOME` when set, the empty string when `HOME` is empty (every folder then resolves against the CLI's working directory, the project), and the account's home folder when unset, which Java's `user.home` matches. On Windows it is `USERPROFILE`, else the profile folder, per Node's `os.homedir` documentation. The install rule (`USERPROFILE ?? HOME`) stays for the 1.x-style home tools' folders only, where upstream uses it. Upstream's two rules can disagree; that is recorded, not "fixed";
   - **the config home:** `XDG_CONFIG_HOME`, taken as given. An empty value means `~/.config`, while a value of spaces is used as is, like upstream's `env.XDG_CONFIG_HOME || join(home, '.config')`;
   - **a tool variable:** trimmed, with an empty result meaning the default, like `process.env.VAR?.trim() || join(home, default)`;
   - **a relative value:** resolved against the project, the CLI's working directory;
   - **the absolute markers:** `/etc/codex`, `/Applications/ZCode.app` and `/Applications/MiniMax Code.app` are kept, since upstream checks them on every platform;
   - **the home folder as a project** (`isHomeFolder`, `global-skills.js`): the project and `os.homedir()` compared by real path;
   - **the global config folder** (`getGlobalConfigDir`, `global-config.js`), where the saved skills scope lives: from the same environment and home.

   Out of scope, since no feature here reads them: Codex's prompt folder (`CODEX_HOME`, `legacy-cleanup.js`) and the skill lock (`skill-installer.js`).
3. **The shipped lists say what moves each entry**, written by the scripts from captures, never by hand. The readers refuse a line form they don't know. The forms:
   - `home` and `configHome`, as now;
   - `env:VAR=<default>`: `$VAR` trimmed when the result isn't empty, else `<default>` under home;
   - Reasonix: `$REASONIX_HOME`; else on Windows `%APPDATA%/reasonix` (`~/AppData/Roaming` without `APPDATA`); else `~/.reasonix`;
   - `envOnly:VAR`: Zed's `APPDATA` and `FLATPAK_XDG_CONFIG_HOME` markers, on every platform, counting only when the variable is set;
   - `firstExisting:` for OpenClaw's `.openclaw`, `.clawdbot`, `.moltbot`;
   - `absolute`.

   The forms are written by `scripts/capture-machine-homes.py`, which documents each one and derives it from the cases.
4. **The environment is the one the CLI gets.**
   - **What it is:** the plugin starts the CLI with `GeneralCommandLine`, whose default parent environment is `EnvironmentUtil.getEnvironmentMap()` on every OS. On macOS that is the shell environment, which an IDE started from the Dock lacks in `System.getenv`.
   - **How it's passed:** the readers take the environment as a parameter. `GlobalSkillsCache.load()` and `ManageAiToolsDialog.installIntoProject` read it on their pooled threads, never under a read action.
   - **On Windows** the map is case-insensitive, so lookups go through it and it is never copied into a plain map.
   - **The plugin's own overlay** (PATH, plain-output variables) touches none of these variables.
5. **Windows is decided by `OS.CURRENT == OS.Windows`**, matching upstream's `platform() === "win32"` (`SystemInfo.isWindows` is obsolete from 2025.3). The tests pass the platform in.
6. **How the captures find what moves.**
   - **One run per mover:** the scripts run the package once with every mover unset, which gives the defaults. Then once per variable, set to its own scratch folder, recording which entries moved.
   - **Edge values:** relative, space-padded, and blank or space-only values, `XDG_CONFIG_HOME` included.
   - **Windows:** for its branches the scripts set `process.platform` to `win32` before importing the package. `os.platform()` follows, `path` stays POSIX, and `os.homedir()` stays native, so the Windows home rule comes from Node's documentation, recorded as such. `APPDATA` values are POSIX paths, and nothing is installed under the fake platform.
   - **OpenClaw:** `~/.clawdbot`, then `~/.moltbot`, without `~/.openclaw`.
   - **The home:** `HOME` and `USERPROFILE` set apart, `HOME` empty, and `HOME` unset (the scripts drop it from the isolated environment), each with `isHomeFolder` verdicts.
   - **The config home:** a moved one, to capture the saved-scope path.
   - **A folder outside HOME** gets its own base in the recorded form.
   - **Shared rules:** both scripts unset the same variables, and every run asserts that only the expected entries moved.
   - **The script port:** `DIRECTORIES` re-implements upstream's unexported `globalDirectories()`, so `readGlobalSkills` verdicts per moved folder pin it.

## Risks

- **Not verified by a real Windows run:** the Windows-only home and Reasonix rules come from a faked platform and the source. `docs/cli-parity.md` says so.
- **The environment can change while the IDE runs** (rare). The `GlobalSkillsCache` read is refreshed as before; no new watch is added.
