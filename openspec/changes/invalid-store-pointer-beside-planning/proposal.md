# Proposal

## Why

From 1.5.0 the CLI reads the project config's `store:` key but doesn't follow it from an `openspec/` folder that has a `specs/` or `changes/` folder. It says so in one of two ways (`root-selection.js`, `project-config.js` `readProjectConfig`), as the `config-schema-default` captures on 1.5.0, 1.13.0, 1.13.1, 2.2.0, 2.3.0, 2.4.0 and 2.4.1 show:

- **A value the release accepts** (any string id, an empty one included, and from 2.4.0 a map of `id` and an optional `checkout`): `new change`, `status` and `doctor` print "Warning: <file> declares store '<id>', but this directory is a real OpenSpec root; the declaration is ignored."
- **A value the release refuses** (a number, a list, no value (`store:` alone), a map before 2.4.0, and from 2.4.0 a map with another key or another `checkout`): `new change` and `doctor`, and from 2.3.0 `update`, print "Warning: ignoring invalid store: field in <file> (must be a single store id string)." From 2.4.0 the parenthesis reads "(must be a store id, or a map with id and checkout)."

Either way the run stays in the project.

The plugin resolves the same local root. For an accepted value the Browse tree already shows a hint that the store is ignored, and the plugin notifies once when that starts. For a refused value the resolver drops the pointer without a word: no hint, no notification, nothing in the config editor. A user who meant their planning to live in a store, but wrote the key in a form their release doesn't take, sees their work land in the project with no explanation. The config editor says nothing in either case, though it is where the key is written and fixed.

## What Changes

- **A refused value is shown, like an accepted one.** Beside a planning tree, from 1.5.0, a `store:` value the followed release refuses gets the Browse tree hint and the notification an accepted one gets, with the reason `openspec doctor` gives for that release (its `root_pointer_invalid` diagnostic, which the plugin already ports for a config-only folder). The notification comes once when the state begins, and again only when it turns between an accepted and a refused value; it offers to open `config.yaml` at the key.
- **The config editor marks the `store:` key.** Beside a planning tree, from 1.5.0, the config inspection marks the `store:` key with a WARNING carrying the CLI's run-time warning for the followed release, word for word except that the `Warning:` prefix is dropped (the severity says it) and the file is named `openspec/config.yaml` rather than by its absolute path. `doctor` rates both cases as warnings, and no run fails on them. Before 1.5.0 `store:` is an unknown key and nothing is marked. In a config-only folder nothing changes: a refused value already stops the run, and the plugin already shows that as a store problem.
- **What isn't covered.** A config the CLI can't parse at all (before 2.3.0, one whose `lifecycle:` block fails too) gets "could not parse … ignoring it" from `new change` instead; the inspection already marks that as a YAML syntax error. `doctor` calls such a config an unusable store pointer, even with no `store:` key; the plugin doesn't repeat that, and `docs/cli-parity.md` records it. Only `new change`, `status`, `doctor` and `update` are captured, so nothing here claims what other commands print.
- **Captures.** `scripts/capture-config-schema-default.py` gains the 2.4.0 map form's other edges (a shared checkout, another checkout, an empty checkout, a numeric id, a missing id) a refused value beside a store kept at `specs/`, and a config the CLI can't parse with no `store:` key, on all eight releases.
- **Docs.** The CHANGELOG records the fix; `docs/cli-parity.md` records the port and its two deliberate differences; `docs/feature-reference.md` describes the hint, notification and editor warning.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `openspec-root-resolution`: an ignored store pointer is shown for a value the release refuses, not only for one it accepts.
- `validation`: the config editor marks a `store:` key the CLI ignores.

## Impact

- `root/RootResolver`, `root/RootResolution`, `root/RootProvenance`, `root/OpenSpecRootResolver` (the notification), `toolwindow/SpecTreeModel` (the hint), `validation/ConfigValidationInspection`.
- Tests replay the `config-schema-default` captures, re-captured with the added forms (58 layouts on each of 8 releases).
- No platform-compatibility change: the inspection and the tree use APIs the plugin already uses, so it stays within IntelliJ IDEA 2024.2 and later.
- A UI change (the tree hint, a notification, an editor warning): it waits for the maintainer's uiSmoke run.
- Pre-existing, found by the CLI-fidelity audit of an earlier change; tracked in the linked issue.
