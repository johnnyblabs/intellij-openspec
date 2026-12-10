## Why

The v2.3.0 release gates found two places where the plugin says something the CLI contradicts.

- **Apply at all-done hides an invalid lifecycle config.** When every task is done, the Apply action shows "All tasks complete … Consider archiving." It asks for the lifecycle notice only to decide on a handoff, and it acts only on `Skipped`, so it drops an `InvalidConfig` answer. OpenSpec 2.3's apply workflow handles the same state differently (`templates/workflows/apply-change.js:64`): "If `lifecycleError` is present, report it and finish". The CLI reports that error at all-done too (`fixtures/cli/2.3.0/lifecycle/bad-mode/instructions-apply.json`: `state: all_done` with `lifecycleError`). The plugin's other apply surfaces already report it: the full prompt's guidance line and the lifecycle notice.
- **The all-done notice is laxer than the CLI.** "Consider archiving" drops the review step the CLI's own `instruction` names on every release (1.x: "Consider running tests and reviewing the changes before archiving"; 2.x: "Review or verify the change as appropriate before archiving").
- **Explore says "nothing is created".** Both Explore actions describe themselves this way (`plugin.xml`), and so does the feature reference. On every release the explore workflow writes change artifacts when the user asks:
  - 1.3.0–1.10.0: "You MAY create OpenSpec artifacts … if the user asks".
  - From 1.11.0: within a confirmed scope, so also after the user agrees to the agent's offer.
  - From 1.8.0: it scaffolds a new change with `openspec new change` when asked to capture one.
  - 2.3.0: once the capture is confirmed it runs the project's `auto` create actions, and asks before `suggest` ones.

  The description says the workflow does less than it does.

## What Changes

- Apply reads the `lifecycleError` that `instructions apply --json` already returns. It is the field the apply workflow reads, so Apply needs no extra CLI run. At all-done with an error, Apply shows a warning, whether or not a tool has the apply workflow. The warning gives:
  - the CLI's completion instruction;
  - the CLI's error message, with up to three of its issues and its fix;
  - that your agent's OpenSpec 2.3 create, apply and archive workflows stop until the config is fixed.
- The all-done notice uses the CLI's own `instruction` text instead of "Consider archiving". With no CLI, it keeps the plugin's wording.
- The Explore and Explore This Change descriptions, and the feature reference's Explore row, say Explore writes no code, and creates or updates change artifacts only if the user asks or agrees.

## Capabilities

### New Capabilities

### Modified Capabilities
- `workflow`: the Apply action's all-done notice reports an invalid lifecycle config.

## Impact

- `actions/OpenSpecApplyAction`, `actions/ApplyGate` (the all-done message), `META-INF/plugin.xml` (two descriptions), `docs/feature-reference.md`, `CHANGELOG.md`.
- UI: a notification's text and two action descriptions, so the PR waits for the maintainer's uiSmoke run.
- No platform API change; 2024.2+ support is unaffected.
