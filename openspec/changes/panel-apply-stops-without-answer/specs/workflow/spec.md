## ADDED Requirements

### Requirement: The workflow panel's Apply stops without an apply answer

When the workflow panel's Apply sends no short handoff (the selected tool's, or any tool's when none is picked), it SHALL stop where the Apply action stops for want of an apply answer, with the same notice: on the detected CLI's refusal, and on no answer. It SHALL then deliver nothing. Where the Apply action delivers its full prompt without an answer, the panel SHALL deliver it too; in Direct API it SHALL hand off where the action does.

#### Scenario: The CLI refuses the change
- **WHEN** the panel's Apply sends no short handoff, in any delivery mode, and the detected CLI's `instructions apply` stops with its own error
- **THEN** the panel SHALL show the CLI's message as the Apply action does, and SHALL copy, open and hand off nothing

#### Scenario: No CLI and no answer
- **WHEN** no CLI is detected, the panel's Apply sends no short handoff, and the target release's reading of the change gives no apply answer, as for a schema that release refuses
- **THEN** the panel SHALL show the Apply action's no-answer notice and SHALL deliver nothing, nor watch a task file

#### Scenario: An unreadable answer in clipboard or editor-tab delivery
- **WHEN** the detected CLI's answer can't be read and isn't a refusal, and the panel would deliver its full prompt
- **THEN** it SHALL deliver the prompt when the change has `tasks.md`, and otherwise show the no-answer notice and deliver nothing

#### Scenario: An unreadable answer in Direct API delivery
- **WHEN** the detected CLI's answer can't be read and isn't a refusal, in Direct API delivery
- **THEN** the panel SHALL hand the change to the apply workflow when one is found, as the Apply action does

#### Scenario: The handoff is unchanged
- **WHEN** the panel sends a short handoff in clipboard or editor-tab delivery: the selected tool's own, or any tool's when none is picked
- **THEN** the panel SHALL hand the change off without reading an apply answer, as before
