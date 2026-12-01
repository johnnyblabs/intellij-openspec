# Proposal

## Why

A change whose `.openspec.yaml` is malformed raises a warning notification each time the plugin reads the change list. It reads the list often: on every tool window refresh, and on every update of the Bulk Archive action, which runs whenever a menu, toolbar or Find Action is shown. The same balloon then reappears over and over for one broken file. Bulk Archive's enablement also parses every change's metadata on each update, when all it needs to know is whether any active change exists.

## What Changes

- **One warning per broken file.** The parse-error warning is shown once for a given change and file content. It is shown again only after the file changes and is still malformed, or after it was fixed and then broken again.
- **A cheap enablement check.** Bulk Archive's enablement asks whether any active change exists without reading any change's metadata.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `plugin-core`: "Configuration parsing" shows the malformed-metadata warning once per file content, not on every read.

## Impact

- `services/ChangeService`: remembers which malformed file contents it has warned about; a new `hasActiveChanges()`.
- `actions/OpenSpecBulkArchiveAction.update`: uses `hasActiveChanges()`.
- Tests: `ChangeServiceMetadataToleranceTest` (repeat reads, changed content, fixed then broken), the action's enablement test.
- No UI layout change; the balloon's text is unchanged. CHANGELOG under Fixed.
