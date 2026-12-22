## Why

`openspec new change <name>` refuses a name that isn't kebab-case, with a reason (`validateChangeName`). Captured on nine releases from 1.3.0 to 2.4.1:

- before 1.7.0 the name must start with a letter;
- from 1.7.0 a leading digit is allowed, and more than 200 characters is refused.

Without a CLI, the plugin's New Change instead rewrites the name. `Add Auth` becomes `add-auth`, which the CLI refuses, and the dialog never shows the new name. Its callers then select the typed name, which was never created.

The New Change dialog checks only that the name isn't blank. Propose and Fast-Forward derive a name from the description that can hold `--` or a leading or trailing hyphen, which the CLI also refuses.

## What Changes

- `ChangeNames.problem(name, release)` ports `validateChangeName` for the followed release, with its messages in its order: JavaScript's whitespace class, and the length in UTF-16 units.
- The New Change dialog, Propose's dialog (a typed or derived name, with Direct API) and the Fast-Forward form show the reason and create nothing.
- The no-CLI scaffold refuses a name the rule refuses, instead of rewriting it.
- The derived name collapses repeated hyphens and drops leading and trailing ones.
- A new capture: `new change <name>` for 30 names on nine releases (`new-change-names/cases.json`). It also records that the CLI's argument parser takes a name starting with `-` as an unknown option, before the name check.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `workflow`: change names follow the CLI's rule.

## Impact

- New `util/ChangeNames`; `scaffolding/ScaffoldingService.createEmptyChange`; `dialogs/NewChangeDialog`, `dialogs/ProposeChangeDialog`; `toolwindow/WorkflowActionPanel` (`deriveKebabName`, `proposeAndGenerate`).
- `scripts/capture-new-change-names.py` and its fixtures; a contract test; dialog and scaffold tests.
- `docs/cli-parity.md` (a Ports row for the no-CLI New Change, replacing its Known-gaps entry); fixtures README; CHANGELOG.
