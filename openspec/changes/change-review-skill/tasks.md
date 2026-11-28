## 1. The skill

- [x] 1.1 `.claude/skills/change-review/SKILL.md`, vendor-neutral:
  - the `plan` and `pr` modes and the gates each runs;
  - when each gate applies, and the reason to state when one doesn't;
  - the brief rules (read-only, code not conclusions, nothing for the agent to confirm);
  - folding findings into one ranked list, each fixed or recorded with its reason.
- [x] 1.2 The test-engineer agent: in AUDIT mode it returns mutations for the harness (file, exact old text, replacement, which test must fail) instead of editing the tree.

## 2. The mutation harness

- [x] 2.1 `scripts/mutation-check.py` (after the test plan: a baseline run that must be green, bytes rather than text, a build that fails without a failing test counted as unproven, each Gradle task given its own `--tests` filters since Gradle applies them to the task before them):
  - a temporary worktree at HEAD, with `git diff HEAD` applied and the untracked files copied in;
  - each mutation applied, the Gradle task run with the test filters as arguments, and the source restored;
  - a per-mutation verdict: killed (failing tests named), survived, or unproven (didn't compile, or the old text wasn't found);
  - the worktree removed at the end, even after a failure.
- [x] 2.2 Checked on recent known mutations in `SkillToolList`, each verdict as expected:
  - the JS trim turned into Java `strip()`: killed, naming `SkillToolListReleaseContractTest`;
  - the recorded below-1.8 equivalent: survived;
  - an edit that doesn't compile, and old text that occurs twice: both unproven;
  - a filter matching no test: the baseline is unproven, and nothing is judged.

  While it ran, the main tree's status and diff hashes didn't change, and a per-second watch of the mutated file saw no change. After a Ctrl-C the worktree, its temp folder and Gradle were all gone. That needed `--no-daemon`: a shared daemon outlived the run and recreated folders in the removed worktree.
- [x] 2.3 `scripts/tests/test_mutation_check.py` checks the verdicts against Gradle output the harness captured itself (`scripts/tests/fixtures/gradle/`), plus the per-task filter arguments. Mutation: removing the compile-error check fails it.

- [x] 2.4 After the `pr` review:
  - a mutation's `file` must be relative and inside the repository (an absolute path edited the main tree);
  - the worktree is built inside the cleanup, so a failing `git apply`, a copy or Ctrl-C removes it;
  - an empty mutation list, or nothing judged, exits 2;
  - CRLF output and a class-level `FAILED` line are read;
  - `--run TASK=` needs a filter;
  - files are read and written as UTF-8.

  The harness's tests grew from 7 to 13. Mutations, each failing them: the compile, no-tests and exit-code checks; the task dropped from the arguments; `any` for `all`; an empty list passing; escaping paths allowed; CRLF not handled.
- [x] 2.5 The skill's gate tables now hold every gate CLAUDE.md names:
  - in `plan`: jetbrains-platform-guru, plugin-ui-specialist, the workflow ↔ UI parity audit;
  - in `pr`: the generic code review before intellij-code-reviewer, the parity audit, and the `verifyPlugin` and uiSmoke gates;
  - its harness section says what the harness reports and exits with.

## 3. Wiring and docs

- [x] 3.1 CLAUDE.md "Agent routing": `change-review plan` at the start of a change and `change-review pr` before the PR; the harness for mutation checks.
- [x] 3.2 `openspec validate --all --strict`.
