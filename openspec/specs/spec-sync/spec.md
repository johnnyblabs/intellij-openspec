# Spec Sync

## Purpose
Parsing, applying, and previewing delta spec merges into main specs.

## Requirements

### Requirement: Delta spec parsing

The plugin SHALL parse every delta `spec.md` at any depth under a change's `specs/` folder, identified by its capability path (relative to `specs/`, `/`-separated, such as `identity/user-auth`). It SHALL extract the ADDED, MODIFIED, REMOVED and RENAMED sections into structured operations, matching titles case-insensitively, reading repeated sections, and recognizing entries exactly as OpenSpec's archive does.

#### Scenario: Parse ADDED section
- **WHEN** a delta spec contains `## ADDED Requirements` with one or more `### Requirement:` blocks
- **THEN** the service SHALL produce an ADDED operation for each requirement block, capturing the full content from heading through all scenarios

#### Scenario: Parse MODIFIED section
- **WHEN** a delta spec contains `## MODIFIED Requirements` with one or more `### Requirement:` blocks
- **THEN** the service SHALL produce a MODIFIED operation for each requirement block with the updated content

#### Scenario: Parse REMOVED section
- **WHEN** a delta spec contains `## REMOVED Requirements` with one or more `### Requirement:` blocks
- **THEN** the service SHALL produce a REMOVED operation for each requirement, capturing the Reason and Migration fields

#### Scenario: Parse bullet-form REMOVED entries
- **WHEN** a `## REMOVED Requirements` section lists requirements as bullets carrying a requirement header — any one CommonMark bullet marker (`-`, `*`, `+`) followed by `### Requirement: <name>`, optionally wrapped in backticks (e.g. ``* `### Requirement: Works` ``)
- **THEN** the service SHALL produce a REMOVED operation for each such entry, named by the requirement name with the backticks and `### Requirement:` prefix stripped, matching the OpenSpec client, which applies these removals on archive

#### Scenario: Parse RENAMED section
- **WHEN** a delta spec contains `## RENAMED Requirements` with FROM:/TO: entries, each line optionally prefixed by any one CommonMark bullet marker (`-`, `*`, `+`)
- **THEN** the service SHALL produce a RENAMED operation for each FROM line followed by its TO line, with the old and new requirement names

#### Scenario: RENAMED names written in the client's canonical form are normalized
- **WHEN** a RENAMED entry is written in the OpenSpec client's canonical form, carrying the requirement header in the name (e.g. ``- FROM: `### Requirement: Old` `` / ``- TO: `### Requirement: New` ``)
- **THEN** the service SHALL strip the optional backticks and the `### Requirement:` prefix so the operation's old and new names are the bare requirement names (`Old`, `New`), and applying it SHALL rename the matching main-spec requirement rather than reporting it not found
- **AND** a RENAMED line written with bare names (`FROM: Old` / `TO: New`) SHALL NOT be read as a rename, as OpenSpec does not read it; a delta whose only entries are such lines has no operations, so the change is refused

#### Scenario: No delta sections
- **WHEN** a change has no delta spec sections in any spec file
- **THEN** the service SHALL return an empty operation list

#### Scenario: Nested capability delta is read
- **WHEN** a change has a delta spec at `specs/identity/user-auth/spec.md`
- **THEN** the service SHALL produce its operations for capability `identity/user-auth`, exactly as OpenSpec's archive keys it, and the change SHALL count as having delta specs

#### Scenario: Flat and nested deltas in one change
- **WHEN** a change has delta specs at `specs/flat/spec.md`, `specs/identity/sessions/spec.md` and `specs/identity/user-auth/spec.md`
- **THEN** the service SHALL read all three, ordered by capability path (`flat`, `identity/sessions`, `identity/user-auth`) as OpenSpec's archive lists them

#### Scenario: Dot-folders and symlinked folders are not read
- **WHEN** a change's `specs/` folder contains a dot-folder, a symlink to a folder outside the change, or a symlink back to one of its own ancestors
- **THEN** the service SHALL read none of them, as OpenSpec's archive reads none of them, and SHALL finish without following the loop

