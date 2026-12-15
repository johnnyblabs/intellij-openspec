## 1. Evidence

- [x] 1.1 `scripts/capture-config-schema-default.py`: 41 layouts on 1.3.0, 1.5.0, 1.13.0, 1.13.1, 2.2.0, 2.3.0, 2.4.0 and 2.4.1. Each `store:` form (an id, an unregistered id, maps, a number, a list, null, `""`, beside a `lifecycle:` block) beside `changes/`, beside `specs/` and config-only; store-metadata `specs/` and `changes/`; unusable `schema:` values; an empty schema beside a followed pointer and beside one the CLI can't follow. The store names its own schema. `new change`, `status --json`, `doctor` (from 1.5.0) and `update`, and where the change landed
- [x] 1.2 Fixtures README: the capture's section and table row

## 2. Inspection

- [x] 2.1 `ConfigValidationInspection`: the advisory's gate, "the CLI uses this config's schema": no `store:` key, or a release before 1.5.0, or a planning shape in the config's own `openspec/` folder by the resolver's rule; with no `schema:` key, and the 2.4 presets exemption unchanged
- [x] 2.2 The CLI's warning, as a WARNING on the key, for a `schema:` that isn't a non-empty string, wherever the config parses
- [x] 2.3 `OpenSpecFileUtil.hasPlanningShape` public, unchanged otherwise

## 3. Tests

- [x] 3.1 `ConfigSchemaDefaultContractTest` (platform suite `test`, reading the captured releases): the exact layout names per release; for each layout, the advisory exactly when the change landed in the project with `spec-driven` and the config has no `schema:` key; the schema warning exactly when some captured command printed it, apart from the recorded case; a syntax error only where the release can't read the config; layouts outside the test project's own `openspec/`
- [x] 3.2 Platform tests: no detected release follows the target release; a store pointer with presets on 2.4.1 and 2.3.0; the existing pointer-only tests rewritten as config-only folders
- [x] 3.3 Mutations through `scripts/mutation-check.py`: 17 run (the schema warning, its text, severity and placement, the quoted key, the release and planning-shape gates, the store-metadata rule, the presets exemption), all killed

## 4. Finish

- [x] 4.1 CHANGELOG, fixtures README, a `docs/cli-parity.md` row
- [x] 4.2 `change-review pr`; fix or record each finding here. The platform review and `/code-review` found nothing. Fixed:
  - The parity row now records the deliberate difference on 1.5.0–2.2.x and what isn't ported (`config.yml`, "not a valid YAML object", the `context`/`rules` warnings).
  - 2.2.0 captured, so `update`'s 2.3.0 change has both sides: 2.2.0's non-interactive `update` reads no config.
  - The CHANGELOG names the 1.5 floor, the 1.13.1 store-metadata rule and the 2.4 presets exception.
  - A quoted `"schema":` key gets the warning on its line.
  - Tests added for a list-valued `schema:` and a config that is a list.

  Recorded, not fixed:
  - The warning falls back to the file's first element when the root mapping is indented or in flow style (`{schema: 3}`): those configs are rare, and the warning still shows.
  - An interactive `update` on 2.1.x and 2.2.x, in a project that keeps its own skills, reads the config and would print the warning in the recorded bad-pointer case; the plugin's runs are non-interactive.
  - No layout combines presets with `store:`: that combination is held by `testAPointerAndPresetsBesideAPlanningTree`, from the two captured rules.
  - The 1.4.x cache entry is incomplete; 1.3.0 stands for the releases before stores.
- [x] 4.3 Full build and `openspec validate --all --strict`

## Recorded, not changed

- The inspection checks only `config.yaml`; the CLI also reads `config.yml` when there's no `config.yaml`. Pre-existing.
- On 1.5.0 through 2.2.x, a config-only folder with an unusable `schema:` and a pointer the CLI can't follow gets the schema warning, though no command prints it there: each stops on the pointer first. From 2.3.0 `update` prints it. Matching it would need the pointer and registry judged in the inspection.
- The CLI's "the declaration is ignored" warning for a pointer beside a planning tree isn't shown to the user (the root resolver logs it). Tracked as a follow-up.

## Plan gates

- `change-review plan`: the CLI-fidelity audit found the rule on-model. Folded in: wording (read but not followed; `classifyOpenSpecDir` is in `project-config.js`; "can't follow"), the 1.13.1 boundary and 1.13.0, `store: ""`, a pointer beside a `lifecycle:` block, the store's own schema, and the unusable `schema:` values. The re-audit of the revised plan found `doctor` and `update` read a followed pointer's own config: the warning isn't gated, and the capture runs both. The test plan moved the contract test to the platform suite and asked for the store-metadata layouts and the rewrite of the two pointer-only tests.
