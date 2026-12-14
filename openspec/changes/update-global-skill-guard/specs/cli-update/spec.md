## MODIFIED Requirements

### Requirement: Update preview

On CLI 1.15.0+, before any plugin-started `openspec update`, the plugin SHALL run `openspec update --dry-run --json` off the UI thread and SHALL show its plan in a modal preview. The plan SHALL be held only for that preview, never persisted. Both the dry run and the applied run SHALL be started non-interactively (`OPEN_SPEC_INTERACTIVE=0`), so the applied run takes the path the preview showed.

#### Scenario: Plan shown before anything changes
- **WHEN** the dry run returns a plan with changes, notes or failures
- **THEN** the preview SHALL show a summary of the changes by action, the notes, any failures, and the changes grouped by tool with deletes listed first, except that a migration plan groups its shared-skill, replaced-copy and command-file changes across tools

#### Scenario: Legacy tool directory move is flagged
- **WHEN** the plan's notes include `legacy-tool-directories`
- **THEN** the preview SHALL show that note above the changes as a warning, with its message as the CLI printed it

#### Scenario: Notes that reach beyond the project or replace edits
- **WHEN** the plan's notes include `global-skills`, `removed-skills` or `edited-skills`
- **THEN** the preview SHALL show each such note above the changes as a warning, with its message as the CLI printed it

#### Scenario: Entries outside the project
- **WHEN** a change's path starts with `~/` or is absolute
- **THEN** the preview SHALL list it in a separate "Outside this project" group, never mixed into a tool's in-project changes

#### Scenario: Apply runs the update once
- **WHEN** the user applies a preview that isn't the forced one
- **THEN** the plugin SHALL run `openspec update` (without `--dry-run`, `--json` or `--force`) once, and SHALL NOT run another dry run for it

#### Scenario: Cancel changes nothing
- **WHEN** the user cancels the preview
- **THEN** the plugin SHALL run no further CLI command and SHALL change no file

#### Scenario: Deletes make Cancel the default
- **WHEN** the plan contains a `delete` change
- **THEN** Cancel SHALL be the preview's default button

#### Scenario: Failures block Apply
- **WHEN** the plan's `failures` is non-empty
- **THEN** the preview SHALL list each failure with its tool and error, disable Apply, and explain that `openspec update` stops at the first failing tool

#### Scenario: Nothing to update
- **WHEN** the plan's changes, notes and failures are all empty, whatever `globalSkills` describes a switch would change
- **THEN** the plugin SHALL report that the project is already up to date, SHALL NOT show the preview, and SHALL NOT run `openspec update`

#### Scenario: Unknown note codes
- **WHEN** a note's code is none of `legacy-tool-directories`, `legacy-artifacts`, `global-skills`, `removed-skills` or `edited-skills`
- **THEN** the preview SHALL still show the note's message

#### Scenario: Unedited legacy files the update removes unasked
- **WHEN** on CLI 1.17.0 or later the plan deletes unedited legacy files and has no `legacy-artifacts` note
- **THEN** the preview SHALL list those deletes in their tool's group like any other delete, and Cancel SHALL be the default button

#### Scenario: Files left by an earlier release
- **WHEN** a change's tool is `earlier-release`
- **THEN** the preview SHALL label its group as files left by an earlier OpenSpec release instead of showing the raw tool value, and the group SHALL keep its change count

## ADDED Requirements

### Requirement: The update preview shows the machine-wide skill changes

On CLI 2.4.1+, the plugin SHALL read the dry run's `globalSkills` and `asks`, and the preview SHALL list every planned global skill change, so it never shows less than the update will do. A `globalSkills` the reader can't read SHALL fail the plan. Whether Apply writes those files SHALL follow `write`, in words the plan supports.

#### Scenario: Global skills the update refreshes
- **WHEN** the plan has the `global-skills` note and `globalSkills.write` is `definite`
- **THEN** the preview SHALL list each global change with its path and action in a group for this machine's skills, saying Apply updates them, and a `delete` among them SHALL make Cancel the default button

#### Scenario: Global skills a switch would change
- **WHEN** the plan has `globalSkills` but no `global-skills` note
- **THEN** the preview SHALL list the changes in that group as what switching to global skills would change, saying Apply leaves the machine-wide skills unchanged, and Apply SHALL stay enabled whatever their edit states

#### Scenario: Tool selection pending
- **WHEN** such a plan's `globalSkills.toolSelectionPending` is true
- **THEN** the group SHALL say it lists what setting up global skills would change, and that only shared files are shown until tools are chosen

#### Scenario: A terminal run would ask
- **WHEN** `asks` is true and no global change is edited or unverifiable
- **THEN** the preview SHALL say a terminal run would ask before some steps and Apply makes the choices listed, and SHALL offer Update in Terminal beside Apply

#### Scenario: Older releases
- **WHEN** the plan has no `asks` or no `globalSkills`, as before 2.4.0 and 2.4.1
- **THEN** the plugin SHALL read `asks` as false and show no global group

#### Scenario: Malformed global block
- **WHEN** `globalSkills` is present but is not an object with a `changes` array whose entries carry string `path`, `action` and `edit`
- **THEN** the plugin SHALL report that the plan couldn't be read and SHALL NOT offer Apply

### Requirement: An edited or unverifiable global skill gates the update

When a plan with the `global-skills` note has a global change whose `edit` isn't `clean`, the CLI refuses a non-interactive update, so the preview SHALL NOT offer Apply. It SHALL mark each such file and offer Update in Terminal, Discard Edits and Cancel. The plugin SHALL run `openspec update --force` only from the forced preview, after the user confirms discarding the changes.

#### Scenario: Edited global skill
- **WHEN** the plan has the `global-skills` note and a global change's `edit` is `edited`, `unknown` or any value other than `clean`
- **THEN** the preview SHALL mark that file as containing edits or as not verified, explain that the update won't change the machine-wide skills without approval, and offer Update in Terminal, Discard Edits and Cancel instead of Apply

#### Scenario: Edited global skill beside a switch
- **WHEN** the plan has an edited global change but no `global-skills` note
- **THEN** the preview SHALL NOT be guarded, since the update leaves the machine-wide skills alone

#### Scenario: Update in Terminal
- **WHEN** the user chooses Update in Terminal
- **THEN** the plugin SHALL open the project terminal with `openspec update` ready to run, or copy the command and say so when no terminal can open, and SHALL run nothing itself

#### Scenario: Discard Edits shows the forced plan
- **WHEN** the user chooses Discard Edits
- **THEN** the plugin SHALL run `openspec update --dry-run --force --json`, off the UI thread, and SHALL show that plan in full in the preview, with the files whose changes are discarded marked, Apply disabled until the user confirms discarding them, and Cancel the default button

#### Scenario: Applying the forced plan
- **WHEN** the user confirms and applies the forced preview
- **THEN** the plugin SHALL run `openspec update --force` once with prompts off, and SHALL NOT run it from any other path

#### Scenario: The forced dry run fails
- **WHEN** the forced dry run fails or can't be read
- **THEN** the plugin SHALL report its failure and SHALL NOT run `openspec update --force`

#### Scenario: Machine-wide setup hits the guard
- **WHEN** a machine-scope `openspec init` started from Manage AI Tools fails because a global skill is edited
- **THEN** the warning SHALL keep the CLI's message and offer to open the terminal with `openspec init`, and the plugin SHALL NOT pass `--force` to `init`
