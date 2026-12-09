# Tasks

## 1. The block

- [x] 1.1 Add a `lifecycle:` block to `openspec/config.yaml` with the four actions the proposal lists, ids in kebab case, each with a `title`, a one-line `description` and `instructions` (actions accept only those three fields; triggers only `on`, `action` and `mode`). Use upstream's terms (lifecycle actions, hook, trigger, mode, `before`/`completed`).

  Vendor-neutral wording only: no tracker, host or service names. A comment above the block says the actions are for the agent's OpenSpec workflows, and that the plugin's own buttons skip them.
- [x] 1.2 Verify, with the installed CLI (`openspec --version` equal to `openspecTargetVersion`, never `npx`):
  - `openspec lifecycle actions` lists the four actions under their hooks, with their modes;
  - `openspec lifecycle actions --at change.apply.before --json` carries `review-plan`'s instructions;
  - `openspec validate --all --strict` passes, and its `--json` output has an item `{id: "lifecycle", type: "config", valid: true}`, so the strict lifecycle reader ran on the block;
  - `openspec instructions apply --change repo-lifecycle-actions --json` reports `lifecycle.before` with `review-plan` and `lifecycle.completed` with `review-pr`; `instructions archive` reports `before` with `strict-validate` and `completed` with `revalidate-after-archive`.
- [x] 1.3 Grep the config with the leak grep CLAUDE.md gives under "Before any commit" (run with `/usr/bin/grep`), which is broader than the pre-commit hook's pattern. No test reads this repo's own config, so `./gradlew test cliFixtureTest` only confirms nothing regressed; run it anyway.

## 2. Docs

- [x] 2.1 `CLAUDE.md`: under "Agent routing", one paragraph saying these rules are also lifecycle actions in `openspec/config.yaml`, which an agent with 2.3+ OpenSpec skills reaches in its apply and archive workflows. The prose rules stay the gate, for the three reasons the proposal gives (the plugin's buttons and pre-2.3 skills skip the actions; `review-pr` needs every task ticked; the CLI doesn't stop an archive on its own).

## 3. Integration

- [x] 3.1 Open this repo in the IDE with CLI 2.3.0: the OpenSpec tool window shows `Lifecycle actions · 4` with the four hooks. Dogfooding, not a gate: the uiSmoke journey already covers the view.
- [x] 3.2 Post a note on the linked tracker entry reversing the earlier "doesn't use lifecycle actions in its tracked config" line, with the reason.

## Review before the PR

`change-review pr`: the CLI-fidelity audit of the final block and the test-engineer audit both passed. No code, so no code review, platform review or mutations. Fixed from the audit:
- `strict-validate` says what a bulk archive does with a failing change: record it as Failed and continue;
- CLAUDE.md and the proposal say `change.apply.completed` fires when apply finds or leaves every task ticked (it also fires when apply starts on an all-done change).

Noted for a separate change: the CI `openspec validate` job runs without `--strict`.

## Workflow follow-up

- `change-review plan` before the first edit (test-engineer PLAN and the CLI-fidelity audit apply; no platform or UI review: no plugin code), and `change-review pr` before the PR.
- After archive, close the linked tracker entry.
