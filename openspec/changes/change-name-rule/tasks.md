## 1. Capture

- [x] 1.1 `scripts/capture-new-change-names.py`: `new change <name>` for 30 names (and `-add`, `-Add` after `--`) on 1.3.0, 1.5.0, 1.6.0, 1.7.0, 1.13.2, 1.14.0, 2.3.0, 2.4.0, 2.4.1

## 2. Code

- [x] 2.1 `ChangeNames.problem(name, release)`: `validateChangeName` per release, with its messages and order
- [x] 2.2 `ScaffoldingService.createEmptyChange` refuses a refused name instead of rewriting it
- [x] 2.3 New Change and Propose dialogs show the reason; `proposeAndGenerate` refuses before creating (Propose and Fast-Forward)
- [x] 2.4 `deriveKebabName` collapses repeated hyphens and drops leading and trailing ones

## 3. Tests

- [x] 3.1 Contract test: `ChangeNames` agrees with every captured name on every release (accepted, and the refusal's message)
- [x] 3.2 Dialog, scaffold and derived-name tests

## 4. Docs and gates

- [x] 4.1 `docs/cli-parity.md` Ports row; fixtures README; CHANGELOG
- [x] 4.2 `change-review plan` and `pr`, mutations, `./gradlew build`, `openspec validate --all --strict`

## Notes

- A name starting with `-` gets `validateChangeName`'s "cannot start with a hyphen". The CLI never shows it: its argument parser refuses the name first, as an unknown option. Recorded in `docs/cli-parity.md`.
- `deriveKebabName`'s five-word cap and `unnamed-change` fallback are the plugin's own; upstream's propose and ff have the agent pick the name. Its result is checked like a typed name.
- Not in this change, with a tracker entry: from 1.6.0, `createChange` also completes an incomplete project (`config.yaml`, `specs/`, `changes/archive/`), which the no-CLI scaffold doesn't.

- Mutations: 20 of 20 killed.
