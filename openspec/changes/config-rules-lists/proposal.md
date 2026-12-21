## Why

On every release from 1.3.0 to 2.4.1, `rules` in `openspec/config.yaml` maps an artifact id to a list of strings. The CLI ignores an artifact's rules, with a warning, when its value isn't a list of strings. The plugin kept only artifacts whose value was a single string, the one shape the CLI never uses. So a project's real rules never reached the Explore prompt, while a shape the CLI ignores did.

## What Changes

- `OpenSpecConfig` models rules as artifact id to a list of strings and reads them as `readProjectConfig` does:
  - a value that isn't a list of strings is dropped;
  - empty strings are dropped, and an artifact left with none is left out;
  - anything but a mapping is no rules;
  - a key is read as a JavaScript object key, so `~` is `""` and `1.50` is `"1.5"`, and integer-like keys come first.
- The Explore prompt's Project Config section lists each artifact's rules under its id.
- New `config-yaml` captures on ten releases from 1.3.0 to 2.4.1 cover each rule shape. The release contract test now compares the plugin's proposal rules with what `instructions proposal --json` reports.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `explore-context`: the config summary's rules are read as the CLI reads them.

## Impact

- `model/OpenSpecConfig` (`rules`, `getRules`), `services/ExploreContextService`.
- `scripts/capture-config-yaml.py` (seven `rules-*` cases), `ConfigYamlReleaseContractTest`, `ModelTest`, `ConfigServiceTest`, `ExploreContextServiceTest`. The two test configs move to the list form.
- `docs/cli-parity.md`, fixtures README, CHANGELOG.
