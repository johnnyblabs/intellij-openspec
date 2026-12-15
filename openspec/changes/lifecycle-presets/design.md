# Design

## What the captures show (2.4.0 and 2.4.1 agree; 2.3.0 is the baseline)

| Case | `lifecycle actions --json` | `instructions create` | `create --schema` | `archive` (schema change) | `archive` (preset change) |
|---|---|---|---|---|---|
| preset with actions + project block | `hooks` (project) + `presets:[{team, hooks}]`, exit 0 | preset `team`; before = team-check, overlap-check | project only | project only | team-notes, then the project's |
| preset only, no project block | `hooks: []` + `presets:[{team, hooks}]` | preset's actions | none | none | preset's actions |
| preset without lifecycle, or actions without triggers | `presets: []` (key present) | project only (`preset` still named) | project only | project only | project only |
| two presets | both, in link order | **first** linked preset only | project only | project only | the change's preset |
| first linked preset has no lifecycle | `presets: [team]` only | preset `plain`: project only | project only | project only | the change's preset |
| shared action id | `presets:[{team, error}]`, project `hooks` intact, exit 0 | `lifecycleError` | project only | project only | `lifecycleError` |
| invalid preset block | `presets:[{team, error}]`, exit 0 | `lifecycleError` | project only | project only | `lifecycleError` |
| invalid project block | `invalid_lifecycle_config`, exit 1, no `presets` | `lifecycleError` | `lifecycleError` | `lifecycleError` | `lifecycleError` |
| missing collection | `preset_collection_missing`, exit 1 | exit 1, same code | same | same | same |

**More from the captures:**
- **`--at <hook>`** gives `presets:[{name, actions}|{name, error}]`, filtered to that hook.
- **The text output** prints `Preset: <name>` after the project's hooks, then the preset's hooks, or `Error:` lines and a `Fix:` line.
- **`preset-apply-completed`:** the preset change's `instructions apply` gains `completed: [team-handover]`, and the schema change's read doesn't.
- **The direct commands:**
  - a plain `new change` records the first linked preset (`preset: plain` when that one has no lifecycle);
  - `new change --schema` records the schema and no preset;
  - `archive` of the preset change succeeds even when the preset's lifecycle can't be used (a shared id or an invalid block);
  - with a missing collection, all three exit 1.
- **On 2.3.0:**
  - `presets:` is ignored and `preset` is an unknown command;
  - `instructions apply` for a `preset:`-only change fails on its metadata (exit 1), while `instructions archive` for it answers with the project's actions;
  - `instructions create --schema` is an artifact read that asks for `--change` (`dist/cli/index.js:745`).

## Decisions

### The gate reads the per-operation input for the plugin's own command, on 2.4+

Which preset applies depends on the flow:
- **create** uses the first *linked* preset, which `presets[]` can't name: `first-preset-without-lifecycle` lists only `team`, yet create uses `plain`;
- **archive** uses the change's own `preset:`.

Rebuilding that from `presets[]` would mean re-implementing upstream's choice (the config's `presets:` order, `--schema`, the change's metadata) and its merge (the preset's triggers first, then the project's; a shared id is an error only for the flows that use that preset).

`instructions create|archive --json` return exactly that answer. It is also what the agent's workflows read (`Take lifecycle actions only from the … archive-inputs read, never from openspec lifecycle actions`). So the gate reads them:
- **create** passes `--schema` exactly when the plugin's `new change` will;
- **archive** passes the change.

The notice then names what the direct command the plugin is about to run would have applied. The captured `new change` metadata proves the create read and the command agree on the preset.

**Considered and rejected:** re-deriving from `presets[]` plus the config and metadata. It duplicates upstream logic in a third place, and it is wrong for an unlisted first preset.

### New Change's schema is a separate change

In a project with several schemas, the plugin's New Change, Propose and Fast-Forward always pass the selected schema (`SchemaChoice`). On 2.4, that means no preset, whereas upstream's create workflows omit `--schema` unless the user asks for one.

Making New Change keep the project's linked preset is a separate tracked change. Here, the gate reads with whatever the flow passes, so it stays consistent with the command before and after that change.

### Naming where an action comes from

Every action shown was added by the user's own config or by a preset they linked, but a preset's action isn't in their `config.yaml`. When the per-operation read names a `preset` and lists actions, the gate also reads `lifecycle actions --json` and marks the actions in that preset's own list for the same hook: "team-notes (preset team)".

Ids are unique across a preset and the project, since a shared id is an error, so the match is exact. If that second read fails, the titles show unmarked. This costs one extra CLI run, and only in a project with a preset in use.

### An invalid config, worded for its source

