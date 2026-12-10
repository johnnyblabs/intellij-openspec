# Tasks

## 1. Captures

- [x] 1.1 Capture `antigravity-legacy-skill-beside-agents-owner` and `aider-desk-skills` on 2.2.0 and 2.3.0, and the Antigravity case on 2.0.0, 2.1.0 and 2.1.1, with `scripts/capture-ai-tools-fixtures.py`; record them in the fixtures README; raise `AiToolDetectionContractTest`'s case counts; verify every test that replays `detect/` passes on them (`ConfiguredToolsContractTest`, `ConfiguredToolsRulesTest`, `SkillToolListRouterInferenceContractTest`, `ProjectSkillsScopeContractTest`, `MissingWorkflowContractTest`, `KnownGapsTest`)

## 2. Test oracles

- [x] 2.1 In `OpenSpecTargetListContractTest`, require the listed tools to be set up, and accept a set-up tool the list leaves out only when one of its `legacySkillsDirs` holds one of the release's skills in the captured layout; pin the exempted cases to the Antigravity case; verify with mutations (Antigravity without its legacy folder, a list reader that keeps only its first tool)
- [x] 2.2 In `BuiltInAddContractTest`, excuse a lost tool only when it isn't in `configured.json`, the add created the list, and the list doesn't name it; check `configured.json` is a subset of the detected list; verify with a production mutation (the add ignoring the shared folder's owner) that a real loss still fails

## 3. Integration

- [ ] 3.1 Run `./gradlew build` and `openspec validate --all --strict`; both pass
