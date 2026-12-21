## 1. Code

- [ ] 1.1 `UpdatePreviewService`: the Update in Terminal notice follows the origin and whether a modal dialog is showing when the user chooses it (Manage AI Tools always; a profile switch only while Settings shows)

## 2. Tests

- [ ] 2.1 `UpdatePreviewServiceTest`: the Settings notice with a modal showing; no notice for a profile switch with none; Manage AI Tools unchanged; only the copied notice when the terminal can't open
- [ ] 2.2 No uiSmoke journey: reaching it needs a 2.4.1 machine-wide install with an edited skill, a real profile switch from the Settings combo, a modal preview over modal Settings and the terminal plugin; the Manage AI Tools notice, built the same way, has none either. The hops back into Settings' modality are covered by `OpenSpecSettingsPanelModalityTest`

## 3. Docs and gates

- [ ] 3.1 CHANGELOG Fixed entry; feature reference if it describes the notice
- [ ] 3.2 `change-review plan` and `pr`, mutations, `./gradlew build`, `openspec validate --all --strict`
- [ ] 3.3 uiSmoke by the maintainer before merge
