## 1. Resolver

- [ ] 1.1 `RootResolver`: beside a planning tree, from 1.5.0, record a refused `store:` value (`non_string`, `invalid_map`) on the resolution, with the release's reason, as an accepted one is recorded; an unparseable config stays as it is
- [ ] 1.2 `RootProvenance`: hint and notification text for a refused value; `OpenSpecRootResolver` notifies once on the way into either ignored state
- [ ] 1.3 `SpecTreeModel`: the tree shows the refused-value hint

## 2. Config editor

- [ ] 2.1 `ConfigValidationInspection`: WARNING on the `store:` key beside a planning tree, from 1.5.0, by the resolver's planning-shape rule, with the accepted or refused wording

## 3. Tests

- [ ] 3.1 Contract test over the `config-schema-default` captures: for every `store:` layout and release, the plugin marks and hints exactly where the CLI printed either warning, and with the refused value's reason as the CLI printed it
- [ ] 3.2 Behavioural tests for the tree hint, the once-only notification, and the editor warning
- [ ] 3.3 Mutations through `scripts/mutation-check.py`; survivors recorded here

## 4. Docs and checks

- [ ] 4.1 CHANGELOG, `docs/cli-parity.md`, and any user doc that describes the ignored-pointer hint
- [ ] 4.2 `openspec validate --all --strict`, the full build, and the maintainer's uiSmoke run
