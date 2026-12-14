# Tasks

## 1. Helpers and guard

- [x] 1.1 `FixtureVersions`: add `below(versions, ceiling)` beside `atLeast`, and `versionsUnder(root, prefix, required)` for the per-version folder layouts (`archive-<v>/`, `bulk-archive-template/<v>/`); add `FixtureVersionsTest` (plain `test`): both bounds at equal/lower/higher, the anti-lexical pair 2.10.0 vs 2.9.0, a missing required release throws, `versionsUnder` finds only version-named folders
- [x] 1.2 Add `ReleaseListLiteralHygieneTest` (plain `test`): a literal with two or more `"X.Y.Z"` strings in `List/Set/Stream.of`, `Arrays.asList` or `new String[]{}` is flagged unless it is a direct `versionsWith`/`versionsUnder`/`containsAll` argument, a constant used only that way, or in `EXEMPT` (keyed `Class|literal`, valued with its reason); stale `EXEMPT` entries fail; self-tests on in-memory snippets (flagged: a literal loop, `Stream.of().map`, a multi-line list, a constant used in a loop, a `String[]`; not flagged: a `versionsWith` floor, a single version; a stale entry fails)

## 2. Release loops read the captures

- [x] 2.1 Convert every capture-replaying loop (classes A/A*) to `versionsWith`/`versionsUnder` with the old list as `required`; behaviour bands (B) to `atLeast`/`below` over the captured releases; keep deliberate subsets (D) and version samples (E) in `EXEMPT` with their reasons; move any plain-suite class that starts reading captures into `@CliFixtureSuite` as `CliFixtureSuiteGuardTest` requires
- [x] 2.2 Give each per-release table (C) an exact guard naming the missing row: `MachineHomes.SKILLS_PACKAGE`, `SkillLookup.CASES`, `WorkflowInvocationInitHint.TOOLS`, `LifecycleBlockConfigParse.DIFFERENT`, the `CASE_COUNT` tables of `UpdatePlanContractTest` and `AiToolDetectionContractTest`, `AiToolRegistry.TOOL_COUNT`; `SkillFolderShapeTest` counts from the discovered releases; `LifecycleConfigLocator`'s 2.2 branch becomes a version comparison
- [x] 2.3 Releases the old lists skipped now run (2.3.0 in `SkipSpecsByRelease` and `RetirementApply`, 2.1.0 in `AiToolRegistry`, the extra `ConfiguredToolsRules` and `UpdatePreviewService` releases); a failure there is a finding, fixed or recorded, never hidden by a subset again
- [x] 2.4 Prove it isn't vacuous: per converted site, the replayed release count is at least the old list's (the only growth is the list in 2.3); in a scratch worktree, a poisoned `2.99.0` copy of `2.3.0` (and of `archive-2.3.0`, `bulk-archive-template/2.3.0`) fails every A and `atLeast` site and every C guard, and leaves `below`, D and E sites alone

## 3. Agent-table fingerprint

- [x] 3.1 `scripts/capture-machine-homes.py`: record `agentTable` (sorted `{id, projectSkillsDir, globalSkillsDir (home as "~", env overrides unset), universal}` from `getSupportedAgents()`, readable JSON), `agentCount`, and `agentRulesSha256` (the `remove.mjs` span from the home/env constants through the `agents` literal, plus `detectInstalledAgents` and `isUniversalAgent`) in `machine-homes/package.json`; the script fails when an agent lacks `id` or `projectSkillsDir`; re-capture 2.1.0–2.3.0 from unpacked packages
- [x] 3.2 `MachineHomesContractTest`: every captured release's `agentTable` and `agentRulesSha256` equal those of the release the shipped machine lists were written from (named in their headers), a failure names the differing agent, `agentCount` is at least 79; keep the `remove.mjs` comparison within one package; update its Javadoc and the fixtures README

## 4. Integration

- [x] 4.1 Run `./gradlew build` and `openspec validate --all --strict`; both pass

## Review

- Plan gate: the CLI-fidelity audit widened the agent-table fingerprint to the fields the shipped lists depend on (`globalSkillsDir`, `universal`, the detection source) and anchored it to the release the lists were written from; the test plan added `versionsUnder` for the per-version folder layouts, the per-release table guards, and the poisoned-capture trial.
- Releases the old lists skipped now replay and pass: 2.3.0 in `SkipSpecsByReleaseTest`, `RetirementApplyTest`, `ConfigValidationInspectionTest` and `InstallToolListDialogTest`; 2.1.0 in `AiToolRegistryContractTest`; the extra `ConfiguredToolsRulesTest` and `UpdatePreviewServiceTest` releases; 1.17.0's own lists sit in a band (`atLeast 2.0.0`) where the test is about 2.x behaviour.
- Poisoned trial (a zero-byte copy of `2.3.0`, `archive-2.3.0` and `bulk-archive-template/2.3.0` as `2.99.0`, in a scratch worktree): 65 test classes failed. Every converted class failed except those whose family `2.3.0` never captured (`schema-commands`, `init-hints`), `CliArchiveMergeContractTest` (it needs installed CLIs; its releases feed `CliArchiveMergeReplayTest`, which failed), and `LifecycleActionsContractTest`, whose replay named `"2.3.0"` alone. That replay now runs every release from 2.3.0.
- Not changed here, for the next CLI bump: a test pinned to the newest release by a single literal (`"2.3.0"`) is invisible to the hygiene test, which looks for lists. 78 test files name `"2.3.0"`; most mean the release a behaviour arrived in, some mean "the newest". The 2.4 capture change reviews them family by family as it re-captures.
- `change-review pr` findings fixed:
  - the scanner missed `@ValueSource(strings = {...})`, and two replays used it: `GenerationStopsAtApplyReadyTest` skipped 2.2.0 and 2.3.0, and `LineEndingsContractTest` replayed 4 of the 23 archive captures. Both now read the captures (`versionsUnder` gained a `relative` form for the second), and both pass on every release;
  - the scanner now honours escapes, char literals and text blocks, ignores a list inside a literal, needs a word boundary before `List`/`Set`/`Stream` (so `EnumSet.of` isn't a site), and can't loop on an unterminated text block. Each fix has a self-test;
  - `MachineHomesContractTest` refuses a reference release with no rules hash, and the capture probe refuses an agent missing any of the four fields, so a renamed upstream field can't capture a stable column of nulls;
  - `UpdateOutputParserContractTest`'s plain-update replay reads every capture of each file, and its sanity floor equals today's count (8);
  - the capture script reads `remove.mjs` as UTF-8, its docstring states the table's assumptions (no moving variable, empty home, POSIX), and the span finder refuses a one-line function instead of over-capturing.
- Recorded, not changed:
  - a raised `atLeast` floor drops releases as silently as a list would. `FixtureVersions.atLeast` documents that the floor is where a behaviour arrived and must not exceed the required list's oldest release; nothing checks it mechanically.
  - a per-release `Map` table isn't a scanner shape. Every current table has an exact "add a row" guard; a new one needs its own.
  - a constant used across files is checked only in its own file; no live case.
- Mutations (`scripts/mutation-check.py`), all killed: the lookups' bounds, required check, numeric comparison and folder filter; each band moved by one release (ApplyState, InitHint, LifecycleConfigLocator, MissingWorkflow); each scanner rule (threshold, floor exemption, constant check, stale check, array and `@ValueSource` shapes, escapes, literal mask, word boundary); a changed agent and a changed rules hash in the 2.3.0 capture. Not run: comparing a release's rules hash with itself, which survives alone by construction. The changed-hash fixture mutation shows the comparison bites.
