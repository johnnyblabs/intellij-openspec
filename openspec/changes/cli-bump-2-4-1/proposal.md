## Why

OpenSpec CLI 2.4.1 is the newest release, and the plugin targets 2.3.0. The changes of this release cycle already capture 2.4.0 and 2.4.1 and follow what they add: linked presets, a store's dedicated checkout, the update guard for edited machine-wide skills, `skillsScope: project` in the project config, and the update's machine-wide plan. The target, the version guards, this repository's own CLI and the public surfaces still say 2.3. Moving the target to 2.4.1 makes this release plugin v2.4.0, which supports CLI 1.3.0 through 2.4.x.

## What Changes

- **The plugin targets CLI 2.4.1** and still supports every release from 1.3.0. With no CLI installed, the plugin follows 2.4.1: the built-in validator, the config reader and the rules that earlier changes gated on the target release.
- **2.4.1 is a guarded release.** The version guards include it with an ordering pair against 2.3.10 and 2.10.0, and every contract test that replays captured releases with a per-release count or set includes it.
- **Updating a 2.3.0 project with 2.4.1 is captured.** New update cases from 2.3.0, unedited and edited, prove that the update preview stays quiet about files 2.3.0 wrote and names the ones the user edited.
- **The released-file list follows 2.4.1**, whose set equals 2.3.0's.
- **This repository follows its own CLI.** The installed CLI moves to 2.4.1, and `openspec update` refreshes the managed skills.
- **Public surfaces say "OpenSpec CLI 1.3.0 through 2.4.x, targeting 2.4.1".** The CHANGELOG says the plugin supports 2.4.
- **The 2.x layout UI smoke journey runs on CLI 2.4.1**, the target from the capture cache.
- **The parity inventory follows the release.** The full parity sweep sets every row's *Swept* release to 2.4.1 and closes rows the cycle fixed. The workflow ↔ UI parity audit covers 2.4.1's templates.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `plugin-core`: tool detection and CLI argument fitting extend their release range to 2.4.1; with no CLI, the config reader follows 2.4.1.
- `cli-update`: the update preview recognizes the shared skill texts 2.4.0 and 2.4.1 write.
- `ui-smoke-journeys`: the 2.x layout journey runs on CLI 2.4.1.

## Impact

- **Build:** `gradle.properties` `openspecTargetVersion=2.4.1`; the installed CLI must match.
- **Fixtures and scripts:** update-migration cases from 2.3.0 in `capture-update-migration-fixtures.py`; `released-skill-fingerprints.txt` names 2.4.1 as its source.
- **Tests:** the version guards, `TargetVersionSingleSourceTest`, and the replay guards with per-release counts or sets; behaviour gated on the target release with no CLI.
- **Repository surfaces:** the managed skills under `.agents/skills/`.
- **Docs:** README, `openspec-support.md`, `docs/cli-versions/2.x.md`, feature reference, Marketplace page, comparison matrix, `docs/cli-parity.md`, CHANGELOG.
- **Platform:** no new platform APIs.
