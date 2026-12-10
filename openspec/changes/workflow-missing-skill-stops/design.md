# Design

## Context

Upstream, by release (read from each release's `dist/`):
- **2.3.0:** the router skill rules that when the skill for a step is unavailable, the agent stops at that step, tells the user which skill to add (`openspec config profile`, then `openspec update`), and doesn't substitute another workflow unless the user asks for one (`router.js:97`, and `:101` for multi-step requests). No other template says it, and the router covers the explore and apply rows.
- **2.2.0:** the router's `references/without-skills.md` told the agent to carry on without the skill: apply through `openspec instructions apply`, explore as a conversation.
- **1.13.1–2.0.0:** the fallback was fixed when the skills were generated (`optional-workflow.js`), not decided at runtime.
- **Earlier releases:** nothing.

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

**2. A notification, not a modal, with the remedy for the cause.** Nothing here needs an answer, and the existing Direct API stop is a warning notification. `MissingWorkflow.message` builds one text for Apply (every delivery mode, Direct API included) and Explore:
- **Another tool has the workflow** (`WorkflowInvocation.find`): on 2.3, tools share one skill set, so the selected tool was never set up. The notice says to set it up (Manage AI Tools…) or pick that tool, and doesn't send a custom-profile user to an update that adds nothing.
- **No tool has it:** the profile lacks it. The notice says to add it to the OpenSpec profile (`openspec config profile`), then Update OpenSpec…. With no CLI it says the CLI is needed and offers no Update action.

**3. Explore reports a stop instead of a prompt.** `ExplorePromptService.build` returns a `Prompt` with a `stopped` flag when the delivery is AGENT, no tool has the explore workflow, and `MissingWorkflow.stops` holds. Its callers (the Explore panel's copy and editor-tab sends, `ExploreContextAction`) show the notice and deliver nothing. Direct API delivery is unchanged.

**4. The full-prompt lifecycle line is removed.** It could fire only on 2.3+ with the full prompt, which no longer happens. `LifecycleNotice.applyGuidanceLine`/`fullApplyPromptLine`, the panel's `withLine`, and their tests go. The spec scenario keeps its title, as archive requires, and now says lifecycle actions are never left out silently.

## Risks / Trade-offs

- **[A 2.3 user who relied on the full prompt with an unconfigured tool]** → The notice says exactly what to do. Upstream's own router stops in the same place.
- **[A router edited by the user to drop the reference]** → It reads as 2.3 and stops. Upstream's update overwrites the router, and the plugin already names an edited router file in the update preview.
