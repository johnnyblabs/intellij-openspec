## Why

The v2.2.0 parity sweep left two gaps in the CLI parity inventory, tracked as two linked tracker issues.

- **Hidden change folders.** OpenSpec has two rules for a change folder whose name starts with `.`, and the plugin follows neither one throughout:
  - `openspec list` lists hidden *active* changes (`dist/core/list.js` keeps every folder except `archive`, on every release). From 1.14.0, `list --archived` drops hidden *archived* changes (2.3.0 :118).
  - Every other discovery drops hidden folders, active and archived, on every release:
    - `validate --all` and `validate --changes` use `getActiveChangeIds` before 1.6.0, which also skips an active change with no `proposal.md`, and `commands/workflow/shared.js` `getAvailableChanges` from 1.6.0;
    - `show` and completion use `dist/utils/item-discovery.js` `getActiveChangeIds` and `getArchivedChangeIds`.

  The plugin applies one rule to both folders: every folder except `archive`, hidden or not. So with no CLI:
  - the List action shows a hidden archived folder, which `openspec list --archived` drops;
  - the built-in validator validates a hidden active change, which `openspec validate --all` skips, and before 1.6.0 a change with no `proposal.md`, which that release skips too.

  Getting Started also counts any entry under `changes/archive/`, even a `.DS_Store` file, as a sign that the project has been used.
- **`RequirementText` has no parity row.** `util/RequirementText` ports `dist/core/parsers/requirement-text.js` `extractRequirementBody`, which every length rule reads, but no row of `docs/cli-parity.md` names that file or the fence mask it relies on (`parsers/code-fence.js`). Diffing every cached release shows that `extractRequirementBody` and its two patterns are identical from their introduction in 1.6.0 through 2.3.0. The file's other changes are helpers that other rows already port:
  - 1.7.0: the fence mask moves to `code-fence.js`;
  - 1.9.0: an exported constant;
  - 1.13.1: empty scenario bodies;
  - 1.16.0: scenario steps.

  `code-fence.js` changes once, at 1.16.0. That change is the inline-code rule, and its release gating is tracked separately.

## What Changes

- Change discovery splits by use, as upstream does:
  - The change list and the tool window keep hidden active changes, as `openspec list` does.
  - The archived list drops hidden archived folders, as `list --archived` and item discovery do.
  - The built-in validator's every-change run skips hidden active changes, as `validate --all` and `validate --changes` do, and when following a release before 1.6.0 also skips a change with no `proposal.md`. Validating one named change is unchanged: `validate <name> --type change` validates a hidden change on every release.
  - The no-CLI List action's Archive section has no single CLI counterpart before 1.14.0. It follows the archived-change discovery every release shares, and drops hidden folders.
- Getting Started treats a project as used only when the archive holds an archived change, meaning a folder that isn't hidden.
- A capture on 1.3.0, 1.5.0, 1.6.0, 1.7.0, 1.13.2, 1.14.0 and 2.3.0 pins both upstream rules (`list --json`, `list --archived --json`, `validate --all --json`, `validate .draft --type change --json`), and a contract test replays it.
- Outside this change, and tracked separately: the Apply, Continue and Verify choosers offer a hidden change, which `status` and `instructions` reject on every release.
- `docs/cli-parity.md` gets a Ports row for change discovery, and the validator row names `requirement-text.js` and `code-fence.js`, with what each release changed.

## Capabilities

### New Capabilities

### Modified Capabilities
- `plugin-core`: a new requirement that change folders are found as the CLI finds them, with separate rules for the active list, the archived list and the built-in validator's run over every change.

## Impact

- `services/ChangeService` (`getArchivedChanges`, and a discovery used by validation), `validation/BuiltInValidator.validateChanges`, `toolwindow/GettingStartedPanel` (the used-project check), `actions/OpenSpecListAction` (through `getArchivedChanges`).
- A new capture script and fixtures under `src/test/resources/fixtures/cli/<v>/change-discovery/`, plus a contract test.
- `docs/cli-parity.md`, `CHANGELOG.md`.
- Getting Started's state is shown in the tool window, so the PR waits for the maintainer's uiSmoke run.
- No platform API change; 2024.2+ support is unaffected.
