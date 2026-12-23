## Why

When the selected tool has no apply workflow, the workflow panel's Apply delivers the plugin's own full prompt. It always holds the change's `design.md`, specs and `tasks.md`, and tells the agent to tick tasks in `tasks.md`. The agent's apply workflow instead reads every file `openspec instructions apply --json` lists in `contextFiles`, follows the answer's `instruction`, and ticks each task in the file the CLI tracks it in. So the plugin's prompt leaves out the proposal (which `spec-driven` lists), and for a custom schema it can include files the schema doesn't name and point at a task file the schema doesn't track.

## What Changes

- With a detected CLI whose `instructions apply` answer can be read, the prompt's context files are the ones in `contextFiles`, in the order given (the schema's artifact order), each under its artifact id. From 1.3.1 each value is a list of files that existed when the CLI answered; 1.3.0 gives one path per artifact joined from the artifact's `generates`, which can be a glob such as `specs/**/*.md`, and the prompt includes the files it matches, read with the plugin's existing glob port (`**/` is zero or more folders). A listed file that can't be read by the time the prompt is built is named as not included (a plugin-side disclosure: the CLI lists only files that exist).
- The prompt carries the answer's `instruction` as OpenSpec's apply instruction, which project context and guidance don't replace, as the apply workflow says from 1.8.0. Its text depends on the answer's `state`: when the state is `blocked` or `all_done` (Apply can be offered then, since the panel gates it on `apply.requires`), the closing step follows the instruction, as the apply workflow pauses or reports completion, and doesn't tell the agent to implement or mark tasks.
- The prompt keeps a tasks section, since `contextFiles` lists only artifacts and a custom schema's tracked file needn't be one. Its files are the tasks' `sourcePath` (from 1.14.0), or before that the schema's `apply.tracks` files as the plugin resolves them for the detected release (a literal path before 1.13.2). A file already included as a context file isn't repeated.
- The closing step names those tracked files, not always `tasks.md`; so do the save-path hint for CLI tools and the panel's after-delivery messages. When the CLI reports no task tracking (`taskTrackingConfigured: false`, or no `apply.tracks`), the closing step tells the agent to follow the instruction and names no file to tick.
- With no CLI, or an answer that can't be read, the prompt keeps today's files (design, specs, tasks) and closing step.
- New `lifecycle-apply` captures, on every captured release: a spec-driven change with a design and two capabilities and a stray file the answer doesn't list, and a custom-tracked change with a stray `tasks.md`. Contract tests replay every `lifecycle-apply` case through the prompt.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `workflow`: the full apply prompt's files, instruction and tracked task files come from the CLI's apply answer.

## Impact

- `util/ApplyPromptBuilder`, `util/ApplyState` (reads `contextFiles` and the tasks' source paths), `services/TaskProgress` (passes them on), `toolwindow/WorkflowActionPanel` (Apply's full prompt, save-path hint and messages).
- `scripts/capture-lifecycle.py` (two apply cases), fixtures `<v>/lifecycle-apply/`.
- `docs/cli-parity.md` (the full-prompt row; the 1.3.0 glob reading as a recorded port), CHANGELOG.
