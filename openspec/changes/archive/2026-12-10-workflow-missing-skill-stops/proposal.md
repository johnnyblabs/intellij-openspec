# Proposal

## Why

When the AI tool lacks a workflow's skill, Apply (clipboard and editor tab) and Explore build their own prompt and send that instead. From OpenSpec 2.3 the agent's router skill rules the other way: when the skill for a step is unavailable, stop, tell the user which skill to add (`openspec config profile`, then `openspec update`), and don't substitute another workflow. The rule is written for the agent, not for a client; the plugin adopts it deliberately, so that it doesn't hand an agent whose router forbids substitution a substitute. The plugin's prompt also skips everything the CLI-driven workflow does: the schema's context files, the blocked state, and lifecycle actions. The linked tracker entry records the gap.

## What Changes

- **Apply stops when the selected tool has no apply workflow and the project's router skill comes from 2.3 or later.** In clipboard and editor-tab delivery it shows a notice naming the missing apply workflow and how to add it, instead of copying or opening the plugin-built prompt. The remedy follows the cause: another tool has it (set the selected tool up with Manage AI Tools…, or pick that tool), no profile is saved (choose the workflows first, since Update alone would save a profile without it), the saved profile leaves it out (add it, then Update OpenSpec…), or the saved profile has it but OpenSpec hasn't generated it (Update OpenSpec…). Direct API's existing stop, and menu Apply's notice for a schema that keeps its tasks outside `tasks.md`, use the same wording.
- **Explore stops when no tool has the explore workflow and the router skill comes from 2.3 or later.** Agent delivery (clipboard and editor tab) shows the same kind of notice instead of the built-in default prompt. When some tool has the skill, Explore keeps handing off to it, as today.
- **Older routers, or none, keep the plugin's prompt.** 2.2's router carried on without the skill (through `openspec instructions apply`), and earlier releases had no runtime rule. The plugin's prompt is not 2.2's path, which is recorded as a deliberate difference. Gating on the skills, not the CLI, follows the router the agent actually has, so a 2.3 CLI with skills still from 2.2 doesn't stop, and a machine-skills cache that hasn't loaded can't cause a false stop.
- **Direct API Explore keeps its built-in default.** It's the plugin's own in-IDE conversation, not a handoff to an agent workflow.
- **The full apply prompt's lifecycle line stays.** A 2.3 CLI with skills still from 2.2 keeps the full prompt while the project's apply actions apply, so the line that names them is still needed.
- **Explore's built-in-default note names the profile step.** It said Update OpenSpec… generates the explore instructions, which adds nothing when the profile leaves explore out.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `workflow`: the Apply action requirement. With a router from 2.3 or later, a missing apply workflow stops with a notice whose remedy follows the cause; otherwise the full prompt is kept.
- `explore-context`: the short-handoff requirement. With no generated explore file, agent delivery stops with a notice under a 2.3 router and keeps the expanded prompt otherwise.

## Impact

- **Code:** `toolwindow/WorkflowActionPanel` (`onApplyTasks`), `services/ExplorePromptService` and its callers in the Explore panel and `ExploreContextAction`, `actions/ApplyGate` (its needs-workflow notice), `toolwindow/ExplorePanel` (its built-in-default note), and a small shared helper for the missing-workflow notice and the router rule.
- **UI-bound:** touches `toolwindow/` and notifications, so the maintainer's uiSmoke run gates the merge.
- **Docs:** `docs/feature-reference.md` (Apply and Explore), `docs/cli-parity.md`, `CHANGELOG.md`.
- **Compatibility:** no change below CLI 2.3. IntelliJ 2024.2+ unaffected.
