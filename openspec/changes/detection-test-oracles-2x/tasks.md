# Tasks

## 1. Captures

- [x] 1.1 Capture `antigravity-legacy-skill-beside-agents-owner` and `aider-desk-skills` on 2.2.0 and 2.3.0, and the Antigravity case on 2.0.0, 2.1.0 and 2.1.1, with `scripts/capture-ai-tools-fixtures.py`; record them in the fixtures README; raise `AiToolDetectionContractTest`'s case counts; verify every test that replays `detect/` passes on them (`ConfiguredToolsContractTest`, `ConfiguredToolsRulesTest`, `SkillToolListRouterInferenceContractTest`, `ProjectSkillsScopeContractTest`, `MissingWorkflowContractTest`, `KnownGapsTest`)

## 2. Test oracles

- [x] 2.1 In `OpenSpecTargetListContractTest`, require the listed tools to be set up, and accept a set-up tool the list leaves out only when one of its `legacySkillsDirs` holds one of the release's skills in the captured layout; pin the exempted cases to the Antigravity case; verify with mutations (Antigravity without its legacy folder, a list reader that keeps only its first tool)
- [x] 2.2 In `BuiltInAddContractTest`, excuse a lost tool only when it isn't in `configured.json`, the add created the list, and the list doesn't name it; check `configured.json` is a subset of the detected list; verify with a production mutation (the add ignoring the shared folder's owner) that a real loss still fails

## 3. Integration

- [x] 3.1 Run `./gradlew build` and `openspec validate --all --strict`; both pass

## Review

- `change-review pr` findings fixed:
  - the add test's excuse now needs the add to have written the list, and the lost tool's detection paths to be only `/skills` folders holding none of the release's skills, which is `available-tools.js:48-49`'s exact condition; it's pinned to the AiderDesk cases, so it can't widen;
  - AiderDesk is also captured on 2.1.0 and 2.1.1, where it arrived;
  - the list test resolves alias ids as the add test does, cites the full upstream path, and keeps its helper's Javadoc on the right member;
  - the fixtures README says the list-hides-it claim comes from upstream's source.
- Mutation run (`scripts/mutation-check.py`, production code only): Antigravity without its older folder, the add ignoring the shared folder's owner, the list reader keeping one tool, and the empty-skills-folder rule applied with no list: all killed.
- Survived, with reason: dropping `Detector2x.skillDirsForTool`'s older folders. The set-up verdict counts older-folder skills itself (`AiToolDetectionService`), so that loop only feeds detection and skill lookup, which no captured case exercises through an older folder. It's a gap in production code this change doesn't touch; the next detection change should give it a case.
- Not changed: the two pinning tests read state the case tests fill, so they pass only when the whole factory runs (no parallel execution is configured; a failing case also fails its pin, which can't give a false pass).
