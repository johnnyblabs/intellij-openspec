## 1. Code

- [x] 1.1 `UpdatePreviewService`: the Update in Terminal notice follows the origin and whether a modal dialog is showing when the user chooses it (Manage AI Tools always; a profile switch only while Settings shows)

## 2. Tests

- [x] 2.1 `UpdatePreviewServiceTest`: the Settings notice with a modal showing; no notice for a profile switch with none; Manage AI Tools unchanged; only the copied notice when the terminal can't open
- [x] 2.2 No uiSmoke journey: reaching it needs a 2.4.1 machine-wide install with an edited skill, a real profile switch from the Settings combo, a modal preview over modal Settings and the terminal plugin; the Manage AI Tools notice, built the same way, has none either. The hops back into Settings' modality are covered by `OpenSpecSettingsPanelModalityTest`

## 3. Docs and gates

- [x] 3.1 CHANGELOG Fixed entry; feature reference if it describes the notice
- [x] 3.2 `change-review plan` and `pr`, mutations, `./gradlew build`, `openspec validate --all --strict`
- [ ] 3.3 uiSmoke by the maintainer before merge

## Notes

- Mutations, 7/7 killed: the dialog check dropped, the origin check dropped, judging at request time, the wrong text, the Settings branch deleted, Manage AI Tools requiring a dialog, and the notice posted before the terminal opens.
- The dialog check reads `ModalityState.current()` once the preview has closed. It matches the modality the terminal launcher captures, so the notice and where the terminal opens agree.
