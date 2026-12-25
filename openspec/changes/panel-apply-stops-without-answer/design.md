# Design

## Context

The menu's Apply (`OpenSpecApplyAction.applyChange`) reads `answer(project, change, dir)`. It holds:
- the CLI's apply state;
- or its refusal: the JSON error envelope from 1.5.0, its `✖ Error:` line before;
- or an error line;
- and whether a CLI was detected.

With no CLI it holds the target release's own reading (`diskState`). The refusal stops it with `ApplyGate.refusedMessage`. `ApplyGate.decide` makes the rest of the decision, and `NO_ANSWER` shows `ApplyGate.noAnswerMessage`.

The panel's Apply (`WorkflowActionPanel.onApplyTasks`) has three paths:
- the selected tool's short handoff, which reads no answer;
- clipboard and editor-tab delivery of the full prompt;
- Direct API, which always hands off to the apply workflow or shows the missing-workflow notice.

The last two read `TaskProgress.applyCounts` and, on null, carry on with no context.

## Goals / Non-Goals

**Goals:**
- Outside the short handoff, the panel stops in the menu's no-answer cases with the menu's notices.
- One CLI run per click, as now. Detection comes from the same place as the counts.

**Non-Goals:**
- Gating the panel on `blocked` or `all_done`. The button follows the artifact graph; those states are a separate question.
- The short handoff, the selected tool's or (with a 2.3 router and no tool picked) any tool's. Its agent asks the CLI itself and pauses on the error. The menu stops on a refusal even with a workflow, which is stricter, and that is left as it is.
- Changing the menu's behaviour.
- Clipboard or editor-tab delivery below a 2.3 router, where the selected tool has no apply workflow but another tool has: with an unreadable answer and no `tasks.md` the menu hands off to that tool, and the panel shows the no-answer notice. The panel's stop is the closer one to upstream's pause; it is recorded in `docs/cli-parity.md`.

## Decisions

- **One read, in `TaskProgress.applyAnswer`.** It returns `ApplyAnswer(counts, refusal, error, cliDetected, stateMissing)` from the run `applyCounts` makes today. `applyCounts` returns its `counts`, so its callers don't change.
  - `stateMissing` is true when a detected CLI gives no readable state, or with no CLI when `TaskFiles.applySide` doesn't answer.
  - It is false with no `openspec/` folder, or with an answer whose files can't be counted. In both of those the menu has a state and goes on.
- **The refusal reading moves to `util/CliRefusal`.** That covers the envelope, `ownError` and `errorLine`, so `TaskProgress` (in `services`) doesn't depend on `actions`. `OpenSpecApplyAction` calls it, and the menu keeps its behaviour and its test hooks.
- **`ApplyGate.panelStop(change, refusal, error, stateMissing, cliDetected, workflowFound, tasksMd)`** returns the message to show, or null to go on.
  - A refusal gives `refusedMessage`.
  - Otherwise, with no state, it follows `decide`: `NO_ANSWER`'s `noAnswerMessage` when no CLI is detected, or when a CLI is detected with neither a workflow found nor `tasks.md`.
  - The panel passes `workflowFound = false` on the full-prompt path, where it delivers its own prompt. In Direct API it passes whether an apply workflow was found.
- **Direct API looks up its workflow before the stop.** The `WorkflowInvocation.find` that the `DIRECT_API` case runs today moves ahead of the stop, and the switch reuses its result. So a refusal shows its own notice ahead of the missing-workflow notice, as in the menu.
- **Where the stop sits.** It runs after the short-handoff and missing-workflow branches, and before `lastPrompt = prompt`, the clipboard, the editor tab, the handoff and the watcher. It uses `OpenSpecNotifier.warn(project, "Apply", …)`, the balloon the panel already uses for its other stops (hidden change, missing workflow) and the menu uses for this one. The button's state and tooltip don't change: the answer is known only on click.

## Risks / Trade-offs

- [The full prompt on an unreadable answer with `tasks.md` is a plugin fallback] → Upstream's workflow would pause instead. The menu does the same, so it is recorded in `docs/cli-parity.md` as a deliberate difference.
- [Panel UI change] → It changes what a click shows, so it joins the v2.4.0 uiSmoke sitting.
