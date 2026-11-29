# Proposal

## Why

The plugin decides which workflows a project has (and so which workflow actions it offers) by porting three upstream rules from `dist/core/profiles.js`. The full CLI parity sweep found that none of them is captured on both sides of its boundary. The linked tracker issue records it:

| Rule | Boundary | Plugin port | Captured today |
|---|---|---|---|
| The core set gains `sync` | 1.4.0 | `WorkflowProfileService.coreWorkflows` | only 1.15.0 onward |
| The core set (and the full set) gains `update` | 1.6.0 | the same | only 1.15.0 onward |
| A custom profile with `archive` or `bulk-archive` gains `sync`, inserted before the first of them | 1.10.0 | `WorkflowProfileService.resolve` | 1.15.0 only, by hand |

Reading each cached release's `profiles.js` confirms the three boundaries. But a source reading is not a capture, and the 1.15.0 profile captures were made by hand with no script, so they can't be re-run or extended.

The audit of this plan also found two divergences the planned captures would not have shown:
- **Ids the release doesn't have.** `init` installs only the workflows it has a template for (`dist/core/shared/skill-generation.js`, `filterSet.has(entry.id)`). A custom list naming `update` on 1.3–1.5, or a misspelled id, installs nothing for it. The plugin keeps every stored id, so it treats that workflow as active.
- **An unknown CLI version.** When the CLI is there but its version can't be read, the plugin skips the 1.10 `sync` rule, though it otherwise follows the newest release.

## What Changes

- A capture script for the profile cases: a real `openspec init` under a hand-placed global config, recording `config list --json` (the stored profile) and the workflows `init` actually installed (the oracle). It covers the existing cases (`fresh`, `stale-core`, `custom-archive-no-sync`) and runs on any release from the shared package cache.
- Captures on each side of each boundary: `fresh` on 1.3.1, 1.4.1, 1.5.0 and 1.6.0, and `custom-archive-no-sync` on 1.9.0 and 1.10.0, with 1.15.0 re-captured by the script.
- `capture-workflow-ids.py` (upstream's exported `CORE_WORKFLOWS` and `ALL_WORKFLOWS`) run on 1.3.1, 1.4.1, 1.5.0 and 1.6.0, so both the core and the full set have a capture on each side of 1.4.0 and 1.6.0.
- The contract tests widened: `CoreWorkflowsContractTest`'s release floor, and a profile contract test that replays every captured case through `WorkflowProfileService.resolve` against the installed workflows.

- The plugin aligns on both divergences. A custom profile's workflows are the stored ids the release has, from a per-release list of all workflow ids (`ALL_WORKFLOWS`, which gains `update` at 1.6.0) pinned by the `workflows.json` captures. With an unknown version, the newest rules apply, including the `sync` rule.

- Two UI gaps the review found next to this, fixed with the same per-release list:
  - an action whose workflow the detected release doesn't have at all is hidden: Revise Change before 1.6.0, which was shown disabled with a tooltip saying the custom profile would enable it;
  - the empty workflow panel's hint no longer names `onboard` or `sync` as "in the OpenSpec menu", since neither has a menu action there.

If a capture disagrees with the port anywhere else, the change is revised before more code is written.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `profile-visibility`: a custom profile's workflows leave out ids the release doesn't have, an unknown CLI version follows the newest rules, and an action for a workflow the release lacks is hidden.
- `workflow`: the empty-panel hint names only workflows with a menu action.

## Impact

- **Scripts:** a new `scripts/capture-profile-workflows.py`; `scripts/capture-workflow-ids.py` gains the shared package cache, so it can run on any release without a global install.
- **Fixtures:** `fixtures/cli/<version>/config-list/` and `<version>/workflows.json` for the new releases; the fixture README.
- **Tests:** `CoreWorkflowsContractTest`, a new `ProfileWorkflowsContractTest`, and `WorkflowProfileServiceTest`'s 1.15.0 cases, which move to the contract test.
- **Docs:** `docs/cli-parity.md` (the `CORE_WORKFLOWS` and custom-profile rows, their captures, the known gap closed).
- **Code:** `WorkflowProfileService` (a per-release `allWorkflows`, the filter in `resolve`, the unknown-version case); `WorkflowParityContractTest` learns per-release workflow ids.
- **Compatibility:** no platform API change. Behavior changes only for a custom profile naming an id its release lacks, and for a CLI whose version can't be read.
