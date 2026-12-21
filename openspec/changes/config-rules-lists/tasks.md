## 1. Capture

- [x] 1.1 `scripts/capture-config-yaml.py`: `rules-list`, `rules-scalar`, `rules-mixed-list`, `rules-empty-strings`, `rules-empty-list`, `rules-not-map`, `rules-number-key`, `rules-odd-keys` on 1.3.0, 1.4.1, 1.5.0, 1.15.0, 1.16.0, 2.1.1, 2.2.0, 2.3.0, 2.4.0, 2.4.1 (every release reads them alike)

## 2. Code

- [x] 2.1 `OpenSpecConfig.rules`: artifact id to a list of strings, read as `readProjectConfig` reads them
- [x] 2.2 `ExploreContextService`: each artifact's rules listed under its id

## 3. Tests

- [x] 3.1 `ConfigYamlReleaseContractTest`: the plugin's proposal rules equal `instructions proposal --json`'s on every config case and release
- [x] 3.2 `ModelTest`: each shape, a number key, the order, a list in place of a mapping, JavaScript number keys
- [x] 3.4 `ConfigYamlReleaseContractTest`: every key besides the artifacts', in the CLI's order, from its "Unknown artifact ID" warnings
- [x] 3.3 `ConfigServiceTest` and `ExploreContextServiceTest` updated; the two tests that pinned the old reading now hold the CLI's

## 4. Docs and gates

- [x] 4.1 `docs/cli-parity.md` row; fixtures README; CHANGELOG
- [x] 4.2 `change-review plan` and `pr`, mutations, `./gradlew build`, `openspec validate --all --strict`

## Notes

- Recorded differences, both only in what Explore lists:
  - A key that is a list or mapping is left out. The CLI turns it into text such as `[ x, y ]`, which names no artifact.
  - A `__proto__` key is kept on every release. Releases 1.3.0 to 1.7.x lose it, because they collect rules in a plain object; from 1.8.0 they use `Object.create(null)`.
- Out of scope: from 2.4.0 a linked preset's rules join a change's (`presets/settings.js`). Explore's config section is the project's, so it shows the project's rules only.
