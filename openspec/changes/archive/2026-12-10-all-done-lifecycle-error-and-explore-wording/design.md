## Context

`OpenSpecApplyAction.applyChange` reads the CLI's apply state (`instructions apply --change X --json`) off the EDT, then asks `ApplyGate.decide` what to do. At all-done, when a tool has the apply workflow, it reads the lifecycle notice (`LifecycleGate.notice`) to see whether actions sit on `change.apply.completed`. When the config is invalid, it drops the notice and shows "All tasks complete … Consider archiving."

On 2.3, `instructions apply` attaches `lifecycleError` (`message`, `issues`, `fix`) in every state (`lifecycle.js:191-197`). The apply workflow reports it at `all_done` and finishes (`apply-change.js:64`). The archive workflows then stop on it (`archive-change.js:132`, `bulk-archive-change.js:203`). The captures agree:
- every invalid case in `fixtures/cli/2.3.0/lifecycle/` carries `lifecycleError` beside `state: all_done`, and every valid case carries none;
- the issues and fix match `lifecycle actions --json`'s for the same config.

## Decisions

- **Read `lifecycleError` from the apply state, not from a second CLI run.** `ApplyState` gains a nullable `LifecycleError`. It is the field the workflow itself reads, and the run has already happened. The `lifecycle actions` read stays where it was, for the completion-actions handoff, and is skipped when the apply state carries an error.
- **Report it whether or not a tool has the workflow.** It is the CLI's own answer, independent of tools. The decision stays `ALL_DONE_NOTICE`: an agent would only report and stop, and the plugin runs nothing.
- **Wording.** A pure `ApplyGate.allDoneMessage(changeName, state)` builds the balloon text. Its parts:
  - the CLI's `instruction` lines, or with no CLI "All tasks complete. Review or verify it before archiving.";
  - then, for an error, the CLI's `message` (it names the config file and says actions were not loaded);
  - "your agent's OpenSpec 2.3 create, apply and archive workflows stop until it's fixed." Those are the three operations with lifecycle hooks; verify reads the state as context and doesn't stop. This is scoped to 2.3, because older skills ignore the field;
  - up to three issues, then "and N more";
  - then "Fix:".

  The balloon renders HTML, so the CLI's text is escaped and the lines are joined with `<br>`. An error makes the balloon a warning; otherwise it stays an info.
- **No "Open config" button.** The apply state carries the config's path only inside the message text. With a store, the block may sit in the store's config. Parsing the path out of prose could open the wrong file, so the message's path is left for the user to follow.
- **Explore wording.** The descriptions are upper bounds that hold on every release and in every delivery mode: no code, and change artifacts only on request or agreement. In Direct API the plugin's built-in default writes nothing at all, so the bound still holds.

## Risks

- Older CLIs omit `lifecycleError`, so the notice is the plain one. A 2.2.0 all-done capture pins this.
