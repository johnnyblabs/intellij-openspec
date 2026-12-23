## 1. Evidence

- [x] 1.1 `scripts/capture-new-change-layout.py`: no config and no folders, `--schema` with a project schema, only `config.yml`, only `config.yaml`, an existing change, a refused name, a followed store missing its config or its folders
- [x] 1.2 Capture on 1.3.0, 1.4.1, 1.5.0, 1.6.0, 2.0.0 and 2.4.1

## 2. Port

- [x] 2.1 `ScaffoldingService.createEmptyChange` completes the resolved root from 1.5.0, after every check and in the same write command as the change, `openspec/changes/` included
- [x] 2.2 A contract test replays every case on each release through `createEmptyChange` and compares the tree with the capture's `after`

## 3. Docs

- [x] 3.1 `docs/cli-parity.md` (the Known gap becomes the rule; the new-change schema row), the fixtures README, CHANGELOG

## 4. Review findings

- [x] 4.1 The existing-change refusal runs after the name and schema checks, as `createChange` orders them (`NewChangeCompletesLayoutContractTest.testASchemaProblemIsReportedBeforeAnExistingChange`)
- [x] 4.2 The checks read the root and `changes/` from disk first (behind a cancellable progress), so a change or config written outside the IDE is refused or kept, never written over (`StoreRootPlatformTest.testAChangeTheCacheHasntSeenIsRefusedNotOverwritten`)
- [x] 4.3 A file where `changes/`, `specs/` or `changes/archive/` goes is refused before any write; the CLI fails there too, with mkdir's error, after creating the change
- [x] 4.4 A followed store with no config is refused and both trees are left as they were (`StoreRootPlatformTest.testANewChangeIsRefusedForAStoreWithNoConfig`)
- [x] 4.5 Not changed: a write that fails partway (a read-only folder) leaves what was written, as the CLI does; it is one command, so Undo removes it. The callers only forward the refusal's message, which `NewChangeActionTest` and `ProposeRunPanelTest` already show for other refusals, so no caller test was added
