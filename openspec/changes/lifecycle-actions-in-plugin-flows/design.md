# Design

## Context

The CLI only reports lifecycle actions; it runs none (`dist/core/lifecycle.js`). Upstream's agent workflow templates handle them at six built-in hooks, `change.{create,apply,archive}.{before,completed}`. There is no hook for sync, verify, explore or continue. `new-change`, `propose` and `ff-change` all run the create checkpoints around `openspec new change`. `continue-change` handles none.

Plugin flows that create or archive a change directly:
- **Create:** New Change; Propose and the Fast-Forward form with Direct API, which share `proposeAndGenerate`.
- **Archive:** the Archive action, the workflow panel's Archive button, and Verify's Archive button, all through `ArchiveDispatch`; Bulk Archive. Direct CLI commands (`openspec new change`, `openspec archive`) run no actions: `dist/core/lifecycle.js` says OpenSpec "runs nothing", and a 2.3.0 capture shows both commands exit 0 under an invalid block.

What the plugin already has:

- `LifecycleActions` parses `lifecycle actions --json` into Listed, Invalid or Unavailable. It is contract-tested against `fixtures/cli/2.3.0/lifecycle/` (54 cases) and `lifecycle-store/` (12), and the tree's `Lifecycle actions` node uses it. The command is already in `CliCommands`/`CliFlags` at 2.3.0.
- The workflow panel's Apply already hands off to the tool's apply workflow, or builds `ApplyPromptBuilder`'s full prompt when the tool lacks one. With Direct API it copies the handoff. The panel's Apply button is enabled at all-done. Only the menu `OpenSpecApplyAction` stops with "Consider archiving".
- Verify's handoff (`VerifyHandoff`, `WorkflowHandoffDelivery`) is the pattern for handing a change to an agent workflow.
- The plugin never reads `instructions apply`, `instructions archive` or `instructions create`. Its only `instructions` read is the artifact read (`instructions <artifact> --change X --json`), and upstream never adds lifecycle keys to that read (checked live on 2.3.0).

## Goals / Non-Goals

**Goals:**
- Every plugin flow that bypasses configured hooks says so before it acts, and offers the agent's workflow as the way to have them run.
- Apply reaches `change.apply.completed` the way upstream does: through the agent's apply workflow.

**Non-Goals:**
- Running, ordering, or checking the outcome of any action. The plugin is not an agent.
- Changing what the plugin does when the tool lacks the apply workflow (keep the full prompt or stop and name the skill). That question belongs to the separate tracker entry for 2.3's "stop and name the skill" behaviour.
- Custom hooks (`custom.*`). No built-in flow invokes them, and the tree already explains them.
- Adopting `instructions create`.

## Decisions

**0. One shared notice, shown before the flow acts.** A single helper in `dialogs/` owns the wording and shows a modal at each flow's "about to act" point. A notification is ruled out: it would arrive after the run, so it couldn't offer Cancel. The placement per flow:
- **Archive:** before the sync prompt. Folding it into the sync prompt as a 4th button was considered and rejected: it needs a second path for changes with no delta specs (no prompt), and it changes the specified three-option prompt. The cost is one extra modal, only for projects with archive actions.
- **New Change:** over the still-open dialog from `doOKAction`, so Cancel keeps what was typed.
- **Bulk Archive:** first in `archiveSelected`, before the incomplete-changes question, which mutates rows. Cancel is a plain return.
- **Propose and Fast-Forward with Direct API:** at the top of `proposeAndGenerate`, before any AI spend.

The tree's `Lifecycle actions` preview text, which says the plugin's flows skip actions, is updated to say they tell you first.

**1. Notice-and-offer, not handoff-by-default.** Considered:
- (a) a notice before the run with go ahead here / hand off / Cancel;
- (b) hand off automatically whenever actions exist;
- (c) only record a parity exception.

(b) changes what the user's click does, based on config they may not remember, and needs a tool with the workflow. (c) leaves the consent gap the audit found. (a) is honest, lets zero-config projects see nothing, and keeps the direct path one click away. The default button goes ahead here, named for what it does (Archive Here, Create Here), because the plugin mirrors the direct CLI command, which proceeds.

**2. Detect with `lifecycle actions --json`, not `instructions <op> --json`.** It is already catalogued, parsed and contract-tested, and one call covers every hook. `instructions archive --change X` would need a new catalog entry and a call per change, and it adds nothing the flows use: the CLI returns the same configured actions whatever the change's state. One read per flow run, off the EDT. Bulk archive reads once per batch, as upstream's template does. The tree's cached result is not reused, because it may be stale against an edited config.

**3. A small pure selector beside `LifecycleActions`.** It takes the hook prefix a flow bypasses (`change.archive.`, `change.create.`, `change.apply.`) and returns the actions to name, or the Invalid result. It also says whether the flow should ask at all. This keeps the rule in one tested place. The rules:
- Listed with no matching hook → no notice.
- Invalid → always shown, whatever the prefix. Upstream's `loadOperationLifecycle` returns `lifecycleError` for any invalid block, including one whose problems concern only custom hooks.
- Unavailable → no notice.
- A CLI below 2.3.0 → the read never runs.

