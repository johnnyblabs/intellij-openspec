## 1. Capture

- [x] 1.1 `scripts/capture-update-guard.py`: `init-machine-eve`, `init-terminal-eve`, `init-terminal-global`, `init-terminal-global-eve` on 2.4.0 and 2.4.1
- [x] 1.2 Each case records its arguments (`.args`); the `init-terminal-*` cases also record their first screen in a pseudo-terminal (`.tty`); `--only` captures named cases

## 2. Code

- [x] 2.1 `CliCommands.initInTerminal`: `init --scope global`, still with no `--tools` or `--force`

## 3. Tests

- [x] 3.1 `InitGuardContractTest`: the cases whose recorded arguments are the hand-off's command end as the plugin's run does in the same project on both releases, and on 2.4.1 ask about the edited skill in a terminal; a bare `init` with Eve detected doesn't reach the machine's skills and opens the tool picker
- [x] 3.3 `ManageAiToolsSetUpNoticeTest`: firing the warning's action types `init --scope global`
- [x] 3.2 The new cases join `UpdateGuardCases`, the guard-recognition set and the plan list; `TerminalHandOffTest` checks the typed line

## 4. Docs and gates

- [x] 4.1 Fixtures README; `docs/cli-parity.md`; CHANGELOG
- [x] 4.2 `change-review plan` and `pr`, mutations, `./gradlew build`, `openspec validate --all --strict`
