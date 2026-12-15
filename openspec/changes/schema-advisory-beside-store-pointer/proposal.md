# Proposal

## Why

The config inspection marks an `openspec/config.yaml` with no `schema:` with an advisory: "OpenSpec config.yaml has no 'schema' field; it defaults to 'spec-driven' — add one to be explicit". It skips the advisory whenever the config has a `store:` key, on the grounds that the store's own config sets the schema.

The CLI follows `store:` only from an `openspec/` folder with no planning shape, meaning no `specs/` or `changes/` folder (`project-config.js` `classifyOpenSpecDir`, read by `root-selection.js`). A new capture, on 1.3.0, 1.5.0, 1.13.0, 1.13.1, 2.2.0, 2.3.0, 2.4.0 and 2.4.1, shows:

- **Beside a planning shape**, the pointer is read but not followed: every form of `store:` (a registered or unknown id, a map, a dedicated map, an invalid map, a number, a list, an empty value) leaves the root local. The new change lands in the project, and `status` reports `spec-driven`: the missing schema defaults. A value the release can't use also prints "ignoring invalid store: field" (`project-config.js` `readProjectConfig`).
- **In a config-only folder**, a pointer the release can follow sends the run to the store, whose own schema the run then uses (the capture's store names its own, `store-flow`). Any other pointer stops the run (`unknown_store`, `invalid_store_pointer`, or an unbound dedicated checkout): no schema defaults. The workflow commands don't use the local config's `schema:` there, though `doctor` (and `update` from 2.3.0) still read it.
- **From 1.13.1** a `specs/` or `changes/` folder holding `.openspec-store/store.yaml` isn't planning, so a pointer beside one is followed; through 1.13.0 it's planning.
- **Before 1.5.0** there are no stores: `store:` is an unknown key, the root stays local, and the schema defaults.

So the plugin hides a true advisory for any `store:` beside a planning tree, and on releases before stores. That includes the configs the CLI drops with a warning.

The same check also hides the advisory for any `schema:` key, even one with no value, an empty string or a number. For those the CLI prints "Invalid 'schema' field in config (must be non-empty string)" on every release and defaults to `spec-driven`, and the plugin says nothing.

The built-in validator already matches the CLI: it checks the resolved root's config, which is the store's own when a pointer is followed.

## What Changes

- **The advisory follows the CLI's default.** The config inspection skips the missing-schema advisory for a `store:` key only when the followed release reads store pointers (1.5.0 and later) and the config's `openspec/` folder has no planning shape, by the resolver's rule (from 1.13.1, a `specs/` or `changes/` folder holding store metadata isn't planning). Anywhere else, a config with no `schema:` gets the advisory, as one without `store:` does. The 2.4 exemption for linked presets is unchanged.
- **A schema value the CLI can't use is flagged.** A `schema:` that isn't a non-empty string gets the CLI's warning word for word, as a WARNING on the key, as `skillsScope` already does, wherever the config parses: the CLI prints it from the workflow commands where the root is local, and from `doctor` (and `update` from 2.3.0) where a pointer is followed. It replaces the advisory, whose "has no 'schema' field" would be untrue.
- **Captures.** `scripts/capture-config-schema-default.py` records, for each `store:` form beside `changes/`, beside `specs/` and in a config-only folder, where `new change` puts the change, the schema `status` reports, and what the CLI prints. A contract test holds the inspection to it on every captured release.
- **Docs.** The CHANGELOG records the fix.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `openspec-root-resolution`: the config inspection's missing-schema advisory is skipped for a `store:` pointer only where the CLI follows it.
- `validation`: the config editor flags a `schema:` value the CLI can't use, with the CLI's warning.

## Impact

- `validation/ConfigValidationInspection`, and `util/OpenSpecFileUtil` (its in-memory planning-shape check becomes public).
- New capture script and fixtures (41 layouts on 8 releases, each with `new change`, `status`, `doctor` and `update`) under `src/test/resources/fixtures/cli/<v>/config-schema-default/`.
- No platform-compatibility change: the inspection reads the in-memory file system, as the root check already does, so it stays within IntelliJ IDEA 2024.2 and later.
- Pre-existing, found by the CLI-fidelity audit of an earlier change; tracked in the linked issue.
