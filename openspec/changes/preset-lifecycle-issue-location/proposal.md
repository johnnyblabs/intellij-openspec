## Why

From CLI 2.4.0, the `lifecycle` config item of `validate --all` also carries each linked preset's lifecycle problems, prefixed `Preset '<name>' (<file>): …`. Validate shows every issue of that item at the project's own `openspec/config.yaml`, on its `lifecycle:` line. A problem in a preset's file is therefore marked in a file that doesn't contain it, and the link opens the wrong file.

## What Changes

- An issue the CLI attributes to a linked preset's file (the `Preset '<name>' (<file>):` prefix, 2.4.0+ `core/lifecycle.js` `checkLifecycleConfigs`) is listed under that preset file, linked to its top-level `lifecycle` key's line. The message is kept as the CLI gives it.
- A downloaded (repo-linked) collection's preset is named by its path in the repo (`presets/team.yaml in <repo>`, upstream `shownPath`), deliberately so the downloaded copy isn't edited. Such an issue, like one whose file can't be found on disk or isn't an absolute path, is listed as plain text under `config/lifecycle`, never at the project's config.
- An action defined in both a preset and the project (`The action '<id>' is in both <preset file> and <project config>.`) stays at the project's config: the clash is in the project's file too, and the CLI reports the combined config against that file.
- Other issues of the item are placed as before.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `validation`: lifecycle config issues from a linked preset open the preset's file.

## Impact

- `root/LifecycleConfigLocator`, its contract test (replays the `lifecycle-presets/` captures on 2.3.0–2.4.1, with 2.3.0 as the baseline) and unit test.
- `docs/cli-parity.md` (the locator's row), CHANGELOG.
- `scripts/capture-lifecycle.py`: three new preset cases on 2.3.0, 2.4.0 and 2.4.1: the project's and a preset's block both invalid, and a downloaded preset (seeded offline where the CLI keeps downloads) with an invalid block and with a shared action id.
