# Tasks

## 1. Captures

- [x] 1.1 Install 2.3.0 into the capture cache, then run every capture script that captured 2.2.0 for 2.3.0 into `src/test/resources/fixtures/cli/2.3.0/` (and `archive-2.3.0/`, `bulk-archive-template/2.3.0/`). Add 2.3.0 to the scripts with a fixed release list. Rebuild `released-2x-skill-fingerprints.txt` from 2.0.0 through 2.3.0 (D1).
- [x] 1.2 Keep the 2.3.0 set to 2.2.0's: `errors/` with the `init-*` cases only, no detection cases pinned to other releases, and `engines.json` from the package (D1).
- [x] 1.3 Add `scripts/capture-lifecycle.py` and capture its 17 cases on 2.3.0 (D1).
- [x] 1.4 Add `router-from-2.2.0` and `router-dropped-reference-edited-from-2.2.0` to `capture-update-migration-fixtures.py` and capture them on 2.3.0 (D2).
- [x] 1.5 Diff each 2.3.0 capture with 2.2.0's, and investigate every difference beyond those the design lists. Record the run in the fixtures README.

## 2. Code

- [ ] 2.1 `openspecTargetVersion=2.3.0` (D4).
- [ ] 2.2 `UpdateMigration` only if a D2 contract test fails: the dropped router reference is at risk exactly when edited.

## 3. Tests

- [ ] 3.1 Version guards: 2.3.0 in `ValidatorVerdictVersionStabilityTest.FLOOR` and `CliVersionAtLeastTest`, with an anti-lexical pair; `TargetVersionSingleSourceTest` green.
- [ ] 3.2 Every contract test that replays captured releases with a per-release count or set gains 2.3.0's, taken from the capture (D4). `./gradlew test cliFixtureTest` green.
- [ ] 3.3 Contract tests on the 2.3.0 update captures:
  - `router-from-2.2.0`: the deleted `without-skills.md` is not at risk;
  - `router-dropped-reference-edited-from-2.2.0`: it is named in the warning and Apply waits for the backed-up confirmation;
  - an edited shared skill 2.3.0 wrote is at risk, and an unedited one is not.
- [ ] 3.4 The uiSmoke 2.x layout journey runs on CLI 2.3.0 from the cache (D6).
- [ ] 3.5 Mutations through `scripts/mutation-check.py`, each turning a test red:
  - 2.2.0's `without-skills.md` fingerprint removed from `router-reference-fingerprints.txt`;
  - the router-file check in `UpdateMigration` removed;
  - 2.3.0's texts removed from `released-2x-skill-fingerprints.txt`;
  - a 2.3.0 case directory removed from a replayed family.

## 4. This repository

- [ ] 4.1 Install CLI 2.3.0 globally so `openspec --version` equals the target. Run `openspec update` and commit the refreshed managed skills separately (D5). Confirm the custom skills are untouched and no `lifecycle:` block was added.

## 5. Docs and verification

- [ ] 5.1 "OpenSpec CLI 1.3.0 through 2.3.x" on the README, `openspec-support.md`, the `cli-versions` notes, Marketplace page, feature reference and comparison matrix. A CHANGELOG entry says the plugin supports 2.3.0, that the built-in validator is unchanged, and that 2.3.0's lifecycle actions are not yet handled by the plugin.
- [ ] 5.2 Retake any screenshot the screenshot tour shows changed.
- [ ] 5.3 `./gradlew build`, `./gradlew verifyPlugin`, the full `caffeinate -dimsu ./gradlew uiSmoke`, and `openspec validate --all --strict`.
- [ ] 5.4 Workflow ↔ UI parity audit for the bump (openspec-guru and plugin-ui-specialist) over the 2.3.0 templates, with findings tracked.
