# Proposal

## Why

OpenSpec CLI 2.3.0 parses `openspec/config.yaml` without its top-level `lifecycle:` block, which has a strict reader of its own. A YAML problem that only the block holds, such as an alias with no anchor, no longer makes the file unparseable there. The plugin still refuses such a file: its config reader falls back to defaults, the built-in validator warns that the file is not valid YAML, the editor marks a YAML syntax error, and a `store:` pointer beside the block reads as malformed. With no CLI installed the plugin follows 2.3.0, so today it is stricter than the release it targets. Tracked in the linked tracker entry; it blocks the plugin release that targets 2.3.0.

## What Changes

- **From CLI 2.3.0, the plugin reads `config.yaml` as 2.3.0 does.** The top-level `lifecycle:` entries are left out before the rest of the file is read, so a problem confined to them no longer makes the file unparseable. This applies to the config reader, the built-in validator's config check, the editor's config inspection and the store-pointer read.
- **What 2.3.0 refuses stays refused**: a YAML syntax error anywhere in the file, more than one document, and a `lifecycle:` key below the top level. 2.3.0 also newly refuses an alias or merge key outside the block whose anchor is inside it, which 2.2.0 accepted; the plugin follows that too.
- **Older releases keep today's reading.** Below 2.3.0 the plugin reads the whole file, as those releases do. The release followed is the detected CLI's, or the target release when no CLI is detected or its version can't be read.
- **New captures** record 2.2.0 and 2.3.0 on the edge cases that decide the rule, and a store pointer beside a broken block, and contract tests replay them on both releases.
- **The parity inventory** moves the config-parse row from Known gaps to a port. The CHANGELOG says that with no CLI the built-in validator follows 2.3.0's rules, including its config parse.

Not in this change, each tracked separately: checking the `lifecycle:` block itself with no CLI installed, which only `validate --all` does on 2.3; duplicate keys outside the block, which the plugin accepts on every release while the CLI refuses them; and tags the CLI's parser only warns about (an unknown local tag, `!!int` on a non-number, a scalar merge value), which the plugin refuses on every release. The captures record that last difference. Of those, only `!!int` on a non-number throws with no position, and the editor inspection no longer fails on it.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `plugin-core`: configuration parsing leaves out the `lifecycle:` block from CLI 2.3.0, for the config reader, the built-in validator and the editor.
- `openspec-root-resolution`: a `store:` pointer beside a block that only 2.3.0 accepts resolves from CLI 2.3.0.

## Impact

- **Code:** one shared reader of `config.yaml` used by `ConfigService`, `BuiltInValidator` (through `ConfigService`), `ConfigValidationInspection` and `RootResolver`, gated on a new `ValidationRelease` constant.
- **Fixtures and scripts:** new cases in `scripts/capture-lifecycle.py` on 2.2.0 and 2.3.0, and a store-pointer case.
- **Tests:** `LifecycleBlockConfigParseContractTest` flips its alias assertions and gains the new cases on both releases; unit tests for the reader and the release gate.
- **Docs:** `docs/cli-parity.md`, CHANGELOG.
- **Platform:** uses SnakeYAML's event parser and composer, already on the classpath through the bundled YAML plugin; no new platform APIs. IntelliJ 2024.2+ support is unaffected.
