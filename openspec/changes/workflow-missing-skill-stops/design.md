# Design

## Context

Upstream, by release (read from each release's `dist/`):
- **2.3.0:** the router skill rules that when the skill for a step is unavailable, the agent stops at that step, tells the user which skill to add (`openspec config profile`, then `openspec update`), and doesn't substitute another workflow unless the user asks for one (`router.js:97`, and `:101` for multi-step requests). No other template says it, and the router covers the explore and apply rows.
- **2.2.0:** the router's `references/without-skills.md` told the agent to carry on without the skill: apply through `openspec instructions apply`, explore as a conversation.
- **1.13.1–2.0.0:** the fallback was fixed when the skills were generated (`optional-workflow.js`), not decided at runtime.
- **2.1.x and earlier releases:** nothing (2.1 has neither `optional-workflow.js` nor a router).

Upgrading keeps no stale reference: 2.3's `update` reinstalls the router folder clean, so a project or machine moved from 2.2 to 2.3 loses `without-skills.md` (checked for both install scopes).

Reachability on 2.3: every configured tool shares one skill set (`shared-skill-install.js`), so the selected tool lacks apply while another has it only when OpenSpec never set the selected tool up. A custom profile without apply or explore removes them for every tool. On 1.x a tool set up under an older profile can keep skills another tool lacks until the next `openspec update` (reproduced on 1.17.0). The plugin offers any tool in its selector, so both cases reach Apply.

Plugin today:
- **Apply:** the workflow panel's `onApplyTasks` sends `ApplyPromptBuilder`'s prompt when `applyHandoff` finds no apply workflow for the selected tool. With Direct API it already stops ("Apply needs your AI tool's apply workflow… Run Update OpenSpec…").
- **Explore:** `ExplorePromptService.build` hands off to whichever tool has the explore skill or command, and uses `DEFAULT_EXPLORE_PROMPT` only when none has one.

## Goals / Non-Goals

**Goals:** on 2.3+, Apply and Explore agent delivery stop and name the missing workflow, as the router does. Earlier releases are unchanged.

**Non-Goals:**
- Treating the router's rule as binding on the plugin. It is adopted deliberately and recorded in `docs/cli-parity.md`, as is keeping the plugin's prompt where 2.2 ran `openspec instructions apply`.
- Artifact Generate in clipboard and editor-tab delivery. It sends `openspec instructions <artifact>`'s own prompt, as 2.2's path did, so it isn't a substitute.
- Direct API Explore, which is the plugin's own conversation in the IDE, not a handoff.
- Handing Apply to a different tool than the one selected. The notice names it and the user switches; silently pasting into another tool would surprise.
- Changing other handoffs (Revise, Continue, Propose, Fast-Forward, Verify): they already stop with the Update OpenSpec notice when the workflow is missing.
- Explore choosing a tool: it looks for the workflow in any tool, not just the selected one, so its notice only ever has the "no tool has it" cause.

## Decisions

**1. Gate on the router skill the agent has, not the CLI.** The agent obeys the router on disk. 2.2.0's router ships `references/without-skills.md` and 2.3.0's doesn't (both captured in `fixtures/cli/<v>/detect/*/layout.json`). `SKILL.md` carries no release stamp. `MissingWorkflow.stops(project)` finds the project's `openspec` router skill (project first, then the machine's, through `SkillLocator`, as handoffs find skills) and stops only when one is found without that reference.
- No router found (before 2.2, a 1.x project, or a machine cache not loaded yet) keeps today's prompt. So a cache miss can never cause a false stop.
- Gating on the detected CLI was rejected: a 2.3 CLI with skills still from 2.2 would stop where the agent continues.
- A router the user wrote, or one seeded by hand without the reference, reads as 2.3. Only routers OpenSpec wrote are a release signal; the risk is below.

**2. A warning notification, not a modal, with the remedy for the cause.** Nothing here needs an answer, and every other missing-workflow stop (Continue, Verify, Revise, Propose) is a warning notification with an Update OpenSpec… button. `MissingWorkflow.message` builds one text and at most one button for Apply (every delivery mode, Direct API included) and Explore:
The causes, in the order they're checked:
- **Another tool has the workflow** (clipboard and editor tab with a tool picked: they hand off to the selected tool, while Direct API and Explore look in any tool, and with no tool picked Apply hands off to whichever tool has it): on 2.3, tools share one skill set, so the selected tool was never set up. Say to set it up or pick a tool that has it; the button is Manage AI Tools…. It comes first because picking that tool needs no CLI.
- **No CLI:** say the OpenSpec CLI is needed to add the workflow; no button.
- **No profile is saved, and the project has skills of its own** (the global `config.json` has no `profile`, read as upstream's `computeProfileMigration` reads it, 2.3.0 `migration.js:489`): Update would not add the workflow. Its one-time migration saves the workflows the project has as a custom profile and removes the rest (captured on 2.0.0 to 2.3.0), so the gap becomes the profile. Say to choose the workflows first (Settings → Tools → OpenSpec → Config Profile → Customize workflows…, which runs `openspec config profile`), then Update OpenSpec…; the button opens Settings, since Update alone locks the gap in. `config list` can't tell this case apart: it fills in `profile: core` when none is saved. Machine-wide skills don't count: the migration scans only the project's tools, and skills installed for the machine are refreshed from the default profile (captured on 2.1.1 to 2.3.0), so Update restores the workflow there.
- **The saved profile leaves it out** (`WorkflowProfileService.isWorkflowEnabled`): say to add it with Customize workflows… (the same Settings path), then Update OpenSpec…; the button opens Settings, because Update before the profile changes adds nothing.
- **Otherwise** OpenSpec hasn't generated it yet. Say Update OpenSpec… adds it; the button is Update OpenSpec….

The two existing notices that send users to Update OpenSpec… whatever the cause use the same text: `ApplyGate.needsWorkflowMessage` (menu Apply, a schema that tracks its tasks outside `tasks.md`) and the Direct API Apply stop. `ExplorePanel.BUILT_IN_DEFAULT_NOTE`, shown when Explore still uses the built-in default, names the profile step too.

**3. Explore reports a stop instead of a prompt.** `ExplorePromptService.build` returns a `Prompt` with a `stopped` flag when the delivery is AGENT, no tool has the explore workflow, and `MissingWorkflow.stops` holds. Its callers show the notice and deliver nothing: the Explore panel's copy and editor-tab sends, `ExploreContextAction`, and that action's Direct API path with no provider configured, which copies an agent prompt. Direct API delivery is unchanged.

**4. The full-prompt lifecycle line stays.** Lifecycle actions come from the CLI (2.3.0+) and the stop from the router skill, so they disagree when a 2.3 CLI runs with skills still from 2.2: the full prompt is still sent and the project's apply actions still exist. `LifecycleNotice.applyGuidanceLine` already keys on the CLI's lifecycle answer, so it is kept unchanged.

**5. No "send the prompt anyway".** The router allows a substitute when the user explicitly asks for one; the notice offers none, which is stricter. It is recorded in `docs/cli-parity.md`: the remedy is one step, and a substitute would skip the context files, the blocked state and the lifecycle actions the workflow handles.

## Risks / Trade-offs

- **[A 2.3 user who relied on the full prompt with an unconfigured tool]** → The notice says exactly what to do. Upstream's own router stops in the same place.
- **[A router edited by the user, or seeded by hand, without the reference]** → It reads as 2.3 and stops. Upstream's update overwrites the router, and the plugin already names an edited router file in the update preview.
- **[A later release drops or renames the reference]** → `docs/cli-parity.md` records the signal, and the full parity sweep re-checks `router.js`'s references at every CLI bump.
- **[Tests reading the real home folder]** → a developer machine with a 2.3 router installed globally would flip results; every new test pins a temporary home.
