## Why

When a machine-wide setup from Manage AI Tools stops at OpenSpec 2.4.1's global-skill guard, the warning offers to run `openspec init` in the terminal. The CLI's own message asks for a run "in a terminal without --tools", where it can ask about the edited skills. The plugin's failed run had resolved the machine-wide skills, but a bare `init` doesn't always resolve them too. With no tools named, `resolveSkillScope` lets the detected tools choose, and a detected tool with no machine-wide skills (Eve, PromptScript) moves the setup into the project. Captured on 2.4.1, a bare `init` in such a project sets up project skills and exits 0. It never reaches the edited machine-wide skill.

## What Changes

- The guard's terminal hand-off types `openspec init --scope global`. It still names no tools, so the CLI can ask, as its message advises. It still passes no `--force`.
- New `update-guard` captures on 2.4.0 and 2.4.1, each recording its arguments, and the terminal cases their first screen in a pseudo-terminal:
  - the plugin's run with Eve detected;
  - a bare `init` with Eve detected;
  - `init --scope global` with and without Eve.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `cli-update`: the guard's terminal `init` keeps the machine-wide scope.

## Impact

- `util/CliCommands.initInTerminal`.
- `scripts/capture-update-guard.py` (four cases), `UpdateGuardCases`, `InitGuardContractTest`, `UpdatePlanContractTest`, `TerminalHandOffTest`.
- Fixtures README, `docs/cli-parity.md`, CHANGELOG.
