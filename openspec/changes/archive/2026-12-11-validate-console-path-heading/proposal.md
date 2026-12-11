## Why

Validate's console report groups issues under a heading for each file, shortened to start at `openspec/`. The shortening cuts the path at the first text `openspec/` anywhere in it, so a project under a parent folder whose name ends in `openspec`, such as `…/intellij-openspec/demo/openspec/config.yaml`, shows a long wrong heading (`openspec/demo/openspec/config.yaml`) instead of `openspec/config.yaml`. Every file heading is affected. The link still opens the right file, because its target is the full path. Tracked as a linked tracker issue.

The same PR records a decision on the onboard workflow: the plugin leaves guided onboarding to the agent and adds no Guided Tour action.

## What Changes

- Validate passes the project's resolved `openspec` folder to the console report. A file inside it is headed `openspec/<path inside it>`, which also covers a store root outside the project.
- A path outside that folder is shortened at the first whole `openspec` path segment, never at a substring of a folder name. A capability named `openspec` (`openspec/specs/openspec/spec.md`) keeps its full tail, because the first segment wins.
- A CLI pseudo-path (`spec/auth`) still passes through unchanged.
- `WorkflowParityContractTest`'s reason for not surfacing `onboard` records the decision: the agent's onboard skill is the guided tour, and the plugin's Getting Started and Setup Wizard cover setup.

## Capabilities

### New Capabilities

### Modified Capabilities
- `validation`: a new requirement that the console report's file headings name each file from its `openspec` folder.

## Impact

- `actions/ValidationConsoleFormatter` (`displayPath`, `format`), `actions/OpenSpecValidateAction` (passes the root), `ValidationConsoleFormatterTest`, `WorkflowParityContractTest`, `CHANGELOG.md`.
- The console report is UI, so the PR waits for the maintainer's uiSmoke run.
- No platform API change; 2024.2+ support is unaffected.
