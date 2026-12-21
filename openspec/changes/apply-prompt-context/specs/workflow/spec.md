## ADDED Requirements

### Requirement: The full apply prompt carries the CLI's apply inputs

When Apply delivers the plugin's own full prompt and a CLI is detected, the prompt SHALL include the `context` and `operationGuidance` from the CLI's `instructions apply` answer for the change, read when Apply runs, as the CLI gives them: the context as a required input, the guidance as advice. With no CLI, or no readable answer, the prompt SHALL say they aren't included, and SHALL NOT rebuild them from the project's files.

#### Scenario: Context and guidance from the CLI
- **WHEN** the full apply prompt is built and the CLI's answer carries `context` and `operationGuidance`
- **THEN** the prompt SHALL include the context as a required prompt-level input and every guidance entry, as given, as optional additive advice; say that neither is evidence of task completion; say to report a conflict with the prompt's instructions, the tasks, an explicit user choice or a value OpenSpec controls and keep the controlling value, and why a guidance entry isn't followed; and say not to copy either into implementation files or planning artifacts unless the user asks

#### Scenario: A preset change from 2.4.0
- **WHEN** the change links a preset and the CLI (2.4.0+) merges the preset's context and guidance into its answer
- **THEN** the prompt SHALL carry the merged values as the CLI gives them, the preset's first, without merging anything itself

#### Scenario: The CLI gives neither
- **WHEN** the CLI's answer has no `context` and no `operationGuidance` (before 1.7.0, or none configured)
- **THEN** the prompt SHALL add no section for them and no note

#### Scenario: No CLI or no readable answer
- **WHEN** no CLI is detected, or its `instructions apply` run fails or can't be read
- **THEN** the prompt SHALL say that the project's context and apply guidance are left out and why, naming the remedy (install OpenSpec, or the command that shows the error), and SHALL NOT read them from `config.yaml`
