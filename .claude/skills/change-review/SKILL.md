---
name: change-review
description: Run this repo's standing review gates for an OpenSpec change, all that apply, in parallel and read-only — `plan` before any code (test-engineer PLAN, the CLI-fidelity audit of the proposal), `pr` before opening a PR (the CLI-fidelity audit of the code, test-engineer AUDIT with mutations through scripts/mutation-check.py, intellij-code-reviewer for platform code). Use at the start of implementing a change and before every PR; never skip or merge a gate because a change looks small.
---

# Change review: the gates, run every time

The gates are named in CLAUDE.md ("Agent routing"). This skill is the one step that runs them, so none is trimmed. A review the maintainer has to ask for means a gate was skipped.

**Input:** the change name (its folder is `openspec/changes/<name>/`), and for `pr` the branch's uncommitted or committed diff against `main`.

## Brief rules (every gate)

- **Read-only.** Every reviewer is told not to run Gradle and not to edit files: a build or a mutation in the shared tree corrupts the others' reads. Mutations are run afterwards through `scripts/mutation-check.py`.
- **Give the code, not conclusions.** Point at the change folder and `git diff`; say what the change claims, never that it's right. Ask for findings with `file:line`, a verdict first, and a word limit.
- **Launch the gates in one message**, so they run in parallel, and say what is running while they do.
- **Nothing to confirm.** Don't hand a reviewer your hypothesis to check; ask the question.

## `plan` — before any code

Run after the proposal (and design, if any) is written and validates, before the first code edit.

| Gate | Applies when | Brief |
|---|---|---|
| test-engineer, PLAN | every change | design the tests: oracle and fixtures, which suite, behavioural tests where a wrong result changes what a user sees, the mutation list to run later, existing tests that will break |
| openspec-guru, CLI-fidelity audit of the proposal | the change mirrors, wraps or acts on CLI output or state | made-up requirements; behaviour stricter or laxer than the CLI's on any release; consent gaps; wording against upstream terms; is the capture faithful and sufficient |
| openspec-guru, Direct API provider check | the change touches a Direct API provider | against the live provider docs: request and response fields, headers, deprecations |
| jetbrains-platform-guru | the change uses an IntelliJ Platform API or extension point the plugin doesn't use yet | feasibility on 2024.2+, threading and dumb-mode implications |
| plugin-ui-specialist | the feature needs a UI home, or a demo or walkthrough is planned | which surface tells the story, and how a user discovers it |
| workflow ↔ UI parity audit (openspec-guru + plugin-ui-specialist) | the change touches a workflow-bound action | the action does what its workflow does in every delivery mode, its name and description match, it's gated right, and it's discoverable |

Fold the findings into the proposal, design and tasks before writing code. When a finding reshapes the design, send the revised plan back to the same auditor before coding.

## `pr` — before opening the PR

Run when the code is written, the affected tests pass, and the docs are updated.

| Gate | Applies when | Brief |
|---|---|---|
| openspec-guru, CLI-fidelity audit of the code | the change mirrors, wraps or acts on CLI output or state | the same questions as the proposal audit, now of the code and every caller |
| openspec-guru, Direct API provider check | the change touches a Direct API provider | as in `plan`, of the finished code |
| test-engineer, AUDIT | every change | vacuous tests, hand-written expected shapes, uncovered branches, callers with no behavioural test; return the mutations to run (file, exact old text, replacement, which test must fail) |
| generic code review (`/code-review`) | every change with code | correctness bugs in the diff |
| intellij-code-reviewer | after the generic review, when the diff touches PSI, VFS, the EDT, services, actions, inspections, dialogs or the tool window | threading, disk I/O on the EDT, service lookups, disposal |
| workflow ↔ UI parity audit | the change touches a workflow-bound action | as in `plan`, of the finished code |

Then:

1. **Run the mutations** with `scripts/mutation-check.py` (below), the test-engineer's list plus one per new rule. A survivor needs a test, or a recorded reason (an equivalent mutation) in `tasks.md`. An unproven one is rewritten until it gives a verdict.
2. **One findings list**, most severe first. Each finding is fixed, or recorded with its reason in `tasks.md` or `docs/cli-parity.md`. A finding that turns on upstream behaviour is confirmed with a capture before it's acted on.
3. **The full build and `openspec validate --all --strict`** on the final tree, then the PR.
4. **Local gates CI can't replace.** A change that adds or changes a `com.intellij.*` reference in Java runs `./gradlew verifyPlugin` before the push (the pre-push hook does this). A PR that changes UI (dialogs, the tool window, notifications, an action's presentation) waits for the maintainer's uiSmoke run before it merges; say so when the PR is ready.

## When a gate doesn't apply

Say so, with the reason, in the message that launches the others: "no CLI-fidelity audit: nothing here mirrors CLI behaviour"; "no platform review: no services, threading, UI or platform API". Size is never a reason.

## Mutations: `scripts/mutation-check.py`

```bash
python3 scripts/mutation-check.py mutations.json \
    --run 'test=*ToolListReaders*,*ToolListCallers*' --run 'cliFixtureTest=*SkillToolListRelease*'
```

`mutations.json` is a non-empty list of `{"label", "file", "old", "new"}`: `file` is a path relative to the repository (an absolute path or one with `..` is refused), and `old` must occur in it exactly once. Each `--run` is one Gradle task with its own filters; every filter must match a test in that task, since Gradle fails a filtered task that runs nothing.

The harness runs everything in a temporary worktree holding the current change (the last commit, the uncommitted diff and the untracked files; gitignored files aren't copied), so the main tree and anything working in it are untouched. It runs Gradle without the daemon, and removes the worktree afterwards, including after an error or Ctrl-C.

- **Baseline first.** The unmutated run must be green, or no mutation is judged.
- **Each mutation** reports:
  - `killed`, naming the failing tests;
  - `survived`;
  - `unproven`: `old` not found exactly once, it didn't compile, no tests ran, or the build failed without a failing test.

  Rewrite an unproven mutation until it gives a verdict.
- **Exit status:**
  - 0: every mutation killed;
  - 1: one survived or is unproven;
  - 2: a usage error, a baseline that isn't green, or nothing judged;
  - 130: interrupted.
- `--save-output DIR` keeps each run's Gradle output.

Its own tests: `python3 -m unittest discover -s scripts/tests` (verdicts against Gradle output it captured itself).
