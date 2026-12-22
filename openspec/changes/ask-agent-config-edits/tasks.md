## 1. Ask the Agent

- [x] 1.1 Add the config line to `AskAgentDialog`, shown from 2.4.1, with no CLI detected, or when the installed router has `references/project-config.md`; reword "asks when it isn't sure"
- [x] 1.2 Tests: the line on 2.4.1, with no CLI and with a 2.4.1 router on a 2.4.0 CLI, not on 2.4.0; a contract test tying the 2.2.0 and 2.4.1 boundaries to the captured layouts

## 2. Getting Started

- [x] 2.1 Add the Ask the Agent link to the "Create your first change" state, gated as the action is
- [x] 2.2 Tests: the link shown on 2.2.0 and with no CLI, hidden on 2.1.1, and it launches `OpenSpec.AskAgent`

## 3. Docs and gates

- [x] 3.1 CHANGELOG and the user docs that describe Ask the Agent and Getting Started
- [x] 3.2 Gates (`change-review plan` and `pr`), mutations, full build, `openspec validate --all --strict`

## Notes

- Mutations: 16 of 16 killed.
