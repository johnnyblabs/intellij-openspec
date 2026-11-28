# Design

## Context

The gates are agent invocations with standard briefs. Their failure was orchestration: the orchestrator decided, change by change, which gates to run and when, and trimmed them. Mutation checks were the one gate that writes to the tree, and they ran in the same tree as builds and reviewers.

## Goals / Non-Goals

**Goals:**
- One named step per trigger point, running every gate that applies, in parallel, with briefs that carry code and not conclusions.
- Mutation checks that can't corrupt or be corrupted by work in the main tree, and that can't silently misreport.

**Non-Goals:**
- Enforcing the step with a hook (left for later).
- Changing what each agent checks: the agents' own files stay the reference for their discipline.

## Decisions

- **Two modes in one skill, not two skills.** `plan` and `pr` share the brief rules (read-only, code not conclusions, one consolidated findings list) and the per-change inputs (the change directory, the diff). One skill keeps them together.
- **The skill states which gates apply, and why one doesn't.** Not every change mirrors CLI behaviour; a Direct API change gets the provider check instead of the CLI-fidelity audit. The skill lists the conditions, so a gate is left out for a stated reason, never for the change's size.
- **Reviewers are read-only; the harness runs mutations.** A reviewer that edits files collides with everything else in the tree. The test-engineer AUDIT returns its mutation list (file, exact old text, replacement, which test must fail), and the orchestrator runs it through the harness afterwards.
- **The harness copies the uncommitted change into a temporary worktree.** The Agent tool's worktree isolation starts from the last commit, but reviews here run on uncommitted work. The harness runs `git worktree add --detach <tmp> HEAD`, applies `git diff HEAD` (tracked changes), and copies `git ls-files --others --exclude-standard` (untracked files) into it. It mutates and tests there and removes the worktree at the end. Gradle builds in that copy use their own `build/` folder, so they never touch the main tree's. *Alternative considered:* committing a WIP commit before each review (simpler checkout, but it puts review commits into the branch or forces amends).
- **The harness reports what failed, by name, and treats a mutation that doesn't compile as unproven.** It passes the test filters to Gradle as arguments (never through a shell, so no glob expansion), greps for failed test names, and checks for compile errors separately. A mutation with no failing test and no compile error is "survived"; one that doesn't compile is "unproven", for the orchestrator to rewrite.

## Risks / Trade-offs

- **A full build per mutation in a cold worktree is slower** than in the warm main tree: the first build compiles everything. → The harness runs every mutation in the same worktree in turn, so only the first build is cold.
- **The skill can still be skipped.** → The CLAUDE.md pointers and the saved feedback rule make it the default; the hook remains the escape hatch if that isn't enough.