The notice says the agent reads its own instructions. It never implies the agent acts on the plugin's read: every template takes actions only from its own `instructions` read. UI text says "invalid lifecycle config", upstream's term, not "refused".

**4. Handoff targets are upstream's skills.** The skills are `openspec-archive-change`, `openspec-bulk-archive-change`, `openspec-new-change`, `openspec-propose` and `openspec-ff-change`. They are found with `WorkflowInvocation.find(project, …)`: the preferred tool when it has the workflow, else the first tool that does. The menu actions have no panel selection to go by. The handoff is delivered as the delivery mode delivers one, and copied under Direct API, as Apply's Direct API branch does. Verify offers no handoff under Direct API, but these flows must: Propose and Fast-Forward run only there. Each create flow hands off to its own workflow: New Change to new-change, Propose to propose, the Fast-Forward form to ff-change. The agent then creates the change and handles the create checkpoints. With no workflow found, the notice offers only Continue and Cancel, and names Update OpenSpec… as the way to get the workflow. The archive notice sits in one place that all three archive buttons call before `ArchiveDispatch.start`, so no archive path can skip it.

**5. Apply at all-done, and the gate.** The CLI's apply state (`instructions.js` around 443–494) reports:
- `blocked` when an `apply.requires` artifact is missing, when `apply.tracks` (a path or glob) matches no file, or when no task can be parsed from the matched files;
- `ready`, with a warning, when some matched files are unreadable but tasks were parsed from others;
- `all_done` only with at least one task, every task ticked, and no unreadable file;
- `ready` without a task file only when the schema has no `tracks`.

`OpenSpecApplyAction` takes that state from the CLI itself, `instructions apply --change X --json`, which every release from 1.3.0 reports. The plugin has no `apply.tracks` reader, and porting the lookup (schema resolution, globs, the unreadable-file rule) would be a second implementation to keep in step. With no CLI, it reads `tasks.md` as spec-driven does, the only schema it scaffolds without one; a contract test holds that fallback to the CLI's answer on the captured spec-driven layouts.
- `dag.isApplyReady()` still stops early for `requires`, as before.
- At `all_done`, it hands off when the apply workflow is found. Outside Direct API that's for the panel's tool; under Direct API it's for any tool, the same `find` the panel's Direct API branch already guards with. Otherwise the "Consider archiving" notice stays, so a user without the skill never gets a dead invocation.

**5a. All-done hands off only for completion actions.** Below 2.3, or with no `change.apply.completed` action, the agent's apply workflow would only report that the change is done, so the archive notice stays. The handoff goes straight to the tool `WorkflowInvocation.find` returns, not through the panel, whose selected tool may lack the workflow and would then send the full prompt for a finished change. A `ready` change with no `tasks.md` (a schema tracking another file, or none) also goes to the apply workflow, because the full prompt and its progress watcher are built on `tasks.md`.

**5b. Handoff input.** Upstream's bulk-archive workflow takes no input ("Do NOT auto-select"), so its handoff carries none and the notice says the agent asks. The create handoffs carry the user's name or description plus the change name and schema they chose, which the plain workflows would otherwise pick again.

**6. Full-prompt fallback notice.** The panel already decides between the short handoff and the full prompt. When it builds the full prompt and the selector finds apply actions, or an invalid config, the guidance popover gets one more line. It names the actions and says the agent's apply workflow carries them, or says the apply workflow stops until the config is fixed. No prompt text changes. Injecting the action instructions into the prompt would make the plugin a partial agent with upstream's handling rules (skip `before` at all-done, ignore on reruns) re-implemented. The CLI doesn't apply those rules itself either: it returns `before` even at `all_done`.

**7. Instruction readers.** No reader change is needed. A contract test over a new capture pins that the artifact read under a lifecycle config carries no lifecycle keys and parses as before. A second capture pins that a custom schema's `create` artifact still reads as an artifact. `docs/cli-parity.md` records `instructions create` as not adopted.

## Risks / Trade-offs

- [An extra CLI call before each archive or new change, on 2.3 only] → It runs in the background task the flow already starts. Its result changes the flow only when actions exist. A failure or timeout reads as Unavailable, so the flow runs as before.
- [Stores] → `lifecycle actions` takes no `--store` in the catalog, and the config is read per root. Every plugin create and archive runs on the project's resolved root today, so the read matches. A future store-targeted flow must pass `--store` to this read too.
- [A notice on every archive in projects that configure archive actions] → That is the honest cost of the direct path. The notice offers the workflow that runs them. A "don't ask again" setting is deliberately left out, because it would hide a config the user chose.
- [Bulk handoff naming many changes] → The bulk-archive skill takes the selection as arguments. If the invocation gets long, the editor-tab delivery mode still holds it.
- [The dialogs are UI-bound] → The maintainer's uiSmoke run gates the merge, and a uiSmoke journey covers the archive notice.

## Migration Plan

No data migration. Below CLI 2.3, or without a CLI, behaviour is unchanged. Rollback is a revert.
