## Why

When a CLI is detected but its `instructions apply` run fails or its answer can't be read, Apply counted the change's tasks itself, by the plugin's target release's rules. That invents a count the user's own CLI didn't give. With a 2.3 CLI and the 2.4.1 target, a change that names a preset was counted by the preset's schema, which 2.3 ignores. For failures the plugin's reader doesn't model, such as a timeout, or an unreadable tracked file before 1.13.2, the count was simply wrong. The workflow panel and Verify already show no count in this case.

The parity inventory also lists the no-CLI apply state only as a reader, with no Ports row naming its upstream source.

## What Changes

- With a detected CLI that gives no answer, Apply has no count, as the workflow panel and Verify do. It then goes on as it already does without a count: where the CLI answers with its own error (in its JSON from 1.5.0, its `✖ Error:` line before), Apply shows the CLI's own message and stops, as the agent's apply workflow waits on that error too. Otherwise it hands the change to a tool's apply workflow, which asks the CLI itself; with no such workflow it goes on to the workflow panel's Apply when the change has `tasks.md`; otherwise it says OpenSpec gave no apply state, with the CLI's error line, instead of saying the change has no tasks.
- With no CLI, where the plugin's own reading finds a change OpenSpec would refuse or stop on, Apply delivers nothing and hands nothing off, and says so without naming a command. The plugin counts the files itself only when no CLI is detected, at the target release.
- `docs/cli-parity.md` gets a Ports row for the no-CLI apply state, citing upstream's `generateApplyInstructions`, and its Readers row names the current classes.
- A known gap is recorded: without a CLI, the plugin doesn't check a custom schema's `apply.requires` artifacts other than the tracked file.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `verify-workflow`: with a detected CLI that gives no answer, Apply has no count and doesn't read the change's files.
- `workflow`: the Apply action's scenario for a CLI answer that can't be read no longer reads `tasks.md`: the CLI's own error shows its message; otherwise it hands off, delivers, or says OpenSpec gave no apply state. A new scenario covers a change the plugin's own reading finds OpenSpec would refuse.

## Impact

- `actions/OpenSpecApplyAction` (no disk reading when a CLI is detected) and `actions/ApplyGate` (the decision with no state, and its notice).
- Tests: `ApplyStateOnDiskTest` (new), `ApplyActionStateTest`, `ApplyGateTest`.
- `docs/cli-parity.md`, CHANGELOG.
- No new captures: the real-disk test uses the captured `task-progress/presets` project.
