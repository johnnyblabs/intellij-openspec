# Proposal

## Why

Bulk Archive differs from OpenSpec's `bulk-archive` workflow in two ways.
- **Order.** When two selected changes modify the same spec, the workflow applies them in chronological order: the older change first, so the newer one's version wins. The dialog archives in the list's order instead, which is the changes' folder order, so the change that sorts last wins whatever its age.
- **One change.** The workflow accepts a single change ("1+ works, 2+ is the typical use case"). The plugin enables Bulk Archive only with two or more active changes.

Both rules are in the workflow's template on every release that has it, 1.3.0 through 2.2.0.

## What Changes

- **Archive order.** Bulk Archive archives the selected changes oldest first, by each change's `created` date in `.openspec.yaml`. Changes with the same date, or no valid date, go in name order, the undated ones last. For changes that share a spec, the newer change's version is then the one left in the main spec, as in the workflow.
- **The order on screen.** The conflict warning names the order before the run, on a line of its own, as the workflow's status table states the resolution: for example, "Will apply add-rest-api, then add-graphql (oldest first)." It is a forecast made before the run's checks; a change the run finds blocked is left out, as before.
- **One change.** Bulk Archive is enabled with one or more active changes.
- **A recorded difference.** The workflow asks the agent to check the code for each conflicting change and skip the spec sync of one that isn't implemented. The plugin can't judge that, so it applies every selected change and leaves deselecting to the user. This goes in `docs/cli-parity.md` as a deliberate difference, with the plugin's own rules the workflow leaves to the agent: dating by `created`, and name order for ties and missing dates.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `bulk-archive`: "Bulk archive runs sequentially with spec sync and always completes" archives oldest first rather than in the listed order. "Conflict detection" shows the order the conflicting changes will be applied in.
- `workflow`: "Archive action" offers Bulk Archive with one or more active changes.

## Impact

- `actions/OpenSpecBulkArchiveAction.update` and `dialogs/BulkArchiveDialog`: the archive order and the conflict line.
- Tests: the order in `archiveAll`, the conflict line, and the action's enablement.
- The dialog's conflict line changes, so the PR waits for uiSmoke.
- Docs: `docs/cli-parity.md`, `docs/feature-reference.md`, CHANGELOG.
