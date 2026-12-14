# Proposal

## Why

OpenSpec CLI 2.4.0 and 2.4.1 are out. The plugin's contract tests replay captured CLI output, so they know nothing of 2.4 until its output is captured. Re-capturing the existing fixture families on both releases shows where 2.4 output differs from 2.3 for behaviour the plugin already handles. It also gives each later change for plugin v2.4.0 a recorded, failing case to turn green.

The two releases also add new upstream models, and each one is captured by the change that handles it:
- **presets:** `presets:` in `config.yaml`; `preset:` in `.openspec.yaml`, which 2.3.0 rejects when it has no `schema:`; `new change --preset`; and preset lifecycle actions;
- **dedicated store checkouts:** a `store:` map, a binding under `openspec/.local/`, and `store bind`/`unbind`;
- **the global-skill update guard:** `asks` (2.4.0) and `globalSkills` (2.4.1) in the dry run, and a non-interactive update or init that exits 1 when a global skill is edited, where `--force` now discards those edits (2.4.1);
- **`init --scope project` saving `skillsScope`** in `config.yaml` (2.4.1).

That keeps each new family in the same PR as its replay and its fix.

## What Changes

- **Capture both releases for every existing family.**
  - Add 2.4.0 and 2.4.1 to each capture script's release list, and re-run every per-release script. Output goes to `fixtures/cli/2.4.0/` and `2.4.1/`, `archive-2.4.0/` and `archive-2.4.1/`, and `bulk-archive-template/2.4.0/` and `2.4.1/`.
  - Scripts whose logic assumes 2.3 get the 2.4 handling they need to capture the existing families: the help sweep learns the new `preset` command, and the update-migration checks learn their 2.4 rules.
  - The capture environment stops reading the machine's git configuration.
- **Regenerate the shipped fingerprints.** 2.4.0 rewrote the project-root guard in every workflow skill, and 2.4.1 rewrote the router skill and added a `references/project-config.md`. The released-skill and router-reference fingerprint resources are regenerated from both releases, so unedited 2.4 skills aren't flagged as at risk.
- **CLI flag catalog.** Record `preset` (add, update, extract), `store bind` and `unbind`, and `--preset` on `new change` and on `instructions create`, all since 2.4.0. Record the 2.4.1 meaning of `init`/`update --force`. The help-sweep contract test then matches the captured help.
- **Per-release tables and newest-release pins.**
  - Add each table's 2.4.0 and 2.4.1 rows.
  - In every re-captured family, turn each single-literal pin that means "the newest release" into a bound from the release where the behaviour arrived, so it replays 2.4.x as well.
- **Known gaps.** Where a re-captured case shows the plugin differing from 2.4, the case is recorded in `KnownGaps` with the change that will close it. The gap test fails if a recorded gap starts passing, so each closing change deletes its own entries.
- **Absorbed work.** The update plan for a project that keeps its own skills, re-captured on 2.4.1 beside its 2.3.0 capture.
- **No other behaviour change.** The regenerated fingerprints are the only user-visible effect: a user already on CLI 2.4 stops seeing unedited skills flagged as at risk. The plugin still targets CLI 2.3.0. The target moves to 2.4.1 in the last change of the release.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

None: no requirement changes (`skip_specs`).

## Impact

- **Fixtures, capture scripts and tests:**
  - `scripts/capture-*.py` and `scripts/lib/openspec_capture.py`;
  - `src/test/resources/fixtures/cli/2.4.0/` and `2.4.1/`, the per-version archive and bulk-archive folders, and the fixtures README;
  - `KnownGaps` and its test, and the contract tests whose tables gain rows or whose pins become bounds.
- **Shipped resources:** the regenerated skill and router-reference fingerprints. The only `src/main` code edit is the flag-catalog entries, which record upstream flags the plugin doesn't pass yet. There is no UI change, so the PR merges on green CI.
- **Captures come from unpacked packages in the capture cache**, never from a pinned `npx`.