A `lifecycleError` on 2.4 has one of two sources, and its message alone doesn't tell them apart: the shared-id error also names the project's `config.yaml`. So on a `lifecycleError` the gate also reads `lifecycle actions` (the same read the preset marks use):
- **an `error` on the preset the per-operation read names** stops only the changes that use that preset, and the notice says so. Bulk Archive is the exception: upstream's bulk-archive applies the one change it reads to the whole batch, so its notice says the batch stops;
- **an `invalid_lifecycle_config` answer** means the project's own block, which stops every workflow (every per-operation read loads it). It keeps the general wording, as does a second read that fails.

2.3 has no presets, so it always uses the general wording.

### Bulk Archive reads one change, as upstream does

Upstream's bulk-archive workflow reads `instructions archive` once, for "one selected change", and applies its `lifecycle` to the whole batch. The plugin reads the first selected change.

With mixed presets in a batch, that can name another change's preset actions. This is upstream's model, and it is recorded as an internal defect note, not filed upstream.

### 2.3.x keeps `lifecycle actions`

2.3 has no presets, and `instructions create --schema` doesn't reach the create read there. The gate's 2.3 path is unchanged. The split sits on `CliVersion.atLeast(…, "2.4.0")` in `LifecycleGate`. `CliFlags` records `--schema` on `instructions` from 1.3.0, as every release's help shows; the create builder itself is offered from 2.4.0 (`@OfferedOn`).

### Apply reads `instructions apply`

`ApplyState` already parses `instructions apply --json` for its state and `lifecycleError`, and now keeps `lifecycle` too:
- **The Apply action's all-done handoff** uses the change's own merged `completed` actions, with no second CLI run.
- **The panel's full apply prompt** has no `ApplyState`, so it runs `instructions apply` instead of `lifecycle actions`. That is the same count of runs, but the right preset.

On 2.3, `instructions apply` carries the project's lifecycle the same way (the `lifecycle-apply/` captures).

### The tree shows every linked preset

The node shows what is configured, not what one flow skips, so it uses `lifecycle actions`' `presets`: all of them, errors included, in the CLI's order and labels.
- **Order:** each preset child sits after the project's hooks, or first when the project has none.
- **Errors:** a preset error is a warning row under its preset, labelled as the CLI's text output labels it (`Error: <issue>`). Its preset child is expanded when the error first shows. Unlike the project's own `invalid_lifecycle_config`, it doesn't empty the node.
- **The error row opens nothing.** The file the CLI names is in the collection, which may be a downloaded copy the user shouldn't edit. Its preview gives the CLI's issues and fix verbatim, and the fix says where to change it.
- **The prefilter.** The tree skips the CLI run when no config holds a `lifecycle` key. It now also runs when a config holds a `presets` key, or a preset-only project would show nothing.
- **The node's preview** says presets can add actions.

### Failures stay quiet

`preset_collection_missing` and any other failure of the per-operation read count as no notice, as upstream's workflows treat a failed lookup ("continue … with no lifecycle actions"). The direct command then fails with the CLI's own error, which the flows already show. In the tree, the same failure leaves no node, as any non-lifecycle failure does today.

## Upstream defect notes (internal, not filed)

- **The create workflows** read `instructions create` with no `--schema`, and may then run `new change --schema X`. The agent then handles, or stops on, the first preset's create actions for a change that uses no preset.
- **The bulk-archive workflow** applies one change's `lifecycle` to every change in the batch, even when their presets differ.

## Not captured

- **A git-hosted (`repo:`) preset collection.** It needs a network download. Its `lifecycle actions` shape comes from the same code path (`readPresetLifecycle` shows `<file> in <repo>`), and only the paths in its messages differ, which the plugin shows verbatim.
- **`new change --preset <name>`.** The plugin never passes `--preset`.
- **Presets in a store's config.** The store's `config.yaml` decides which presets are linked (`root-selection.js`). The plugin shows the CLI's answer for the root it reports, and its own prefilter reads the same config files as for the `lifecycle` key. There is no plugin-side preset resolution to prove.

## Risks

- **An `instructions archive` read can fail for reasons outside the lifecycle**, such as a change metadata error, where `lifecycle actions` would have answered. On 2.4+, such a change then gets no notice. That matches upstream's workflows, which proceed without actions on a failed lookup.
- **A preset project pays one extra CLI run per gated flow** for the origin marks, or for the wording of an invalid config.
- **With a schema picked, a create handoff isn't exact.** The agent's create workflows read `instructions create` with no `--schema`, so after a handoff the agent may handle, or stop on, the first preset's create actions, which the plugin's notice didn't name. That is the first upstream defect note above.
