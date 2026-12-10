# Tasks

## 1. Wording

- [x] 1.1 Change Archive's description in `plugin.xml` to "Archive a completed change, optionally syncing its specs into the main specs"; verify with a test that reads the registered action's description and checks it doesn't promise to update the main specs
- [x] 1.2 Change `SpecPreviewRenderer.DELTA_LEGEND` to open "When the plugin merges these deltas:" and keep the four operations; verify with the existing legend tests (`ValidationLineContractTest`, `ChangeValidationLinePanelTest`) and an assertion on the new opening
- [x] 1.3 Change `ArchiveSyncPrompt`'s title to "Archive With Delta Specs" and its message to say the change has delta specs, that Sync and Archive merges them, and that Archive Without Syncing is the choice once they're in the main specs; verify with the prompt's message tests

## 2. Record the stance

- [x] 2.1 In `docs/cli-parity.md`, add 2.3.0 to the archive-merge port row's release changes ("help marks the deterministic merge as maintenance mode; merge unchanged", citing `archive-2.3.0`), and add a watch entry naming `CliArchiveMerge`, `SpecMerge` and the archive corpus as the surface to re-check if upstream drops or changes the merge; verify `DocumentationHygieneTest` and `InventoryContractTest` pass
- [x] 2.2 Record as a tracker follow-up (vendor-neutral here): capture what the CLI's archive does with a change already synced, and with a sync-blocked capability (a MODIFIED or RENAMED delta against a missing main spec, or a REMOVED-only delta without `retire_capabilities`), then decide whether the prompt tells those cases apart as upstream's archive workflow does ("Archive now" / "Sync anyway"; only "Archive without syncing" / "Cancel")
- [x] 2.3 Check every other Archive, Sync Specs and Bulk Archive text (`ArchiveSyncPrompt`, the workflow panel, Getting Started, `docs/feature-reference.md`, `README.md`) against the new wording and fix any that promises a spec update on every archive

## 3. Integration

- [x] 3.1 Update `CHANGELOG.md`; verify `DocumentationHygieneTest` passes
- [x] 3.2 Run `./gradlew build` and `openspec validate --all --strict`; both pass
- [x] 3.3 Run uiSmoke (an action's presentation and the tool window change) and merge only after it reports green

## Review

- `change-review pr` findings fixed:
  - the dialog's title is now checked through a seam in `choose`, with the message and the three choices;
  - the parity doc names the archive corpus by its first and last release, and its specs-apply row lists `archive-2.3.0`;
  - the Known-gaps row says the already-synced case is captured (the CLI archives it, reporting the specs already in sync, on every captured release but 1.5.0 and 1.6.0) and only the sync-blocked case isn't;
  - a stale feature-reference sentence was removed;
  - the requirement keeps why Bulk Archive takes a single change;
  - the description test states its capture precondition.
- Mutation run (`scripts/mutation-check.py`, 6 mutations: description, legend, message, title value, the already-merged hint, the dialog's use of the title): all killed, after the last got its test.
- Not changed, with reasons:
  - two scenario titles ("Archive guard with unsynced delta specs", "Archive guard — Sync First") keep their names, because archive can't rename a scenario of a kept requirement; their bodies describe the code;
  - the legend's "MODIFIED replaces the whole requirement, so keep its scenarios" stays: from 1.14.0 the CLI refuses a block that drops scenarios rather than dropping them, and the advice holds either way.
