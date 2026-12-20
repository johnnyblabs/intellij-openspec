## 1. Capture

- [x] 1.1 Add `scripts/capture-archive-preset-links.py` with preset projects on 2.3.0, 2.4.0 and 2.4.1: a relative `path:` link (in place, on a copy in the system temp folder as written, and on a copy with absolute links), the same with a change that names no preset, the project reached through a symbolic link, an absolute link to a missing folder, and two links naming one preset. Its own area (`<v>/archive-presets/`) keeps the cases out of the tests that read every `archive-<v>/` case.

## 2. Rewrite

- [x] 2.1 Share `LinkedPresets`' `resolveFolder` and `parsePresetLinks` ports
- [x] 2.2 In `CliArchiveMerge.copyRoot`, from 2.4.0, replace each relative `presets[].path` scalar in the copied `config.yaml`/`config.yml` (disk or unsaved text) with its absolute folder, resolved from the project's real path, as a double-quoted YAML string, leaving every other byte as it is
- [x] 2.3 Copy a linked config as what it holds, and a `config.yaml` folder as a folder, as the CLI reads `config.yaml` whenever it exists

## 3. Tests

- [x] 3.1 Replay the captures (`CliArchiveMergePresetLinksReplayTest`): the stand-in answers only the config each release should be given. The same cases on the real CLIs (`CliArchiveMergePresetLinksContractTest`, `./gradlew cliMatrix`, which gets the platform's YAML library on its classpath)
- [x] 3.2 Unit tests of the rewrite (`LinkedPresetsLinkPathsTest`) and the copy (`CliArchiveMergeTest`)
- [x] 3.3 Mutations through `scripts/mutation-check.py`: 20 run, all killed

## 4. Docs

- [x] 4.1 `docs/cli-parity.md` archive-merge row, `CHANGELOG.md` Fixed bullet, fixture README

## Notes

- The no-CLI preset reader (`LinkedPresets.read`) still resolves from the opened path rather than the root's real path; that is tracked separately.
- Not run as a mutation: dropping the Windows-absolute check from the rewrite. On macOS and Linux `folder()` already refuses `C:\…` and `\…`, so the mutation would survive there. `absolutePathsOfEitherPlatformStayAsWritten` covers it on a Windows run.
- The review gates found an anchored or aliased link left relative (now rewritten), and a config with bytes that aren't UTF-8 left unrewritten (now read as the CLI reads it, each bad byte as U+FFFD).
