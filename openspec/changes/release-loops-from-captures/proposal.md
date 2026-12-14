# Proposal

## Why

About 45 contract tests loop over a hand-written list of CLI releases, such as `List.of("2.1.0", "2.1.1", "2.2.0", "2.3.0")`. A newly captured release joins none of those loops until someone edits each list. The next CLI bump captures two releases at once, so a forgotten list would leave the tests green without ever replaying the new captures: a vacuous pass on exactly the output most likely to have changed.

`UpdateMigrationTest.RELEASES_2X` already shows the fix. It reads its releases from the captures (`FixtureVersions.versionsWith`) and fails when a captured release has no row in its per-release table.

A related gap: `MachineHomesContractTest` compares the skills package's `remove.mjs` chunk only within one package version. When upstream bumps the bundled `skills` package, the agent table could change without any test noticing until the case verdicts happen to differ.

## What Changes

- **Release loops read the captures.** Each test that replays a fixture family once per release gets its releases from `FixtureVersions.versionsWith(area, required)`. The hand-written list stays only as the `required` floor, so deleting a capture still fails.
- **Behaviour bands use bounds, not lists.** Where a test splits releases by behaviour (for example "from 2.1.0" vs "before 2.1.0"), the split becomes `FixtureVersions.atLeast(...)` or a new `FixtureVersions.below(...)` over the captured releases, so a new release lands in the band its version puts it in.
- **Per-release tables get an exact guard.** Where a test holds expected data per release (a map keyed by version, such as `MachineHomesContractTest.SKILLS_PACKAGE` or the per-release case sets), it asserts that the table's keys equal the captured releases. A new capture then fails loudly with "add a row" instead of being skipped.
- **Deliberate subsets stay, with a reason.** A loop that must name specific releases, such as a behaviour pinned to the releases before or after a known upstream fix, keeps its list with a one-line comment saying why. Version samples that test flag gating rather than replay captures (for example `CliCommandsTest`'s older/newer samples) are not capture loops and stay unchanged.
- **A guard against new literal loops.** A hygiene test fails on a new literal release list used as a loop source outside an allow-list. It works like `CliFlagLiteralHygieneTest`.
- **Agent-table fingerprint.** The plugin ships one machine-folders list and one tool-markers list, each written from one release. Both stay right for every supported CLI only while the bundled `skills` package's agent table stays the same. The captures show it holds from skills 1.8.1 through 1.9.0, and reading the 1.9.1 bundle (CLI 2.4.1) shows the same `agents` literal. To make it a checked fact:
  - **`agentTable`.** `scripts/capture-machine-homes.py` records each agent's `{id, projectSkillsDir, globalSkillsDir, universal}`, sorted by id, as readable JSON with the home sanitized. It reads these from `getSupportedAgents()`. Display names are left out, so a cosmetic rename doesn't fail.
  - **`agentRulesSha256`.** The script also records a sha256 of the source span that holds the env-override rules, the `agents` literal and the detection probes. These are functions, which JSON can't express.
  - **`MachineHomesContractTest`** asserts that every captured release equals the release the shipped lists were written from. A failure names the agent that changed.
  - **What stays:** the `remove.mjs` whole-file comparison within one package version. It's expected to differ on later packages for reasons that don't affect the plugin.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

None: no requirement changes (`skip_specs`).

## Impact

- **Tests and fixtures only:** `src/test/java/**` contract tests, `FixtureVersions`, a new hygiene test, `scripts/capture-machine-homes.py` and its `machine-homes/package.json` captures on 2.1.0–2.3.0, and the fixtures README.
- **No plugin code changes.** No UI change, so the PR merges on green CI.
- **Next step:** the 2.4.0/2.4.1 capture change depends on this one. Once these loops read the captures, the new captures run through every replaying test on their first build.
