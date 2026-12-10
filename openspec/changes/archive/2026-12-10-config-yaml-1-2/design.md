## Context

The npm `yaml` package (2.x, the same defaults on every OpenSpec release 1.3.0–2.3.0) parses every YAML file OpenSpec reads:
- the YAML 1.2 core schema;
- `uniqueKeys: true`;
- `maxAliasCount: 100`;
- no merge keys (`<<` is a key);
- a tag that can't be resolved warns and keeps the string.

`parse()` throws its first error; OpenSpec then ignores the config with a warning. From 1.16, `validate` fails on it; from 1.5, the store pointer fails the command. 2.3.0 reads the config with `parseDocument` and leaves the `lifecycle:` block out (`ConfigYaml` already ports that).

The plugin reads these files with SnakeYAML (YAML 1.1). `RetirementMarkers` already patches SnakeYAML with a hand-written core-schema resolver.

## Decisions

- **snakeyaml-engine, the platform's copy.** Every supported IDE bundles it: 2.7 on 2024.2, then `lib-client.jar` and `intellij.libraries.snakeyaml.engine.jar` from 2025.3. It is a YAML 1.2 parser, so its scanner and core schema match the CLI by design. Patching SnakeYAML would mean reimplementing the core schema's scalars and leaving its YAML 1.1 scanner. The plugin compiles only against the 2.7 API. It isn't a public platform API, so `verifyPlugin` across the verified IDEs is the gate. Bundling a shaded copy (about 290 KB) is the fallback if JetBrains drops it.
- **One reader, `CliYaml`.** `load(text)` returns plain Java values (maps, lists, strings, numbers, booleans, null). Its settings:
  - `CoreSchema`;
  - `setAllowDuplicateKeys(false)`;
  - no merge;
  - the alias limit as npm `yaml` counts it (`nodes/Alias.js`, `nodes/toJS.js`): each anchored node starts at one use and each alias adds one; its weight is 1 for a scalar, and for a collection the largest weight among its items, where an alias item weighs its anchor's uses times weight. The parse fails when uses times weight passes 100. Captured: 99 aliases to a scalar pass and the 100th fails; nested anchors fail sooner (`alias-nested-8`/`-9`). The engine's own collection limit (default 50) is raised out of the way.
  - On 2.3.0 the count and the duplicate-key check run after the `lifecycle:` pairs are removed, so neither sees the block, as `parseConfigYaml` doesn't.
  - A tag it can't construct yields the node's string.

  `ConfigYaml` keeps its event-level `lifecycle` removal on the engine's events. `lifecycleKeyLine` and `hasLifecycleKey` read engine events the same way.
- **Every reader of a file the CLI parses moves:** `ChangeMetadataParser`, `RetirementMarkers` (its resolver goes), the store metadata in `RootResolver`, `CoordinationService`'s state files and `UpdateMigration`'s skill front matter. A file only the plugin writes and reads would stay on SnakeYAML, but none is in this list.
- **Errors.** `CliYaml` throws its own `ParseError` (problem, line, column), so callers no longer depend on SnakeYAML's exception types (`ConfigService`, `ConfigValidationInspection`, `ChangeMetadataParser`). Each reader keeps its own handling: an unparseable config is ignored, malformed change metadata is reported. The words are the engine's, not npm `yaml`'s, as they were SnakeYAML's before.
- **Why the coordination files and skill front matter move.** The CLI reads its registries and worksets with `yaml` and writes them with `stringify`, which writes an id such as `on` bare; SnakeYAML read that back as `true`. The skill front matter is compared after a round trip through the CLI's parser (`skill-installer.js` `projectSkillText`), so it must read the same way.

## Risks

- **`%YAML 1.1` directive.** It switches npm `yaml` to its 1.1 schema (captured: `yaml-1-1-directive` reads `on` as a boolean, so the context is invalid), with merge keys and 1.1 numbers and dates. The engine reads YAML 1.2 only. Recorded as a deliberate difference: rare, and the two then differ both ways.
- **1.3.0 read change metadata with a duplicate key** (`meta-duplicate-key` exits 0 there, 1 from 1.4.1). The plugin reports it as malformed on every release: recorded.
- **Not captured, from the library's behaviour:** a key `1` and a key `'1'` collapse into one in npm `yaml` (JavaScript object keys) and stay two here; a `!!timestamp` or `!!binary` value builds a date or bytes there and a string here.
- **Behaviour that changes for users:** a config with a duplicate key or `on`-style values now reads as the CLI reads it. That is the fix.
