## 1. Captures

- [x] 1.1 Compare 2.4.1 with 2.3.0 by running both from the capture cache, every capture family included; record each difference and where the plugin follows it (design Context)
- [x] 1.2 Add `*-from-2.3.0` update cases (unedited, unedited with the scope saved, edited shared skill, edited router `SKILL.md` and `answers.md`) on 2.4.0 and 2.4.1, and `*-from-2.4.0` cases (unedited, edited shared skill) on 2.4.1
- [x] 1.3 `released-skill-fingerprints.txt` from 2.4.1, and every capture script that captures each release covers 2.4.1

## 2. Code and guards

- [x] 2.1 `openspecTargetVersion=2.4.1`
- [x] 2.2 2.4.1 in `ValidatorVerdictVersionStabilityTest.FLOOR` and `CliVersionAtLeastTest`, with ordering pairs against 2.3.10 and 2.10.0
- [x] 2.3 Replay guards with a per-release count or set gain 2.4.1's, each read from the capture
- [x] 2.4 Contract tests on the new cases: unedited names no file at risk, edited names exactly the edited file
- [x] 2.5 Behaviour that follows the target with no CLI is checked on 2.4.1 (design D4): skill lookup, task counts, store checkouts

## 3. This repository

- [x] 3.1 Install CLI 2.4.1 so `openspec --version` equals the target, run `openspec update`, restore customizations, and commit the refreshed managed skills separately

## 4. Docs and verification

- [x] 4.1 "OpenSpec CLI 1.3.0 through 2.4.x, targeting 2.4.1" on every public surface; a CHANGELOG entry
- [x] 4.2 Full CLI parity sweep for 2.4.1 (every row's *Swept* release, closed rows removed, each finding tracked)
- [x] 4.3 Workflow ↔ UI parity audit over 2.4.1's templates, findings tracked
- [x] 4.4 Gates: `change-review plan` and `pr`, mutations, `./gradlew build`, `verifyPlugin`, `openspec validate --all --strict`
- [x] 4.5 uiSmoke on 2.4.1 by the maintainer before merge

## Notes

- No edited-router case from 2.4.0: the at-risk check judges a file by its fingerprint whatever the release, and the from-2.3.0 router cases and the 2.4.0 router fingerprints (held by the from-2.4.0 unedited case) cover it.
- Findings outside this bump are tracked separately: Apply's fallback to the target's task rules, the profile switch and per-tool Update under the machine-wide guard, Ask the Agent's config edits, the full Apply prompt's context, and where a preset's lifecycle error is marked.
- `cliMatrix` passed on every swept release before merge. The uiSmoke runs on CLI 2.0.0 and 1.17.0 that the tracker entry asks for move to the release's preparation, by the maintainer's decision.
