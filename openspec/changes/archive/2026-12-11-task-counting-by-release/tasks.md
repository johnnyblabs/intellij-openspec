## 1. Captures

- [x] 1.1 `scripts/capture-task-progress.py`: the 1.13.2 grammar and marker trees, edge lines and five custom-schema layouts (a nested glob, a todo file, no apply block, tracks naming no artifact, a glob matching nothing), with `list --json` and `instructions apply --json`, on 1.3.0, 1.5.0, 1.6.0, 1.7.0, 1.8.0, 1.13.0, 1.13.1 and 2.3.0

## 2. Counting

- [x] 2.1 A `CliCommands` entry and parser for `list --json`'s change counts; `ApplyState` reads `taskTrackingConfigured` and `unavailableTrackingFiles`
- [x] 2.2 With a CLI: the change node and Bulk Archive from `list --json`; the panel, Apply and Verify from apply's `progress` (Verify: not applicable, not verified)
- [x] 2.3 Without a CLI or an unreadable answer: 2.3's file choice for each side over `TaskLines`; remove `inProgress`
- [x] 2.4 The panel's watcher follows the tracked files

## 3. Tests

- [x] 3.1 Contract tests: the `list --json` parser and apply's `progress` read every capture on all 8 releases; the 2.3 port equals 2.3.0's `list` and apply counts for every capture
- [x] 3.2 Each surface with a CLI shows the CLI's count (seams for the tree, Bulk Archive, Verify, the panel); tests that pinned `[~]` or a release-less count updated, with the capture as the reason

## 4. Docs and gates

- [x] 4.1 `docs/cli-parity.md` task-lines row (captures, the two counters, the XDG-schema difference); fixtures README; `docs/feature-reference.md`; `CHANGELOG.md`
- [x] 4.2 `change-review pr`, the mutations, the full build, `openspec validate --all --strict`; the PR waits for uiSmoke

Mutation survivors, each with a reason:

- `WorkflowActionPanel.applyCounts` returning no count: the panel has no unit-level harness. The method maps `TaskProgress.applyCounts`, which is tested on every surface, to the label's two numbers in one line, and the maintainer's uiSmoke run drives the panel.
- `TaskProgress.applyCounts` with no `openspec` path counting zero instead of none: that path is null only for a project with no base path, where no change and no panel exist to show a count.
