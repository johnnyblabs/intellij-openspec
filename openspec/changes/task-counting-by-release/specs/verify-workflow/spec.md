## MODIFIED Requirements

### Requirement: Pre-archive verification

The plugin SHALL provide a Verify action driven by the resolved workflow schema context (`openspec status` `actionContext.mode`). For a non-default mode such as `workspace-planning`, Verify SHALL explain that repo-local verification does not apply and stop. For the `spec-driven`, repo-local case, Verify SHALL check completeness (deterministic) and correctness and coherence (semantic, delegated to the AI bridge). It SHALL NOT gate correctness on source file extension or language.

#### Scenario: Mode gate — non-default mode
- **WHEN** the resolved schema context reports a non-default mode (e.g. `workspace-planning`)
- **THEN** Verify SHALL explain that repo-local verification does not apply and SHALL stop without scanning for spec-driven findings

#### Scenario: Completeness check — artifact level from status
- **WHEN** Verify runs for a spec-driven change and the CLI status DAG is available
- **THEN** it SHALL derive artifact-level completeness from the schema's own artifact set as reported by `openspec status` — treating each artifact the DAG reports as not done as a completeness finding — rather than checking a hardcoded artifact list against the filesystem
- **AND** its completeness verdict SHALL be consistent with the Apply gate by consuming the same orchestration seam, which passes the CLI's artifact status and `isComplete` through unchanged

#### Scenario: Completeness check — task level from tasks.md
- **WHEN** Verify runs for a spec-driven change
- **THEN** it SHALL check that the change has no incomplete task, counted as the CLI's apply counts it (`instructions apply --json` `progress` when a CLI is available, else the rules of the plugin's target release), treating any incomplete task as a completeness finding, regardless of whether the artifact-level check came from the status DAG or the fallback
- **AND** from 1.14, when the CLI reports no task tracking configured, the task check SHALL be reported as not applicable, and when it reports tracked files it can't read, as not verified

#### Scenario: Completeness fallback without usable status
- **WHEN** the CLI status DAG is unavailable for the completeness check (CLI missing, below the supported floor, or its output cannot be used)
- **THEN** Verify SHALL fall back to the deterministic filesystem existence check for the required artifacts and SHALL still perform the task check
- **AND** Verify SHALL NOT fail or block solely because status was unavailable

#### Scenario: Task lines are recognized with the client's task-line grammar
- **WHEN** `tasks.md` (or any surface that counts a change's tasks: the change node's `X/Y` progress, the workflow panel, Apply) contains checkbox lines
- **THEN** with a CLI available, the change node and Bulk Archive SHALL show the CLI's `list --json` `completedTasks`/`totalTasks`, and the workflow panel, Apply and Verify its `instructions apply --json` `progress`, on every release
- **AND** without a CLI the plugin SHALL count as its target release does: 1.13.1's task-line grammar (a task is done only when its marker is `x` or `X`) over the files that release counts for that surface; when a detected CLI's answer can't be read, the plugin SHALL show no count

#### Scenario: Partial tasks count as not-done
- **WHEN** a tracked task file contains `- [~]` lines
- **THEN** from 1.13.1 each `- [~]` SHALL count toward the total as an incomplete task, as the CLI counts it, with no meaning of its own: OpenSpec doesn't adopt `[~]` or any other marker's meaning, so the plugin reports incomplete tasks without an in-progress count
- **AND** before 1.13.1 a `- [~]` line SHALL count toward neither total, as those releases count it

#### Scenario: Correctness and coherence — semantic and language-agnostic
- **WHEN** Verify runs for a spec-driven change with delta specs and/or `design.md`
- **THEN** it SHALL assess whether the implementation satisfies the delta-spec requirements and stays coherent with design decisions by delegating a semantic check to the AI bridge, and SHALL NOT restrict the assessment to any single language or file extension

#### Scenario: Language-agnostic
- **WHEN** the project's implementation is in a non-Java language (e.g. Kotlin, Go)
- **THEN** Verify SHALL evaluate correctness without filtering to `.java` files, so findings are not skewed by the implementation language

#### Scenario: AI provider not configured
- **WHEN** correctness/coherence is requested but no AI provider is configured
- **THEN** Verify SHALL still run the completeness check and SHALL report correctness/coherence as "not assessed (AI provider not configured)" rather than a false pass or fail

#### Scenario: Completeness sources
- **WHEN** Verify checks completeness
- **THEN** the artifact-level check SHALL come from the CLI status DAG (`openspec status --change <name> --json`, schema-aware) when available
- **AND** the task check SHALL come from the CLI's `instructions apply --json` `progress` when available, else, with no CLI, from counting the change's tracked files as the plugin's target release does

#### Scenario: Agent verify hand-off outside Direct API
- **WHEN** the delivery mode is Clipboard or Editor Tab and the Verify report is shown
- **THEN** it SHALL offer a "Verify with <tool>…" button that hands the tool's verify invocation and the change name to that tool in the active mode, as Continue hands off its workflow, so the agent assesses completeness, correctness and coherence
- **AND** with Direct API it SHALL offer no such button

#### Scenario: Verify skill not installed
- **WHEN** no AI tool in the project has the verify skill or command and the report is shown outside Direct API
- **THEN** the button SHALL read "Verify with your AI tool…", and clicking it SHALL say the verify workflow is missing and offer Update
