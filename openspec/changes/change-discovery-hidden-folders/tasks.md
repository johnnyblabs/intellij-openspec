## 1. Capture

- [x] 1.1 `scripts/capture-change-discovery.py`: two cases in `fixtures/cli/<v>/change-discovery/cases.json` (a files map: git keeps neither `.DS_Store` nor an empty folder). `mixed` has an active change, a hidden one (`.draft`), one with no proposal, an archived change, a hidden archived folder (`.trash`), `.DS_Store` in the archive and a file in `changes/`; `archive-hidden-only` has only hidden archive entries. Each runs `list --json`, `list --archived --json` (the refusal recorded before 1.14.0) and `validate --all --json`, and `mixed` also `validate .draft --type change --json`, on 1.3.0, 1.5.0, 1.6.0, 1.7.0, 1.13.2, 1.14.0 and 2.3.0
- [x] 1.2 Fixtures README: the `change-discovery` section

## 2. Discovery

- [x] 2.1 `ChangeService`: the archived list drops hidden folders (`isHidden`, `hasArchivedChange`); the active list unchanged
- [x] 2.2 `BuiltInValidator.validateChanges`: skip what `validate --all` skips (`validatedByAll`: hidden, and before 1.6.0 no `proposal.md`, `ValidationRelease.CHANGES_WITHOUT_PROPOSAL`); `validateChange(name)` unchanged
- [x] 2.3 `GettingStartedPanel`: the project counts as used only when the archive holds an archived change; `OpenSpecListAction.listing` extracted for the test
- [x] 2.4 Tests:
  - `ChangeDiscoveryContractTest` (platform) replays both cases on every release: active list = `list --json`, archived list = `list --archived --json` from 1.14.0 (the refusal checked before), the changes validated = `validate --all --json`'s change items; the same tree on every release, an exact case set and count; the List action's output;
  - `BuiltInValidatorTest`: a hidden change skipped by the run over every change but validated by name; before 1.6.0 a change with no proposal skipped;
  - `GettingStartedPanelTest`: a hidden file, a hidden folder or a plain file alone in the archive leave the project unused; an archived change beside hidden entries makes it used

## 3. Parity inventory

- [x] 3.1 `docs/cli-parity.md`: a Ports row for change discovery (`list.js`, `commands/workflow/shared.js` `getAvailableChanges`, `utils/item-discovery.js`), and the validator row names `parsers/requirement-text.js` `extractRequirementBody` (unchanged 1.6.0–2.3.0) and `parsers/code-fence.js` (1.7.0 split out, 1.16.0 inline code)
- [x] 3.2 `CHANGELOG.md` Unreleased

## 4. Gates

Not fixed here (tracked separately): the Apply, Continue and Verify choosers offer a hidden change, which `status` and `instructions` reject on every release; a symlinked change folder (inferred, not captured).


- [x] 4.1 `change-review pr` (CLI-fidelity, test audit, code review, platform review; every finding fixed), 14 mutations all killed, the full build, `openspec validate --all --strict`; the PR waits for uiSmoke
