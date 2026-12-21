## MODIFIED Requirements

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
- **THEN** the warning SHALL keep the CLI's message and offer to open the terminal with `openspec init --scope global`, with no `--tools`, and the plugin SHALL NOT pass `--force` to `init`

#### Scenario: The terminal init aims at the same skills
- **WHEN** the project has a detected tool with no machine-wide skills, such as Eve, and the user opens the terminal from that warning
- **THEN** the terminal's `init` SHALL aim at the machine-wide skills, as the failed run did, so the CLI asks about the edited ones, and SHALL NOT let the detected tools move the setup into the project
