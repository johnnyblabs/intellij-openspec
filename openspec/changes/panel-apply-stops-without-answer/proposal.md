# Proposal

## Why

The workflow panel's Apply button and the menu's Apply action answer the same question differently when OpenSpec gives no apply answer for a change. The menu stops with a notice: the CLI's own refusal in its words, or, with no CLI, that OpenSpec would give no apply state. The panel doesn't look at that outcome. In clipboard and editor-tab delivery, when the selected tool has no apply workflow of its own, it builds the full prompt with no apply context, names `tasks.md` as the file to mark, and delivers it. In Direct API delivery it hands the change to an apply workflow even where the menu stops.

This reaches the user whenever the CLI refuses a change the artifact graph shows as ready. Examples are a custom schema whose `apply.tracks` leaves the change, from 1.8.0, or a folder at the tracked path before 1.13.2. The prompt then names a file OpenSpec doesn't track. Upstream's apply workflow pauses on errors and blockers and doesn't guess (2.4.1 `apply-change.js:121,191`; 1.3.0 `:72,141`), so the plugin shouldn't carry on either.

## What Changes

- The panel's Apply stops where the menu's Apply stops for want of an apply answer, with the same notices:
  - when the detected CLI refuses the change, it shows the CLI's message;
  - with no CLI, when the target release's reading gives no answer, it shows the no-answer notice;
  - when a detected CLI's answer can't be read: in clipboard and editor-tab delivery it shows the no-answer notice if the change has no `tasks.md`, and delivers its full prompt if it has one; in Direct API delivery it hands off to the apply workflow, as the menu does.
- When it stops it delivers nothing: no clipboard copy, no editor tab, no handoff, no task watcher.
- The panel reads one apply answer per click, as before: the counts and the refusal come from the same CLI run.
- The short handoff to the selected tool's own apply workflow is unchanged: that workflow asks the CLI itself.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `workflow`: a new requirement says that the panel's Apply stops without an apply answer, as the menu's does.

## Impact

- `services/TaskProgress`: one apply read gives the counts with the refusal or error; `applyCounts` keeps its contract.
- `util/CliRefusal` (new): the CLI's refusal and error line, moved from `OpenSpecApplyAction`, which uses it unchanged.
- `actions/ApplyGate`: the panel's stop decision.
- `toolwindow/WorkflowActionPanel.onApplyTasks`: stops before the prompt is recorded or delivered.
- `docs/cli-parity.md`: the panel sentence leaves the Known-gaps row; the full prompt on an unreadable answer with `tasks.md` is recorded as a deliberate difference.
- `CHANGELOG.md`: a Fixed entry.
- The panel's UI changes, so it joins the v2.4.0 uiSmoke sitting.
