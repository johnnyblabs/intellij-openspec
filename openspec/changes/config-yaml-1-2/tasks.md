## 1. Captures

- [x] 1.1 `scripts/capture-config-yaml.py`: boolean words (context, rules, store), duplicate key, merge, local and `!!int` tags, alias bomb, a `%YAML 1.1` directive and number forms, on 1.3.0, 1.4.1, 1.5.0, 1.15.0, 1.16.0, 2.1.1, 2.2.0 and 2.3.0

## 2. Reader

- [x] 2.1 `util/CliYaml` on snakeyaml-engine (2.7 API): core schema, duplicate keys refused, no merge, an unresolved tag's string kept, the alias limit counted as npm `yaml` counts it
- [x] 2.2 `ConfigYaml` on `CliYaml`, keeping the 2.3.0 `lifecycle` removal, `lifecycleKeyLine` and `hasLifecycleKey`
- [x] 2.3 Move `ChangeMetadataParser`, `RetirementMarkers` (drop its resolver), `RootResolver`'s store metadata, `CoordinationService` and `UpdateMigration` to `CliYaml`

## 3. Tests

- [x] 3.1 A contract test replaying every `config-yaml` capture: what the plugin reads (context, rules, store pointer, parseable or not) equals what each release read
- [x] 3.2 The existing `lifecycle` and `lifecycle-store` contract tests stay green; adjust any that pinned SnakeYAML's behaviour, with the capture as the reason
- [x] 3.3 Unit tests for `CliYaml`'s alias limit (at the limit, one over) and tag fallback

## 4. Docs and gates

- [x] 4.1 `docs/cli-parity.md`: close the config-parsing rows, correct the `on`/`yes` citations, add the `%YAML 1.1` deliberate difference; `CHANGELOG.md`
- [x] 4.2 `change-review pr`, the mutations, the full build, `verifyPlugin` on all IDEs, `openspec validate --all --strict`

## Recorded

- From the plan review: the captures gained the alias limit's edges and change-metadata cases, which settled the alias rule (99 aliases to one anchor pass, the 100th fails) and showed `skip_specs: yes` as invalid metadata from 1.15 and a duplicate metadata key as invalid YAML from 1.4.1.
- Deliberate differences, in `docs/cli-parity.md`: the `%YAML 1.1` directive; change metadata with a duplicate key on 1.3.0.
- Not captured, from the libraries: `1` and `'1'` keys collapse in npm `yaml` and stay two here; `!!timestamp`/`!!binary` build a date or bytes there and a string here.
- Noticed, out of scope: `OpenSpecConfig.fromMap` keeps only string rule values, while the CLI's rules are lists per artifact. A separate tracker entry.
- From the PR review, fixed:
  - a known tag on the wrong kind of node (`!!seq {a: 1}`) crashed the inspection; tagged collections now keep their shape;
  - anything else the parser throws (a document nested too deeply) is a parse error, not an escape;
  - `!!bool maybe` and `!!null x` keep their text;
  - a nested alias weighs the anchor it resolved to where it stands;
  - each moved reader has a test that fails if it goes back to SnakeYAML;
  - `CliYamlTest` is in the fixture suite;
  - the `created` timestamp row in `docs/cli-parity.md` is corrected.
- Recorded as deliberate (`docs/cli-parity.md`), checked by running both parsers and not captured: `!!set`; `1:` beside `1.0:`; an alias key or repeated collection key; and a self-referencing node with a custom tag (`&a !foo {x: *a}`), which fails here and resolves there.
- Mutations: all 17 killed.
