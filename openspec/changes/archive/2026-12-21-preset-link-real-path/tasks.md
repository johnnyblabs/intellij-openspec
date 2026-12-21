## 1. Capture

- [x] 1.1 `scripts/capture-task-progress.py`: `preset-symlinked-project` on 2.3.0, 2.4.0, 2.4.1, run from a symbolic link to the project, with the collection beside the real project and a decoy beside the link

## 2. Code

- [x] 2.1 `LinkedPresets.configDir`: the project's real path, then `openspec`; `read` resolves relative links from it; `CliArchiveMerge` uses it
- [x] 2.2 `SpecSyncService.presetVerdict` resolves a `path:` link by the same rule, for the sync and the built-in validator

## 3. Tests

- [x] 3.1 `TaskProgressPresetTest`: the symlinked capture replayed through a real symbolic link, list and apply counts on every captured release (failed before the fix: the decoy's count)
- [x] 3.2 `CliArchiveMergeTest` checks the shared rule
- [x] 3.4 `TaskProgressContractTest`: the new project is in the captured set; its generic replay skips it, which needs the symbolic link `TaskProgressPresetTest` builds
- [x] 3.3 `PresetVerdictTest`: a preset beside the real project loads through a symbolic link, for both readings; an `openspec/` that is itself a link is not resolved

## 4. Docs and gates

- [x] 4.1 `docs/cli-parity.md` row; fixtures README; CHANGELOG
- [x] 4.2 `change-review plan` and `pr`, mutations, `./gradlew build`, `openspec validate --all --strict`

## Notes

- One mutation survives on purpose: the fallback when the project's real path can't be read (it returns the folder as opened, normalised, as the CLI's `canonicalizeExistingPath` does). A folder whose real path fails can't be staged portably in a test.
