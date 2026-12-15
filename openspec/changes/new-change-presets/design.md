# Design

## Context

Upstream's rule is `choosePresetForNewChange` (CLI 2.4.0+, `dist/commands/workflow/shared.js`):
- `--preset` and `--schema` together fail with `preset_and_schema`.
- `--schema` uses no preset.
- Otherwise the CLI uses `--preset`, or the first name across `presets[].use` in the resolved root's `config.yaml` (else `config.yml`).

`new change` then takes the preset's schema ahead of `config.yaml`'s (captured: the default change gets `team-flow`, not the config's `spec-driven`). `instructions create` resolves the same way.

There is no `preset list` command. `lifecycle actions --json` names only presets that carry actions, and `instructions create --json` names only the one it used. `schemas --json` lists project and built-in schemas, never a collection's own.

Before any command runs, the CLI checks every linked preset, and downloads a repo collection if needed (`root-selection.js`, `prepareLinkedPresets`). That includes `new change --schema`. So a schema choice doesn't get around a broken or missing collection.

Upstream's templates never pass `--preset`:
- `new` and `propose` add `--schema` only when the user asks for one.
- `ff` never passes it.

`--preset` is a documented flag ("default: the first linked preset"). Offering it in a dialog is the plugin's equivalent of the user asking.

## Decisions

### The creation choice

There is one selector, built by `SchemaChoice` for New Change, Direct API Propose and the FF form. The FF form drops its own copy of the combo. A pure builder takes the inputs below and returns the items, the preselected item and any notice; `forProject` only gathers those inputs.

- Inputs: the linked preset names, whether `config.yaml` has a `presets` key, the schema names, the detected release, whether the CLI is available, and the Settings default schema.
- Each item is a value, not a parsed label:
  - **Default**: no flag;
  - **Preset(name)**: `--preset <name>`;
  - **Schema(name)**: `--schema <name>`.

`CliCommands.newChange` and `createInstructions` take that selection, so `new change` and the gate's read can't disagree.

| Project | CLI | Items | Preselected |
|---|---|---|---|
| links presets, names read | 2.4.0+ or undetected | the first preset, `team (default)`, as Default; each other preset, `other (preset)`; then each schema, `spec-driven (schema, no preset)` | Default |
| has a `presets` key, names unreadable | 2.4.0+ or undetected | `Default (first linked preset)`, then the schemas | Default |
| links presets | below 2.4.0, or no CLI | the schemas, as today, and the notice below | as today |
| no presets | any | the schemas, as today: shown only with several | the Settings default schema, else the first |

- **The selector's label.** It reads "Preset or schema:" when presets are offered, and "Schema:" otherwise. Its accessible name stays "Schema", so existing smoke journeys still find it.
- **The tooltip.** "The first preset linked in openspec/config.yaml is the default, as `openspec new change` uses it. A schema creates the change with no preset." The tooltip doesn't suggest a schema avoids a broken preset link, since the CLI checks the links either way.
- **The first preset passes no flag.** That's the command the agent's workflow runs.
- **A `presets` key whose names the plugin can't read still gets the Default item.** Falling back to schemas only would pass `--schema` and silently opt the change out of the preset. That is the bug this change fixes.
- **The Settings default schema doesn't win over a linked preset.** Upstream ranks the preset's schema ahead of `--schema` and of `config.schema`. Passing the Settings schema would opt the change out.
- **An undetected version counts as the target release,** as `CliArgs` resolves it, so every flag the selector offers resolves. On a target below 2.4.0 the selector offers schemas only and the notice says the version couldn't be read. Once the target is 2.4.x, an undetected binary that turns out to be 2.3 fails visibly on a non-default preset, with `unknown option '--preset'` (captured, exit 1). The Default item passes no flag and works on any release.

### The handoff input

A create flow that hands off to the agent appends the user's choice to its input, as it does for a name and schema today:
- a preset other than the default adds `preset: <name>`;
- a schema adds `schema: <name>`;
- the default adds nothing.

### Where the linked preset names come from

They come from the root the CLI resolves, which is the root `OpenSpecRootResolver` already tracks:
- a store, for a project whose `config.yaml` only points to one;
- the project, otherwise.

The names are read from that root's `config.yaml`, else `config.yml` (`RootResolver.configFileOf`). `ConfigYaml.linkedPresetNames` returns the `use` names of the root `presets` sequence, in order, flow or block style (`preset add` writes one merged link in flow style, above `schema:`). The read is lenient: a value it can't read gives no names. The CLI's own reader is strict and reports `preset_link_invalid` itself on `new change`, which the flows already show as a failed command.

A pointer config that also links presets is captured: every command fails with `preset_link_invalid`. The plugin doesn't read the pointer's links, so it offers what the store links. The command then fails with the CLI's own error, which names the fix.

### A config the plugin can't read yet

While the root is still resolving, or its config can't be read, nothing says no preset is linked. On 2.4+ the selector then starts with "Default (as OpenSpec chooses)", passing no flag, so `new change` picks a linked preset if there is one. A root with no config file links none. An empty or bare `presets:` links none either (captured: `presets-empty/`, `presets-null/`).

### The notice when presets won't apply

It never depends on the selector being shown.
- **Dialogs:** the comment row under the form.
- **FF form:** the status line, restored when a run ends.

The wording:
- **Below 2.4:** "This project links presets (team, other). OpenSpec 2.3.0 ignores them, so this change gets a schema, without the presets' rules or actions. Update OpenSpec to 2.4 or later to use them."
- **Without the CLI:** "This project links presets (team, other). Without OpenSpec, the plugin creates a plain change with a schema and none of the presets' rules or actions."

Past three names it says "and N more". It doesn't block. This is the CLI's own behaviour on 2.3, which the 2.3.0 captures show: exit 0, `schema:`, and no warning.

### Divergences, recorded in `docs/cli-parity.md`

- **The scaffold without the CLI.** `ScaffoldingService.createEmptyChange` writes `schema:`. It can't resolve a preset, because a repo collection is a checkout only the CLI downloads.
- **The gate's create read uses the same flag.** Upstream propose reads `instructions create --json` with no flag before it picks a schema. So the agent handles the default preset's `before` actions even for a `--schema` change, and the plugin's read is the more accurate one.
- **The flows offer presets the workflows don't.** Upstream's new, propose and ff templates never pass `--preset`. The default item matches them; the others are what `new change` accepts.
- **A pointer that links presets itself.** The selector offers the store's presets, and the CLI refuses every create from there with `preset_link_invalid`, naming the fix.
- **The handoff's `preset: <name>` hint.** No upstream new, propose or ff template mentions `--preset`, so nothing upstream reads this hint. An agent may still create the change with the default preset. The `schema:` hint the handoff already carries has the same standing: it is advice in the request, not a flag.

## Risks

- **A preset's schema that only its collection has.** `status`, `instructions <artifact> --change` and `instructions apply` resolve it from the change (captured). `templates --schema` and `schema which` fail on it by name (captured, exit 1). The plugin calls those two only for schemas `schemas --json` lists, so nothing breaks. The Explore context shows no schema for a change with `preset:` and no `schema:`. That gap is minor and out of scope.
- **Pre-existing, out of scope.** With no presets linked, preselecting the Settings schema and passing `--schema` overrides `config.yaml`'s `schema:`, which the agent's workflow wouldn't do. This is tracked separately.
- **The first command on a repo link may download the collection.** Creation already runs off the EDT with progress. A `repo:` link that isn't downloaded yet isn't captured, since capturing it needs network access; `lifecycle-presets/missing-collection` captures the local-path equivalent (`preset_collection_missing`).
