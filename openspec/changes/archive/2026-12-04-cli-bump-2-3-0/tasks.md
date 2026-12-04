# Tasks

## 1. Captures

- [x] 1.1 Install 2.3.0 into the capture cache, then run every capture script that captured 2.2.0 for 2.3.0 into `src/test/resources/fixtures/cli/2.3.0/` (and `archive-2.3.0/`, `bulk-archive-template/2.3.0/`). Add 2.3.0 to the scripts with a fixed release list. Rebuild `released-2x-skill-fingerprints.txt` from 2.0.0 through 2.3.0 (D1).
- [x] 1.2 Keep the 2.3.0 set to 2.2.0's: `errors/` with the `init-*` cases only, no detection cases pinned to other releases, the update-migration cases every offline 2.x release gets, and `engines.json` from the package (D1).
- [x] 1.3 Add `scripts/capture-lifecycle.py` and capture its 21 cases on 2.3.0, and on 2.2.0 as the baseline (D1, D7).
- [x] 1.4 Add `router-from-2.2.0`, `router-dropped-reference-edited-from-2.2.0` and `shared-2x-edited-from-2.2.0` to `capture-update-migration-fixtures.py` and capture them on 2.3.0 (D2).
- [x] 1.5 Diff each 2.3.0 capture with 2.2.0's, and investigate every difference beyond those the design lists. Record the run in the fixtures README.

## 2. Code

- [x] 2.1 `openspecTargetVersion=2.3.0` (D4).
- [x] 2.2 `UpdateMigration` only if a D2 contract test fails: the dropped router reference is at risk exactly when edited. No change needed: the router-file check already judges a deleted reference, and 2.2.0's fingerprint for it was already shipped; the D2 tests pass on the existing code.

## 3. Tests

- [x] 3.1 Version guards: 2.3.0 in `ValidatorVerdictVersionStabilityTest.FLOOR` and `CliVersionAtLeastTest`, with ordering pairs against 2.2.10 and 2.10.0; `TargetVersionSingleSourceTest` green.
- [x] 3.2 Replay guards with a per-release count or set gain 2.3.0's, each count read from the capture: `AiToolDetectionContractTest.CASE_COUNT`, `AiToolRegistryContractTest.TOOL_COUNT` and its plain loops, `WorkflowInvocationContractTest.ROWS` (with the router assertions run on every release from 2.2.0), `ExplorePathsContractTest`, `SkillFolderShapeTest`, `UpdatePlanContractTest`, `BulkArchiveTemplateContractTest` (2.3.0 kept as the target's capture), `ReleasedSkillFingerprintsContractTest`, `OpenSpecTargetListContractTest`, `WorkflowParityContractTest`, `CoreWorkflowsContractTest`.
- [x] 3.3 `UpdateMigrationTest.RELEASES_2X` is derived from the captured releases from 2.0.0 that hold `update-migration/`, so a new release can't be skipped silently; `CASES` gains a 2.3.0 row with the three new cases, and `MIGRATIONS`/`NOT_MIGRATIONS`/`MigrationNoticeTest` name them. Plain loops over a fixed 2.x release list (update output, skills scope, machine homes, configured tools, router inference, update preview, setup notes, task lines, Manage AI Tools scope) read the captured releases or gain 2.3.0. Removing a 2.3.0 case directory must fail the matrix guard (checked by hand in a scratch worktree).
- [x] 3.4 Contract tests on the 2.3.0 update captures, in `UpdateMigrationAtRiskContractTest`:
  - `router-from-2.2.0`: the plan deletes `without-skills.md` and nothing is at risk; it joins the unedited-from-the-previous-release negatives;
  - `router-dropped-reference-edited-from-2.2.0`: exactly that file is at risk, with action `delete`;
  - `shared-2x-edited-from-2.2.0`: the edited explore skill is at risk;
  - every router reference 2.2.0 or 2.3.0 wrote is known (2.3.0's `answers.md` included), and an edited one is not.
- [x] 3.5 `UpdatePreviewServiceTest`: on 2.3.0, an edited dropped router reference is named and Apply waits for the backed-up confirmation; the unedited one leaves Apply enabled.
- [x] 3.6 `LifecycleValidateContractTest` (`@CliFixtureSuite`) on `2.3.0/lifecycle/`: a broken block makes the parsed result invalid with one `config/lifecycle` ERROR per issue the CLI reports; `ok` is valid with no `config/` issue; `validate --changes` carries no config item; the 21 case names are an exact set; `unresolved-alias`, `duplicate-lifecycle-key`, `duplicate-key-in-block` and `duplicate-action-id` pass `validate --specs` on 2.3.0 and are `unparseable_config` on 2.2.0, while `syntax-error-in-block` and `duplicate-key-outside-block` are `unparseable_config` on both. This holds the design's claim about what Validate shows today.
- [x] 3.7 The uiSmoke 2.x layout journey runs on the target release from the cache, read from `gradle.properties` (D6).
- [x] 3.8 Mutations through `scripts/mutation-check.py`, each turning a test red: 2.2.0's `without-skills.md` fingerprint and 2.3.0's `answers.md` fingerprint removed from `router-reference-fingerprints.txt`; router files always at risk; router files never at risk; deletes never at risk; a 2.3.0 text removed from `released-2x-skill-fingerprints.txt`.

## 4. This repository

- [x] 4.1 Install CLI 2.3.0 globally so `openspec --version` equals the target. Run `openspec update` and commit the refreshed managed skills separately (D5). Confirm the custom skills are untouched and no `lifecycle:` block was added.

## 5. Docs and verification

- [x] 5.1 "OpenSpec CLI 1.3.0 through 2.3.x" on the README, `openspec-support.md`, the `cli-versions` notes, Marketplace page, feature reference and comparison matrix. A CHANGELOG entry says the plugin supports 2.3.0 and what it does and doesn't do with 2.3.0's lifecycle actions.
- [x] 5.2 Retake any screenshot the screenshot tour shows changed. None needed: the discoverability review found no screenshot shows a surface this change alters.
- [x] 5.3 `./gradlew build`, `./gradlew verifyPlugin`, the full `caffeinate -dimsu ./gradlew uiSmoke`, and `openspec validate --all --strict`.
- [x] 5.4 Workflow ↔ UI parity audit for the bump (openspec-guru and plugin-ui-specialist) over the 2.3.0 templates, with findings tracked.
- [x] 5.5 `docs/cli-parity.md`: the rows this change moves (update-migration, store-root, the edited-shared-skill and router-reference deliberate differences, extended to 2.3.0 and to the deleted reference), and Known gaps rows for the config parsing 2.3 relaxed (until its own change lands) and for duplicate keys outside the block (D7, D8).
- [x] 5.6 Full CLI parity sweep for 2.3.0 (openspec-guru), every row's *Swept* release updated, each finding tracked.
