# Tasks

## 1. Captures

- [x] 1.1 `scripts/capture-2x-skill-fingerprints.py` renders each release's shared skill texts with its own functions:
  - 2.0.0: `everySkillRendering` over every skill;
  - 2.1.0 and 2.1.1: `expectedSkillContents`;
  - 2.2.0: `expectedSkillFiles`, router included.

  On 2.1.0–2.2.0 it fails if a skill has two texts across workflow sets. It checks that a real `init` of each release (core and every workflow, and a custom profile on 2.0.0) lands in the set. It writes `src/main/resources/openspec/released-2x-skill-fingerprints.txt` and `fixtures/cli/<v>/skill-2x/init-texts.json`.
- [x] 1.2 `scripts/capture-update-migration-fixtures.py`: add `shared-2x-edited`, `shared-2x-edited-from-2.0.0`, `shared-2x-edited-from-2.1.1`, `shared-2x-unedited-from-2.0.0-custom`, `shared-2x-unedited-from-2.1.0` and `router-skill-edited`, each on the releases in the design's table. The 2.1.0 runs go through the networked path, since `OLDER_RELEASES` leaves 2.1.0 out, so no release's case list shrinks without a trace.

## 2. Code

- [x] 2.1 `ReleasedSkillFingerprints.isReleased2xSkill` and `size2x`, loaded from the new resource.
- [x] 2.2 `UpdateMigration.atRisk`: a shared `SKILL.md` is not at risk only when it is released by upstream's set or by the 2.x set. Update the javadoc that names the gap.

## 3. Tests

- [x] 3.1 `ReleasedSkillFingerprintsContractTest` (cliFixtureTest):
  - every shared `SKILL.md` in each 2.x release's update `after.json` is in the 2.x set, at least 6 per release;
  - every seeded edit in `before.json` is not;
  - the `init-texts.json` fingerprints, recomputed in Java, are all in the set.
- [x] 3.2 `UpdateMigrationAtRiskContractTest`: the new cases in `SEEDED`, each unedited case's plan updating a shared `SKILL.md`, and the case lists in `UpdateMigrationTest.CASES` and `NOT_MIGRATIONS`.
- [x] 3.3 `UpdateMigrationTest` covers one branch of the shared rule per test, all from captured text:
  - upstream-released;
  - 2.x-released;
  - an edited 2.x copy;
  - the user's own skill;
  - an edited 1.x copy;
  - the router's `SKILL.md`.
- [x] 3.4 `UpdatePreviewServiceTest`:
  - `2.2.0/shared-2x-edited-from-2.1.1`: named, and Apply is blocked without the backed-up confirmation;
  - `2.2.0/after-2.0.0-kept`: nothing named, and Apply is allowed.
  - `2.0.0/shared-2x-edited`: the file is named in both the at-risk list and 2.0.0's own `edited-skills` note, and Apply is blocked without the confirmation.
- [x] 3.5 Mutations through `scripts/mutation-check.py`, all to be killed:
  - drop the 2.x lookup, and invert it;
  - restore the old author/`generatedBy` rule;
  - load an empty set;
  - skip normalization (`generatedBy:` renamed before fingerprinting);
  - drop 2.1.0's archive-change fingerprint, and a 2.0.0 one the fixtures exercise;
  - drop a 2.0.0 custom-profile rendering that only `shared-2x-unedited-from-2.0.0-custom` exercises.

  A dropped 2.0.0 rendering that no fixture exercises is expected to survive, so none is used.

  Result: 10 run, 10 killed. A second round after the PR review: the header naming the target (killed by the new coverage test), a truncated set (killed), and the 2.x set also accepted in tool folders, which survived. That one is equivalent: no tool folder holds a shared 2.x text, since 2.0.0's tool copies drop `allowed-tools` and from 2.1 tool folders link to the shared copy, so the line is unchanged.
- [x] 3.6 PR-review findings fixed:
  - a test that the 2.x set's header names the target release and every captured 2.x release, each of which needs a `skill-2x/` capture;
  - the capture also runs an `init` with every workflow, so 2.1.0's skills, downloaded from the repository at its tag, are checked against the renderer each time (all 24 of 2.1.0's and 2.1.1's matched when fetched by hand);
  - the parity inventory gains the renderers and the new captures, and the deliberate-difference row records the union set's downgrade case and later patches;
  - the wording says 2.0 to 2.2, not every 2.x release, and the CHANGELOG says the edit was lost from CLI 2.1;
  - the scenario covers the router's `SKILL.md` and drops the leftover author wording.

## 4. Docs and checks

- [x] 4.1 `docs/cli-parity.md`: remove the known gap, and add the 2.x set as a deliberate difference beside the router-reference row. Update the fixture README and add a CHANGELOG entry under Fixed.
- [x] 4.2 `./gradlew build` and `openspec validate --all --strict` on the branch.
