## 1. Resolver

- [x] 1.1 `RootResolver`: beside a planning tree, from 1.5.0, record a refused `store:` value (`non_string`, `invalid_map`) on the resolution, with `doctor`'s reason for the release, and carry `readProjectConfig`'s warning as the accepted one's is carried; an unparseable config stays as it is
- [x] 1.2 `RootProvenance`: hint and notification text for a refused value; `OpenSpecRootResolver` notifies once on the way into either ignored state, and again when it turns between them, with an action that opens `config.yaml` at the key
- [x] 1.3 `SpecTreeModel`: the tree shows the refused-value hint (through `RootProvenance.ignoredPointerText`, unchanged in the tree)

## 2. Config editor

- [x] 2.1 `ConfigValidationInspection`: WARNING on the `store:` key beside a planning tree, from 1.5.0, by the resolver's planning-shape rule, with the CLI's run-time warning for the release

## 3. Tests

- [x] 3.1 Captures: the 2.4.0 map form's other edges, a refused value beside a store kept at `specs/`, and an unparseable config with no `store:` key, re-captured on all eight releases; `IgnoredStorePointerContractTest` holds the resolver's warning to what `new change` printed and its id or reason to what `doctor` gave, and `ConfigSchemaDefaultContractTest` holds the editor's warning to what `new change` printed, on every layout and release
- [x] 3.2 Behavioural tests for the tree hint, the notification (once, again on a turn, its action at the key), the editor warning's text, severity and line, and the releases before store pointers
- [x] 3.3 Mutations through `scripts/mutation-check.py`: 17, all killed. Removing `storeKey`'s unparseable guard first survived, because the inspection stops at the YAML error before reading the key; `RootResolverTest.storeKeyReadsTheKeyAsTheReleaseDoes` now pins that method's own contract and kills it

## 4. Docs and checks

- [x] 4.1 CHANGELOG, `docs/cli-parity.md` (the port, the 2.4.0 release change, two deliberate differences), `docs/feature-reference.md`, and the fixture index
- [ ] 4.2 `openspec validate --all --strict`, the full build, and the maintainer's uiSmoke run
