## 1. Capture

- [x] 1.1 Add a `tracks-paths` project to `scripts/capture-task-progress.py`. Its cases: `/todo.md`, `../outside.md` (the file present, and absent), a `..` value naming a folder, `sub/../todo.md`, a NUL written as a YAML escape, `""`, `"."`, `\todo.md`, a folder at the tracked path (holding a file with tasks), another artifact's `generates` absolute (outside `apply.requires`), and a `template` outside its folder. Every change also holds a `tasks.md` whose counts differ from the tracked file's. Capture on every release in `TaskProgressCaptures.RELEASES`, and check with `git status` that only the new project's files appear
- [x] 1.2 Read the captured `list` and `apply` outputs across 1.7.0/1.8.0 and 1.13.1/1.13.2, and at 2.4.1, against the proposal's source reading. Record any difference in the design before porting. Done when each case has a confirmed outcome per release
- [x] 1.3 Record the project in the `task-progress` section of `src/test/resources/fixtures/cli/README.md`, and add it to `TaskProgressCaptures` and its every-release check

## 2. Port

- [x] 2.1 From 1.8.0, resolve a schema with a path field that fails `relativeInside` as `REFUSED` (`TaskFiles.resolve`). Prove it at every release through `ApplyDiskStateTest` (the apply side against each capture, with exact totals) and a `TaskProgressContractTest` case for the list side and the named tracked files
- [x] 2.2 Before 1.8.0, join `apply.tracks` as `path.join` does on the platform, with no containment check, and read an empty value as no tracking. Prove it with the captured `/todo.md`, `../outside.md`, `""` and `\todo.md` cases, and the boundary pair at 1.7.0/1.8.0 in `theBoundariesAreCapturedOnBothSides`
- [x] 2.3 Before 1.13.2, give no apply answer for a folder at the literal tracked path; from 1.13.2 keep "missing". Prove it with the captured folder case and the boundary pair at 1.13.1/1.13.2, and in the panel's tracked files at a detected 1.13.1 (`ApplyPromptContextFilesPanelTest`, or `TaskFiles.trackedTaskFiles` if the panel test can't replay it)
- [x] 2.4 Name the schema in the no-CLI no-answer notice (`ApplyGate.noAnswerMessage`). Prove it with an `ApplyActionStateTest` case: `../outside.md` at the target with no CLI shows that notice and delivers nothing, and a folder at the target still shows the blocked notice
- [x] 2.5 Update the existing tests that pinned the old reading (`TaskFilesTest` outside-path and NUL cases, the old notice text) and correct `relativeInside`'s doc to name 1.8.0

## 3. Review and documentation

- [x] 3.1 Run the test-engineer's mutations through `scripts/mutation-check.py`, plus one per new rule (each floor, the folder rule both ways, the leading-separator strip, the `generates`/`template` loop). Every survivor gets a test or a recorded reason here
- [x] 3.2 Update `docs/cli-parity.md`: resolve the Known gaps row for this, and record what remains (symbolic links from 1.8.0, drive-letter values, the panel's Apply button). Add a `CHANGELOG.md` entry under Unreleased

## Notes

- Every captured outcome matched the source reading in the proposal; the design needed no correction from the captures.
- A folder at the tracked path at the target release: the target reports the change blocked with its tasks artifact missing (captured), and with no CLI Apply says so ("Finish tasks … first"), delivering nothing (`ApplyPathRulesOnDiskTest`, which also keeps an installed CLI from answering the artifact check).
- A linked preset's schema isn't checked for the path rule: from 2.4.0 a preset schema that doesn't load stops the whole root, which belongs to the recorded gap that the plugin doesn't check a collection's `schema.yaml` (`docs/cli-parity.md`).
- A detected CLI whose version is missing or isn't a version is read by the target release with the path rule off, so an unreadable version never makes the plugin stricter than the CLI it runs.
- The workflow panel's task watcher now also counts an edit to a tracked file outside the change, which before 1.8.0 `../todo.md` can name (`ArtifactFileWatcher.watches`).
- The backslash and drive-letter readings before 1.8.0 follow the platform and aren't captured on Windows: the captured backslash case is replayed only off Windows, and `TaskFilesTest` checks each platform's reading. An `apply.tracks` ending in a slash, a symbolic link leaving the change, and the panel's own Apply button on no answer are recorded in `docs/cli-parity.md` and tracked separately.
- Mutations: 20 run through `scripts/mutation-check.py`, 19 killed. The survivor strips a leading `/` at every release instead of only before 1.8.0. It is equivalent: from 1.8.0 a value with a leading `/` never reaches the join, because the path rule refuses its schema first, and the only other caller (`matching`, given an absolute path the CLI already normalized) names no file either way. A linked preset's schema, which isn't checked, is the recorded gap above.

