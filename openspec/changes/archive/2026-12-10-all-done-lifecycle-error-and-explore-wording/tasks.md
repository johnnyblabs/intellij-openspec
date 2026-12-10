## 1. Apply at all-done

- [x] 1.1 `ApplyState`: read `lifecycleError` (`message`, `issues`, `fix`) from `instructions apply --json`
- [x] 1.2 `ApplyGate.allDoneMessage(changeName, state)`: the CLI's instruction (the plugin's wording with no CLI), then for an error its message, the 2.3 consequence, up to three issues and the fix; HTML-escaped, joined with `<br>`
- [x] 1.3 `OpenSpecApplyAction`: at all-done, a warning when the apply state carries an error, whether or not a tool has the workflow; skip the `lifecycle actions` read then
- [x] 1.4 Tests:
  - `ApplyGateContractTest` replays every invalid case in `fixtures/cli/2.3.0/lifecycle/` (exact case set, minimum count), with `lifecycle-actions.json` as a second oracle, and checks the valid cases and older releases' all-done captures give the plain notice;
  - `ApplyActionStateTest` at all-done with `bad-mode`, with and without the workflow (a warning, no handoff, no delivery), on 2.2.0 (an info), and the existing all-done tests assert an info.

## 2. Explore wording

- [x] 2.1 `plugin.xml`: Explore and Explore This Change say they write no code and change artifacts only if the user asks or agrees
- [x] 2.2 `ExploreEntryPointsTest`: both descriptions; neither says "nothing is created"

## 3. Docs and gates

- [x] 3.1 `docs/feature-reference.md` Explore row (including 2.3's create actions) and Apply row; `CHANGELOG.md` Unreleased
- [x] 3.2 `change-review pr`, the mutations, the full build, `openspec validate --all --strict`; the PR waits for uiSmoke

## Recorded

- Mutations M1, M2 (a partial `lifecycleError`), M7 (no fix) and M11 (an unescaped change name) are covered by plugin-robustness tests in `ApplyGateContractTest`: no captured error lacks a message or fix, and change names are kebab-case.
- Not fixed, low severity: if `instructions apply` fails, Apply falls back to `tasks.md`, which carries no `lifecycleError`, so an invalid config isn't reported at all-done then. Inferred, not captured. The panel's own Apply reads no apply state; its full prompt already names an invalid config through `LifecycleNotice.applyGuidanceLine`.
