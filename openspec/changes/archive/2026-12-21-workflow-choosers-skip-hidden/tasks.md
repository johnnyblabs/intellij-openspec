## 1. Capture

- [x] 1.1 `scripts/capture-change-discovery.py`: `statusDraft` and `applyDraft` in `mixed`, and the `symlinked-change` case (`links`), on 1.3.0, 1.5.0, 1.6.0, 1.7.0, 1.13.2, 1.14.0, 2.3.0, 2.4.0, 2.4.1

## 2. Code

- [x] 2.1 `ChangeService.getWorkflowChanges`, `noWorkflowChange`, `hiddenChangeRefused`
- [x] 2.2 Apply, Continue, Verify and Revise choose from it, say why with only hidden changes, and refuse a hidden launched change with the reason; Apply uses `ChangePicker`
- [x] 2.3 The workflow panel's Apply and Verify buttons refuse a hidden selected change (its Continue and Revise buttons go through the actions)

## 3. Tests

- [x] 3.1 (also `statusVisible`, `applyVisible`, `statusNoProposal`, `applyNoProposal`, `archiveDraft`) `ChangeDiscoveryContractTest`: the offered changes are exactly those the captured `status` and `apply` accept, on every release; the refusal wording by release; the symlinked case's runs
- [x] 3.2 `WorkflowChoosersHiddenChangeTest`: Apply, Continue and Verify from the menu with only `.draft`
- [x] 3.3 `ReviseChangeActionTest`: `.draft` isn't offered, only `.draft` says why, a `.draft` node is refused

## 4. Docs and gates

- [x] 4.1 `docs/cli-parity.md`; fixtures README; CHANGELOG
- [x] 4.2 `change-review plan` and `pr`, mutations, `./gradlew build`, `openspec validate --all --strict`

## Notes

- The workflow panel's change selector keeps listing a hidden change, as the change list does, so the user can still see and archive it. Its Apply, Continue, Verify and Revise buttons refuse it with the reason.
- Not in this change, each with a tracker entry:
  - Before 1.7.0, `status` and `instructions` refuse any name that isn't kebab-case (`validateChangeName`), not only hidden ones. The plugin still offers such a name. Inferred from source; tracked, to be captured first.
  - The plugin finds a change folder that is a symbolic link. `list` and `validate --all` skip it, though `status` and `apply` accept it by name, so offering it in the choosers matches those commands.

- Mutations: 17 of 17 killed (the plural message was killed after adding its test).