### Requirement: Spec sync application

The plugin SHALL apply delta operations to `openspec/specs/<capability>/spec.md` following OpenSpec's archive rules: in the order RENAMED, REMOVED, MODIFIED, then ADDED, with requirement names matched exactly after normalization (closing-`#` run stripped, then trimmed, no case folding) and the `### Requirement:` header token matched case-insensitively. A change SHALL be applied all-or-nothing, and each affected main spec SHALL be validated after writing, with its errors reported as warnings.

#### Scenario: Apply ADDED operation
- **WHEN** an ADDED operation targets a capability and no requirement with that name exists
- **THEN** the service SHALL append the requirement block after the existing requirements, creating the main spec with OpenSpec's new-capability skeleton if it does not exist

#### Scenario: Apply MODIFIED operation
- **WHEN** a MODIFIED operation targets a requirement name that exists exactly in the main spec, and the new block keeps every scenario the current block has
- **THEN** the service SHALL replace the entire requirement block (from `### Requirement:` header through all scenarios) with the updated content

#### Scenario: Apply operation to a requirement with non-canonical header casing
- **WHEN** a MODIFIED, REMOVED, or RENAMED operation targets a requirement whose main-spec header is written with non-canonical casing of the header token (e.g. `### requirement: Name`)
- **THEN** the service SHALL locate and operate on that requirement block exactly as if the header used canonical casing, and any header it rewrites SHALL be emitted with canonical `### Requirement:` casing

#### Scenario: Apply MODIFIED with unmatched name is an always-on guard
- **WHEN** a MODIFIED operation targets a requirement name not found exactly in the main spec
- **THEN** the service SHALL refuse the change with OpenSpec's message (`<capability> MODIFIED failed for header "### Requirement: <name>" - not found`) and SHALL write nothing for that change — always, with no dependency on any setting

#### Scenario: Apply REMOVED operation
- **WHEN** a REMOVED operation targets a requirement name that exists exactly in the main spec
- **THEN** the service SHALL remove the entire requirement block from the main spec; when no requirement by that name (or a case or spacing variant of it) exists, it SHALL treat it as already removed and report a warning

#### Scenario: Apply RENAMED operation
- **WHEN** a RENAMED operation has paired FROM and TO names, the FROM requirement exists, and no requirement named TO exists
- **THEN** the service SHALL update the `### Requirement:` header text from the old name to the new name, keeping the block in place

