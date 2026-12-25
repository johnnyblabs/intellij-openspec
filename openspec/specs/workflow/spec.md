# Workflow

## Purpose
Artifact generation pipeline: propose, generate, apply, archive actions with delivery routing and progress feedback.

## Requirements

### Requirement: Propose action

Propose SHALL do what OpenSpec's `propose` workflow does: create a change and produce every artifact it needs before apply. It SHALL ask for a description. With Direct API it SHALL also offer a change name and a preset or schema, create the change and generate the artifacts needed before apply from the description, and stop there. With clipboard or editor tab it SHALL hand the description to the AI tool's own propose workflow. Creation SHALL run off the EDT.

#### Scenario: Change creation
- **WHEN** the user proposes a change with Direct API as the delivery method
- **THEN** the plugin SHALL create the change off the EDT, as `openspec new change` does (through the CLI when it is available, without `--description`), switch the workflow panel to it, and generate the artifacts the change needs before apply, using the description as the request, leaving any other artifact ungenerated

#### Scenario: Schema selection during propose
- **WHEN** multiple schemas are available or presets are linked, and the user proposes a change with Direct API
- **THEN** the Propose dialog SHALL display the creation selector, and a chosen schema SHALL be passed as `--schema "<schema>"` and a chosen preset other than the default as `--preset "<preset>"` when the change is created

#### Scenario: No template design or tasks files
- **WHEN** a change is created without the CLI
- **THEN** no template `design.md` or `tasks.md` SHALL be written, because upstream never creates them and the CLI would report them as done

#### Scenario: Handoff to the AI tool's propose workflow
- **WHEN** the user proposes a change with clipboard or editor tab as the delivery method, and the project has the tool's generated propose skill or command
- **THEN** the dialog SHALL ask only for the description, and the plugin SHALL deliver that tool's propose invocation followed by the description, and SHALL NOT create the change itself

#### Scenario: Empty description in a handoff
- **WHEN** the user proposes with clipboard or editor tab and leaves the description empty
- **THEN** the plugin SHALL deliver the propose invocation alone, so the agent asks what to build

#### Scenario: Propose workflow not installed
- **WHEN** the user proposes with clipboard or editor tab and the project has no generated propose skill or command for any candidate tool
- **THEN** the plugin SHALL warn that the propose workflow is missing and offer **Update OpenSpec…**, and SHALL NOT create a change

#### Scenario: Direct API needs a description
- **WHEN** the user proposes with Direct API and the description is empty
- **THEN** the dialog SHALL NOT allow the request to be submitted

### Requirement: FF action requires Direct API

The FF menu action SHALL be disabled when Direct API is not configured. When disabled, the action SHALL display a tooltip indicating that an AI provider must be configured in Settings → Tools → OpenSpec. The action SHALL re-evaluate its enabled state on each menu presentation update.

#### Scenario: FF action disabled without Direct API
- **WHEN** the FF menu action updates and Direct API is not configured
- **THEN** the action SHALL be disabled with description "Requires AI provider. Configure in Settings → Tools → OpenSpec."

#### Scenario: FF action enabled with Direct API
- **WHEN** the FF menu action updates and Direct API is configured
- **THEN** the action SHALL be enabled (subject to existing profile-based visibility)

#### Scenario: FF input guard without Direct API
- **WHEN** `activateFfInput()` is called and Direct API is not configured
- **THEN** the panel SHALL show an inline message directing the user to configure an API provider instead of showing the FF form

### Requirement: Generate All

The plugin SHALL sequentially generate all remaining artifacts in dependency order via Direct API with progress reporting and cancellation support.

#### Scenario: Orchestration
- **WHEN** Generate All is triggered
- **THEN** artifacts SHALL generate in DAG dependency order with real-time progress feedback

### Requirement: Apply action

The plugin SHALL deliver the change to the selected tool's apply workflow. A tool without it SHALL get a full-context prompt, unless the project's router skill comes from 2.3 or later: then Apply SHALL stop and say how to get the workflow. The Apply action SHALL gate on the apply state the CLI reports, or with no CLI on `tasks.md`. At all-done it SHALL hand off only for `change.apply.completed` actions and a tool with the workflow, else report completion and any invalid lifecycle config.

#### Scenario: Prompt assembly
- **WHEN** Apply is triggered outside Direct API, the selected tool has no apply workflow, and no OpenSpec router skill from 2.3 or later is found
- **THEN** the plugin SHALL assemble context from all change artifacts and deliver via the user's preferred method

#### Scenario: A missing apply workflow stops with a 2.3 router
- **WHEN** Apply is triggered outside Direct API, the selected tool has no apply workflow, and the project's OpenSpec router skill comes from 2.3 or later (it has no `without-skills` reference)
- **THEN** the plugin SHALL deliver nothing and say that the apply workflow is missing

#### Scenario: Why the workflow is missing
- **WHEN** Apply stops because no apply workflow is available to it, in any delivery mode
- **THEN** the notice SHALL give the remedy for the cause: set the selected tool up (Manage AI Tools…) or pick a tool that has it, when another tool has it in clipboard or editor-tab delivery; choose the workflows first, when no OpenSpec profile is saved and the project has skills of its own, because Update alone would save a profile without it; add it to the profile, then Update OpenSpec…, when the saved profile leaves it out; Update OpenSpec… otherwise; and with no CLI, that the OpenSpec CLI is needed

#### Scenario: Handoff to the apply workflow
- **WHEN** Apply is triggered and the selected tool has the apply workflow, outside Direct API
- **THEN** the plugin SHALL deliver the workflow's invocation for the change instead of the full prompt

#### Scenario: Every task done, with completion actions
- **WHEN** the user runs the Apply action on a change the CLI reports `all_done`, the CLI (2.3.0+) lists actions on `change.apply.completed`, and a tool has the apply workflow
- **THEN** the plugin SHALL hand the change to that tool's apply workflow, which reports completion and handles those actions, and SHALL NOT stop with the archive notice

#### Scenario: Every task done, otherwise
- **WHEN** the user runs the Apply action on a change whose tasks are all done, no action is set on `change.apply.completed` or no tool has the apply workflow, and the lifecycle config isn't reported invalid
- **THEN** the plugin SHALL show the notice that every task is complete and the change can be archived, and deliver nothing

#### Scenario: Every task done, with an invalid lifecycle config
- **WHEN** the user runs the Apply action on a change the CLI reports `all_done`, and the CLI (2.3.0+) reports an invalid lifecycle config
- **THEN** the plugin SHALL deliver nothing and show a warning with the CLI's completion instruction, its lifecycle error and fix, and that the agent's OpenSpec 2.3 create, apply and archive workflows stop until the config is fixed, whether or not a tool has the apply workflow

#### Scenario: Blocked as the CLI blocks it
- **WHEN** the CLI reports the change `blocked`, because an artifact its apply requires is missing, the files the schema tracks are missing, or no task can be read from them
- **THEN** the plugin SHALL say what to finish first, in the CLI's terms, and deliver nothing

#### Scenario: A schema that keeps its tasks outside tasks.md
- **WHEN** the CLI reports the change `ready` and it has no `tasks.md`, because its schema tracks another file or none
- **THEN** the plugin SHALL hand the change to a tool's apply workflow, or, when no tool has one, say the change needs it, and SHALL NOT deliver the full prompt, which is built on `tasks.md`

#### Scenario: The CLI's answer can't be read
- **WHEN** a CLI is detected but its apply run fails, its answer can't be read, or it answers with an error
- **THEN** the plugin SHALL NOT count the change's files itself. Where the CLI answers with its own error (in its JSON from 1.5.0, its `✖ Error:` line before), the plugin SHALL show the CLI's message and deliver nothing. Otherwise it SHALL hand the change to a tool's apply workflow, which asks the CLI itself, else deliver it when it has `tasks.md`, else say that OpenSpec gave no apply state, with the CLI's error line when it gave one, and SHALL NOT say the change has no tasks

