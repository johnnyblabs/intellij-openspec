## 1. Command line

- [x] 1.1 Share the executable `CliRunner` resolves for its runs
- [x] 1.2 Build a terminal command from that executable and the arguments, quoting the executable for the terminal's shell (POSIX shells, fish, PowerShell with `& '…'`, cmd); the bare name in a WSL terminal or where the shell can't take the path safely. The shell comes from the terminal's shell setting, read off the EDT
- [x] 1.3 Tests: the bare name, a plain path, a path with a space, a single quote, and Windows paths for each shell; the same lines run in real shells (sh, bash, zsh, fish and pwsh where installed; cmd and PowerShell on Windows)

## 2. Hand-offs

- [x] 2.1 Update in Terminal (update preview) uses the built command
- [x] 2.2 Run in Terminal (legacy cleanup) uses it
- [x] 2.3 Run openspec init in Terminal (global-skill guard) uses it
- [x] 2.4 Customize workflows (Settings) uses it, with its clipboard fallback copying the same command
- [x] 2.5 Behavioural tests: a configured path that isn't on PATH reaches each hand-off's terminal and clipboard
- [x] 2.6 Terminal tabs keep their short names (`openspec update`, `openspec init`, `OpenSpec`)
- [x] 2.7 uiSmoke journey: a configured CLI in a folder with a space runs from the IDE's real terminal

## 3. Docs and gates

- [x] 3.1 CHANGELOG Unreleased entry
- [x] 3.2 Gates: `change-review plan` and `pr`, mutations, full build, `openspec validate --all --strict`
- [x] 3.3 uiSmoke run by the maintainer before merge

## Notes

- Deliberate differences from the CLI's own advice (2.4.1 `dist/core/version-check.js`, which quotes only for POSIX shells and PowerShell, and names its full path only when another copy is first on the PATH): the plugin also quotes for fish and cmd, and always names the CLI it detected, so the terminal runs the release the plugin used.
- Detection can find the CLI as a bare name (`openspec`, or `openspec.cmd` on Windows). The terminal then looks it up on its own PATH, as before this change.
- The terminal gets the user's own shell environment, not the plugin's: these hand-offs exist so the CLI can ask questions, so the prompts-off environment of background runs must not reach them. A `#!/usr/bin/env node` CLI finds `node` on the terminal's PATH, which is usually the shell the plugin read its PATH from.
- Reading the shell setting has no progress or timeout. It is a short read; a slow default-shell lookup delays the terminal without blocking the UI.
- Not tested: the `NoClassDefFoundError` fallback when the terminal plugin is disabled (unit tests always have it), and a WSL project folder through the launcher on Windows (the family rule is tested in `TerminalCommandTest`).
- Not part of this change: the plugin's own `init` gives the project scope through `OPENSPEC_SKILLS_SCOPE`, the terminal `init` offered after the global-skill guard doesn't, so on 2.4.1 the terminal run may pick its scope differently. To be confirmed with a capture and tracked separately.
