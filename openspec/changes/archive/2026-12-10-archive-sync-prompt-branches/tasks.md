## 1. Captures

- [x] 1.1 `scripts/capture-archive-fixtures.py`: a case `meta` field; cases `new-cap-removed-only` and `new-cap-removed-only-retiring`, captured on every archive release (1.3.0–2.3.0)

## 2. Assessment and prompt

- [x] 2.1 `SpecSyncService.assess(change)`: `SyncAssessment` (needs sync, blocked with reasons, already synced; the retiring capabilities), from one `computeSync`
- [x] 2.2 `ArchiveSyncPrompt.choose(project, change, hasDeltaSpecs, assessment)`: the three questions and their buttons; the same `TRUE`/`FALSE`/`null` result
- [x] 2.3 The three callers pass the assessment instead of `retiringCapabilities`

## 3. Tests

- [x] 3.1 A contract test: the plugin's assessment for every captured archive case (all releases) agrees with the CLI's outcome: blocked cases are refused by the CLI, already-synced cases print "already in sync" or archive with no spec change, needs-sync cases change a main spec
- [x] 3.2 `ArchiveSyncPromptTest`: each state's message and buttons and the result each button gives
- [x] 3.3 The callers' behavioural tests: a blocked change offers no sync; an already-synced change's Archive Now skips the sync

## 4. Docs and gates

- [x] 4.1 `docs/cli-parity.md` (close the Known-gaps row, the archive row's captures), `docs/feature-reference.md`, `CHANGELOG.md`
- [x] 4.2 `change-review pr`, the mutations, the full build, `openspec validate --all --strict`; the PR waits for uiSmoke

## Recorded

- Deliberate differences, in `docs/cli-parity.md`:
  - the question applies on every release, where the workflow's three-way question starts at 1.13.1;
  - below 1.7 nothing reads as already synced;
  - a delta with no requirement the merge can read is left to the CLI's validation rather than called sync-blocked.
- The test plan's suggested mutation "retiring ignores marker" (SpecMerge's `marker.declared()`) is covered by the contract test: `new-cap-removed-only` on 1.8+ would read as already synced.
- From the PR review, fixed: Sync Specs could write an empty spec for an already-retired capability with a CLI (`fromCli` now projects nothing for a capability never written, as the plugin's merge does; the contract test checks that an already-synced change gives Sync Specs nothing to write through both merges). The needs-sync question shows OpenSpec's refusal when the sync would be refused, and keeps the "already merged" hint there. A new capture, `modified-already-applied`, pins the 1.7 boundary for the common Sync Specs case.
- Not changed, recorded:
  - The workflow's warnings for an already-retired capability ("nothing left to remove") and for REMOVED beside ADDED on a new spec ("will be ignored") aren't repeated in the question. The sync preview shows the CLI's warning.
  - A capability is blocked by its REMOVED-only delta only when the merge's refusal is attributed to it (`refusalOwner`). Two capabilities refused together could show the other as needs sync. Inferred, not captured.
  - The "Add retire_capabilities" offer (`RetireMarkerFix`) no longer counts a capability with no main spec as retiring, because nothing is deleted. The workflow offers no marker there either; Archive Without Syncing is the way on.
  - The three callers pass `assess()` through in one line. Their wiring is held by `ArchiveOffEdtHygieneTest`, by `ArchiveButtonsLifecycleTest` (the question each assessment gives) and by `SyncAssessmentPlatformTest` (`assess` on disk). A mutation replacing a caller's `assess` result with `NONE` survives these, and is left to the maintainer's uiSmoke run.