#### Scenario: The full prompt leaves out apply actions
- **WHEN** the plugin delivers its own full prompt and the CLI (2.3.0+) lists actions on `change.apply.before` or `change.apply.completed`, or reports an invalid lifecycle config
- **THEN** the plugin SHALL say that the prompt doesn't carry those actions and that the agent's apply workflow does, naming each action by title, or say that the agent's apply workflow stops until the config is fixed

#### Scenario: With no CLI, a change OpenSpec would refuse
- **WHEN** no CLI is detected and the plugin's own reading finds a change OpenSpec would refuse or stop on
- **THEN** the plugin SHALL deliver nothing and hand nothing off, and say that OpenSpec would give no apply state, without naming a command to run

### Requirement: Archive action

The plugin SHALL archive completed changes through the OpenSpec CLI from 1.5, otherwise itself. The action's description SHALL say that syncing the change's specs is optional. A Bulk Archive option SHALL be available when one or more active changes exist, as the bulk-archive workflow accepts a single change. When a change has delta specs, the plugin SHALL ask first whether to sync, as its sync state allows. Archiving SHALL run in a background task, with UI updates dispatched to the UI thread.

#### Scenario: Archive flow
- **WHEN** the user archives a change
- **THEN** the change SHALL be moved to the archive directory, and the plugin SHALL show the result and refresh its views; it SHALL NOT commit, push or update any tracker

#### Scenario: The action's description
- **WHEN** the Archive action's description is shown (its tooltip, Search Everywhere, the status bar)
- **THEN** it SHALL say that the change is archived and that syncing its specs into the main specs is optional, and SHALL NOT promise to update the main specs

#### Scenario: Bulk archive entry point
- **WHEN** one or more active changes exist
- **THEN** a Bulk Archive action SHALL be available in the menu and toolbar

#### Scenario: Archive guard with unsynced delta specs
- **WHEN** the user clicks Archive and the change has delta specs (`hasDeltaSpecs` is true) that a sync would still apply, and no capability is sync-blocked
- **THEN** the plugin SHALL display a confirmation dialog with three options: "Sync and Archive", "Archive Without Syncing", and "Cancel", saying the change has delta specs

#### Scenario: Archive guard with a sync-blocked capability
- **WHEN** the user clicks Archive and a capability with no main spec has a delta with MODIFIED or RENAMED requirements, or REMOVED and no ADDED requirements while the change's retirement of it isn't honored (`retire_capabilities`, from 1.8)
- **THEN** the plugin SHALL name each such capability and why it can't be synced, and offer only "Archive Without Syncing" and "Cancel"

#### Scenario: Archive guard with delta specs already synced
- **WHEN** the user clicks Archive with OpenSpec 1.7 or later (earlier releases re-apply a delta and refuse it), no capability is sync-blocked, and a sync would change no main spec (including a REMOVED-only delta for a capability already retired)
- **THEN** the plugin SHALL say a sync would change no main spec and offer "Archive Now", which archives without syncing, "Sync Anyway", which syncs and archives, and "Cancel"

#### Scenario: Archive guard — Sync First
- **WHEN** the user selects "Sync and Archive" from the archive guard dialog
- **THEN** the plugin SHALL merge the change's delta specs into the main specs and then archive the change

#### Scenario: Archive guard — Archive Without Syncing
- **WHEN** the user selects "Archive Without Syncing" from the archive guard dialog
- **THEN** the plugin SHALL proceed with archiving the change as-is, including its delta specs, without updating main specs (`--skip-specs` when the CLI archives)

#### Scenario: Archive guard — Cancel
- **WHEN** the user selects "Cancel" from the archive guard dialog
- **THEN** the plugin SHALL abort the archive action and take no further action

#### Scenario: Archive without delta specs
- **WHEN** the user clicks Archive and the change has no delta specs (`hasDeltaSpecs` is false)
- **THEN** the plugin SHALL proceed directly with archiving without showing the guard dialog

#### Scenario: No invokeAndWait in archive background task
- **WHEN** the background task executes the archive operation
- **THEN** the archive SHALL run on the background task's thread, and the popover and refresh SHALL be chained in a single `invokeLater` to the UI thread, never `invokeAndWait`

#### Scenario: Archive error reported from invokeLater
- **WHEN** the archive fails or is refused
- **THEN** the failure SHALL be reported from an `invokeLater` on the UI thread: the archive button SHALL be re-enabled and an error notification SHALL be shown

### Requirement: Change selector

The plugin SHALL provide a change selector for switching between active changes with session persistence.

#### Scenario: Multiple changes
- **WHEN** multiple active changes exist
- **THEN** the user SHALL be able to switch between them via dropdown

### Requirement: Tree-to-panel synchronization

The plugin SHALL synchronize the workflow panel's active change with the tree view selection. When the user selects a change node (or a child of a change node) in the tree, the workflow panel SHALL update to display that change's pipeline, icon bar, and status strip. The synchronization SHALL be one-way: tree drives panel.

#### Scenario: Select change in tree
- **WHEN** the user clicks a change node in the tree
- **THEN** the workflow panel SHALL update its active change to match and refresh the pipeline display

#### Scenario: Select child of change node
- **WHEN** the user clicks an artifact or spec node under a change
- **THEN** the workflow panel SHALL update its active change to the parent change

#### Scenario: Select non-change node
- **WHEN** the user clicks a node that is not a change or child of a change (e.g., main specs, config, archive)
- **THEN** the workflow panel SHALL NOT change its active change selection

#### Scenario: Dropdown remains functional
- **WHEN** the user selects a change from the workflow panel's dropdown
- **THEN** the panel SHALL update normally without affecting the tree selection

### Requirement: Background thread for change selection refresh

The plugin SHALL perform artifact status lookups on a background thread when the active change is set via external sources (e.g., tree selection). The EDT SHALL NOT be blocked by CLI or orchestration service calls during change selection.

#### Scenario: setActiveChange dispatches to background thread
- **WHEN** `setActiveChange()` is called from the EDT (e.g., tree selection handler)
- **THEN** the artifact status lookup SHALL execute on a pooled background thread, not on the EDT

#### Scenario: Pipeline updates asynchronously after selection
- **WHEN** `setActiveChange()` dispatches the refresh to a background thread
- **THEN** the pipeline display SHALL update on the EDT via `invokeLater` after the background work completes

### Requirement: FF action registration

The plugin SHALL register a Fast-Forward action in the OpenSpec menu and toolbar, accessible via menu item and keyboard shortcut.

#### Scenario: Menu registration
- **WHEN** the user opens the OpenSpec menu
- **THEN** Fast-Forward SHALL appear as a menu item with appropriate icon

### Requirement: Bulk Archive action registration

The plugin SHALL register a Bulk Archive action in the OpenSpec menu for archiving multiple changes at once.

#### Scenario: Menu registration
- **WHEN** the user opens the OpenSpec menu
- **THEN** Bulk Archive SHALL appear as a menu item

### Requirement: Schema/mode-aware workflow surfaces

Workflow surfaces (propose, action panel, pipeline, status strip) SHALL consult the resolved workflow schema context and adapt to `actionContext.mode`, not assume a repo-local `spec-driven` layout. The default spec-driven repo-local case SHALL behave as it does today. A non-default mode SHALL be reflected, not presented with spec-driven-only affordances.

#### Scenario: Default spec-driven repo-local is unchanged
- **WHEN** the resolved schema context reports `spec-driven` / repo-local
- **THEN** the workflow surfaces SHALL render and behave exactly as before this change

