## Why

Every OpenSpec router since 2.2.0 can add project guidance to `openspec/config.yaml`, but only after the user approves the wording. From CLI 2.4.1 that approval is gone for a lasting project rule: the router's project-config reference says "Save guidance only when the user explicitly asks for a lasting project rule. A clear request needs no further approval." So a request typed into Ask the Agent, such as "always write proposals in Spanish", can change a committed file without the agent asking again. The dialog's hint doesn't say so, and its "asks when it isn't sure" suggests the opposite.

Ask the Agent is also hard to find for someone starting out. Getting Started points at Propose and Explore, but not at the router, which OpenSpec has offered since 2.2.0 for "not sure what to do next".

## What Changes

- The Ask the Agent dialog's hint says the router asks when a request is unclear, and, when the router saves a lasting rule without asking, adds: "If you ask for a lasting project rule, it saves it as project guidance in openspec/config.yaml without asking again (for a store, it asks first unless you said the rule is for the whole store)." The installed router decides, since its text is what the agent follows: it saves unasked when it has its 2.4.1 project-config reference (`references/project-config.md` beside its `SKILL.md`). With no router found, the detected CLI decides: 2.4.1 or later, or no CLI detected. The router is looked up off the UI thread.
- Getting Started, in its "Create your first change" state, adds "Not sure what comes next? Ask the Agent" below "Explore an idea first", shown only when Ask the Agent itself is shown (CLI 2.2.0 and later, or no CLI detected). A missing router gets Ask the Agent's existing notice.

## Capabilities

### New Capabilities

### Modified Capabilities
- `workflow`: Ask the Agent tells the user when the router saves a lasting project rule without asking again, and Getting Started offers Ask the Agent.

## Impact

- `dialogs/AskAgentDialog`, `actions/OpenSpecAskAgentAction`, `toolwindow/GettingStartedPanel`.
- Tests: `AskAgentDialogTest`, a Getting Started link test, and a contract test tying both boundaries (2.2.0 for the router, 2.4.1 for the project-config reference) to the captured layouts.
- The preview's empty state also offers Explore; it is left without an Ask the Agent link on purpose, as Getting Started is the starting surface.
- UI change: joins the v2.4.0 uiSmoke sitting.
