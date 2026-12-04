# Proposal

## Why

OpenSpec CLI 2.3.0 is the newest release. The plugin targets 2.2.0. Running the real 2.3.0 shows it matches 2.2.0 in validation verdicts, the workflow set and invocations, and tool detection. Its additions are lifecycle actions, a new read-only `lifecycle actions` command, and `instructions create`. Its skill templates gain lifecycle checkpoints, the router skill drops one of its reference files, and it parses `openspec/config.yaml` without its `lifecycle:` block, so a YAML error inside the block no longer makes the file unparseable. Moving the target to 2.3.0 makes the release plugin v2.3.0, which supports CLI 1.3.0 through 2.3.x. Tracked in the linked tracker entry.

## What Changes

- **The plugin targets CLI 2.3.0** and still supports every release from 1.3.0. With no CLI installed, the built-in validator follows 2.3.0's rules for specs and changes, which equal 2.2.0's; it doesn't check the `lifecycle:` block, and its config parse catches up with 2.3.0's in a change of its own.
- **2.3.0 is captured** like every supported release, and the version guards and the contract tests that replay each captured release include it. New captures record how 2.3.0 reads and reports a `lifecycle:` block in `openspec/config.yaml`, for later changes to build on.
- **The update preview covers the router's dropped reference.** Updating a 2.2.0 project with 2.3.0 deletes `references/without-skills.md`. The preview SHALL name that file as at risk when the user edited it, and SHALL stay quiet when it is the file 2.2.0 wrote.
- **This repository follows its own CLI.** `openspec update` with 2.3.0 refreshes the managed skills, which gain lifecycle checkpoints, and removes the router reference 2.3.0 drops.
- **The parity inventory follows the release.** Its rows for update migration, store roots and the update preview's deliberate differences cover 2.3.0. The config parsing that 2.3.0 relaxed is recorded as a known gap until its own change, which must land before this release ships, brings the built-in validator and the store-pointer read in line.
- **Public surfaces say "OpenSpec CLI 1.3.0 through 2.3.x".**
- **The 2.x layout UI smoke journey runs on CLI 2.3.0.**

Not in this change, each tracked separately: how Validate shows the new `config` item for the `lifecycle:` block; how the plugin's own readers of `instructions` output treat `lifecycle` and `lifecycleError`; what the plugin's direct CLI actions (New Change, Archive, Bulk Archive) do when lifecycle actions are configured; whether the plugin shows lifecycle actions at all; and the archive wording. Commands the plugin doesn't run, such as `lifecycle actions` and `instructions create`, enter the CLI command catalog only when a change starts running them.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `plugin-core`: tool detection and CLI argument fitting extend their release range to 2.3.0.
- `cli-update`: the update preview covers the router reference 2.3.0 deletes, and recognizes the shared skill texts 2.3.0 writes.
- `ui-smoke-journeys`: the 2.x layout journey runs on CLI 2.3.0.

## Impact

- **Build:** `gradle.properties` `openspecTargetVersion=2.3.0`; the installed CLI must match.
- **Fixtures and scripts:** a full `fixtures/cli/2.3.0/` set with `lifecycle/`, `archive-2.3.0/`, `bulk-archive-template/2.3.0/`; a new `scripts/capture-lifecycle.py`; nine capture scripts gain 2.3.0; two new update-migration cases.
- **Resources:** `released-2x-skill-fingerprints.txt` gains 2.3.0's skill texts, and `router-reference-fingerprints.txt` gains its reworded reference. The other captured resources change only in their header.
- **Tests:** version guards (`ValidatorVerdictVersionStabilityTest`, `CliVersionAtLeastTest`), `TargetVersionSingleSourceTest`, and the contract tests that iterate captured releases with per-release counts or sets; the uiSmoke journey.
- **Repository surfaces:** the managed skills under `.agents/skills/`.
- **Docs:** `docs/cli-parity.md`, README, `openspec-support.md`, the `cli-versions` notes, feature reference, Marketplace page, comparison matrix, CHANGELOG.
- **Platform:** no new platform APIs; IntelliJ 2024.2+ support is unaffected.
