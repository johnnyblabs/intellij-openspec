# Proposal

## Why

From OpenSpec CLI 2.4.0, `openspec new change` uses the project's first linked preset by default (`presets:` in `openspec/config.yaml`). The change's `.openspec.yaml` then records `preset: <name>` and no `schema:`, and the change gets the preset's schema, context, rules and lifecycle actions:
- `--preset <name>` picks another linked preset.
- `--schema <name>` opts out of presets.
- Passing both fails with `preset_and_schema`.
- An unlinked name fails with `preset_not_linked`.

`instructions create` takes the same flags. Upstream's new and propose workflows add `--schema` only when the user asks for one, and ff never passes it.

The plugin does not follow this:
- **It drops the team's preset.** In a project with several schemas, New Change, Fast-Forward and Propose with Direct API preselect a schema and always pass `--schema`, so the change uses no preset. The agent's own workflow, run on the same project, would use one.
- **A preset's schema can't be chosen.** A preset can use a schema from its own collection that `schemas --json` doesn't list (captured: `team-flow`, which a plain `new change` gives over `config.yaml`'s `spec-driven`), so the schema list can't offer it.
- **Older CLIs ignore presets without a word.** On 2.3.x, or without the CLI, a project that links presets gets a plain `schema:` change and no preset at all, and the plugin doesn't say so.

## What Changes

- **Linked presets come first.** When the root the CLI resolves (the project, or the store its `config.yaml` points to) links presets and the CLI is 2.4.0 or later, the creation selector in New Change, Fast-Forward and Direct API Propose lists:
  - each linked preset, in `config.yaml` order, the first marked as the default;
  - then each schema, marked as a schema with no preset.

  It shows even when the project has only one schema. The default is preselected and passes neither flag, exactly as the agent's workflow does. Another preset passes `--preset <name>`, and a schema passes `--schema <name>`. The Settings default schema preselects a schema only when no presets are linked. A `presets` key whose names the plugin can't read still gets the default item, so the change never silently opts out.
- **The lifecycle gate reads the same choice.** `instructions create --json` gets the same `--preset` or `--schema` as `new change`, so the notice names the actions the created change would have.
- **A notice when presets won't apply.** When `config.yaml` links presets but the change will be made by a CLI below 2.4.0, or without the CLI, the dialog and the panel name the linked presets. They also say the change will get a schema and none of the presets' rules or actions. The selector then offers schemas only, as today.
- **Catalog.** `--preset` is recorded for `new change` and `instructions` from 2.4.0. `CliCommands.newChange` and `createInstructions` take the creation choice instead of a bare schema.
- **Deliberate divergences, recorded.** `docs/cli-parity.md` gains a row comparing the creation selector with `choosePresetForNewChange`, and records three divergences:
  - without the CLI, the plugin's own scaffold still writes `schema:`, because it can't read a preset collection;
  - the gate's create read passes the same flag as `new change`, where upstream propose reads with no flag;
  - the FF form offers a choice that upstream's ff doesn't.
- **Captures.** `capture-lifecycle.py --new-change-only` adds `new-change-presets/` on 2.3.0, 2.4.0 and 2.4.1. Each capture is one project linking two presets, one of them on a schema only its collection has, beside a project schema. It covers:
  - `new change` (JSON and text) with no flag, `--schema`, `--preset` (the first and another), both flags, and an unlinked name, with the `.openspec.yaml` each change gets;
  - `instructions create` with the same flags;
  - `--preset` on an artifact read;
  - `schemas --json`, `lifecycle actions --json`, `status` and an artifact read of a preset change, and `templates` and `schema which` on the collection's schema;
  - the config `preset add` writes;
  - a project pointing to a store that links presets, and a pointer that links presets itself (`preset_link_invalid`).

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `workflow`: New Change and Direct API Propose keep the project's linked preset by default, offer the other presets and the schemas, and say when presets won't apply.
- `ff-panel`: Fast-Forward's form does the same.

## Impact

- `dialogs/SchemaChoice` becomes the creation choice for every creating flow. `NewChangeDialog`, `ProposeChangeDialog` and the `WorkflowActionPanel` FF form use it.
- `util/CliCommands`, `util/CliFlags`, `util/ConfigYaml` (the linked preset names), `services/LifecycleGate` (the create read's input), `actions/OpenSpecNewChangeAction` and `OpenSpecProposeAction`.
- Tests:
  - a contract test over `new-change-presets/` on every captured release;
  - catalog pins;
  - dialog and panel tests for the default, `--preset` and `--schema` command lines and for the notice;
  - one uiSmoke journey.
- Docs: `docs/cli-parity.md`, `CHANGELOG.md`, the fixtures README.
