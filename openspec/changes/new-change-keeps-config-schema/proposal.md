## Why

`openspec new change` with no `--schema` gives the change the project config's `schema:`, and `spec-driven` when the config has no usable one. Upstream's `new` and `propose` workflows pass `--schema` only when the user asks for a schema, and `ff` never passes it.

The plugin doesn't do this. In a project with several schemas and no presets that apply, New Change, Fast-Forward and Direct API Propose show a schema selector. It preselects the Settings default schema or, with none set, the first schema listed. Creating the change then always passes `--schema <that schema>`. `openspec schemas` lists schemas alphabetically, so a project whose `config.yaml` says `schema: beta-flow` and that also has `alpha-flow` gets its new changes on `alpha-flow` unless the user notices and changes the selection.

The plugin's own scaffold, used when the CLI isn't available, has the same problem from the other side: with no schema chosen, it uses the Settings default schema and then `spec-driven`, never `config.yaml`'s `schema:`.

## What Changes

- **The default first.** When the selector offers schemas only (no presets, or presets that won't apply), its first item is the default, and it is preselected. It names the schema the CLI will pick, for example `beta-flow (default)`, and passes no `--schema`. The other schemas follow, each passing `--schema`. A schema that is the default is listed once, as the default. A tooltip says where the default comes from.
- **Which schema the default names.** The default is the config's `schema:` when it is a non-empty string, kept exactly as written, and `spec-driven` otherwise. "Otherwise" means no key, no config, a null, empty, numeric, list or map value, a root that isn't a mapping, or a config that can't be parsed. It reads the config of the root the CLI resolves (`config.yaml`, else `config.yml`), and from 2.3.0 reads it with the `lifecycle:` block apart, as the CLI does. When the plugin can't read the config yet, the default says only that OpenSpec chooses. The config inspection's rule for a usable `schema:` value becomes the same shared reader.
- **A schema the CLI will refuse.** When the default names a schema that isn't among those listed, the selector shows the CLI's own error, `Unknown schema '<name>'. Available: …`, before the user creates the change. It doesn't do this where the root is a store on a release before 1.9.0, because those releases list the project's schemas there, not the store's. The notice says creating with the default will fail, and how to fix it.
- **The Settings default schema no longer preselects.** Upstream's `new` and `propose` workflows preserve the configured default and pass `--schema` only when the user asks for one. An IDE-local setting that silently overrides the committed `config.yaml` would give teammates different schemas. The setting keeps its other use: the schema the built-in init writes. Its tooltip says so.
- **The scaffold without the CLI.** With no schema chosen, it gives the change the schema the default names, as `new change` would, instead of the Settings default schema. It refuses a name it can't write as `schema: <name>` and read back the same (blank, space-padded, or YAML that reads as another value), which names no listed schema.
- **Unchanged.** A project with one schema shows no selector, as before, and the flows already pass no flag there. With linked presets that apply, the default preset stays preselected. The handoff to an agent's workflow adds no schema note for the default.

## Evidence

`scripts/capture-new-change-schema.py` captures 1.3.0, 1.4.1, 1.5.0, 1.8.0, 1.9.0, 1.13.0, 2.0.0, 2.2.0, 2.3.0, 2.4.0 and 2.4.1. Each run uses a project with three project-local schemas (`alpha-flow`, `beta-flow`, `zeta-flow`) under 27 config forms. Three more layouts add a fourth schema (an upper-case `Gamma-flow`, or a `broken-flow` whose `schema.yaml` isn't YAML), and two store layouts run from 1.5.0. For each it records `openspec schemas --json` and the `.openspec.yaml` that `new change` wrote with no flag.

- **The config's schema wins.** Every release gives the config's schema when it is a non-empty string, wherever it is listed. That includes `config.yml` when there is no `config.yaml`.
- **Anything else gives `spec-driven`.** That covers the other forms, including `~`, `0x10`, a map, a list root and an unparseable `config.yaml` beside a good `config.yml`. A value the CLI refuses also gets a warning.
- **A lifecycle alias.** Before 2.3.0 a `lifecycle:` alias makes the config unreadable, so the change gets `spec-driven`. From 2.3.0 it gets the config's schema.
- **Names the CLI refuses.** An unknown or padded name stops `new change` with `Unknown schema '…'. Available: …`. That includes `missing-flow`, `" "`, `"beta-flow "`, and `yes` and `on`, which YAML 1.2 reads as strings.
- **The list** from `openspec schemas --json` is sorted by name on every release (`localeCompare`), with built-in and project schemas mixed together. The `Available:` list in the error is sorted by code unit, so `Gamma-flow` comes first there and third in `schemas --json`.
- **Stores.** A followed store pointer gives the store's schema. Before 1.9.0 `openspec schemas` lists the project's schemas there, not the store's. A pointer beside a `changes/` folder is ignored, and the change gets the project's schema.

## What isn't covered

- **1.4.x workspace planning homes**, where the CLI's fallback is `workspace-planning`. The plugin doesn't resolve a workspace as a root.
- **The no-CLI scaffold and an unknown schema.** The scaffold has no authoritative schema list, so it doesn't refuse an unknown but otherwise well-formed config schema as the CLI does. It writes the name, as it already does for a schema picked by hand. This is recorded as a deliberate difference in `docs/cli-parity.md`.

## Capabilities

### New Capabilities

### Modified Capabilities

- `workflow`: a new requirement, "Creating a change keeps the project's schema", beside "Creating a change keeps the project's linked preset".

## Impact

- `util/CreationOptions` (the items, preselection, tooltip and notice), `dialogs/SchemaChoice` (gathers the config's schema), `scaffolding/ScaffoldingService.createEmptyChange` (the default without a CLI), a config schema reader in `ConfigYaml` shared with `ConfigValidationInspection`, and the Settings Default schema field's tooltip.
- The New Change dialog, the Fast-Forward form and Direct API Propose show the new default item. These are UI changes, so the PR waits for uiSmoke.
- Tests: a contract test over the new capture, `CreationOptionsTest`, the selector and scaffold tests.
