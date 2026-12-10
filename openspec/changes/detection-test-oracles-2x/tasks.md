# Tasks

## 1. Captures

- [ ] 1.1 Capture `antigravity-legacy-skill-beside-agents-owner` and `aider-desk-skills` on 2.2.0 and 2.3.0 with `scripts/capture-ai-tools-fixtures.py`; record them in the fixtures README; raise `AiToolDetectionContractTest`'s 2.2.0 and 2.3.0 case counts; verify `ConfiguredToolsContractTest` and `AiToolDetectionContractTest` pass on them

## 2. Test oracles

- [ ] 2.1 In `OpenSpecTargetListContractTest`, accept a set-up tool the list leaves out only when one of its `legacySkillsDirs` holds an OpenSpec `SKILL.md` in the captured layout; verify the 2.2.0 and 2.3.0 Antigravity case passes and a mutation that accepts any unlisted tool fails
- [ ] 2.2 In `BuiltInAddContractTest`, compare "loses a tool that was set up" against the case's `configured.json` for captured layouts, keeping the detected list for derived ones; verify the 2.2.0 and 2.3.0 AiderDesk case passes and a mutation that drops a configured tool from "after" is still caught

## 3. Integration

- [ ] 3.1 Run `./gradlew build` and `openspec validate --all --strict`; both pass
