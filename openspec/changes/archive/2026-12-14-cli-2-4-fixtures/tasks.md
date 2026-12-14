# Tasks

## 1. Capture scripts (no fixtures yet: the build stays green)

- [x] 1.1 Add 2.4.0 and 2.4.1 to every capture script that lists its releases: `capture-validator-rules`, `capture-machine-homes`, `capture-profile-migration`, `capture-skills-scope`, `capture-scope-verdicts`, `capture-install-picker`, `capture-skill-lookup`, `capture-bulk-archive-template`, `capture-store-root` (defaults), `capture-lifecycle`, `capture-config-yaml`, `capture-change-discovery`, `capture-task-progress`, `capture-update-migration-fixtures`, `capture-nested-archive-fixture`; check the documented set of each argument-driven script (`capture-update-dry-run-fixtures`, `capture-spec-retirement`, `capture-router-references`, `capture-released-fingerprints`, `capture-2x-skill-fingerprints`, `capture-help-sweep`, `capture-workflow-invocations`, `capture-archive-fixtures`, `capture-new-change-fixtures`, `capture-machine-wide`)
- [x] 1.2 Logic the existing families need on 2.4: the update-migration script's release tuples and per-release checks gain their 2.4 rules; the new-change script runs each release's own binary with stdin closed; `isolated_env` sets `GIT_CONFIG_NOSYSTEM=1` and `GIT_CONFIG_GLOBAL=/dev/null`
- [x] 1.3 The help sweep captures every command the plugin runs on 2.4.0 and 2.4.1 (its `COMMANDS` stays the plugin's: `preset` and `store bind`/`unbind` join `COMMANDS` and `CliFlags` in the changes that first run them); `CliFlagTableContractTest` and `HelpSweepContractTest` pass on the 2.4 help

## 2. Captures, rows and gaps (one commit: tests read several families, so the 2.4 captures, the regenerated fingerprints, the rows and the gaps land together)

- [x] 2.1 `KnownGapsTest`: register the closers (an unused closer is allowed: each later change deletes its entries and may leave none); a case-exists branch for each family a gap is recorded in; a check that every `GAPS` family is passed to `KnownGaps.check` somewhere, and a gap's value carrying a fragment its failure message must contain, each with an in-memory self-test (they pass trivially while `GAPS` is empty)
- [x] 2.2 Run every capture for 2.4.0 and 2.4.1 from the capture cache (machine-homes after skills-scope), including the update plan for a project that keeps its own skills (replayed by name in `UpdateMigrationTest`'s exact case set); no capture leaks a machine path; record each family in the fixtures README
- [x] 2.3 Regenerate the released-skill and router-reference fingerprints from 2.4.0 and 2.4.1
- [x] 2.4 Add the 2.4.0 and 2.4.1 rows of every per-release table (`UpdatePlanContractTest.CASE_COUNT`, `AiToolDetectionContractTest.CASE_COUNT`, `AiToolRegistryContractTest.TOOL_COUNT`, `MachineHomesContractTest.SKILLS_PACKAGE`, `SkillLookupContractTest.CASES`, `LifecycleBlockConfigParseContractTest.DIFFERENT`, `UpdateMigrationTest.CASES`, `UpdateMigrationAtRiskContractTest.UNEDITED_2X_PLANNED` with a new "add a row" guard) and raise the exact counts the new captures change
- [x] 2.5 Wrap each 2.4 divergence per case in `KnownGaps.check` with its closer, as one `DynamicTest` per release and case, keeping count and case-set asserts outside the wrapped body; band (`atLeast`/`below`) only where the CLI itself changed and the plugin already follows it; never skip a divergence

## 3. Newest-release pins

- [x] 3.1 In each re-captured family, turn every literal that means "the newest release" into a bound from the release the behaviour arrived in (the router at-risk tests' hard-coded `2.2.0`/`2.3.0` ids, `MachineToolMarkersContractTest.NEWEST`, the lifecycle tests, `ChangeDiscoveryContractTest`'s newest cases, and the rest of the plan's candidate list), each with any gap it exposes; a literal that stays a sample says why

## 4. Proof

- [x] 4.1 Poisoned trial in a scratch worktree: a zeroed `2.99.0` copy of `2.4.1` (and its archive and bulk-archive folders) fails every lookup site and every table guard; a `GAPS` entry moved onto a passing case fails with "gap fixed"
- [x] 4.2 Mutations through `scripts/mutation-check.py`: the gap check inverted, swallowing crashes or ignoring its message fragment; the every-family-reaches-a-check check off; the router fingerprint check always true, the note check ignoring its code, and, for each gap recorded, a fixture mutation that makes the plugin match (it must report "gap fixed")
- [x] 4.3 Run `./gradlew build` and `openspec validate --all --strict`; both pass

## Scope

- New scenario families (presets, store checkouts and bindings, the global-skill guard on update and init, the saved init scope, the preset-only retire marker, migrations from 2.3.0) are captured by the change that handles each, so each family lands with its replay and its fix. Their scenario lists, from the plan-gate audit, are on each change's tracker entry.

## Review

- Plan gate: test-engineer added five scripts the release lists missed and the `KnownGapsTest` families and closers, and set the order. The CLI-fidelity audit tripled the new-family scenarios, so the user split the work by closer: each closing change captures its own new family. The scenario lists are on each change's tracker entry. The flag catalog stays unchanged here, because it records only what the plugin runs.
- Gaps recorded (15), each with a fragment taken from the plugin's side of the failure:
  - the 2.4 store-declaration wording on three store-root scenarios on each 2.4 release (`store-dedicated-checkouts`);
  - the retire no-schema reason on each 2.4 release (`change-metadata-preset`);
  - the seven 2.4.1 update plans whose `globalSkills` changes the preview drops (`update-global-skill-guard`). The CLI-fidelity audit found that one; the dry-run replay had passed by ignoring the field.
- `change-review pr` findings fixed:
  - every new "from 2.3.0" and "newest" lookup requires 2.4.0 and 2.4.1, so a lost capture fails;
  - the init-written stop set is exact per release, with a case's capture release recorded;
  - the at-risk and router-reference counts are per-release tables;
  - the gap fragments come from the plugin's message, not the CLI's;
  - the pins the first pass missed follow the newest capture (apply state, propose panel, lifecycle `ok` shape, config-yaml inspection), and each kept sample says why in its Javadoc;
  - the README's skill-text and router-reference bullets are complete.
- Poisoned trial: a zeroed `2.99.0` copy of `2.4.1` (and its archive and bulk-archive folders) failed 73 test classes. The changed classes that passed are the kept samples, the gap and hygiene tests, and `MachineToolMarkersContractTest`, which reads the release the shipped table names (2.4.1).
- Mutations (`scripts/mutation-check.py`), all 12 killed:
  - the gap check inverted, swallowing crashes or ignoring its fragment;
  - the every-family-reaches-a-check check off;
  - a gap moved onto a passing case;
  - the router fingerprint check always true;
  - the note check ignoring its code;
  - each gap's capture changed to the plugin's answer (it reports "gap fixed");
  - the store wording replaced with garbage;
  - a global-skills plan hidden from the replay.
- Recorded, not changed: while a store gap is open it also masks that case's later `problem fix` assertion, which `store-dedicated-checkouts` re-checks when it closes the gap. `capture-new-change-fixtures.py` builds its own environment, without the git-config isolation, but it runs no git.
