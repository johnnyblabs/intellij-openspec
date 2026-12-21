## Why

When the selected tool has no apply workflow, the workflow panel's Apply delivers the plugin's own full prompt: the change's design, specs and tasks. The agent's apply workflow also gets the project's `context` and apply `operationGuidance` from `openspec instructions apply --json` (from 1.7.0), and treats the context as required input and the guidance as advice. From 2.4.0 the CLI merges in the settings of the change's linked preset. The plugin's prompt left both out, so the same change was implemented without the project's conventions.

## What Changes

- With a detected CLI, the full apply prompt includes the `context` and `operationGuidance` from the CLI's own `instructions apply` answer, read when Apply runs, as the agent's apply workflow reads them (an answer read earlier may predate an edit to the config or a linked preset), as given (the CLI already applied its limits, filters and preset merge; the plugin neither drops nor dedupes an entry). It presents them as the apply workflow does: the context as a required input, the guidance as advice, neither as evidence that a task is done nor to be copied into files.
- When the CLI gives neither field, nothing is added. When no CLI is detected, or its answer can't be read, the prompt says the project's context and apply guidance are left out, why, and what would include them. The plugin doesn't rebuild them from `config.yaml`.
- Captures of the two fields on 1.3.0, 1.6.0, 1.7.0, 1.14.0, 2.1.1, 2.3.0, 2.4.0 and 2.4.1, with preset cases from 2.3.0.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `workflow`: the full apply prompt carries the CLI's apply context and guidance.

## Impact

- `util/ApplyPromptBuilder`, a new `util/ApplyInputs` reader, `services/TaskProgress` (returns the inputs of the answer it reads), `toolwindow/WorkflowActionPanel` (Apply's full prompt).
- Follow-ups, tracked separately: the full prompt's files follow the CLI's `contextFiles` and carry its `instruction`.
- `scripts/capture-lifecycle.py --apply-inputs-only`; fixtures `<v>/apply-inputs/`.
- `docs/cli-parity.md`, CHANGELOG.
