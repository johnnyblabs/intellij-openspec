# Verify Workflow

## Purpose
Pre-archive verification checking completeness, correctness, and coherence of a change's implementation against its artifacts.

## Requirements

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

### Requirement: Verification report

The plugin SHALL display verification results in the three-state Verify dialog with per-category sections (Completeness, Validation, Spec Sync), each finding shown with its severity. The archive gate SHALL follow the three-state classification: only a hard validation **BLOCK** prevents archiving; an **IN PROGRESS** change is archivable anyway (soft, bypassable); a **READY** change is archivable. Verify itself SHALL NOT archive.

#### Scenario: Report display
- **WHEN** verification completes
- **THEN** the plugin SHALL show the Verify dialog with a state header (ready/in-progress/blocked) and per-category sections, each finding with a severity-coded label

#### Scenario: Archive gate
- **WHEN** the result classifies as BLOCKED (a validation error)
- **THEN** the plugin SHALL prevent archiving (the archiving button disabled) and show the count of blocking issues
- **AND WHEN** the result classifies as IN PROGRESS (incomplete tasks only)
- **THEN** the plugin SHALL still permit archiving through an action labelled "Archive anyway" (or "Archive anyway…" in the report form) rather than blocking, without rendering the change as an error

#### Scenario: Clean report
- **WHEN** no issues are found
- **THEN** the plugin SHALL display a "ready to archive" state with an enabled archiving action ("Archive", or "Archive…" in the report form when the profile includes `archive`)

### Requirement: Single Verify surface with three archive-readiness states

The plugin SHALL expose one pre-archive Verify check: a single tool-window button, the `OpenSpec.Verify` menu action and the Archive pre-flight SHALL run it identically, with no separate Compliance surface. The check SHALL fold completeness, validation and spec-sync into one result, classified as READY, IN PROGRESS or BLOCKED to mirror upstream `openspec archive`. The two gate conditions SHALL be distinguished by an intrinsic hard or soft property, not by error count.

#### Scenario: Ready to archive
- **WHEN** the check finds no errors and no incomplete work
- **THEN** the Verify dialog SHALL show a green "ready to archive" header, and its archiving button ("Archive" in the pre-flight, "Archive…" in the report form) SHALL be enabled

#### Scenario: In progress — soft, bypassable task gate
- **WHEN** the change is structurally valid but has incomplete tasks (the `archive_tasks_incomplete` analogue)
- **THEN** the Verify dialog SHALL show a **neutral** (non-red) "In Progress — N incomplete task(s) remain" header
- **AND** its archiving button SHALL read "Archive anyway" (pre-flight) or "Archive anyway…" (report form) and remain **enabled**, mirroring upstream's bypassable `--yes` gate — a valid-but-unfinished change SHALL NOT be rendered as an error/blocked

#### Scenario: Blocked — hard validation gate
- **WHEN** the check finds a validation error (the `archive_validation_failed` analogue)
- **THEN** the Verify dialog SHALL show a red "Validation failed — archive blocked" header and its archiving button SHALL be **disabled** (the only state that blocks archive)

#### Scenario: Hard block dominates soft
- **WHEN** a change has both incomplete tasks and a validation error
- **THEN** the state SHALL be BLOCKED (the hard gate dominates), not the neutral in-progress state

#### Scenario: Three-dimension check
- **WHEN** Verify runs for a change
- **THEN** it SHALL evaluate completeness (delegated to the completeness+correctness engine), validation (built-in validator), and spec-sync readiness (unmatched MODIFIED delta targets), mapping each finding to its category and its hard/soft gate kind — completeness findings are soft, a validation error is hard, and spec-sync findings are non-gating warnings

#### Scenario: One surface everywhere
- **WHEN** the user runs Verify from the tool-window button, the `OpenSpec.Verify` menu action, or by archiving
- **THEN** all three SHALL run the same check and present the same three-state Verify dialog
- **AND** from the Archive action the dialog SHALL be the archive pre-flight, whose OK archives the change; from the two Verify entry points it SHALL be the report form, whose OK reads "Close" and never archives

#### Scenario: Verify reports without archiving
- **WHEN** the user runs Verify from the tool-window button or the `OpenSpec.Verify` menu action
- **THEN** the dialog's default button SHALL read "Close", be enabled in every state, and close without archiving, as upstream's verify workflow does not archive

