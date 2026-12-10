# Proposal

## Why

OpenSpec 2.3 lets a project attach lifecycle actions to the create, apply and archive hooks, and the agent's workflow skills handle them. The plugin shows those actions in the tree, but its own flows bypass them without a word. New Change, Archive and Bulk Archive run the CLI directly, and the CLI documents in its code that it runs no actions itself. Propose and Fast-Forward with Direct API create their change the same way, though upstream's propose and fast-forward workflows run the create actions. Apply refuses a change whose tasks are all done, which is the very point where upstream's apply workflow runs `change.apply.completed`. A user who configured a strict-validate-before-archive action gets it when they type the agent's archive command, and silently loses it when they click the plugin's Archive. Each linked tracker entry records one of these gaps (the instruction readers, the direct-command actions, and Apply at all-done).

## What Changes

- **Direct-command flows say when they bypass configured actions.** With CLI 2.3+, when the project's `lifecycle actions --json` lists actions on a hook a flow bypasses, the flow names them before it runs: Archive (the action, the workflow panel's button and Verify's), Bulk Archive, New Change, and Propose and Fast-Forward with Direct API. The notice says they won't run and offers the agent's workflow as the way to run them, when a tool has that workflow (the selected tool, or under Direct API any detected tool). Projects with no actions on those hooks, or with no 2.3 CLI, see nothing new. The plugin still never runs, orders or enforces an action.
- **An invalid lifecycle config is surfaced.** Upstream's create, apply and archive workflows stop on it, and the plugin's direct flows don't. The notice says so, and the user can still go ahead, as the direct `openspec` commands do.
- **Apply hands off at all-done.** When every task is ticked and the agent's apply workflow is available, the Apply action hands the change to it, as the workflow panel already does. The agent then reports completion and handles `change.apply.completed`. Without the workflow, the plugin keeps the "Consider archiving" notice.
- **Apply's gate follows the CLI's apply state.** The action checks the schema's tracked tasks file instead of `tasks.md` by name. It is blocked when the tracked files match nothing or yield no task, and all-done only with at least one task, all ticked, and every tracked file readable. A schema without task tracking reaches the handoff.
- **The plugin's full apply prompt says what it leaves out.** When Apply falls back to the plugin-built prompt (the tool lacks the apply workflow) and the project lists apply actions, the notice says that prompt doesn't carry them and that the agent's apply workflow does.
- **Instruction readers are pinned against 2.3.** A contract test shows that the plugin's artifact-instruction reads parse under a lifecycle-configured project, and that a custom-schema artifact named `create` still reads as an artifact. `instructions create` is recorded as not adopted in the parity inventory.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `workflow`: the Apply action requirement changes (handoff at all-done, schema-driven tasks gate, the full-prompt notice); a new requirement covers the notice that New Change, Propose and Fast-Forward with Direct API, and every Archive button give when they bypass configured actions or meet an invalid lifecycle config.
- `bulk-archive`: a new requirement covers the same notice, given once per batch before the run.

## Impact

- **Code:** `actions/OpenSpecApplyAction`, `OpenSpecArchiveAction`, `OpenSpecNewChangeAction`, `OpenSpecVerifyAction` (its Archive button), `dialogs/BulkArchiveDialog`, `toolwindow/WorkflowActionPanel` (the Archive button, the full-prompt fallback, `proposeAndGenerate` for Propose and Fast-Forward), `services/WorkflowInvocation` (archive, bulk-archive and new-change skill ids), and a small reader over `util/LifecycleActions` that picks the hooks a flow bypasses. No new CLI command: `lifecycle actions --json` is already in the catalog.
- **UI-bound:** touches `actions/`, `dialogs/` and `toolwindow/`, so the maintainer's uiSmoke run gates the merge.
- **Tests:** contract tests over the captured 2.3.0 `lifecycle/` fixtures; new captures for a plain artifact read under a lifecycle config, and for a custom `create` artifact.
- **Docs:** `docs/cli-parity.md` (the direct-command rows and `instructions create`), `CHANGELOG.md` Unreleased (replaces the line that only documents the gap), and the feature reference.
- **Compatibility:** no change below CLI 2.3 or without a CLI. IntelliJ 2024.2+ unaffected: no new platform API.
