# Tasks

## 1. Wording

- [ ] 1.1 Change Archive's description in `plugin.xml` to "Archive a completed change, optionally syncing its specs into the main specs"; verify with a test that reads the registered action's description and checks it doesn't promise to update the main specs
- [ ] 1.2 Change `SpecPreviewRenderer.DELTA_LEGEND` to open "When the plugin merges these deltas:" and keep the four operations; verify with the existing legend tests (`ValidationLineContractTest`, `ChangeValidationLinePanelTest`) and an assertion on the new opening
- [ ] 1.3 Change `ArchiveSyncPrompt`'s message to say the change has delta specs, that Sync and Archive merges them, and that Archive Without Syncing is the choice once they're in the main specs; verify with the prompt's message tests

## 2. Record the stance

- [ ] 2.1 In `docs/cli-parity.md`, add 2.3.0 to the archive-merge port row's release changes ("help marks the deterministic merge as maintenance mode; merge unchanged", citing `archive-2.3.0`), and add a watch entry naming `CliArchiveMerge`, `SpecMerge` and the archive corpus as the surface to re-check if upstream drops or changes the merge; verify `DocumentationHygieneTest` and `InventoryContractTest` pass
- [ ] 2.2 Record as a tracker follow-up (vendor-neutral here): capture what the CLI's archive does with a change already synced, then decide whether the prompt tells that case apart as upstream's archive workflow does
- [ ] 2.3 Check every other Archive, Sync Specs and Bulk Archive text (`ArchiveSyncPrompt`, the workflow panel, Getting Started, `docs/feature-reference.md`, `README.md`) against the new wording and fix any that promises a spec update on every archive

## 3. Integration

- [ ] 3.1 Update `CHANGELOG.md`; verify `DocumentationHygieneTest` passes
- [ ] 3.2 Run `./gradlew build` and `openspec validate --all --strict`; both pass
- [ ] 3.3 Run uiSmoke (an action's presentation and the tool window change) and merge only after it reports green