#### Scenario: Non-default mode is reflected
- **WHEN** the resolved schema context reports a non-default `actionContext.mode` such as `workspace-planning`
- **THEN** the workflow surfaces SHALL adapt to that mode and SHALL NOT present spec-driven-only affordances as applicable

#### Scenario: Surfaces read context, not filesystem layout
- **WHEN** a workflow surface needs to know the active mode or source of truth
- **THEN** it SHALL obtain it from the resolved workflow schema context rather than inferring it from the on-disk directory layout

#### Scenario: Non-default mode
- **WHEN** the mode is non-default (such as `workspace-planning`)
- **THEN** the surfaces SHALL show that mode and SHALL NOT present spec-driven-only affordances as if they applied

### Requirement: Generation prompt tolerates glob-valued dependency paths

When assembling an artifact prompt, the plugin SHALL inline each completed dependency. A glob-valued dependency path (containing `*`, `?` or `[`) SHALL NOT be resolved to a single file, on any OS. The plugin SHALL inline every existing matching file, labelled with its path, and fall back to a path-only reference when none match. Generation SHALL NOT fail because a path cannot be resolved.

#### Scenario: Completed dependency has a glob-valued path
- **WHEN** an artifact is generated whose completed dependency declares a glob-valued path (e.g. `specs/**/*.md`)
- **THEN** the plugin SHALL NOT attempt to read that glob as a single file
- **AND** the generation prompt SHALL inline each file in the change that matches the glob, labeled with its path relative to the change, or SHALL reference the dependency by its path when no file matches
- **AND** generation SHALL succeed identically on Windows and on POSIX platforms, without a path-resolution error

#### Scenario: Completed dependency is a real file
- **WHEN** an artifact is generated whose completed dependency declares a concrete (non-glob) file path that exists on disk
- **THEN** the plugin SHALL inline that file's content into the generation prompt

#### Scenario: Specs dependency
- **WHEN** the `specs` dependency declares `specs/**/*.md`
- **THEN** every existing matching file SHALL be inlined, each labelled with its path

### Requirement: Delta spec scaffolding uses the client's canonical delta grammar

Create Delta Spec SHALL generate a file with the section headings the client parses: `## ADDED Requirements`, `## MODIFIED Requirements`, `## REMOVED Requirements` and `## RENAMED Requirements`. Its placeholder guidance SHALL describe only forms the client accepts, and SHALL be written as HTML comments, so an unfilled scaffold carries no requirement content and is flagged by the scaffolding hint.

#### Scenario: A filled-in scaffold is accepted by the client
- **WHEN** a user scaffolds a delta spec and adds one valid `### Requirement:` block with a `#### Scenario:` under the ADDED section, leaving the other sections as scaffolded
- **THEN** the OpenSpec client SHALL report the change `valid:true` in default and `--strict` modes, as evidenced by captured real CLI output, rather than rejecting it for having no deltas

#### Scenario: Scaffolded headings are the canonical delta headings
- **WHEN** a delta spec is scaffolded
- **THEN** each of its delta section headings SHALL be exactly one of `## ADDED Requirements`, `## MODIFIED Requirements`, `## REMOVED Requirements`, or `## RENAMED Requirements`, and no bare `## ADDED`, `## MODIFIED`, or `## REMOVED` heading SHALL appear

#### Scenario: An unfilled scaffold is still detected as scaffolding
- **WHEN** a delta spec has just been scaffolded and not edited
- **THEN** the plugin's scaffolding detection SHALL classify it as scaffolding, because it contains only headings and HTML-comment guidance, and SHALL show that as a hint without changing the status `openspec status` reports

#### Scenario: Accepted forms per section
- **WHEN** guidance is written for ADDED or MODIFIED
- **THEN** it SHALL show `### Requirement: <name>` blocks, each with at least one `#### Scenario:`
- **WHEN** guidance is written for REMOVED
- **THEN** it SHALL show a `### Requirement: <name>` block with **Reason** and **Migration**
- **WHEN** guidance is written for RENAMED
- **THEN** it SHALL show `FROM:`/`TO:` pairs carrying the requirement header

### Requirement: In-panel links and buttons launch actions through the platform action pipeline

A link or button in the tool window, Getting Started panel, workflow panel or Setup Wizard that launches an action SHALL run it through the IDE's standard action pipeline, with a data context from the component the user used (or the project frame, once that component is disposed). The action's availability check SHALL run first. The plugin SHALL NOT use API deprecated on a supported IDE when a non-deprecated equivalent exists at the floor.

#### Scenario: Propose from an in-panel link opens the Propose flow
- **WHEN** the user clicks an in-panel Propose affordance (the Getting Started button, the workflow panel link, or the "No active changes" tree hint) in an OpenSpec project
- **THEN** the Propose action SHALL run, exactly as when it is invoked from the menu

#### Scenario: Explore from an in-panel link starts Explore
- **WHEN** the user clicks an in-panel "Explore an idea first" link in an OpenSpec project
- **THEN** the Explore action SHALL run, exactly as when it is invoked from the menu

#### Scenario: A disabled action does not run
- **WHEN** an in-panel affordance launches an action whose availability check reports it disabled in the current context
- **THEN** the action SHALL NOT run

#### Scenario: Available during indexing
- **WHEN** the IDE is indexing and the user clicks an in-panel Propose affordance, an "Explore an idea first" link or a delta-spec diff link
- **THEN** the action SHALL run rather than being silently skipped

#### Scenario: No deprecated action-invocation API
- **WHEN** the Plugin Verifier checks the plugin against every IDE in the supported range
- **THEN** it SHALL report no usage of the deprecated `ActionUtil.invokeAction` overloads

#### Scenario: Available while indexing
- **WHEN** the IDE is indexing
- **THEN** the Propose, Explore and delta-spec diff actions SHALL remain available, because they do not depend on the indexes

### Requirement: Archive target directory

