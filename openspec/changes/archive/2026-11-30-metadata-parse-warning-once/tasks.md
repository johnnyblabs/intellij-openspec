# Tasks

## 1. Code

- [x] 1.1 `ChangeService`: warn about a malformed `.openspec.yaml` only when its text differs from the text last warned about for that file; each read of a folder forgets its files that weren't malformed this time.
- [x] 1.2 `ChangeService.hasActiveChanges()`: any subfolder of the changes folder other than the reserved ones, with no metadata read.
- [x] 1.3 `OpenSpecBulkArchiveAction.update`: enabled from `hasActiveChanges()`.

## 2. Tests

- [x] 2.1 `ChangeServiceMetadataToleranceTest`: with the captured malformed file (A) and A with an edit (B): A, A warns once; B warns again; a valid file loads with no warning; B again warns again (the text last warned about, so only forgetting on success makes it warn). Each test uses its own change name, since the project service outlives a test. A file that disappears and comes back with the same typo warns again.
- [x] 2.2 `hasActiveChanges()`: its value, and agreement with `getActiveChanges().isEmpty()`, for no folder, only `archive`, a plain file, and one change; it reads no metadata (a fresh malformed file raises no warning, then `getActiveChanges()` does).
- [x] 2.3 `OpenSpecBulkArchiveActionTest`: enablement follows `hasActiveChanges()`, and `update` never calls `getActiveChanges()`.
- [x] 2.4 Mutations through `scripts/mutation-check.py`: the content comparison dropped (always warn), or only the first warning per path; the record dropped; the forgetting dropped, or reaching into `archive/`; a malformed file not marked; `hasActiveChanges` counting `archive` or reading metadata; `update` back to `getActiveChanges()`. All 9 killed.

## 3. Docs and checks

- [x] 3.1 CHANGELOG under Fixed.
- [x] 3.2 `./gradlew build` and `openspec validate --all --strict` on the branch.
