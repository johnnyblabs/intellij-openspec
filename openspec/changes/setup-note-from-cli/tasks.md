## 1. Evidence

- [x] 1.1 Capture setup notes with the keep-existing and saved-project cases, and each run's output, on 1.17.0, 2.0.0, 2.1.0, 2.1.1 and 2.2.0.

## 2. Fix

- [x] 2.1 `AiToolRegistry.setupLineFrom(output)` reads the line the CLI printed. `ManageAiToolsDialog` uses it, and `setupNoteAfter` is removed.
- [x] 2.2 `SetupNoteReaderContractTest` over every captured run; mutation checks: never pass a note on; pass it on only for an explicit scope.

## 3. Docs and verification

- [x] 3.1 The parity inventory (the reader row; the known gap closed), CHANGELOG.
- [x] 3.2 `./gradlew build`, `openspec validate --all --strict`.