When the plugin archives a change itself (no CLI, or a CLI older than 1.5), it SHALL move the change to `openspec/changes/archive/<date>-<name>/`, named and checked by the rules of the detected release (2.2.0's with no CLI). It SHALL create `openspec/changes/archive/` and SHALL NOT create `openspec/archive/`. The folder name it predicts for a collision check SHALL follow the same release's rule.

#### Scenario: Dated archive name
- **WHEN** the user archives change `add-login` on 2026-10-17 with no CLI installed
- **THEN** the change SHALL be moved to `openspec/changes/archive/2026-10-17-add-login/`, using the local date

#### Scenario: A dated name keeps its date from 1.7
- **WHEN** a change named `2026-10-01-add-login` is archived with no CLI, or the predicted name is computed for CLI 1.7 or later
- **THEN** the folder SHALL be `2026-10-01-add-login`, with no second date

#### Scenario: Releases before 1.7 always prefix the UTC date
- **WHEN** the detected CLI is 1.3 to 1.6 and the change is `2026-10-01-add-login`
- **THEN** the folder name SHALL be the current UTC date, a hyphen, then `2026-10-01-add-login`

#### Scenario: Target already exists
- **WHEN** the target folder already exists and the plugin archives with no CLI installed
- **THEN** the archive SHALL be refused with no spec written and the change left active

#### Scenario: Releases before 1.8 write the specs before refusing
- **WHEN** the detected CLI is 1.3 or 1.4, the user archives with spec sync, and the target folder exists
- **THEN** the plugin SHALL apply the spec sync, then refuse the move and leave the change active, and its message SHALL first say that the specs were updated but the change was not archived

#### Scenario: Before 1.7 the retry skips the sync
- **WHEN** a release before 1.7 wrote the specs and then refused an existing target
- **THEN** the message SHALL end by saying to archive again without syncing, because that release's merge would refuse the delta a second time

#### Scenario: Archiving without sync writes nothing
- **WHEN** the detected CLI is 1.3 or 1.4, the user archives without spec sync, and the target folder exists
- **THEN** the archive SHALL be refused with no spec written, and the message SHALL NOT say that specs were updated

#### Scenario: No archive directory yet
- **WHEN** `openspec/changes/archive/` does not exist
- **THEN** the plugin SHALL create it and archive into it, and SHALL NOT create `openspec/archive/`

#### Scenario: Legacy archive still read
- **WHEN** an existing legacy `openspec/archive/` is present
- **THEN** the plugin SHALL still read archived changes from it

### Requirement: Archive delegates to the OpenSpec CLI

With OpenSpec CLI 1.5 or later available, the plugin SHALL archive by running `openspec archive <name> --yes --json`, adding `--skip-specs` when the user archives without syncing. It SHALL report the archived folder on success, and on a non-zero exit SHALL show the CLI's `status[].message` and `fix` and leave the change active. Without a CLI, or with an older one, the plugin SHALL archive itself.

#### Scenario: CLI archives the change
- **WHEN** OpenSpec CLI 1.14 is available and the user archives `add-login`
- **THEN** the plugin SHALL run `openspec archive add-login --yes --json` and report the folder named in its `archivedAs`

#### Scenario: CLI refuses the change
- **WHEN** the CLI exits non-zero with a `status` entry
- **THEN** the plugin SHALL show that entry's `message` and `fix`, and the change SHALL stay active

#### Scenario: A refused target on 1.5 to 1.7 says the specs changed
- **WHEN** CLI 1.5 to 1.7 refuses with `archive_target_exists` while the user archived with spec sync, and the plugin's sync check shows the change would write a spec
- **THEN** the plugin SHALL show the CLI's message, and SHALL first say that the main specs were updated but the change was not archived

#### Scenario: A refused change that would write nothing
- **WHEN** CLI 1.5 to 1.7 refuses with `archive_target_exists` and the change would write no spec (no delta specs, or all already applied)
- **THEN** the plugin SHALL show the CLI's message without saying that specs were updated

#### Scenario: Older or missing CLI
- **WHEN** no OpenSpec CLI is available, or its version is below 1.5
- **THEN** the plugin SHALL archive the change itself, as described in "Archive target directory"

### Requirement: Revise change action

The plugin SHALL offer a "Revise Change..." action that hands an active change off to the user's AI tool's own `update` workflow, with an optional note saying what should change. It SHALL deliver only what the user types to run that workflow, the change name and the note, through Clipboard or Editor Tab, and SHALL NOT include the workflow's instructions. The action SHALL be gated on the `update` workflow and SHALL NOT be named "Update".

#### Scenario: Revise with a note
- **WHEN** the user chooses Revise Change... on an active change and enters "drop the export feature"
- **THEN** the plugin SHALL deliver the tool's update invocation, the change name and the note, for example `/opsx:update add-auth drop the export feature`

#### Scenario: Revise without a note
- **WHEN** the user leaves the note empty
- **THEN** the plugin SHALL deliver the invocation and the change name only, and the dialog SHALL say the agent will review the change's artifacts for coherence

#### Scenario: The tool's own invocation
- **WHEN** the user's tool has its update command or skill installed
- **THEN** the invocation SHALL follow upstream's rules for that tool and those files, as Explore's handoff does

#### Scenario: Update not installed
- **WHEN** the tool has neither its update skill nor its update command
- **THEN** the plugin SHALL deliver nothing and SHALL say to run Update OpenSpec… or add `update` to the profile, then retry

#### Scenario: Direct API
- **WHEN** the delivery mode is Direct API
- **THEN** the plugin SHALL NOT send a request, and SHALL deliver through Clipboard or Editor Tab with a note saying why

#### Scenario: Where it's offered
- **WHEN** an active change is selected
- **THEN** Revise Change... SHALL be on the change's right-click menu after Explore This Change..., on the workflow panel's change header, and in the OpenSpec menu, and SHALL NOT be offered for specs or delta specs

#### Scenario: Profile without update
- **WHEN** the active profile doesn't include the `update` workflow
- **THEN** Revise Change... SHALL be disabled, like other workflow-gated actions

### Requirement: Workflow pipeline panel

The panel SHALL show the selected change's pipeline as interactive artifact chips, the primary action surface. READY chips SHALL generate and DONE chips SHALL open the file, each with a right-click menu. A compact icon bar SHALL give secondary actions, and a one-line status strip SHALL show compliance, task progress and delivery mode. Its "no changes" card SHALL offer Propose and SHALL NOT offer Fast-Forward.

#### Scenario: Pipeline visualization
- **WHEN** a change is selected
- **THEN** the panel SHALL show interactive artifact status chips (DONE, READY, BLOCKED, GENERATING) with the status `openspec status` reports, a non-blocking hint on a DONE chip whose file looks like an unfilled template, hover affordances, and click/right-click actions

#### Scenario: Generate via chip click
- **WHEN** the user clicks a READY chip
- **THEN** it SHALL deliver via the selected method (clipboard, editor tab, or Direct API) with a guidance popover showing post-delivery feedback

#### Scenario: Sync Specs in overflow menu
- **WHEN** all artifacts are complete and the change contains delta spec sections
- **THEN** the overflow menu SHALL include a "Sync Specs" item

#### Scenario: Sync Specs hidden from overflow
- **WHEN** the change has no delta spec sections
- **THEN** the overflow menu SHALL NOT include "Sync Specs"

#### Scenario: Compliance chip displayed
- **WHEN** the workflow action panel renders for a selected change
- **THEN** the status strip SHALL include compliance status alongside task progress and delivery mode

#### Scenario: No Fast-Forward on the empty card
- **WHEN** the "no changes" card renders, whatever the profile, delivery method or Direct API configuration
- **THEN** it SHALL offer Propose and SHALL NOT offer Fast-Forward, because Propose creates the change and generates its artifacts; Fast-Forward SHALL be reachable only through its menu and toolbar action

#### Scenario: FF input activation
- **WHEN** the user runs the Fast-Forward menu or toolbar action, which is enabled only when the active profile includes `ff`
- **THEN** the panel SHALL switch to the FF_INPUT card while keeping the tool selector visible

#### Scenario: Content views
- **WHEN** the panel shows content
- **THEN** a CardLayout SHALL switch between the NO_CHANGES, FF_INPUT and PIPELINE views

#### Scenario: Explore context
- **WHEN** the change selection changes
- **THEN** the Explore tab context SHALL include the selected change's details and follow the selection

### Requirement: New Change action

New Change SHALL do what OpenSpec's `new` workflow does: create the change without any artifact. It SHALL be gated on the `new` workflow, so on a profile without it the action is disabled with the profile suffix. It SHALL ask for a name and, when there is more than one way to create the change, a preset or schema, and leave every artifact, the proposal first, for Continue or the workflow panel. Creation SHALL run off the EDT.

#### Scenario: Scaffold a change
- **WHEN** the user runs New Change with `new` in the active profile and submits the dialog
- **THEN** the plugin SHALL create the change as `openspec new change` does (through the CLI when it is available, without `--description`), with no artifact file, select the change in the workflow panel, and generate nothing

#### Scenario: Not in the profile
- **WHEN** the active profile does not include `new`, as on core
- **THEN** New Change SHALL be shown disabled with the profile suffix, as Fast-Forward and Continue are

### Requirement: Continue is offered beside Revise and Apply

On a profile that includes the `continue` workflow, the plugin SHALL offer Continue on an active change's right-click menu, directly after Revise Change, and as a workflow panel button after Revise. Launched for a change, Continue SHALL act on that change; it SHALL ask which change only when launched without one.

#### Scenario: Continue on the change's right-click menu
- **WHEN** the user right-clicks an active change in the Browse tree
- **THEN** the menu SHALL offer Explore This Change, Revise Change and Continue, then Apply and Archive, with Continue gated by the profile as Apply and Archive are

#### Scenario: Continue acts on the change it was launched for
- **WHEN** Continue is launched from a change's right-click menu or the workflow panel's button while several changes are active
- **THEN** it SHALL continue that change without asking which one

#### Scenario: Continue without a change asks
- **WHEN** Continue is launched from the OpenSpec menu while several changes are active
- **THEN** it SHALL ask which change to continue

### Requirement: The empty workflow panel points custom profiles at more workflows

When no change is active, the workflow panel's "No changes yet" card SHALL say "More workflows are in the OpenSpec menu." if the active profile is `custom` and includes a workflow outside the core set that has a menu action, and SHALL list those workflows in its tooltip. It SHALL say nothing more on the core profile.

#### Scenario: Custom profile with more workflows
- **WHEN** the active profile is `custom` and includes `continue` and `verify`
- **THEN** the card SHALL show the hint, and its tooltip SHALL name continue and verify

#### Scenario: Core profile
- **WHEN** the active profile is `core`, or `custom` with only core workflows
- **THEN** the card SHALL show only "No changes yet.", Propose a change and Explore an idea first

#### Scenario: Workflows with no menu action are left out
- **WHEN** the active profile is `custom` and its workflows beyond core are only `onboard` or `sync`, which have no menu action
- **THEN** the card SHALL NOT show the hint, and the tooltip SHALL never name them

### Requirement: Ask the Agent hands a request to the OpenSpec router

On CLI 2.2.0 and later, the plugin SHALL offer Ask the Agent, which hands the user's request, unchanged, to the OpenSpec router skill through the workflow handoff, spelled for the user's AI tool as upstream spells it. The plugin SHALL NOT interpret the request, choose a skill or run a command for it.

#### Scenario: A request is handed to the router
- **WHEN** the CLI is 2.2.0, the user's tool is Claude Code with the `openspec` skill installed, and the user asks "verify add-auth, then archive it"
- **THEN** the handoff SHALL be `/openspec verify add-auth, then archive it`, the request unquoted as upstream types it, delivered as other workflow handoffs are

#### Scenario: Each tool's spelling is upstream's
- **WHEN** the user's tool is Codex, Kimi Code, or a tool with no slash commands
- **THEN** the router SHALL be named `$openspec`, `/skill:openspec`, or "the openspec skill", as the captured 2.2.0 invocations show for that tool

#### Scenario: No router before 2.2
- **WHEN** the detected CLI is older than 2.2.0
- **THEN** Ask the Agent SHALL NOT be shown

#### Scenario: The router isn't installed
- **WHEN** the CLI is 2.2.0 or later but no AI tool has the `openspec` skill installed
- **THEN** using Ask the Agent SHALL hand nothing off, and SHALL say to run `openspec update` or set up an AI tool

#### Scenario: Direct API
- **WHEN** the delivery mode is Direct API
- **THEN** the handoff SHALL be copied to the clipboard with a note that the router runs in the AI tool, and no model SHALL be called

### Requirement: Flows that run OpenSpec directly say which lifecycle actions they skip

With CLI 2.3.0+, before New Change, Propose or Fast-Forward with Direct API, or any Archive runs, the plugin SHALL read the actions for the command it runs: on 2.4.0+ from `instructions create|archive --json` with that command's schema or change, on 2.3.x from `lifecycle actions --json`. When the bypassed hooks have actions, it SHALL name them, say they won't run, and offer the agent's workflow or to go ahead. It SHALL NOT run or enforce an action.

#### Scenario: Archive with archive actions configured
- **WHEN** the user archives a change from the Archive action, the workflow panel or Verify, and the CLI lists actions on `change.archive.before` or `change.archive.completed`
- **THEN** before archiving, the plugin SHALL name those actions by title, say that archiving here doesn't run them, and offer to continue, to hand the change to the agent's archive workflow when a tool has it, or to cancel

#### Scenario: Creating a change with create actions configured
- **WHEN** the user runs New Change, or Propose or Fast-Forward with Direct API, and the CLI lists actions on `change.create.before` or `change.create.completed`
- **THEN** before the change is created, the plugin SHALL name those actions by title, say that creating it here doesn't run them, and offer to continue, to hand off to the agent's matching workflow (new change, propose or fast-forward) when a tool has it, or to cancel

#### Scenario: Which tool a handoff goes to
- **WHEN** the notice offers a handoff
- **THEN** it SHALL offer it for the preferred AI tool when that tool has the workflow, else for the first tool that has it, as Verify finds its workflow, and SHALL deliver it as the delivery mode delivers a handoff, copied for the user to paste under Direct API

#### Scenario: The handoff is not the same as going ahead here
- **WHEN** the notice offers both
- **THEN** it SHALL NOT present them as equivalent: the agent's workflow may do more than the plugin's action, and it handles the actions only once its OpenSpec skills come from 2.3 or later

#### Scenario: What a handoff carries
- **WHEN** a create flow hands off
- **THEN** the handoff SHALL carry the user's name or description, and the change name and schema they chose

#### Scenario: No actions on the bypassed hooks
- **WHEN** the CLI lists no action on the hooks the flow bypasses, including when other hooks have actions
- **THEN** the flow SHALL run as before, with no notice and no extra step

#### Scenario: No 2.3 CLI
- **WHEN** no CLI is available, the installed CLI predates `lifecycle actions`, or the read fails in any way other than reporting an invalid lifecycle config, including a linked preset collection that isn't on this machine
- **THEN** the flow SHALL run as before, with no notice

#### Scenario: An invalid lifecycle config
- **WHEN** one of these flows starts and the read reports an invalid lifecycle config (`invalid_lifecycle_config` from `lifecycle actions`, or `lifecycleError` from `instructions`), whichever hooks the problems concern
- **THEN** the notice SHALL list the CLI's problems and fix, say that the agent's workflow stops until the config is fixed, for every change unless the error is a preset's (below), and that the flow here goes ahead as the direct `openspec` command does, and offer to continue or cancel

#### Scenario: The notice doesn't stand in for the agent's read
- **WHEN** the notice offers the agent's workflow
- **THEN** it SHALL NOT say or imply that the agent acts on what the plugin read; the agent reads its own instructions

#### Scenario: Continuing changes nothing else
- **WHEN** the user chooses to continue from the notice
- **THEN** the flow SHALL run exactly as it would with no actions configured

#### Scenario: A preset's actions on a new change
- **WHEN** CLI 2.4.0+ is installed, the project links presets, and the user creates a change without picking a schema
- **THEN** the notice SHALL name the actions the CLI's create read lists, which include the first linked preset's ahead of the project's; with a schema picked, it SHALL name only those the read with that schema lists

#### Scenario: A preset's actions on archive
- **WHEN** CLI 2.4.0+ is installed and the change being archived uses a preset (`preset:` in its `.openspec.yaml`)
- **THEN** the notice SHALL name the actions the CLI's archive read for that change lists, the preset's included, and a change with no preset SHALL get only the project's

#### Scenario: A preset the CLI can't use
- **WHEN** the flow's read carries `lifecycleError`, and `lifecycle actions` lists an `error` on the preset that read names, because its `lifecycle:` block is invalid or it shares an action id with the project
- **THEN** the notice SHALL treat it as an invalid lifecycle config and say that the agent's workflow stops on it for changes that use that preset, not for every change; a flow whose read uses no preset, or another one, SHALL NOT be stopped by it; when `lifecycle actions` reports the project's own block invalid, or can't be read, the notice SHALL use the general wording

#### Scenario: Which actions come from a preset
- **WHEN** CLI 2.4.0+ is installed and the flow's read names the preset it uses and lists actions
- **THEN** the notice SHALL mark each action that preset's own list in `lifecycle actions` holds on the same hook with the preset's name, and SHALL show the titles unmarked when that list can't be read

#### Scenario: A schema the plugin passes
- **WHEN** the plugin's create flow passes a schema to `new change`, which on 2.4.0+ means the new change uses no preset
- **THEN** the create read SHALL pass the same schema, so the notice names only the actions that command would get

### Requirement: Creating a change keeps the project's linked preset

When `openspec/config.yaml` links presets and the CLI is 2.4.0 or later, or undetected, the flows that create a change SHALL offer each linked preset in order, the first as the default, then each schema as using no preset, reading the presets from the root the CLI resolves. The default SHALL be preselected and pass neither `--preset` nor `--schema`. Another preset SHALL pass `--preset`, a schema SHALL pass `--schema`, and the lifecycle read SHALL use the same flag.

#### Scenario: The default
- **WHEN** the project links the presets `team` then `other` and the user creates a change without changing the selection
- **THEN** the plugin SHALL run `openspec new change <name>` with neither flag, and the change SHALL record `preset: team`, as the agent's workflow would

#### Scenario: Another preset
- **WHEN** the user selects the preset `other`
- **THEN** the plugin SHALL run `openspec new change <name> --preset other` and read `instructions create --preset other --json` for its lifecycle notice

#### Scenario: A schema, with no preset
- **WHEN** the user selects a schema
- **THEN** the plugin SHALL pass `--schema <schema>` and no `--preset`, and the change SHALL use no preset

#### Scenario: One schema and linked presets
- **WHEN** the project has one schema and links presets
- **THEN** the selector SHALL still be shown, since there is more than one way to create the change

#### Scenario: A project pointing to a store
- **WHEN** the project's `config.yaml` only points to a store whose config links `other` then `team`
- **THEN** the selector SHALL offer `other` as the default, as the CLI resolves it

#### Scenario: Linked presets the plugin can't read
- **WHEN** `config.yaml` has a `presets` key whose names the plugin can't read
- **THEN** the selector SHALL still offer and preselect the default, passing neither flag

#### Scenario: The Settings default schema
- **WHEN** the project links presets and the Settings default schema is set
- **THEN** the default preset SHALL still be preselected, as upstream ranks a preset ahead of the project's schema

### Requirement: Creating a change says when linked presets won't apply

When `openspec/config.yaml` links presets but the change will be created by a CLI below 2.4.0, or without the CLI, the flows that create a change SHALL name the linked presets. They SHALL say the change gets a schema and none of the presets' rules or actions. They SHALL offer schemas only, and SHALL NOT block creation, since those releases create the change without a warning.

#### Scenario: A 2.3 CLI
- **WHEN** the detected CLI is 2.3.0 and the project links `team`
- **THEN** the New Change dialog SHALL show the notice naming `team` and OpenSpec 2.3.0, and creating SHALL run `openspec new change <name>` as today

#### Scenario: No CLI
- **WHEN** the CLI is unavailable and the project links presets
- **THEN** the notice SHALL say the plugin's own scaffold can't apply presets, and the change SHALL record a `schema:`

### Requirement: Creating a change keeps the project's schema

When the flows that create a change offer schemas only, the first item SHALL be the default and be preselected. It SHALL name the schema `openspec new change` gives a change with no `--schema`, and pass no `--schema`. That schema SHALL be the config's `schema:` when it is a non-empty string, and `spec-driven` otherwise, read as the CLI reads the config of the root it resolves. The Settings default schema SHALL NOT override it.

#### Scenario: A config schema that isn't listed first
- **WHEN** the project has the schemas `alpha-flow`, `beta-flow`, `spec-driven` and `zeta-flow`, `config.yaml` says `schema: beta-flow`, and no presets apply
- **THEN** the selector SHALL preselect `beta-flow (default)`, list the other schemas after it, and creating the change SHALL run `openspec new change <name>` with no `--schema`, so the change records `beta-flow`

#### Scenario: Another schema
- **WHEN** the user selects `alpha-flow`
- **THEN** the plugin SHALL run `openspec new change <name> --schema alpha-flow`

#### Scenario: A schema the CLI won't use
- **WHEN** `config.yaml` has no `schema:`, or one that is null, empty, a number, a list or a map, or its root isn't a mapping, or it can't be parsed
- **THEN** the default SHALL name `spec-driven`, as the CLI gives the change on every release

#### Scenario: config.yml
- **WHEN** the root has no `config.yaml` and its `config.yml` says `schema: beta-flow`
- **THEN** the default SHALL name `beta-flow`; when it has both, the default SHALL come from `config.yaml` alone, even when that file can't be parsed

#### Scenario: A lifecycle alias before 2.3.0
- **WHEN** `config.yaml` says `schema: beta-flow` beside a `lifecycle:` block holding an alias with no anchor
- **THEN** the default SHALL name `spec-driven` on a CLI below 2.3.0, which can't read the config, and `beta-flow` from 2.3.0

#### Scenario: A schema the CLI will refuse
- **WHEN** the config's schema is a non-empty string that isn't among the schemas listed, such as `missing-flow`, `yes` or `"beta-flow "`, and the root is the project's own
- **THEN** the default SHALL still name it and pass no `--schema`, and the selector SHALL say creating with it will fail, in the CLI's words, `Unknown schema 'missing-flow'. Available: alpha-flow, beta-flow, spec-driven, zeta-flow`, its list sorted as the CLI sorts it

#### Scenario: A project pointing to a store
- **WHEN** the project's `config.yaml` only points to a store whose config says `schema: store-flow`
- **THEN** the default SHALL name `store-flow`, and SHALL NOT be called unknown on a release before 1.9.0, which lists the project's schemas there rather than the store's

#### Scenario: The Settings default schema
- **WHEN** the Settings default schema is `alpha-flow` and the config's schema is `beta-flow`
- **THEN** `beta-flow (default)` SHALL still be preselected, as upstream's workflows preserve the configured default

#### Scenario: A config the plugin hasn't read
- **WHEN** the root the CLI resolves isn't known yet, or its config can't be read from disk
- **THEN** the default SHALL say that OpenSpec chooses, and still pass no `--schema`

#### Scenario: Without the CLI
- **WHEN** the CLI isn't available, `config.yaml` says `schema: beta-flow`, and a change is created with no schema chosen
- **THEN** the plugin's scaffold SHALL record `schema: beta-flow` in the change's `.openspec.yaml`, not the Settings default schema; a name that can't be written as `schema: <name>` and read back the same, such as a blank or space-padded one, SHALL be refused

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

### Requirement: Change names follow the CLI's rule

A change name the plugin creates SHALL pass `openspec new change`'s name check for the followed release (the detected CLI's, else the target's): before 1.7.0 kebab-case starting with a letter, from 1.7.0 kebab-case of at most 200 characters. New Change, Propose and Fast-Forward SHALL refuse any other name with `validateChangeName`'s message before creating anything, and SHALL NOT rewrite it, with or without the CLI.

#### Scenario: A name with spaces and capitals
- **WHEN** the user types `Add Auth` in New Change
- **THEN** the dialog SHALL show "Change name must be lowercase (use kebab-case)" and SHALL NOT create `add-auth` or any other change

#### Scenario: A leading digit follows the release
- **WHEN** the user types `2fa-login` and the followed release is 1.6.0
- **THEN** the plugin SHALL refuse it with "Change name must start with a letter"; from 1.7.0 it SHALL accept it

#### Scenario: Too long from 1.7.0
- **WHEN** the followed release is 1.7.0 or later and the name has 201 characters
- **THEN** the plugin SHALL refuse it with "Change name is too long (200 characters max)"

#### Scenario: No CLI
- **WHEN** no CLI is detected and the name is refused by the target release's rule
- **THEN** the plugin SHALL NOT write a change folder under any name

#### Scenario: A name derived from the description
- **WHEN** Propose or Fast-Forward derives the name from a description such as `Add - OAuth  login!`
- **THEN** the derived name SHALL have no consecutive, leading or trailing hyphen (`add-oauth-login`), and a derived name the rule still refuses SHALL be shown with the reason, so the user can type one

### Requirement: Ask the Agent says when the router saves a project rule without asking again

When the router saves a lasting project rule to `openspec/config.yaml` without further approval, the Ask the Agent dialog SHALL say so; otherwise it SHALL NOT, since older routers edit the file only after the user approves the wording. The installed router decides, by its project-config reference. With no router found, a detected CLI of 2.4.1 or later, or no CLI detected, decides.

#### Scenario: A 2.4.1 router
- **WHEN** the installed router has its project-config reference and the user opens Ask the Agent
- **THEN** the dialog SHALL say that a lasting project rule is saved to `openspec/config.yaml` without asking again, and that a store asks first unless the rule is for the whole store

#### Scenario: An older router asks first
- **WHEN** the installed router has no project-config reference, whichever CLI is detected
- **THEN** the dialog SHALL NOT mention `openspec/config.yaml`

#### Scenario: No router found
- **WHEN** no router is found and the detected CLI is 2.4.1, or no CLI is detected
- **THEN** the dialog SHALL say it, as a 2.4.1 router would

### Requirement: Getting Started offers Ask the Agent

When the project has no changes yet and Ask the Agent is offered, Getting Started SHALL link to Ask the Agent below Explore, for a user who isn't sure what comes next. When Ask the Agent isn't offered (a CLI older than 2.2.0), the link SHALL NOT be shown.

#### Scenario: No changes on a 2.2 CLI
- **WHEN** the project has no changes and the detected CLI is 2.2.0 or later
- **THEN** Getting Started SHALL show an Ask the Agent link that runs Ask the Agent, whose existing notice covers a missing router

#### Scenario: A CLI without the router
- **WHEN** the project has no changes and the detected CLI is 2.1.1
- **THEN** Getting Started SHALL NOT show the Ask the Agent link

#### Scenario: Detection ends after Getting Started is drawn
- **WHEN** Getting Started showed the link with no CLI detected yet, and detection then finds 2.1.1
- **THEN** Getting Started SHALL redraw without the link

### Requirement: The workflow panel's Verify says it is the plugin's readiness check

The workflow panel's Verify SHALL run on every profile and SHALL say it is the plugin's readiness check (completeness, validation, spec sync). When the menu Verify is disabled by the profile, its description SHALL add that the panel's Verify still runs that check. The report SHALL offer the agent's verify handoff only when the verify skill is installed.

#### Scenario: The panel's Verify on the core profile
- **WHEN** the active profile is core and a change's artifacts are complete
- **THEN** the panel's Verify SHALL be enabled, and its tooltip SHALL call it the plugin's readiness check

#### Scenario: The menu Verify on the core profile
- **WHEN** the menu Verify is disabled because the profile is core
- **THEN** its description SHALL say the workflow panel's Verify still runs the readiness check

### Requirement: The lifecycle notice offers only a workflow that runs lifecycle actions

Before a lifecycle notice offers the agent's workflow, the plugin SHALL read, off the UI thread, the file the handoff would run. A skill that doesn't mention `lifecycle`, as none before OpenSpec 2.3 does, or a command file, which only 1.x writes, predates lifecycle actions: the notice SHALL NOT offer the handoff, and SHALL say the workflow would skip them too and that Update OpenSpec… rewrites the agent's skills. A file it can't read SHALL keep the offer.

#### Scenario: Skills from OpenSpec 2.2
- **WHEN** the project's archive actions would be skipped and the agent's archive skill is the one OpenSpec 2.2 generated
- **THEN** the notice SHALL offer to archive here or cancel, not "Archive with <tool>…", and SHALL say the workflow would skip the actions too and Update OpenSpec… rewrites the agent's skills

#### Scenario: Skills from OpenSpec 2.3 or later
- **WHEN** the agent's skill is one OpenSpec 2.3 or later generated
- **THEN** the notice SHALL offer the handoff as before

#### Scenario: A command file from OpenSpec 1.x
- **WHEN** the handoff would run a tool's command file rather than a skill
- **THEN** the notice SHALL NOT offer the handoff

#### Scenario: A skill file that can't be read
- **WHEN** a tool has the workflow but its file can't be read
- **THEN** the notice SHALL offer the handoff as before

### Requirement: The full apply prompt follows the CLI's apply answer

When Apply delivers the plugin's own full prompt and the detected CLI's `instructions apply` answer can be read, the prompt SHALL include the files that answer lists in `contextFiles`, in its order, its `instruction`, and the files the CLI tracks tasks in, and SHALL name those tracked files where it says to mark tasks. With no CLI, or no readable answer, the prompt SHALL keep the change's design, specs and tasks.

#### Scenario: Files from contextFiles
- **WHEN** the full apply prompt is built and the CLI's answer lists `contextFiles`
- **THEN** the prompt SHALL include each listed file under its artifact id, in the order given, including the proposal, and no other file of the change except the tracked task files

#### Scenario: A release that gives one path per artifact
- **WHEN** a `contextFiles` value is one path, possibly a glob such as `specs/**/*.md` (1.3.0), instead of a list
- **THEN** the prompt SHALL include the files it matches, with `**/` matching zero or more folders

#### Scenario: A listed file can't be read
- **WHEN** a file the answer lists no longer exists or can't be read
- **THEN** the prompt SHALL name it as not included rather than drop it silently

#### Scenario: OpenSpec's apply instruction
- **WHEN** the answer carries `instruction`
- **THEN** the prompt SHALL include it as OpenSpec's apply instruction and say that project context and guidance don't replace it

#### Scenario: A custom schema's tracked file
- **WHEN** the CLI tracks the change's tasks in a file other than `tasks.md`, named by the tasks' `sourcePath` (from 1.14.0) or before that by the schema's `apply.tracks`
- **THEN** the prompt SHALL include that file's tasks once, and its closing step, the save-path hint and the panel's messages SHALL name that file, not `tasks.md`

#### Scenario: Blocked or all done
- **WHEN** the answer's `state` is `blocked` or `all_done`
- **THEN** the closing step SHALL tell the agent to follow OpenSpec's instruction and SHALL NOT tell it to implement or mark tasks

#### Scenario: No task tracking
- **WHEN** the CLI reports no task tracking for the change
- **THEN** the closing step SHALL tell the agent to follow the instruction and SHALL name no file to mark tasks in

#### Scenario: No CLI or no readable answer
- **WHEN** no CLI is detected, or its answer can't be read
- **THEN** the prompt SHALL include the change's design, specs and tasks and name `tasks.md`, as before

#### Scenario: A glob in apply.tracks before 1.13.2
- **WHEN** the detected CLI is older than 1.13.2 and the schema's `apply.tracks` is a glob such as `work/*.md`
- **THEN** the prompt and the panel SHALL treat it as one file of that exact name, as that release does, and SHALL NOT name the files the glob matches; from 1.13.2 they SHALL name every file it matches

### Requirement: A link at the archive target counts as taken

When the plugin checks whether a change's archive folder exists, a symbolic link at that name SHALL count as an existing folder on every release, whether or not it resolves, so the change is never moved or renamed onto it. The refusal SHALL follow the release's order: before any spec is written from 1.8.0 and with no CLI, after the specs are written before 1.8.0.

#### Scenario: A broken link at the target from 1.8.0
- **WHEN** CLI 1.8.0 or later is detected, or no CLI, and the archive folder's name is a symbolic link to nothing
- **THEN** the archive SHALL be refused before any spec is written, as that release's `archive` refuses it ("Archive '<folder>' already exists.")

#### Scenario: A broken link at the target before 1.8.0
- **WHEN** CLI 1.3 or 1.4 is detected, the plugin archives the change itself with spec sync, and the archive folder's name is a symbolic link to nothing
- **THEN** the specs SHALL be written and the archive refused, leaving the change active, as 1.3.0 to 1.7.0 write the specs and then fail to move the change onto the link

#### Scenario: A link that resolves
- **WHEN** the archive folder's name is a symbolic link to an existing folder
- **THEN** the target SHALL count as existing on every release, as every release's `archive` refuses it: after writing the specs before 1.8.0, before any spec write from 1.8.0

#### Scenario: Bulk Archive's early check
- **WHEN** CLI 1.8.0 or later is detected, or no CLI, and a selected change's archive folder name is a symbolic link, resolving or not
- **THEN** Bulk Archive SHALL block that change before any spec is written

### Requirement: Creating a change without the CLI completes the project

When the plugin creates a change itself (no CLI), it SHALL also complete the resolved root as `openspec new change` does from 1.5.0: create `openspec/specs/` and `openspec/changes/archive/`, and write `openspec/config.yaml` as `schema: spec-driven` when neither `config.yaml` nor `config.yml` exists. It SHALL write nothing unless the change is created, and SHALL NOT write a schema chosen for the change into the config.

#### Scenario: A project with no config and no folders
- **WHEN** New Change runs with no CLI in a project whose `openspec/` holds only `changes/`
- **THEN** the change SHALL be created, with `openspec/specs/`, `openspec/changes/archive/`, and `openspec/config.yaml` holding `schema: spec-driven`, as `new change` leaves them from 1.5.0

#### Scenario: A schema chosen for the change
- **WHEN** New Change with no CLI creates a change with a project schema `alt` in a project with no config
- **THEN** the change's `.openspec.yaml` SHALL name `alt` and the written `config.yaml` SHALL hold `schema: spec-driven`, as `new change --schema alt` writes them

#### Scenario: A config.yml already exists
- **WHEN** the project has `openspec/config.yml` and no `config.yaml`
- **THEN** no `config.yaml` SHALL be written, and the folders SHALL still be created

#### Scenario: A project with only a config
- **WHEN** the project's `openspec/` holds only `config.yaml`
- **THEN** `openspec/changes/`, the change, `openspec/specs/` and `openspec/changes/archive/` SHALL be created, and the config SHALL be left as it was

#### Scenario: A followed store
- **WHEN** the project follows a healthy store whose `openspec/` has a config but no `specs/` or `changes/archive/`
- **THEN** the change, `specs/` and `changes/archive/` SHALL be created in the store, and the project's own `openspec/` SHALL be left as it was, as `new change` does from 1.6.0

#### Scenario: A refused name changes nothing
- **WHEN** the change name or the schema is refused, or a change of that name already exists
- **THEN** no folder or config SHALL be created, `openspec/changes/` included

#### Scenario: Before 1.5.0
- **WHEN** the followed release is before 1.5.0
- **THEN** only `openspec/changes/` (when missing) and the change SHALL be created, as 1.3.0 to 1.4.x create them

### Requirement: Creating a change without the CLI marks a schema with no specs

From 1.10.0, a change the plugin creates itself (no CLI) SHALL get `skip_specs: true` after `created:` in its `.openspec.yaml` when its schema has no artifact whose `generates`, as a normalized POSIX path, starts with `specs/`. The schema SHALL be found as `new change` finds it: the project's schemas, then the user's, then the built-in ones, the first with a `schema.yaml` deciding. A schema it can't read there, or whose artifact list or `generates` paths upstream refuses, SHALL get no marker.

#### Scenario: A project schema with no specs artifact
- **WHEN** New Change with no CLI on 1.10.0 or later creates a change whose project schema's artifacts generate nothing under `specs/`
- **THEN** the change's `.openspec.yaml` SHALL hold `schema:`, `created:` and `skip_specs: true`, as `new change` writes it

#### Scenario: A path that normalizes to specs
- **WHEN** an artifact generates `./specs/**/*.md` or `specs\**\*.md`
- **THEN** no `skip_specs` SHALL be written, as the CLI counts both as specs

#### Scenario: Specs below another folder
- **WHEN** the only specs-like artifact generates `notes/specs/**/*.md`
- **THEN** `skip_specs: true` SHALL be written

#### Scenario: The config's schema, or the user's
- **WHEN** no schema is chosen and the config names a schema with no specs artifact, or the schema with no specs artifact is only in the user's global schemas
- **THEN** `skip_specs: true` SHALL be written

#### Scenario: A project schema shadows the user's
- **WHEN** the project's schema of that name has a specs artifact and the user's doesn't
- **THEN** no `skip_specs` SHALL be written, as the project's schema is the one `new change` reads

#### Scenario: The built-in schema
- **WHEN** the change uses `spec-driven`
- **THEN** no `skip_specs` SHALL be written

#### Scenario: Before 1.10.0
- **WHEN** the followed release is before 1.10.0
- **THEN** `.openspec.yaml` SHALL hold only `schema:` and `created:`, as 1.3.0 to 1.9.x write it

### Requirement: Apply reads the tracked path by the release's path rules

When the plugin works out Apply's answer or its tracked files itself, it SHALL read the schema's `apply.tracks` and its other path fields as the detected release does, or the target release with no CLI. Where that release gives no apply answer, the plugin SHALL NOT report the change blocked and SHALL name no tracked file to the agent.

#### Scenario: A path field the CLI refuses, from 1.8.0
- **WHEN** the release is 1.8.0 or later and the schema's `apply.tracks`, or any artifact's `generates` or `template`, is empty or absolute, has a `..` segment or holds a NUL
- **THEN** the plugin SHALL give no apply answer, and the change list SHALL count the change's top-level `tasks.md`

#### Scenario: No CLI and a schema OpenSpec refuses
- **WHEN** no CLI is detected and the target release refuses the change's schema
- **THEN** Apply SHALL show its no-answer notice, which SHALL name the schema among the possible causes, and SHALL deliver nothing

#### Scenario: An absolute apply.tracks before 1.8.0
- **WHEN** the release is older than 1.8.0 and `apply.tracks` is absolute, such as `/todo.md`
- **THEN** the plugin SHALL track that path joined to the change folder, `todo.md` inside the change

#### Scenario: An apply.tracks outside the change before 1.8.0
- **WHEN** the release is older than 1.8.0 and `apply.tracks` has a `..` segment that leaves the change folder
- **THEN** the plugin SHALL track the file that path reaches when it exists, and report the tracked file missing when it doesn't

#### Scenario: An empty apply.tracks before 1.8.0
- **WHEN** the release is older than 1.8.0 and `apply.tracks` is empty
- **THEN** the plugin SHALL read the change as having no task tracking

#### Scenario: A folder at the tracked path before 1.13.2
- **WHEN** the release is older than 1.13.2 and a folder exists at the literal tracked path
- **THEN** the plugin SHALL give no apply answer, as the CLI's run fails, and the full prompt and the panel's handoff message SHALL name no tracked file

#### Scenario: A folder at the tracked path from 1.13.2
- **WHEN** the release is 1.13.2 or later and a folder exists at the literal tracked path
- **THEN** the plugin SHALL report the tracked file missing, as before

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
