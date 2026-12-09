## Why

This repo's own process rules say when a review or check is due: `change-review plan` before the first code edit, `change-review pr` before a PR, and `openspec validate --all --strict` before archiving. Today they live only in prose the agent has to remember, and they have been missed more than once. OpenSpec 2.3's lifecycle actions attach instructions like these to the workflow hooks themselves, so the agent's apply and archive workflows reach them at the right step. The plugin now shows lifecycle actions in its tool window, so using them here also dogfoods that view. Tracked in the linked tracker entry; it reverses the note recorded there that this repo wouldn't use lifecycle actions in its tracked config.

## What Changes

- **A `lifecycle:` block in this repo's `openspec/config.yaml`** with four actions, each attached to one built-in hook:
  - `review-plan`, `change.apply.before`, `auto`: when the apply output's progress shows no task complete yet (`progress.complete` is 0, the start of implementation), ask whether `change-review plan` has run for this change, and run it if not; otherwise do nothing. The hook fires on every apply start and resume, so the check reads the CLI's own count instead of offering the review each time. Asking is the action's own step: `auto` only means the agent starts it without asking first;
  - `review-pr`, `change.apply.completed`, `suggest`: run `change-review pr` before opening the PR;
  - `strict-validate`, `change.archive.before`, `auto`: run `openspec validate --all --strict` on the branch; if it fails, don't sync specs or move this change, and report the failures, saying when they belong to another change or a main spec (in a bulk archive the check runs once per change, on the whole tree, and a failing change is recorded as Failed while the batch continues);
  - `revalidate-after-archive`, `change.archive.completed`, `auto`: run `openspec validate --all --strict` again and report any failure, to fix before merging. It only reports, and never stops a bulk archive, whose tree is part-archived until the batch ends.
- **Vendor-neutral only.** The config is published, so the block names only tracked, public tools (the `change-review` skill, the `openspec` CLI). Tracker steps stay in the gitignored tracker skills.
- **CLAUDE.md points at the block.** The prose rules stay the gate:
  - the plugin's own New Change, Archive and Bulk Archive skip lifecycle actions, and so do agents whose OpenSpec skills predate 2.3;
  - `change.apply.completed` fires only when apply finds or leaves every task ticked, so a PR opened with a task still open (a manual uiSmoke or sandbox check) never reaches `review-pr`;
  - the CLI doesn't stop an archive on a failing action; `strict-validate` stops it only because its instructions say to.

Not in this change: an action for opening, advancing or closing tracker entries (private); `change.create.*` actions; any plugin code.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

None. This changes the repo's own configuration, not plugin behavior (`skip_specs: true`).

## Impact

- **Config:** `openspec/config.yaml` gains the block. The CLI accepts it (checked with `openspec lifecycle actions` and `openspec validate --all --strict`). The plugin's config readers leave the block out, as they do for every project from 2.3.
- **Workflow:** an agent whose OpenSpec skills come from 2.3 or later (this repo's are) gets the actions in `instructions apply` and `instructions archive` (bulk archive: once per change). `instructions create` and the artifact instructions carry none: the block has no `change.create.*` action. With the plugin's own buttons, or an older CLI, nothing changes.
- **Docs:** `CLAUDE.md` (a pointer under Agent routing). No user-facing docs: this is the repo's own process.
- **Compatibility:** no plugin or platform change.
