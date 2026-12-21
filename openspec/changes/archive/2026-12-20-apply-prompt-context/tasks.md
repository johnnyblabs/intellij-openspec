## 1. Captures

- [x] 1.1 `scripts/capture-lifecycle.py --apply-inputs-only`: project cases (context and guidance with blank entries, guidance only, archive guidance only, blank context, a context over 50KB, guidance as a string, an unknown operation) and preset cases from 2.3.0; captured on 1.3.0, 1.6.0, 1.7.0, 1.14.0, 2.1.1, 2.3.0, 2.4.0, 2.4.1

## 2. Code

- [x] 2.1 `util/ApplyInputs`: read `context` and `operationGuidance` from an `instructions apply` answer, as given; none when the answer can't be read
- [x] 2.2 `ApplyPromptBuilder`: the inputs' sections, worded as the apply workflow presents them; the note when they aren't available
- [x] 2.3 `TaskProgress.applyCounts` returns the inputs of the answer it reads; `WorkflowActionPanel` reads them off the EDT each time Apply builds the full prompt (an answer held from the gate's read could predate a config or preset edit, which nothing watches)

## 3. Tests

- [x] 3.1 `ApplyInputsContractTest`: every captured release and case, including the 2.4 preset merge and the releases before 1.7.0
- [x] 3.2 `ApplyPromptBuilderTest`: the sections, their absence, and the note
- [x] 3.3 A behavioural test that the panel's full prompt carries the CLI's inputs, and the note with no CLI

## 4. Docs and gates

- [x] 4.1 `docs/cli-parity.md` Ports row; fixtures README; CHANGELOG
- [x] 4.2 `change-review plan` and `pr`, mutations, `./gradlew build`, `openspec validate --all --strict`

## Notes

- The prompt's wording paraphrases the apply workflow's (upstream `apply-change.js`) for a prompt that carries no CLI `instruction`: the controlling values are this prompt's instructions, the tasks, an explicit user choice and a value OpenSpec controls.
- Guidance entries are shown as the CLI gives them, one bullet each: a whitespace-only entry shows as an empty bullet and a multi-line entry runs across lines. Filtering or reflowing them would differ from what the agent's apply workflow receives.
- The inputs are read when Apply builds the prompt, not taken from the panel's earlier read: nothing watches a linked preset, so an earlier answer could be out of date.
