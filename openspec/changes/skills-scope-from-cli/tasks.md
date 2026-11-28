## 1. Evidence

- [x] 1.1 `scripts/capture-scope-verdicts.py`: upstream's `projectHasOwnSkills` and `readGlobalSkills` over every captured skills-scope, `detect/scope-*` and machine-wide layout on 2.0.0–2.2.0, checked against the live probes of the machine-wide captures; `globalDirectories()` per release.
- [x] 1.2 `scripts/capture-machine-wide.py`: the home folder with `init --scope project` (`project-is-home-scoped`), beside the plain init it refuses.

## 2. Fix

- [x] 2.1 `MachineSkillFolders` and its shipped list; `HomeSkills.holdsAnyOnMachine`.
- [x] 2.2 `AiToolDetectionService.projectHasOwnSkills` (home folder excluded from 2.1, project-only set-up verdict) and `skillsScope`; set-up rows use it.
- [x] 2.3 `ProjectSkillsScope` from the two verdicts; `SkillsScopeLine` and `addArgs` read it; the line drops its folder. Below 2.1 the machine side stays `~/.agents/skills`.
- [x] 2.5 In the home folder Add and Configure run the plain init and show the CLI's refusal; no row says it installs for the machine there (`addArgs`, `installsForMachine`).
- [x] 2.6 With no skills anywhere, a saved `global` scope (`AiToolDetectionService.savedScope`) makes Add pass no scope.
- [x] 2.7 A failed home read is stored as no home skills rather than retried without end; absent machine folders are skipped (`GlobalSkillsCache`, `HomeSkills`).
- [x] 2.4 `ProjectSkillsScopeContractTest` over every captured verdict. Mutation checks: the home folder counting as the project's own; command files not counting; only one machine folder read; Add or Configure ignoring the home folder (each fails tests). Added after review: the `addArgs` wiring, the below-2.1 rules, the line with no CLI, a config-home folder, a saved `global` scope (each mutation fails tests). Not following links survives: no captured layout reaches a machine skill only through a live link, so the two read alike on all captured evidence.

## 3. Docs and verification

- [x] 3.1 The parity inventory (port row; the known gap replaced by the tool-variable one), feature reference, CHANGELOG.
- [x] 3.2 `./gradlew build`, `openspec validate --all --strict`; uiSmoke for the line's wording in the release's batch run.
