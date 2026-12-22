## Why

When a flow that runs OpenSpec directly (New Change, Propose or Fast-Forward with Direct API, Archive, Bulk Archive) would skip the project's lifecycle actions, its notice offers to hand the step to the AI agent's workflow instead, whenever a tool has that workflow installed. Only workflow skills from OpenSpec 2.3 or later run lifecycle actions. A user with a 2.3+ CLI who hasn't run `openspec update` still has 2.2 skills, and the handoff then skips the actions too, without saying so. The notice only hedges ("with OpenSpec 2.3 skills or later").

Upstream gives no signal to mirror: the 2.3+ CLI doesn't warn about older skills, and from 2.1 a project's skills carry no `generatedBy:` version. What tells them apart is the skill file the agent will read: every 2.3+ template for these five workflows reads the `lifecycle` block, and no earlier one mentions it (the captured `init` skill texts of every 2.x release, 2.0.0 to 2.4.1).

## What Changes

- The workflow lookup records the file its handoff runs. Before it asks, the notice reads that file. A skill that doesn't mention `lifecycle`, or a command file (only 1.x writes them; 2.x uses one only for a tool with no skill), predates lifecycle actions: the notice doesn't offer the handoff, says the agent's workflow would skip them too, and says Update OpenSpec… rewrites the agent's skills, including any the user edited (2.4.1's `update` overwrites an edited project skill; captured).
- A skill file that can't be read keeps today's offer: the plugin is never stricter than what it can see.
- The text test is a deliberate heuristic, since upstream records no release: a 2.3+ skill the user edited to drop every mention loses the offer, and a hand-written skill that mentions it keeps it.
- The read happens off the UI thread, with the notice's existing reads.

## Capabilities

### New Capabilities

### Modified Capabilities
- `workflow`: the lifecycle notice offers the agent's workflow only when its installed skill runs lifecycle actions.

## Impact

- `services/LifecycleGate` (`Prepared`), `dialogs/LifecycleNotice`, `services/WorkflowInvocation` (`Found` carries its file).
- Tests replay the captured `skill-2x/init-texts.json` of each 2.x release.
- UI change (notice text and buttons): joins the v2.4.0 uiSmoke sitting.