#### Scenario: Apply to new capability
- **WHEN** an ADDED operation targets a capability with no existing main spec file
- **THEN** the service SHALL create `openspec/specs/<capability>/spec.md` as `# <capability> Specification`, a `## Purpose` reading `TBD - created by archiving change <change>. Update Purpose after archive.` (or the delta's own `## Purpose` when it has one), and `## Requirements` followed by the added requirements

#### Scenario: Post-merge validation reports issues
- **WHEN** delta operations are applied and the merged main spec has validation errors
- **THEN** the service SHALL report the validation errors as warnings to the user via notification

#### Scenario: VFS refresh uses invokeLater with latch
- **WHEN** the service writes a spec file and needs a VFS refresh
- **THEN** the refresh SHALL be handed to the EDT with `invokeAndWait` wrapping `WriteAction.run` and the caller's modality, never an `invokeLater` plus a latch, so it neither stalls inside a modal dialog nor deadlocks when called on the EDT

#### Scenario: Apply order matches upstream
- **WHEN** a delta contains a mix of RENAMED, REMOVED, MODIFIED, and ADDED operations targeting the same capability
- **THEN** the service SHALL apply them in the order RENAMED → REMOVED → MODIFIED → ADDED (mirroring `@fission-ai/openspec`'s `specs-apply.js` precedence), so that a RENAMED FROM-name collision with a REMOVED block is resolved by the rename happening first

#### Scenario: Writes off the EDT
- **WHEN** a change is applied
- **THEN** file content SHALL be written with plain filesystem I/O on the calling thread
- **AND** the VFS refresh SHALL be handed to the EDT with `invokeAndWait` inside `WriteAction`, carrying the caller's modality

### Requirement: Sync preview

The plugin SHALL compute a preview of all spec changes before applying them, showing the before and after content for each affected main spec file.

#### Scenario: Compute preview
- **WHEN** the user triggers Sync Specs for a change
- **THEN** the service SHALL return a list of sync results, each containing the capability name, the current main spec content, and the projected content after applying all operations

#### Scenario: Display diff
- **WHEN** sync results are available
- **THEN** the plugin SHALL display each affected spec in an IntelliJ diff viewer with side-by-side before/after panels

#### Scenario: Confirm and write
- **WHEN** the user confirms the sync preview
- **THEN** the plugin SHALL write spec file content via `Files.writeString()` on the background thread, then refresh the virtual file system within `WriteAction` on the EDT

### Requirement: Post-merge spec validation

The plugin SHALL validate each affected main spec file after applying delta spec operations by running `BuiltInValidator.validateSpecFile()` on the merged content. The validation results SHALL distinguish between pre-existing issues in the main spec and issues introduced by the sync by comparing pre-merge and post-merge validation results.

#### Scenario: Clean merge
- **WHEN** delta operations are applied and the merged main spec passes validation
- **THEN** the service SHALL report the sync as successful with no validation warnings

#### Scenario: Merge introduces new issues
- **WHEN** delta operations are applied and the merged main spec has validation errors that did not exist in the pre-merge version
- **THEN** the service SHALL report only the newly introduced errors, not pre-existing ones

#### Scenario: Pre-existing issues unchanged
- **WHEN** the main spec had validation errors before the merge and the merge does not fix or worsen them
- **THEN** the service SHALL NOT report the pre-existing errors as sync-related issues

### Requirement: Fenced content is never parsed as spec structure

When parsing delta specs and main specs, the plugin SHALL ignore everything inside fenced code blocks, as OpenSpec's archive does: a fence opens with three or more backticks or tildes at any indentation, and closes with the same character, at least as long, alone on its line. An unclosed fence SHALL run to the end of the file.

#### Scenario: A fenced example in a delta adds nothing
- **WHEN** a delta requirement contains a fenced example that includes `## ADDED Requirements` and `### Requirement: Example`
- **THEN** the merge SHALL treat the fence as part of the requirement's text and SHALL NOT produce an operation for the fenced lines

#### Scenario: A fenced heading in a main requirement doesn't end the block
- **WHEN** a main-spec requirement contains a fenced example with `## Notes` or `### Requirement:` lines, and a delta modifies another requirement
- **THEN** the merged spec SHALL keep that requirement block and its fence intact

### Requirement: Sync refuses what OpenSpec archive refuses

The plugin SHALL refuse to apply a change that OpenSpec's archive would refuse, writing nothing for it and showing why in OpenSpec's wording. The sync preview SHALL show the refusal and not offer to apply the change, and Bulk Archive SHALL block it.

#### Scenario: Case or spacing near-miss
- **WHEN** an ADDED name, a REMOVED name, or a RENAMED target differs from an existing requirement only in case or spacing
- **THEN** the change SHALL be refused, naming the existing requirement

#### Scenario: A MODIFIED block drops a scenario
- **WHEN** a MODIFIED block omits a scenario the current requirement has
- **THEN** the change SHALL be refused, naming the missing scenario(s)

#### Scenario: Unpaired or conflicting RENAMED
- **WHEN** a RENAMED `FROM:` has no `TO:`, its source requirement is missing, or its target name already exists
- **THEN** the change SHALL be refused

#### Scenario: ADDED name already exists with different content
- **WHEN** an ADDED requirement's name exists exactly and its content differs
- **THEN** the change SHALL be refused; when the content is identical the operation SHALL be a no-op

### Requirement: Nested capabilities sync to the matching main spec path

The plugin SHALL merge a nested capability's delta into the main spec at the same relative path under `openspec/specs/`, following OpenSpec's archive, so syncing then archiving a change yields the same main specs as `openspec archive`.

#### Scenario: Update an existing nested main spec
- **WHEN** a change's `specs/identity/sessions/spec.md` adds a requirement and `openspec/specs/identity/sessions/spec.md` exists
- **THEN** sync SHALL append the requirement to `openspec/specs/identity/sessions/spec.md` and leave every other main spec untouched

#### Scenario: Create a new nested main spec
- **WHEN** a change's `specs/identity/user-auth/spec.md` adds requirements and no main spec exists at that path
- **THEN** sync SHALL create `openspec/specs/identity/user-auth/spec.md`, including missing parent folders, titled `# identity/user-auth Specification`, with OpenSpec's new-capability Purpose and the added requirements, byte-identical to what `openspec archive` writes for the same change

### Requirement: A new main spec follows the release's layout

When sync or the plugin's archive creates a new main spec, it SHALL write the Purpose layout of the release the plugin follows (the detected CLI, or the plugin's target release when none is detected), and read the delta's Purpose as that release reads it. The result SHALL be byte-identical to what that release's `openspec archive` writes for the same change. Existing main specs SHALL NOT change.

#### Scenario: CLI 2.1.1 or later
- **WHEN** the followed release is 2.1.1 or later and a delta creates a new capability
- **THEN** the new spec SHALL hold `## Purpose`, a blank line, then the Purpose body, matching the captured 2.1.1 archive output

#### Scenario: Before CLI 2.1.1
- **WHEN** the followed release is 2.1.0 or earlier and a delta creates a new capability
- **THEN** the Purpose body SHALL follow the `## Purpose` line directly, as before, matching the captured 2.1.0 and 1.14.3 archive output

#### Scenario: A byte-order mark or front matter around the delta's Purpose
- **WHEN** the delta starts with a byte-order mark, or has front matter holding a comment opener or a fence, before its `## Purpose`
- **THEN** the new spec's Purpose SHALL be the one that release's archive writes: from 2.1.1 the delta's own Purpose, and before 2.1.1 whatever the captured output of that release shows

#### Scenario: No CLI detected
- **WHEN** no CLI is detected
- **THEN** the new spec SHALL follow the plugin's target release

### Requirement: Retiring a capability follows the release

When a change sets `retire_capabilities: true` and removes a capability's last requirement, the plugin's merge SHALL retire the capability as the followed release's `openspec archive` does: delete the main spec and the folders it leaves empty, or refuse in that release's words. Below 1.8.0 it SHALL refuse without retiring. It SHALL never write a spec with no requirements.

#### Scenario: A clean retirement
- **WHEN** the marker is set, the change removes the last requirement, and the spec holds nothing but its title, Purpose and that requirement
- **THEN** Sync Specs and the plugin's archive SHALL delete `spec.md` and each parent folder left empty, stopping before `specs/`

#### Scenario: A folder with other files is kept
- **WHEN** a retired capability's folder holds another file
- **THEN** only `spec.md` SHALL be deleted, and the folder and the other file SHALL remain

#### Scenario: Content the merge can't account for
- **WHEN** the marker is set and the spec holds content outside its title, Purpose and requirements, as the followed release's check finds it
- **THEN** the change SHALL be refused with that release's message naming the lines, and nothing SHALL be written

#### Scenario: The check follows the release
- **WHEN** a requirement's statement holds a line starting `<args>`
- **THEN** it SHALL be content the merge can't account for when following a release before 2.1.1, and prose from 2.1.1

#### Scenario: No marker
- **WHEN** a change removes a capability's last requirement without the marker
- **THEN** it SHALL be refused with `Spec must have at least one requirement` and the hint the followed release gives, and nothing SHALL be written

### Requirement: A retirement is shown before and after

The sync preview SHALL show a retirement as the capability's deletion, the archive prompt SHALL name the specs a retirement would delete, and the result SHALL name the retired capabilities with how to restore a committed spec. When the CLI archives, the plugin SHALL read the retired capabilities from the CLI's output.

#### Scenario: Preview
- **WHEN** a sync would retire a capability
- **THEN** its tab SHALL be titled `<id> (retire)`, and a banner SHALL say its `spec.md` will be deleted

#### Scenario: Archive prompt
- **WHEN** archiving would retire a capability
- **THEN** the prompt SHALL name the spec files it deletes

#### Scenario: Result from the CLI
- **WHEN** `openspec archive` prints `Retiring openspec/specs/<id>/spec.md: all requirements removed.`
- **THEN** the archive result SHALL say `<id>` was retired, with the restore command

### Requirement: The retirement marker can be added from a refusal that asks for it

When a sync or archive refusal's fix names `retire_capabilities: true`, any "cannot be honored" reason concerns the marker's own value, and the metadata with the marker added would be honored, the plugin SHALL offer to add it. After the user confirms every spec the marker would make deletable, it SHALL write `retire_capabilities: true` into the change's `.openspec.yaml` as one undoable edit, keeping all other content, then show the Sync preview. It SHALL NOT delete any spec itself.

#### Scenario: The marker is missing
- **WHEN** Sync Specs is refused because a change removes the last requirement of `foo` and has no marker
- **THEN** the refusal panel offers "Add retire_capabilities: true…"
- **AND** after the user confirms that `specs/foo/spec.md` will be deletable, the change's `.openspec.yaml` gains `retire_capabilities: true`, its other lines unchanged
- **AND** the Sync preview opens again, showing `foo (retire)`

#### Scenario: The marker is not a boolean
- **WHEN** the refusal's reason is `retire_capabilities: Invalid input: expected boolean, received number`
- **THEN** the action is offered, and applying it replaces the value with `true`

#### Scenario: Adding the marker would not fix the refusal
- **WHEN** the refusal names content the deletion would take, or its reason is that the file is not valid YAML, a required `schema:` is missing, `created:` is malformed, or the schema is unknown or invalid
- **THEN** no action is offered and the refusal is shown as before

#### Scenario: The plugin's refusal gives no reason, but the marker would still not count
- **WHEN** the plugin refuses without a reason and the metadata, with the marker added, would still not be honored (for example, a project schema override the CLI does not validate)
- **THEN** no action is offered

#### Scenario: The change retires more than one capability
- **WHEN** a change removes the last requirement of both `foo` and `bar`, and the archive's refusal names only `foo`
- **THEN** the confirmation names both `specs/foo/spec.md` and `specs/bar/spec.md`

#### Scenario: The user cancels
- **WHEN** the user declines the confirmation
- **THEN** the change's `.openspec.yaml` is unchanged

#### Scenario: From a failed archive
- **WHEN** an archive fails with a refusal that offers the action and the user applies it from the notification
- **THEN** the marker is written and the Sync preview opens; the archive is not run again

#### Scenario: In Bulk Archive
- **WHEN** a Bulk Archive row is refused for the marker only
- **THEN** its problem text adds a hint to use Sync Specs on that change, and no marker is written from the dialog

### Requirement: Sync merges as the detected CLI's archive does

With a CLI detected, sync and the plugin's archive SHALL take each main spec's new content, and any refusal with its reason, from that CLI's own `openspec archive <change> --yes`, run on a temporary copy of the change, its main specs and the project's OpenSpec config. The user's project SHALL NOT be changed by that run. With no CLI, the merge SHALL follow the target release.

#### Scenario: An older CLI
- **WHEN** CLI 1.8.0 is detected and a delta adds a requirement to an existing spec
- **THEN** sync SHALL write the spec byte for byte as 1.8.0's archive writes it, blank lines included

#### Scenario: A refusal
- **WHEN** the detected CLI's archive refuses a delta, such as 1.16.1 for a requirement under `## Deprecated Requirements`
- **THEN** sync SHALL write nothing and SHALL show that release's own reason

#### Scenario: Before 1.5
- **WHEN** the detected CLI is 1.3 or 1.4, which have no `--json`
- **THEN** a refusal SHALL be read from a run that leaves the change in place, its reason from the output line before "Aborted.", and a result from the specs the run wrote

#### Scenario: Removing a capability's last requirement
- **WHEN** a delta removes the last requirement of a capability
- **THEN** sync SHALL show what that CLI's archive does: the spec deleted when the change marks the retirement (1.8 and later), otherwise the release's refusal

#### Scenario: The CLI refuses the change in validation
- **WHEN** the detected CLI's archive refuses the change itself in validation, before merging
- **THEN** sync SHALL run it again with `--no-validate`, SHALL say the result shown skips the CLI's validation and quote its refusal, and SHALL refuse a capability that run would leave with no requirements

#### Scenario: The project is untouched
- **WHEN** the CLI's merge runs for a preview
- **THEN** no file in the project SHALL change, and the change SHALL NOT be archived

#### Scenario: No CLI
- **WHEN** no CLI is detected
- **THEN** sync SHALL merge as the target release does, with the plugin's own merge

### Requirement: A preset change's metadata follows 2.4

From OpenSpec 2.4.0 a change's metadata may name a linked preset in place of a schema. When the plugin merges such a change itself, it SHALL refuse the whole change, as `openspec archive` does, when the preset isn't linked or can't be read, with the CLI's message and fix. It SHALL honor a `retire_capabilities` marker when the preset is linked and its file is there. Below 2.4.0 it SHALL read the metadata as before.

#### Scenario: A linked preset
- **WHEN** a change's metadata is `preset: team` with `retire_capabilities: true`, the config links `team`, and the followed release is 2.4.0 or later
- **THEN** Sync Specs SHALL retire the capability, as `openspec archive` does

#### Scenario: A preset that isn't linked
- **WHEN** the change names a preset the config doesn't link
- **THEN** every capability of the change SHALL be refused with the CLI's "uses the preset '<name>', which isn't linked" message and its fix, whether or not it retires anything

#### Scenario: A preset that can't be read
- **WHEN** the change's `preset` is empty or not a string
- **THEN** every capability SHALL be refused with "Can't tell which preset the change '<name>' uses." and its fix

#### Scenario: Neither schema nor preset
- **WHEN** the metadata has a marker and neither key, on 2.4.0 or later
- **THEN** the marker's reason SHALL be `schema: schema or preset is required`, after any field's own issue, and before 2.4.0 the earlier release's wording

#### Scenario: The preset wins
- **WHEN** the metadata names a linked preset and an unknown schema
- **THEN** the marker SHALL be honored, as the CLI checks only the preset

#### Scenario: Preset files the plugin can't check
- **WHEN** the change's preset is linked from a repository, or its collection folder or preset file is missing
- **THEN** the marker SHALL NOT be honored, and no reason is given, as for a schema the plugin can't check

#### Scenario: A preset linked from a project opened through a symbolic link
- **WHEN** the project is opened through a symbolic link and the change's preset comes from a relative `path:` link that climbs out of it
- **THEN** the plugin SHALL look for the preset where the CLI does, from the real path of the OpenSpec root, then `openspec/`

### Requirement: The CLI's merge copy keeps a project's preset links

From release 2.4.0, the temporary copy the CLI's merge runs on SHALL give each relative `path:` preset link in the copied config the absolute folder the CLI resolves from the project's own config folder. Nothing else in the config SHALL change, and below 2.4.0 the config SHALL be copied byte for byte.

#### Scenario: A relative link
- **WHEN** a 2.4 CLI is detected and the project's config links a collection as `path: ../../team-presets`, which exists
- **THEN** Sync Specs SHALL show the merge the CLI's archive makes in the project, not a `preset_collection_missing` refusal

#### Scenario: A change with no preset
- **WHEN** that project has a change that names only a schema
- **THEN** its merge SHALL be shown, as the CLI loads every link before any change

#### Scenario: A link to a folder that isn't there
- **WHEN** the config links an absolute path that doesn't exist
- **THEN** Sync Specs SHALL show the CLI's own `preset_collection_missing` refusal, naming that folder

#### Scenario: Before 2.4
- **WHEN** the detected CLI is below 2.4.0
- **THEN** the copied config SHALL be the project's, byte for byte

#### Scenario: A project opened through a symbolic link
- **WHEN** the project is reached through a symbolic link at another depth and its config links `../../team-presets`
- **THEN** the copy's link SHALL name the folder resolved from the project's real path, as the CLI resolves it
