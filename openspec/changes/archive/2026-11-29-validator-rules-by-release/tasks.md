# Tasks

## 1. Captures

- [x] 1.1 A capture script for validator rules by release (45 cases on 13 releases, default and `--strict`): orphans (a misplaced singular and plural `... Requirement(s)` section, `## Nonrequirements`, `## Notes`, and above the first section), `*`/`+` rename pairs, `skip_specs` with no delta, and Purpose cases (the archive sentence, `TBD`, `TODO:`, lowercase `todo -`, a Spanish `Todo el ...`, a short Purpose, a long one) on each boundary release.

## 2. Code

- [x] 2.1 The orphan rule gated by release, with the above-the-first-section case; unpaired renames from 1.13.1.
- [x] 2.2 Rename and removal bullets from 1.13.0 (the validator, the inspection and the merge); `skip_specs` from 1.7.0 with its conflict and invalid-metadata errors.
- [x] 2.3 The Purpose checks: the missing-Purpose error, too brief, the three placeholder variants (1.11.0, 1.13.2, 1.16.1) and `## Purpose ##` from 1.16.1.

## 3. Tests

- [x] 3.0 Existing tests updated: main-spec test inputs gain a Purpose (appended, so line numbers hold), delta rule tests name the target release, and the sample project's spec has a real Purpose.

- [x] 3.1 Contract tests replaying each capture on its release.
- [x] 3.2 The delta IDE inspection agrees with the validator for each rule.
- [x] 3.4 Review findings:
  - a missing release counts as the newest, as the merge counts it;
  - `retire_capabilities` fails a `skip_specs` marker from 1.8.0 only (1.8.0 captured);
  - a schema the plugin can't check without a CLI counts as loadable;
  - the captured empty-schema reason is pinned;
  - JavaScript's whitespace in trimming and headings;
  - the new warnings fail a strict run, replayed from the strict captures;
  - an issue the release gives no line is anchored on line 1, checked;
  - the merge's Purpose constants are shared;
  - seven more `skip_specs` read paths and a no-break-space Purpose are captured.

  Eight more mutations, all killed.
- [x] 3.3 Mutations through `scripts/mutation-check.py`: 16 run, 15 killed (every boundary, above the first section, the minimum length, the archive sentence, a missing Purpose reported alone (after a new capture case), the two `skip_specs` errors, the inspection's gate). `merge-bullets-ungated` survives: the merge's bullet gate uses the readers the validator captures prove, and an old-release merge runs only as the fallback when a detected CLI can't run; no archive capture has a `*` bullet.

## 4. Docs and checks

- [x] 4.1 `docs/cli-parity.md`: the validator row, and the known gap removed; the fixture README; the CHANGELOG.
- [x] 4.2 `./gradlew build` and `openspec validate --all --strict`.
