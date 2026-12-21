## Why

Apply, Continue and Verify, and Revise, offer every active change the change list shows, a hidden one such as `.draft` included, as `openspec list` keeps it. Their workflows run `openspec status --change` and `openspec instructions --change`. Captured on nine releases from 1.3.0 to 2.4.1, both refuse that name every time: before 1.7.0 by the kebab-case rule ("Change name can only contain lowercase letters, numbers, and hyphens"), from 1.7.0 with "Change name cannot start with a dot". So choosing `.draft` only leads to a CLI error.

## What Changes

- `ChangeService.getWorkflowChanges()`: the active changes without hidden ones. Apply, Continue, Verify and Revise choose from it.
- With only hidden active changes, each action says that the change is hidden, that OpenSpec's `status` and `instructions` commands refuse a name starting with a dot, and to rename the folder.
- Started on a hidden change, from its tree node or the workflow panel's Apply, Verify, Continue and Revise buttons, each gives the same reason and runs nothing. Apply and Verify don't fall back to another change.
- Apply's chooser is the shared change picker, as Continue's and Verify's are.
- Archive, Bulk Archive, Sync Specs and the change list are unchanged: `openspec archive .draft` archives it on every release.
- The `change-discovery` captures gain:
  - `status --change` and `instructions apply --change` for `.draft`, which they refuse, and for the visible changes, which they accept;
  - `archive .draft --yes`, which archives it;
  - a symbolic-linked change folder, which `list` and `validate --all` skip but `status` and `apply` accept by name.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `plugin-core`: change workflows offer only the changes the CLI accepts by name.

## Impact

- `services/ChangeService` (`getWorkflowChanges`, `noWorkflowChange`, `hiddenChangeRefused`), `actions/OpenSpecApplyAction`, `OpenSpecContinueAction`, `OpenSpecVerifyAction`, `ReviseChangeAction`, `ChangePicker` (Apply now uses it), `toolwindow/WorkflowActionPanel` (Apply and Verify buttons).
- `scripts/capture-change-discovery.py`, `ChangeDiscoveryContractTest`, `WorkflowChoosersHiddenChangeTest`, `ReviseChangeActionTest`, `ContinueLaunchedForTest`.
- `docs/cli-parity.md`, fixtures README, CHANGELOG.
