## 1. Code

- [x] 1.1 `OpenSpecApplyAction.applyState`: with a detected CLI, the CLI's answer or none (a failed run, an answer that can't be read); the files are read only with no CLI, at the target release
- [x] 1.2 `ApplyGate`: the CLI's own error (its JSON from 1.5.0, its `✖ Error:` line before) shows its message and stops; with no state otherwise, hand off to a tool's apply workflow, else deliver with `tasks.md`, else a notice that OpenSpec gave no apply state, with the CLI's error line from stderr (not "No tasks found"); with no CLI, a missing state goes nowhere

## 2. Tests

- [x] 2.1 `ApplyStateOnDiskTest`: on a real disk with the captured preset project, a detected CLI whose run fails or whose answer can't be read gives no count, though the files would give one; with no CLI, the target release's count
- [x] 2.2 `ApplyActionStateTest` and `ApplyGateTest`: the captured error (`n-bad-created`, 1.8.0 to 2.4.1) shows the CLI's message and stops; the captured 1.3.0 and 1.4.0 stderr errors stop in their words; a crash names its error line; with no count, the apply workflow first, then `tasks.md`, then the no-state notice; with no CLI, a refused change goes nowhere

## 3. Docs and gates

- [x] 3.1 `docs/cli-parity.md`: a Ports row for the no-CLI apply state, with upstream line citations; the Readers row; the `apply.requires` known gap with its tracker entry. The fixtures README's `lifecycle-apply` releases and the glob-tracks release
- [x] 3.2 CHANGELOG Fixed entry
- [x] 3.3 `change-review pr`, mutations, `./gradlew build`, `openspec validate --all --strict`

## Notes

- The CLI-fidelity audit of the first plan found that reading the files by the detected release still invents a count where the CLI gave none, so the change aligns Apply with the workflow panel and Verify instead.
- The final CLI-fidelity audit and code review found the notice read only stderr, where from 1.5.0 a `--json` failure is JSON on stdout; the refusal now comes from that JSON, which also covers showing the CLI's own message when it refuses the change.
- Out of scope, tracked separately: replaying every `task-progress` capture per release through the no-CLI reader.
- Kept on purpose after review: with no usable answer, a newer CLI's unknown `state` and a run that never completed (a timeout, a failed launch) also hand off to the agent's apply workflow. That workflow comes with the CLI and knows its states, and it runs its own process; the plugin can't do better than either.
