# Tasks

## 1. Captures

- [x] 1.1 `scripts/capture-profile-workflows.py`:
  - per case, an empty project folder and a fresh isolated `HOME` and `XDG_*`, with `CI=1` and stdin closed, through `scripts/lib/openspec_capture.py` (`CAPTURE_VERSION`), never npx;
  - the hand-placed `$XDG_CONFIG_HOME/openspec/config.json`;
  - writes `config list --json`, `config list`, `--version`, and the workflow ids `init --tools claude .` installed under `.claude/commands/opsx/`, to `<version>/config-list/<case>.{json,txt,version,installed.txt}`;
  - fails on a non-zero `init`, a missing or odd `opsx/` folder, a skills count that differs from the commands count, or a `config list --json` that doesn't report the case's profile and list;
  - refuses 2.x releases;
  - sanitizes machine paths.
- [x] 1.2 Capture:
  - `fresh` on 1.3.1, 1.4.0, 1.4.1, 1.5.0, 1.6.0 and 1.15.0;
  - `custom-archive-no-sync` on 1.9.0, 1.10.0 and 1.15.0;
  - `custom-bulk-archive-no-sync` on 1.10.0 and 1.15.0;
  - `custom-update-archive` on 1.5.0 and 1.6.0;
  - `stale-core` on 1.3.1 and 1.15.0, and `unknown-profile` on 1.15.0.

  Check that the 1.15.0 re-capture matches the hand-made files.
- [x] 1.3 `scripts/capture-workflow-ids.py` with `CAPTURE_VERSION` through the shared cache; capture `workflows.json` on 1.3.1, 1.4.0, 1.4.1, 1.5.0 and 1.6.0.
- [x] 1.4 Read every capture's outcome against the proposal's boundaries, including `update` on 1.5.0 not being installed. A mismatch reopens the design before code.

## 2. Code

- [x] 2.1 `WorkflowProfileService`:
  - `allWorkflows(version)`, with the `dist/` evidence beside the 1.6.0 boundary;
  - `resolve` keeps only the stored ids the release has;
  - an unknown version applies the `sync` rule.

- [x] 2.2 After review: `releaseLacksWorkflow` hides a gated action whose workflow the release lacks (Revise before 1.6.0); `beyondCore` leaves out `NO_MENU_ACTION` (`onboard`, `sync`), held equal to the parity test's NOT_SURFACED; an available CLI with no version gets its own key, so a change from no CLI re-resolves.

## 3. Tests

- [x] 3.1 `CoreWorkflowsContractTest`: `core` and `all` per captured release, against `coreWorkflows` and `allWorkflows`; the floor gains 1.3.1, 1.4.0, 1.4.1, 1.5.0 and 1.6.0.
- [x] 3.2 `WorkflowParityContractTest`: reads `all` per release, so an action gated on `update` is expected only from 1.6.0; the floor gains the new releases.
- [x] 3.3 `ProfileWorkflowsContractTest` (`@CliFixtureSuite`):
  - every `config-list` case replayed through the service path with the captured version;
  - the captured version and the case's inputs asserted;
  - each boundary's two sides differ;
  - the core order from the human output;
  - the exact case-and-release guard.

  Move `WorkflowProfileServiceTest`'s 1.15.0 replays into it, and keep its version-boundary and insertion-order tests, adding the unknown-version case.
- [x] 3.4 Mutations through `scripts/mutation-check.py`, each of which the tests must kill:
  - the 1.4.0 boundary moved to 1.3.1, 1.4.1 and 1.5.0;
  - the 1.6.0 boundaries (core and all) moved to 1.5.0 and 1.6.1;
  - the sync rule moved to 1.9.0 and 1.10.1, or dropped;
  - no insert for `bulk-archive`;
  - the release filter dropped;
  - the unknown-version case skipping the rule;
  - `CORE_1_4`'s order swapped;
  - the service ignoring the stored list.

## 4. Docs and verification

- [x] 4.1 `docs/cli-parity.md`:
  - the `CORE_WORKFLOWS` row's captures, contract tests and *Swept*;
  - a row for the template filter (`ALL_WORKFLOWS`);
  - the known gap removed;
  - the no-CLI row keeps its fallback.

  The fixture README: the script, the cases and releases, and the byte-identical 1.3.0/1.3.1 and 1.4.0/1.4.1 pairs. The CHANGELOG, for custom profiles naming a workflow their CLI lacks.
- [x] 4.2 `./gradlew build` and `openspec validate --all --strict`.

The uiSmoke run for the UI changes (Revise's visibility, the empty-panel hint) is deferred, by the maintainer's choice, to one batch run after the last v2.2.0 parity fix and before the release cut. It is tracked on the linked issue.
