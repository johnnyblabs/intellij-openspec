## 1. Selector

- [x] 1.1 `ConfigYaml`: the config's schema as the CLI reads it (a non-empty string, kept as written, else `spec-driven`), parsed with the `lifecycle:` block apart from 2.3.0; `ConfigValidationInspection` uses the same rule for a usable value
- [x] 1.2 `CreationOptions.build`: in the schemas-only branch, the default first and preselected (named for that schema, or "as OpenSpec chooses" when the config is unknown, passing no flag), then the other schemas; a tooltip; the CLI's `Unknown schema` words as the notice when the default isn't listed and the root isn't a store; the Settings default no longer preselects
- [x] 1.3 `SchemaChoice.gather`: pass the config's schema and whether the root is a store
- [x] 1.4 Settings: the Default schema field's tooltip says it is what the built-in init writes

## 2. Scaffold

- [x] 2.1 `ScaffoldingService.createEmptyChange`: with no schema chosen, the config's schema, not the Settings default; refuse a name that can't be written and read back the same

## 3. Tests

- [x] 3.1 Capture `scripts/capture-new-change-schema.py` on eleven releases; a contract test holds the reader to the schema each captured `new change` recorded (or the name its `Unknown schema` error quotes), and the selector built from the captured list to the same, on every layout and release
- [x] 3.2 `CreationOptionsTest`, the selector tests (New Change, Fast-Forward, Propose) and the store root: items, preselection, flags, the notice; the presets branch unchanged; `NewChangeDialog.selectForTest` fails on an unknown label
- [x] 3.3 The scaffold test: the config's schema without the CLI, and the refused blank name
- [x] 3.4 Mutations through `scripts/mutation-check.py`: all 19 killed (the config reader, writable names, the default item, the store gate and its release, the undetected release, the `Available:` order, the on-disk exemption, the notice join, `storeRoot`'s two halves, the scaffold's config schema and refusal, and the `config.yml` fallback). `storeRoot` without its store check first survived; a plain-project control now kills it

## 4. Docs and checks

- [x] 4.1 CHANGELOG, `docs/cli-parity.md` (the port, and the unknown-schema difference without the CLI), `docs/feature-reference.md`, and the fixture index
- [x] 4.2 `openspec validate --all --strict`, the full build, and the maintainer's uiSmoke run
