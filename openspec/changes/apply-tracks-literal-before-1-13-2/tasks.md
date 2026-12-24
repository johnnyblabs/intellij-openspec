## 1. Capture

- [x] 1.1 Add a case to `scripts/capture-task-progress.py` with a glob `apply.tracks` no artifact generates, and capture it on the script's releases

## 2. Port

- [x] 2.1 Read `apply.tracks` as one literal path on the apply side at a release before 1.13.2 (`TaskFiles`)
- [x] 2.2 Tests: the captured case at every release, through `TaskFiles`, `TaskProgress.withTrackedFiles` and the panel's tracked file
- [x] 2.3 Update `docs/cli-parity.md` and the CHANGELOG

## Notes

- The panel's watched file is proven through `TaskFiles.trackedTaskFile` on every captured release (`TaskProgressContractTest`). `ApplyPromptContextFilesPanelTest` can't replay a release before 1.14.0: its light project's in-memory OpenSpec folder can't give the schema from disk.
- A file named with the wildcard itself (`work/*.md`) isn't captured: no committed fixture may hold that name, which a Windows checkout can't create. `TaskFilesTest` builds it at run time, skipped on Windows.
- From 1.8.0 the CLI refuses a schema whose `apply.tracks` is absolute, has a `..` segment or a NUL, and a tracked folder fails the run before 1.13.2; the plugin reads these as a missing file. This is recorded under Known gaps in `docs/cli-parity.md` and tracked separately. `TaskFilesTest` checks a NUL only at 1.7.0, where the CLI's `existsSync` also finds no file.
- Before 1.13.2 the blocked instruction names only the base name of the value (`The *.md file is missing`). That is upstream's wording, and the plugin passes it on as given.
- Apply's prompt and the panel take their release from `TaskProgress.reading`, tested with a stubbed detection (`TaskProgressPresetTest`). The panel's own call to it has no behavioural test, for the reason in the first note.
- With a short handoff, the panel's message names the tracked files that exist (`TaskFiles.trackedTaskFiles`), none when none does, as the full prompt does. Its watcher still falls back to `tasks.md`, a plugin-side convenience recorded in `docs/cli-parity.md`.
