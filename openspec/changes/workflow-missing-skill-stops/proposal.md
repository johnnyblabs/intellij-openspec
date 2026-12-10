# Proposal

## Why

When the AI tool lacks a workflow's skill, Apply (clipboard and editor tab) and Explore build their own prompt and send that instead. From OpenSpec 2.3 the agent's router skill rules the other way: when the skill for a step is unavailable, stop, tell the user which skill to add (`openspec config profile`, then `openspec update`), and don't substitute another workflow. The rule is written for the agent, not for a client; the plugin adopts it deliberately, so that it doesn't hand an agent whose router forbids substitution a substitute. The plugin's prompt also skips everything the CLI-driven workflow does: the schema's context files, the blocked state, and lifecycle actions. The linked tracker entry records the gap.

## What Changes

- **Apply stops when the selected tool has no apply workflow and the project's router skill comes from 2.3 or later.** In clipboard and editor-tab delivery it shows a notice naming the missing apply workflow and how to add it, instead of copying or opening the plugin-built prompt. The remedy follows the cause: another tool has it (set the selected tool up with Manage AI Tools…, or pick that tool), or no tool has it (add it to the OpenSpec profile, then Update OpenSpec…). Direct API's existing stop uses the same wording.
- **Explore stops when no tool has the explore workflow and the router skill comes from 2.3 or later.** Agent delivery (clipboard and editor tab) shows the same kind of notice instead of the built-in default prompt. When some tool has the skill, Explore keeps handing off to it, as today.
- **Older routers, or none, keep the plugin's prompt.** 2.2's router carried on without the skill (through `openspec instructions apply`), and earlier releases had no runtime rule. The plugin's prompt is not 2.2's path, which is recorded as a deliberate difference. Gating on the skills, not the CLI, follows the router the agent actually has, so a 2.3 CLI with skills still from 2.2 doesn't stop, and a machine-skills cache that hasn't loaded can't cause a false stop.
- **Direct API Explore keeps its built-in default.** It's the plugin's own in-IDE conversation, not a handoff to an agent workflow.
- **The full apply prompt's lifecycle line goes.** On 2.3+ the full prompt is no longer sent, and below 2.3 there are no lifecycle actions, so the guidance line that named them can't appear.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `workflow`: the Apply action requirement. The full prompt is used only below 2.3. On 2.3+ a missing apply workflow stops with a notice, and the full-prompt lifecycle scenario becomes "no lifecycle actions are left out silently".
- `explore-context`: the short-handoff requirement. With no generated explore file, agent delivery stops with a notice on 2.3+ and keeps the expanded prompt below.

## Impact

- **Code:** `toolwindow/WorkflowActionPanel` (`onApplyTasks`), `services/ExplorePromptService` and its callers in the Explore panel and `ExploreContextAction`, `dialogs/LifecycleNotice` (the apply guidance line is removed), and a small shared helper for the "add this workflow" notice and the release rule.
- **UI-bound:** touches `toolwindow/` and notifications, so the maintainer's uiSmoke run gates the merge.
- **Docs:** `docs/feature-reference.md` (Apply and Explore), `docs/cli-parity.md`, `CHANGELOG.md`.
- **Compatibility:** no change below CLI 2.3. IntelliJ 2024.2+ unaffected.
