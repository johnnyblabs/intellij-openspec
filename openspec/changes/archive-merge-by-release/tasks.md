# Tasks

## 1. Captures

- [x] 1.1 The whole archive case set on 1.3.0 and the 18 boundary releases.
- [x] 1.2 `scripts/capture-archive-fixtures.py`: the human `--no-validate` run before 1.5, the merge files' hashes, and new cases for the no-CLI fixes (a main spec with a delta header, with a duplicate requirement, a `## Deprecated Requirement` section, a CRLF main spec); re-capture.

## 2. Code

- [x] 2.1 `CliRunner`: a run with a working directory, and cancellation.
- [x] 2.1a The CLI-merge service: the temporary copy, the validated run (and the `--no-validate` fallback), the result read back, paths rewritten, the clean-up.
- [x] 2.2 `SpecSyncService` uses it with a CLI detected, with the marker override written into the copy; `SpecMerge` with none.
- [x] 2.3 `SpecMerge`'s every-release fixes (misplaced section, structural check, line endings) for the no-CLI path.

## 3. Tests

- [x] 3.1 A `cliMatrix` contract test per release: the plugin's CLI-merge path with that release's real CLI, against the captured runs (bytes, deleted, refusal, reason).
- [x] 3.2 The project is untouched; the temporary folder is removed; a CLI that can't run falls back with a notice.
- [x] 3.3 `ArchiveMergeContractTest` for `SpecMerge` at the target release.
- [x] 3.4 Mutations through `scripts/mutation-check.py`: 28 run, 27 killed; `refusal-paths` was equivalent (the output is rewritten before it's parsed), so the second rewrite was removed. `misplaced-gate` first survived and is killed by a test of 1.16.0's capture.
- [x] 3.5 Review findings: the captured-output replay of every release (`CliArchiveMergeReplayTest`), the line endings against the CRLF bytes, Sync's CLI path on disk (the marker in the copy, the fallback), the run's folder and cancel; the no-validate note quotes the refusal and an empty result is refused; linked `specs/`, `schemas/` and change folders as the CLI treats them; the no-CLI rules gated by release; a cancel is never swallowed; the CLI's child processes are stopped; the fallback notice shows once per release.
- [x] 3.6 A deadlock found by the on-disk test: the root resolver's disposal waited on a lock held through a refresh; the watch set has its own lock.

## 4. Docs and checks

- [x] 4.1 `docs/cli-parity.md`: the `SpecMerge` row, the known gap closed. The fixture README and the CHANGELOG.
- [x] 4.2 `./gradlew build` and `openspec validate --all --strict`.
