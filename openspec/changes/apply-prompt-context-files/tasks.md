## 1. Captures

- [x] 1.1 `scripts/capture-lifecycle.py`: apply cases `full-spec-driven` (proposal, design, two capabilities, tasks, a stray `notes.md`) and `custom-tracks-decoy-tasks` (`todo.md` tracked, a stray `tasks.md`); capture on every release that has `lifecycle-apply`, and record them in the fixtures README

## 2. Read the answer

- [x] 2.1 `ApplyState` reads `contextFiles` in order (a list, or one path or glob per artifact) and the distinct `sourcePath` of its tasks
- [x] 2.2 `TaskProgress.ApplyCounts` passes them, with the `apply.tracks` files for answers without `sourcePath`

## 3. Build the prompt

- [x] 3.1 `ApplyPromptBuilder`: context files from `contextFiles`, unreadable ones named, the instruction, the tracked files' tasks once; today's files with no readable answer
- [x] 3.2 The closing step follows the instruction for `blocked` and `all_done`; the closing step, `appendSavePathHint` and the panel's after-delivery messages name the tracked files, or no file when nothing is tracked

## 4. Tests and docs

- [x] 4.1 Contract tests replaying every `lifecycle-apply` case on every captured release: the files read, the prompt's sections and order, the instruction, the tracked names
- [x] 4.2 Unit and panel tests: no answer, an unreadable listed file, the save-path hint, the clipboard and editor-tab prompts
- [x] 4.3 `docs/cli-parity.md` (full-prompt row, the 1.3.0 glob reading), CHANGELOG

## Mutation notes

- Resolving the pre-1.14.0 tracked files from the plugin's change folder instead of the answer's survives: comparing and labelling files by real path covers the same case, so the two are layered defenses for a project opened through a symbolic link.
