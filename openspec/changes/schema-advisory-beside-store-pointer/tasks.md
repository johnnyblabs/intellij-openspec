## 1. Evidence

- [x] 1.1 `scripts/capture-config-schema-default.py`: 40 layouts on 1.3.0, 1.5.0, 1.13.0, 1.13.1, 2.3.0, 2.4.0 and 2.4.1. Each `store:` form (an id, an unregistered id, maps, a number, a list, null, `""`, beside a `lifecycle:` block) beside `changes/`, beside `specs/` and config-only; store-metadata `specs/` and `changes/`; unusable `schema:` values; an empty schema beside a pointer. The store names its own schema. `new change`, then `status --json`, and where the change landed
- [ ] 1.2 Fixtures README: the capture's section and table row

## 2. Inspection

- [ ] 2.1 `ConfigValidationInspection`: one gate, "the CLI reads this config": no `store:` key, or a release before 1.5.0, or a planning shape in the config's own `openspec/` folder by the resolver's rule
- [ ] 2.2 Under that gate: the advisory for no `schema:` key (the 2.4 presets exemption unchanged); the CLI's warning, as a WARNING on the key, for a `schema:` that isn't a non-empty string
- [ ] 2.3 `OpenSpecFileUtil.hasPlanningShape` public, unchanged otherwise

## 3. Tests

- [ ] 3.1 `ConfigSchemaDefaultContractTest` (platform suite `test`, reading the captured releases): the exact layout names per release; for each layout, the advisory exactly when the change landed in the project with `spec-driven` and the config has no `schema:` key; the schema warning exactly when the CLI printed it; a syntax error only where the release can't read the config; layouts outside the test project's own `openspec/`
- [ ] 3.2 Platform tests: no detected release follows the target release; a store pointer with presets on 2.4.1 and 2.3.0; the existing pointer-only tests rewritten as config-only folders
- [ ] 3.3 Mutations through `scripts/mutation-check.py`; record any survivor's reason here

## 4. Finish

- [ ] 4.1 CHANGELOG
- [ ] 4.2 `change-review pr`; fix or record each finding here
- [ ] 4.3 Full build and `openspec validate --all --strict`

## Recorded, not changed

- The inspection checks only `config.yaml`; the CLI also reads `config.yml` when there's no `config.yaml`. Pre-existing.
- The CLI's "the declaration is ignored" warning for a pointer beside a planning tree isn't shown to the user (the root resolver logs it). Tracked as a follow-up.

## Plan gates

- `change-review plan`: the CLI-fidelity audit found the rule on-model. Folded in: wording (read but not followed; `classifyOpenSpecDir` is in `project-config.js`; "can't follow"), the 1.13.1 boundary and 1.13.0, `store: ""`, a pointer beside a `lifecycle:` block, the store's own schema, and the unusable `schema:` values. The test plan moved the contract test to the platform suite and asked for the store-metadata layouts and the rewrite of the two pointer-only tests.
