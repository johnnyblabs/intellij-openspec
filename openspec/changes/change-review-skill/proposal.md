# Proposal

## Why

CLAUDE.md already names this repo's review gates and their trigger points:
- the test-engineer PLAN at the start of every change;
- the CLI-fidelity audit twice per change, on the proposal and on the finished code;
- the test-engineer AUDIT and intellij-code-reviewer before the PR.

In practice they were skipped, merged into one pass "because the change was small", or run only when the maintainer asked for a review. Each time a review was asked for, it found real defects: a regression that a captured run already showed, untested branches, a retry loop with no end. Those defects sat in the gates that hadn't run. The gates exist; what's missing is a single step that runs them, so they can't be trimmed.

A second failure came from the mutation checks themselves. They edit and restore source files in the working tree, so a build or a reviewer working in the same tree at the same time read half-mutated code. The result was false failures (`NoClassDefFoundError` across unrelated tests) and an edit nearly lost to a restore. A mutation harness written inline in the shell also misreported twice: unquoted test filters were expanded by zsh, and an edit that didn't compile was counted as a pass.

## What Changes

- **A new project skill, `change-review`** (`.claude/skills/change-review/SKILL.md`), tracked and vendor-neutral, with two modes:
  - **`plan`**, before any code: the test-engineer PLAN and the CLI-fidelity audit of the proposal, in parallel and read-only. Their findings are folded into the plan before code is written.
  - **`pr`**, before a PR is opened: the CLI-fidelity audit of the finished code, the test-engineer AUDIT, and intellij-code-reviewer when the diff touches PSI, VFS, the EDT, services, actions, dialogs or the tool window. They run in parallel and read-only, and each is given the code rather than conclusions. Their findings are gathered into one ranked list; each is fixed, or recorded with its reason, before the PR.

  The skill also says when a gate doesn't apply (for example, no CLI-fidelity audit for a change that doesn't touch CLI behaviour; a provider check instead for Direct API changes). It says so explicitly; a gate is never skipped for size.
- **A tracked mutation harness, `scripts/mutation-check.py`.** It takes a list of mutations (file, exact old text, replacement, label) and the test filters. It runs each one in a temporary git worktree that holds the current uncommitted change, so the main tree, and any build or reviewer in it, is never touched. For each mutation it reports the tests that failed, and counts a mutation that doesn't compile as unproven, not as killed. Reviewers stay read-only and return their mutation lists; the harness runs them.
- **CLAUDE.md points at the skill** at the trigger points in "Agent routing": `change-review plan` at the start of a change, `change-review pr` before the PR. The existing rules stay as the reference for what each gate checks.

Not in this change: a hook that blocks opening a PR until `change-review pr` has run on the branch's head commit. That's the hard guarantee, kept for later if the skill alone doesn't hold.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

None: this changes agent tooling, not plugin behavior (`skip_specs: true`).

## Impact

- **Files:** `.claude/skills/change-review/SKILL.md` (new), `scripts/mutation-check.py` (new) with its test `scripts/tests/test_mutation_check.py` and captured Gradle output under `scripts/tests/fixtures/gradle/`, `CLAUDE.md` (agent routing), `.claude/agents/test-engineer.md` (AUDIT returns mutations for the harness rather than editing the tree).
- **Not affected:** plugin code, specs, the IntelliJ 2024.2+ support range, and CI (`.claude/**` and `CLAUDE.md` are bypass paths; `scripts/` isn't built).
- **Not affected either:** the gitignored tracker and release skills, and the `openspec`-managed `openspec-*` skills.
