## Why

The plugin reads OpenSpec's YAML files with SnakeYAML's YAML 1.1 rules. Every OpenSpec release from 1.3.0 to 2.3.0 reads them with the npm `yaml` package's defaults instead: YAML 1.2's core schema, duplicate keys as errors, at most 100 aliases, and no merge keys. The new captures (`fixtures/cli/<v>/config-yaml/`, on 1.3.0, 1.4.1, 1.5.0, 1.15.0, 1.16.0, 2.1.1, 2.2.0 and 2.3.0) show where the two read the same file differently:

- **Boolean words.** `on`, `yes`, `off` and `no` are strings to the CLI: `context: on` reads as the text "on", and `store: on` points at a store named "on". SnakeYAML reads them as booleans, so the plugin drops that context and calls the pointer malformed.
- **Duplicate keys.** The CLI can't parse a config with a duplicate key. It ignores the config with a warning, and from 1.16 `validate` fails on it. SnakeYAML keeps the last value, so the plugin reads the config the CLI ignores.
- **Merge keys.** The CLI keeps `<<` as an ordinary key (its rules then warn about it). SnakeYAML merges the mapping in.
- **Aliases.** Past the CLI's alias limit the CLI ignores the config ("Excessive alias count"): 99 aliases to one anchor pass, the 100th fails, and nested anchors weigh more. SnakeYAML reads it.
- **Change metadata.** A duplicate key in `.openspec.yaml` is invalid YAML to the CLI (from 1.4.1), and `skip_specs: yes` is a string, so invalid metadata from 1.15. SnakeYAML read the duplicate, and read `yes` as true.
- **Tags.** A local tag (`!foo`) or `!!int` on a non-number keeps the string for the CLI. SnakeYAML refuses the file.

## What Changes

- One reader, `CliYaml`, parses OpenSpec's YAML as the CLI does. It uses snakeyaml-engine, the YAML 1.2 parser every supported IntelliJ release already bundles (2.7 on 2024.2, 2.9 now), configured to match:
  - the core schema;
  - duplicate keys as errors;
  - the CLI's alias limit, counted as npm `yaml` counts it;
  - no merge keys;
  - an unresolvable tag's string kept.
- Every reader of a file the CLI parses moves to it:
  - `openspec/config.yaml` (`ConfigYaml`, with its 2.3.0 `lifecycle:` handling kept);
  - each change's `.openspec.yaml` (`ChangeMetadataParser`, `RetirementMarkers`, whose hand-written core-schema resolver it replaces);
  - the store metadata `RootResolver` reads;
  - the coordination state files;
  - the skill front matter `UpdateMigration` reads.
- What a parse error does is unchanged for each file: the plugin ignores an unparseable config, as the CLI does, and reports malformed change metadata, as the CLI fails it.

## Capabilities

### New Capabilities

### Modified Capabilities
- `plugin-core`: the plugin reads OpenSpec's YAML files with the CLI's YAML rules.

## Impact

- `util/ConfigYaml`, a new `util/CliYaml`, `model/ChangeMetadataParser`, `services/RetirementMarkers`, `root/RootResolver`, `coordination/CoordinationService`, `services/UpdateMigration`.
- New captures and their script `scripts/capture-config-yaml.py`. Contract tests replay them and the existing `lifecycle`/`lifecycle-store` captures.
- `docs/cli-parity.md`: the config-parsing rows close, and the `on`/`yes` row's citations are corrected.
- Platform: snakeyaml-engine is the platform's bundled library, not a public API. The code uses only its 2.7 API, and `verifyPlugin` on every verified IDE gates it. No UI change.