#### Scenario: Archive hand-off follows the profile
- **WHEN** the report form is shown and the active profile includes the `archive` workflow
- **THEN** it SHALL offer a separate "Archive…" button ("Archive anyway…" for an in-progress change, disabled when blocked) that archives through the caller's archive step
- **AND WHEN** the active profile does not include `archive`
- **THEN** the report form SHALL offer no archiving button

#### Scenario: Verify status chip
- **WHEN** the workflow panel's Verify status indicator reflects a result
- **THEN** it SHALL show one of three states — "✓ Ready to archive" (green), "In progress · archive anyway" (**neutral**), or "N issue(s) — blocked" (red) — and clicking it SHALL run Verify; it SHALL NOT use the word "compliance"

#### Scenario: Verify notification group
- **WHEN** the plugin registers its notification groups
- **THEN** it SHALL register `OpenSpec.Verify` (STICKY_BALLOON) and SHALL NOT register `OpenSpec.Compliance`

### Requirement: Without a CLI, a preset change's tasks are counted with its preset's schema

From release 2.4.0, the plugin's own reading of a change's tracked task files (with no CLI, at the target release; for the workflow panel's tracked-file link, at the detected release) SHALL use the schema the change's linked preset names, from the preset's collection or built in. Where the CLI would stop or refuse the change, it SHALL show no count. Below 2.4.0 it SHALL ignore `preset:`. With a detected CLI that gives no answer, there SHALL be no count, and no reading of the files.

#### Scenario: A preset's schema wins over the change's own
- **WHEN** a change has `schema: spec-driven` and `preset: team`, whose linked collection's `schemas/team-flow/` tracks `todo.md`
- **THEN** the plugin SHALL count `todo.md`, not `tasks.md`

#### Scenario: A preset naming a built-in schema
- **WHEN** a change's own schema tracks `todo.md` and its preset names `spec-driven`, which its collection doesn't define
- **THEN** the plugin SHALL count `tasks.md`

#### Scenario: A collection's own schema of a built-in name
- **WHEN** a preset names `spec-driven` and its collection has `schemas/spec-driven/schema.yaml`
- **THEN** the plugin SHALL use the collection's schema, and without that file the built-in one

#### Scenario: A preset that can't be resolved
- **WHEN** a change names a preset that no link in the config uses, or its `preset:` is empty or not text
- **THEN** the change node SHALL count `tasks.md`, as `list` does, and the workflow panel, Apply and Verify SHALL show no count, as `instructions apply` refuses the change

#### Scenario: A change file the CLI can't read
- **WHEN** a change's `.openspec.yaml` has neither `schema:` nor `preset:`, an empty `schema:`, or a schema name no schema has, on a release from 1.4.0
- **THEN** the change node SHALL count `tasks.md`, and the workflow panel, Apply and Verify SHALL show no count, as `instructions apply` refuses the change

#### Scenario: A linked preset that doesn't load
- **WHEN** any link is malformed or its collection is missing, or any linked preset has no file, sets a field a preset can't have, or names a schema neither its collection nor the CLI has, in exact case
- **THEN** the plugin SHALL show no count for any change in the project, since the CLI stops every command that reads the project's changes

#### Scenario: A git collection not downloaded yet
- **WHEN** a `repo:` link's commit isn't in the CLI's data folder
- **THEN** the plugin SHALL show no count, since only the CLI can download it

#### Scenario: Before presets
- **WHEN** the target release is below 2.4.0 and a change has `preset:`
- **THEN** the plugin SHALL count the files of the change's own `schema:`, as those releases ignore `preset:`

#### Scenario: The workflow panel's tracked file with a CLI
- **WHEN** a 2.4 CLI is detected and a change's preset tracks `todo.md`
- **THEN** the workflow panel's link to the change's task file SHALL open `todo.md`, whatever the target release

#### Scenario: A detected CLI that gives no answer
- **WHEN** a CLI is detected and its `instructions apply` fails, its answer can't be read, or it answers with an error
- **THEN** Apply SHALL show no count, as the workflow panel and Verify do, and SHALL NOT count the change's files itself; what it does next is the Apply action's

#### Scenario: A project opened through a symbolic link
- **WHEN** the project is opened through a symbolic link and a relative `path:` link climbs out of it, such as `../../team-presets`
- **THEN** the plugin SHALL resolve the link from the real path of the OpenSpec root, then `openspec/`, as the CLI does, and SHALL NOT resolve it from the path as opened
