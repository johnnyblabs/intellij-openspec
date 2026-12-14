# Tasks

## 1. Capture scripts (no fixtures yet: the build stays green)

- [ ] 1.1 Add 2.4.0 and 2.4.1 to every capture script that lists its releases: `capture-validator-rules`, `capture-machine-homes`, `capture-profile-migration`, `capture-skills-scope`, `capture-scope-verdicts`, `capture-install-picker`, `capture-skill-lookup`, `capture-bulk-archive-template`, `capture-store-root` (defaults), `capture-lifecycle`, `capture-config-yaml`, `capture-change-discovery`, `capture-task-progress`, `capture-update-migration-fixtures`, `capture-nested-archive-fixture`; check the documented set of each argument-driven script (`capture-update-dry-run-fixtures`, `capture-spec-retirement`, `capture-router-references`, `capture-released-fingerprints`, `capture-2x-skill-fingerprints`, `capture-help-sweep`, `capture-workflow-invocations`, `capture-archive-fixtures`, `capture-new-change-fixtures`, `capture-machine-wide`)
- [ ] 1.2 Logic the existing families need on 2.4: the help sweep's `COMMANDS` gains `preset`; the update-migration script's release tuples and per-release checks gain their 2.4 rules; the new-change script runs each release's own binary with stdin closed; `isolated_env` sets `GIT_CONFIG_NOSYSTEM=1` and `GIT_CONFIG_GLOBAL=/dev/null`
- [ ] 1.3 (lands with the 2.4 help captures, in section 2's commit) `CliFlags`: `preset` (add/update/extract), `store bind`/`unbind`, `--preset` on `new change` and on `instructions create` only (upstream refuses it on other artifacts), since 2.4.0; the 2.4.1 meaning of `init`/`update --force` (discards global skill edits)

## 2. Captures, rows and gaps (one commit: tests read several families, so the 2.4 captures, the flag entries, the regenerated fingerprints, the rows and the gaps land together)

- [ ] 2.1 `KnownGapsTest`: register the closers (an unused closer is allowed: each later change deletes its entries and may leave none); a case-exists branch for each family a gap is recorded in; a check that every `GAPS` family is passed to `KnownGaps.check` somewhere, and a gap's value carrying a fragment its failure message must contain, each with an in-memory self-test (they pass trivially while `GAPS` is empty)
- [ ] 2.2 Run every capture for 2.4.0 and 2.4.1 from the capture cache (machine-homes after skills-scope), including the update plan for a project that keeps its own skills (replayed by name in `UpdateMigrationTest`'s exact case set); no capture leaks a machine path; record each family in the fixtures README
- [ ] 2.3 Regenerate the released-skill and router-reference fingerprints from 2.4.0 and 2.4.1
- [ ] 2.4 Add the 2.4.0 and 2.4.1 rows of every per-release table (`UpdatePlanContractTest.CASE_COUNT`, `AiToolDetectionContractTest.CASE_COUNT`, `AiToolRegistryContractTest.TOOL_COUNT`, `MachineHomesContractTest.SKILLS_PACKAGE`, `SkillLookupContractTest.CASES`, `LifecycleBlockConfigParseContractTest.DIFFERENT`, `UpdateMigrationTest.CASES`, `UpdateMigrationAtRiskContractTest.UNEDITED_2X_PLANNED` with a new "add a row" guard) and raise the exact counts the new captures change
- [ ] 2.5 Wrap each 2.4 divergence per case in `KnownGaps.check` with its closer, as one `DynamicTest` per release and case, keeping count and case-set asserts outside the wrapped body; band (`atLeast`/`below`) only where the CLI itself changed and the plugin already follows it; never skip a divergence

## 3. Newest-release pins

- [ ] 3.1 In each re-captured family, turn every literal that means "the newest release" into a bound from the release the behaviour arrived in (the router at-risk tests' hard-coded `2.2.0`/`2.3.0` ids, `MachineToolMarkersContractTest.NEWEST`, the lifecycle tests, `ChangeDiscoveryContractTest`'s newest cases, and the rest of the plan's candidate list), each with any gap it exposes; a literal that stays a sample says why

## 4. Proof

- [ ] 4.1 Poisoned trial in a scratch worktree: a zeroed `2.99.0` copy of `2.4.1` (and its archive and bulk-archive folders) fails every lookup site and every table guard; a `GAPS` entry moved onto a passing case fails with "gap fixed"
- [ ] 4.2 Mutations through `scripts/mutation-check.py`: the gap check inverted, swallowing crashes or ignoring its message fragment; the every-family-reaches-a-check check off; the router fingerprint check always true, the note check ignoring its code, each new `CliFlags` entry's release moved, and, for each gap recorded, a fixture mutation that makes the plugin match (it must report "gap fixed")
- [ ] 4.3 Run `./gradlew build` and `openspec validate --all --strict`; both pass

## Scope

- New scenario families (presets, store checkouts and bindings, the global-skill guard on update and init, the saved init scope, the preset-only retire marker, migrations from 2.3.0) are captured by the change that handles each, so each family lands with its replay and its fix. Their scenario lists, from the plan-gate audit, are on each change's tracker entry.
