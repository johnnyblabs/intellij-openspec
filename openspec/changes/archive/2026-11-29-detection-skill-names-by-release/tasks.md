# Tasks

## 1. Captures

- [x] 1.1 `scripts/capture-ai-tools-fixtures.py`: add these cases on 2.0.0–2.2.0, adding a `symlink` step if the script has none:
  - `router-own-files-file`: the list says `claude own-files`, and `.claude/skills/openspec/SKILL.md` is the only skill;
  - `router-own-files-link`: the same list, with `.claude/skills/openspec` linked to a shared router;
  - `router-own-files-dangling-link`: the same link with no shared router, which only the link check can see;
  - `router-unlisted-own-skills`: the list says `codex`, and `.aider-desk/skills/openspec/SKILL.md` is present;
  - `router-released-shared-unlisted`: 2.2.0's released router alone in `.agents/skills`, with no marker (no inference on any 2.x release);
  - `router-skills-lock`: `skills-lock.json` records only `openspec` from OpenSpec, beside a shared router.

  Also extend the existing `router-skill-*` cases to 2.0.0 and 2.1.0. Verify that the captured verdicts differ between 2.1.1 and 2.2.0 for the three `own-files` cases (`configured.json`), the unlisted-own-skills case and the lock case, and that the unfixed code fails their replay.

## 2. Code

- [x] 2.1 `Detector2x.Context` takes the release and keeps `AiToolRegistry.skillNames(release)`. The home, own-skills, `isListedToolPresent` and `hasSkillLinks` probes read it. `withInference`, `inferPreListTool` and `inferSkillsLockTool` take the names. Verify with `grep -n SKILL_NAMES Detector2x.java`, which should print nothing.
- [x] 2.2 Callers pass their release: `AiToolDetector.detect`, `SkillLocator.Lookup`, `AiToolDetectionService.Verdict`, `SkillToolList.listed`. The release-less overloads keep the newest names. `AiToolDetectionService.viaSharedFolder` and the pre-2.1 scope line (`HomeSkills.holdsAny`, from `SkillsScopeLine` and `AiToolDetectionService.skillsScope`) use the release's names. Verify that it compiles and that the existing suites stay green.

## 3. Tests

- [x] 3.1 `AiToolDetectionContractTest` and `ConfiguredToolsContractTest` replay the new cases on every captured 2.x release, with 2.1.1 and 2.2.0 required. They fail before task 2.1 and pass after it.
- [x] 3.2 A unit test for the no-CLI path: under `DetectionRules.fromDisk` with no release, a router-only `own-files` folder counts, using the newest names.
- [x] 3.4 Plan-review additions: `ConfiguredToolsContractTest` also checks the tools shown at all (detected or set up) for every `router-*` case. `ViaSharedFolderTest` reads the hint on 2.1.1 and 2.2.0 from `router-listed-shared-only` and `router-own-beside-shared-skill`. `SkillToolListRouterInferenceContractTest` checks the tool list's inference. The skill-lookup capture gains the 2.x `own-files-router` cases, which make `SkillLocator`'s release observable. `SkillsScopeLineTest` covers the 2.0 scope line. The hand-made `router-*` lists are exempt from `OpenSpecTargetListContractTest`'s init-only checks.
- [x] 3.3 Mutations through `scripts/mutation-check.py`, one per probe and one per caller's release argument. All of them must be killed. Result: 19 run, 18 killed. `inferPreListTool`'s names are an equivalent mutation: 2.2.0's router names no `/openspec-` skill, so the released-wording inference finds nothing in it on any release (`router-released-shared-unlisted` is `[]` everywhere). The change is kept for fidelity. The no-CLI mutation first survived, because a router file also counts through the tool's own folder; the no-CLI test now uses the dangling link, which kills it.

- [x] 3.5 PR-review findings fixed:
  - the skill-lookup capture records `explore` directly (the skill count dropping without the explore copies), which the oracle now reads instead of inferring from the copy read;
  - explicit case-name sets replace the `router-` prefix exemptions, and the router replay checks the exact case list per release;
  - a dangling link that can't be made is laid out as its link text, as git checks it out;
  - one release value feeds both of the set-up verdict's name lists;
  - the javadoc and the failure labels are corrected;
  - the unused release-less `Detector2x.detect` is removed.

  Moved mutations re-run: 3 run, 3 killed. Not changed:
  - the hand-written lists each name one tool, so a per-entry exemption is the same as the file's;
  - the two pre-2.1 `holdsAny` callers answer different questions (visibility and scope);
  - the picker's pre-ticks keep the newest names under the install-ticks gap, where its rules are already tracked.

## 4. Docs and checks

- [x] 4.1 `docs/cli-parity.md`: remove the known-gap row about the router name, and update the detection rows' captures and release changes. Add a CHANGELOG entry under Unreleased, and update the fixture README if it lists detection cases.
- [x] 4.2 `./gradlew build` and `openspec validate --all --strict` pass on the branch.
