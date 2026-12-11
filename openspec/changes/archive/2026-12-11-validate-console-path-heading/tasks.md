## 1. Headings

- [x] 1.1 `ValidationConsoleFormatter.displayPath(path, openspecRoot)`: inside the root, `openspec/` plus the path inside it; otherwise the tail from the first whole `openspec` segment; otherwise the path unchanged. `format` takes the root; `forProject` passes `OpenSpecFileUtil.openspecPath(project)`, and the Validate action calls it; the segment rule applies only to a file path, so a pseudo-path such as `spec/openspec` passes through
- [x] 1.2 `ValidationConsoleFormatterTest`: a parent folder ending in `openspec` (with and without the root), a capability named `openspec`, a store root outside the project, a sibling folder sharing the root as a prefix, a trailing slash, an empty root, pseudo-paths (`spec/openspec` too), Windows paths with either root form, the link target staying the full path, and `forProject` taking the project's folder

## 2. Onboard decision

- [x] 2.1 `WorkflowParityContractTest`: the `onboard` not-surfaced reason records the decision (the agent's onboard skill is the tour; Getting Started and the Setup Wizard cover setup)

## 3. Docs and gates

- [x] 3.0 `OpenSpecValidateAction`: the results callback expires with the project (found by the platform review); `docs/openspec-support.md` onboard rows

- [x] 3.1 `CHANGELOG.md` Unreleased
- [x] 3.2 `change-review pr` (test audit, code review, platform review; findings fixed or recorded), mutations 18 of 19 killed (M13 recorded), the full build, `openspec validate --all --strict`; the PR waits for uiSmoke

## Recorded

- Mutation M13 (the Validate action calls `format(result, scope, null)` instead of `forProject`) has no killing test: a light test project can't sit under a folder named `openspec`, the only layout where the root changes the heading. `forProject` itself is covered (M11).
- While the root resolver's first resolution is pending, `forProject` passes `<project>/openspec`, so a store's file heading shows its full path until it finishes.
