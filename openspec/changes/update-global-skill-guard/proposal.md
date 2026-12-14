# Proposal

## Why

OpenSpec CLI 2.4.1 lists the machine-wide skills an update would change in its dry run, under `globalSkills`, and guards them:
- **`globalSkills: {write, changes:[{path, action, edit}], toolSelectionPending?}`** sits beside the project plan:
  - `write: definite` means the update refreshes these files;
  - `write: possible` means it changes them only after a terminal user approves.
- **Each `edit`** is `clean`, `edited` or `unknown` (a file that can't be verified, such as one installed by another release).
- **A non-interactive update exits 1** when any planned global file is edited or unknown, and leaves the global skills unchanged ("Global skills were left unchanged … Use --force to discard them"). A machine-scope `init --tools` hits the same guard.
- **`--force` now discards those edits.**
- **`asks`**, added in 2.4.0, says whether an interactive update would have prompted. The plan lists what the non-interactive run does instead.

The plugin's update preview reads none of this:
- `UpdatePlanParser` drops `globalSkills`, so the preview shows less than the update will do. That breaks the preview's own rule, and the 2.4.1 capture records 7 such plans as known gaps.
- When a global skill is edited, the preview offers Apply, and Apply runs `openspec update` non-interactively, which then fails.
- Machine-scope setup from Manage AI Tools fails the same way, with no way forward offered.

## What Changes

- **Read the new fields.** The plan reader keeps `asks` (absent before 2.4.0, read as false) and `globalSkills`, with every change's path, action and edit state. A `globalSkills` present but malformed fails the plan, like any other part the reader can't read.
- **Show the machine-wide changes.**
  - The preview lists the planned global files in a group of their own, named as this machine's skills, which every project shares. Each row shows its action, and its edit state when that isn't `clean`.
  - Whether Apply writes them follows `write`. With `definite` it does. With `possible` and every file clean, Apply leaves them unchanged and only a terminal run can make them.
  - `toolSelectionPending` says the list covers only the shared folder.
  - A plan whose only content is `globalSkills` is no longer reported as up to date.
- **Gate Apply on an edited or unknown global file in a direct refresh** (the plan with the `global-skills` note; a switch or setup preview lists the global skills only as an alternative, and its update succeeds). Such a plan can't be applied non-interactively, so the preview replaces Apply with three choices:
  - **Update in Terminal** opens the project terminal with `openspec update` ready to run, the CLI's own review;
  - **Discard Edits…** runs the read-only `update --dry-run --force --json` and shows that plan in the same preview. Apply there runs `openspec update --force` only after the user confirms they're discarding their edits to the files named. It is the plugin's first non-dry-run `--force`, and the forced plan is shown in full, legacy cleanup included;
  - **Cancel.**
- **Say when a terminal run would ask.** With `asks` true and nothing guarded, the preview says a terminal run would ask before some steps and that Apply makes the choices listed. It also offers Update in Terminal.
- **Machine-scope setup.** When Manage AI Tools' machine-wide `init` fails on the guard, the warning keeps the CLI's message and offers to open the terminal with `openspec init`, as the CLI advises. The plugin never passes `--force` to `init`.
- **Captures.** A new capture family records, per case, the dry run and then the real non-interactive command in the same project and HOME, and whether the machine's skills changed:
  - an untouched earlier install;
  - a project that keeps its own skills;
  - an edited skill;
  - an unverifiable skill, and a file the user added to a skill folder;
  - the edited skill with `--force`;
  - the edited skill beside a switch preview;
  - machine-scope and project-scope `init`.

  It runs on 2.4.0 and 2.4.1.
- **Gaps closed.** The 7 `update-global-skills` gaps come out of `KnownGaps`, and the replay asserts that every planned global change is shown.
- **Parity.** The `UpdatePlanParser` row in `docs/cli-parity.md` names the 2.4.1 fields.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `cli-update`: the update preview shows the machine-wide skill changes, gates Apply on an edited or unverifiable global skill, and offers the terminal and a consented `--force` path; plans with only global changes aren't "up to date".

## Impact

- **Code:**
  - `util/UpdatePlanParser`;
  - `services/UpdatePreviewModel` and `services/UpdatePreviewService`, including the forced-plan path;
  - `dialogs/UpdatePreviewDialog`;
  - `util/CliCommands`, adding `updateDiscardingEdits` (`update --force`, non-interactive);
  - `dialogs/ManageAiToolsDialog`, for the guard notice.
- **Tests:**
  - `UpdatePlanContractTest`, `UpdatePreviewModelTest`, the preview service and dialog tests, and `KnownGaps`;
  - new fixtures under `fixtures/cli/2.4.0|2.4.1/update-dry-run/` and `update-guard/`.
- **UI:** the preview dialog and a notification change, so the PR waits for the maintainer's uiSmoke run.
- **Docs:** `docs/cli-parity.md`, the fixtures README, and `CHANGELOG.md`.
