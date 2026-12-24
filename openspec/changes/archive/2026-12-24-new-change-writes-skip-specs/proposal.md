## Why

From OpenSpec 1.10.0, `openspec new change` writes `skip_specs: true` into the new change's `.openspec.yaml` when the change's schema has no artifact that generates specs. With no CLI, the plugin's New Change writes only `schema:` and `created:`. A change created this way on such a schema lacks the marker OpenSpec would have written. Validation reports a change with no delta specs, and from 1.7.0 the marker exempts it, so such a change is reported where OpenSpec's own would pass.

## What Changes

- With no CLI, from 1.10.0, New Change resolves the change's schema as `createChange` does. It looks in the project's `openspec/schemas/<name>/schema.yaml`, then the user's global `<data>/schemas/<name>/schema.yaml`, then the built-in schemas. The name is looked up as written, and the first location with a `schema.yaml` decides, even when that file can't be read. It writes `skip_specs: true` after `created:` when no artifact's `generates`, read as a POSIX path and normalized, starts with `specs/`.
- A schema the plugin can't find or read gets no marker, nor does one whose artifacts upstream's schema check would refuse (a missing or empty list, or an artifact without `generates`). The CLI refuses those schemas outright, and from 1.10.0 also refuses a `generates` that leaves its folder; the plugin, which has no schema list, still creates the change, so nothing new is refused.
- With presets linked and no schema chosen, the plugin's scaffold already writes the config's schema rather than the first preset (a recorded difference); the marker follows the schema it writes.
- Before 1.10.0, nothing changes.
- New captures of `new change` on 1.3.0, 1.9.0, 1.10.0, 2.0.0 and 2.4.1 record the rule. They cover a schema with no specs artifact (project, user, or the config's), `./specs/`, a bare `specs`, a backslash path, `notes/specs/`, a project schema shadowing a user one, a broken project schema over a valid user one, the built-in schema, and refused names and schemas.

## Capabilities

### New Capabilities

### Modified Capabilities

- `workflow`: New Change without the CLI writes `skip_specs: true` for a schema with no specs artifact, from 1.10.0.

## Impact

- `scaffolding/ScaffoldingService.createEmptyChange` and `TemplateProvider.openspecYamlTemplate`.
- A new reader for a schema's specs artifact, which runs off the UI thread with the existing disk refresh.
- Tests: a contract test that replays the captures, and a platform test for New Change.
- `docs/cli-parity.md`, `fixtures/cli/README.md` and the CHANGELOG.
