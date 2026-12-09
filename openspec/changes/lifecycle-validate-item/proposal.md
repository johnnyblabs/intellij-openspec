## Why

From CLI 2.3, `openspec validate --all --json` adds an item `{"id": "lifecycle", "type": "config"}` whenever the config it reads for lifecycle actions has a `lifecycle:` key (`config.yaml` or `config.yml`; for a declared store, also the pointer's config). A block the CLI's lifecycle check rejects fails the run even when every spec and change is valid. A YAML syntax error in the block still makes the whole file unparseable, which Validate already reports at the config file. The plugin reads that item like a spec or change item, so the console shows its errors under the plain heading `config/lifecycle`, which isn't a file. Unlike a spec or change, the item has exactly one file: the user is told the config is broken but given no way to open it. Tracked in the linked tracker entry; the plugin release that targets 2.3 should ship with it.

## What Changes

- **A lifecycle config issue opens its config file.** Validate's console lists the `config/lifecycle` item's issues under the config file the CLI read, as a link to that file at the line of its `lifecycle:` key. The plugin takes the root from the same `validate` output (`root.path`, `root.source`) and picks the file as the CLI does: for a declared store (`source: declared`) whose pointer config has a `lifecycle:` key, that pointer config; otherwise the root's `openspec/config.yaml`, else `config.yml`. When the file can't be found, the issues stay plain text under `config/lifecycle`, as today.
- **The issues join the built-in config check's group when it's the same file.** A whole-project run already merges the built-in config check. When the lifecycle issues are at the root's config, both appear under one heading; in the declared-store pointer case they are different files and stay two headings.
- **Counts stay issue-based.** The balloon and the console count errors and warnings, not items, so the config item adds its issues to the counts and nothing else. The plugin doesn't read `summary.byType`, and this change doesn't start to. Tests hold this.
- **The no-CLI validator still doesn't check the block, now by decision.** Upstream's `lifecycle:` reader is strict and owned by the CLI; `instructions` and `lifecycle actions` run it, and `validate` runs it only with `--all`. The precedent is 1.14's CLI-only warnings, which the built-in validator also leaves out. `docs/cli-parity.md` moves the item from Known gaps to Deliberate differences, and records the file choice as a port.
- **Captures for the store cases.** Each records its directory layout, so the file choice can be replayed. `validate --all` on 2.3.0 (2.2.0 as the baseline) for a declared store with a block in the pointer config, in the store's config, in both, and with an empty `lifecycle:` key; a pointer in `config.yml`; a global default store; a planning root beside a pointer; a pointer config that doesn't parse; and one the CLI reads but the plugin's YAML parser refuses. The file choice above is checked against them.

Not in this change: links for spec and change items, which stay plain text; the `Details: openspec lifecycle actions` hint the CLI prints in text mode, which the plugin's console doesn't reproduce; what New Change, Archive and Bulk Archive do when lifecycle actions are configured; whether the plugin shows lifecycle actions at all; and how the plugin's readers of `instructions` output treat `lifecycle` and `lifecycleError`. Each is tracked separately.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `validation`: a new requirement that the `config/lifecycle` item's issues are shown at the config file the CLI read, at its `lifecycle:` line, and that the built-in validator doesn't check the block.

## Impact

- **Code:** a small locator for the config file and its `lifecycle:` line, applied in `actions/OpenSpecValidateAction` where the whole-project result is combined (which now needs the project's base path); `util/ConfigYaml` (the position of the root mapping's `lifecycle` key, found from parse events so a broken alias can't hide it); and a small reader in `util/CliOutputParser` for the output's `root` (`parseJsonOutput` itself is unchanged). The plugin's own `root/RootResolver` isn't used: the CLI's resolution decides. No new CLI command or flag: `validate --all --json` is already run.
- **UI:** the console's Validate report only. Its rows become links; no dialog, tool window or notification changes. The balloon text is unchanged.
- **Tests:** `LifecycleValidateContractTest` stops pinning `config/lifecycle` and asserts the config file and line across the 2.3.0 captures; new store-pointer captures and their contract test; formatter tests for the merged group and counts.
- **Docs:** `docs/cli-parity.md` (Readers of CLI output row; Known gap → Deliberate difference), `CHANGELOG.md`.
- **Compatibility:** CLI releases before 2.3 never emit the item, so nothing changes for them. IntelliJ 2024.2+ is unaffected: no new platform API.
