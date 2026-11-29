# Design

## Context

See proposal.md (Why). The 1.15.0 profile captures (`1.15.0/config-list/`) hold, per case, `openspec config list --json`, its human form, and `<case>.installed.txt`: the workflow ids `openspec init --tools claude .` installed, read from `.claude/commands/opsx/`. `WorkflowProfileServiceTest` replays them only at 1.15.0. `workflows.json` (from `capture-workflow-ids.py`, which loads the package's `profiles.js` with node) exists from 1.15.0, and `CoreWorkflowsContractTest` checks the plugin's core set against it for each captured release.

## Goals / Non-Goals

**Goals:**
- One script that captures any profile case on any release, so the 1.15.0 captures and the new ones are reproducible.
- Each boundary captured on both sides, through the CLI's own `init` (behavior), not only its exports (source).

**Non-Goals:**
- 2.x installation: from 2.0 the CLI installs skills only, and the 2.2 router is installed with any non-empty profile. Those are covered by the workflow-invocation and router captures. This change stays on the 1.x boundaries the issue names.
- Other profile behavior. A capture that disagrees with the port reopens this design first.

## Decisions

1. **The oracle is what `init` installed.** On 1.x, `init --tools claude` with delivery `both` (the default on every planned release) writes `.claude/commands/opsx/<id>.md` per workflow, so the file names are the workflow ids. That is the same oracle as the 1.15.0 captures. `config list --json` is recorded too, but only as the input: it reports the stored list, not the effective one. So that a case can't pass on a broken run, the script fails when:
   - `init` exits non-zero;
   - `.claude/commands/opsx/` is missing, or holds anything but `<id>.md`;
   - the count of `.claude/skills/openspec-*` folders differs from the command count;
   - `config list --json` doesn't report the profile and list the case set up.

   It also records `--version` per case. The test asserts the version, the case's inputs (profile and stored list) as preconditions, and that each boundary's two sides differ. For core cases, the human `config list` line `workflows: … (from core profile)` prints `CORE_WORKFLOWS` in order, so it is an ordered oracle too.
2. **A hand-placed global config sets up each case.** `config profile` is interactive, so the script writes `$XDG_CONFIG_HOME/openspec/config.json`, as the 1.15.0 captures did. It runs each case in a fresh isolated `HOME` and `XDG_*`, with `CI=1` and stdin closed, through `scripts/lib/openspec_capture.py`.
3. **Releases and cases.** Each run inits into an empty folder: a folder with `openspec/` already in it makes `init` migrate the global config.
   - `fresh` (the core set) on 1.3.1, 1.4.0, 1.4.1, 1.5.0, 1.6.0 and 1.15.0. 1.4.0 and 1.4.1 both, so the boundary can't move to 1.4.1 unseen.
   - `custom-archive-no-sync` (`[propose, apply, archive]`) on 1.9.0, 1.10.0 and 1.15.0.
   - `custom-bulk-archive-no-sync` (`[propose, apply, bulk-archive]`) on 1.10.0 and 1.15.0.
   - `custom-update-archive` (`[propose, update, archive]`) on 1.5.0, where `update` has no template, and on 1.6.0, where it has one (only the 1.5.0 run names an id the release lacks).
   - `stale-core` on 1.3.1 and 1.15.0, and `unknown-profile` (`{"profile":"team"}`) on 1.15.0. The script refuses 2.x, whose install layout differs (non-goal above).
4. **Workflow ids, and a per-release list in the plugin.** `capture-workflow-ids.py` gains `CAPTURE_VERSION`, using the shared package cache, and runs on 1.3.1, 1.4.0, 1.4.1, 1.5.0 and 1.6.0. `WorkflowProfileService` gains `allWorkflows(version)`, upstream's `ALL_WORKFLOWS`: eleven ids before 1.6.0, twelve (with `update`) from it, and the newest with no version. `resolve` keeps only the stored ids in it, the template filter `init` applies. `CoreWorkflowsContractTest` checks both `core` and `all` per captured release, and its floor gains the new releases. `WorkflowParityContractTest` reads `all` per release too, so its check that no action is gated on a workflow upstream lacks expects `update`'s action only from 1.6.0; its floor gains the new releases.
5. **One contract test for the profile.** `ProfileWorkflowsContractTest` (`@CliFixtureSuite`) walks every `<version>/config-list/<case>` capture. It replays each through the service path: `config list --json` fed to `WorkflowProfileService` with the captured CLI version detected. That way it covers the parsing of the config as well as `resolve`. It expects `<case>.installed.txt`, and for core cases the order the human output prints. It guards the exact case-and-release set, so a missing capture fails instead of shrinking the matrix.
6. **An unknown version follows the newest rules.** `resolve` applies the 1.10 `sync` rule and the newest `allWorkflows` when the version can't be read, matching `coreWorkflows(null)`.

## Risks / Trade-offs

- **[`installed.txt` order]**: the files are sorted by name, so they can't show where `sync` was inserted. Mitigation: the insertion point stays pinned by the existing unit test and by `profiles.js`. The capture proves the set, and the order assertion stays in `WorkflowProfileServiceTest`.
- **[1.3.1 stands in for 1.3.0]**: `profiles.js` is byte-identical between them, and the README records the pair, as the archive captures do.
