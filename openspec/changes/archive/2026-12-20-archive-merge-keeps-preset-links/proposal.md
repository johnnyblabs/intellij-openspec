## Why

With a CLI detected, Sync Specs, its preview and the plugin's archive take each main spec's merge from the CLI's own `openspec archive`, run on a temporary copy of the root (`CliArchiveMerge`). The copy holds the root's `config.yaml` byte for byte. From CLI 2.4.0 every command that reads a project's changes first loads each preset link (`prepareLinkedPresets`). A `path:` link resolves against the folder that holds `config.yaml` (`resolveFolder` in `core/presets/links.js`). On the copy that folder is the temporary one, so a relative link such as `path: ../../team-presets` points into the system temp folder.

Captured on 2.4.0 and 2.4.1: a project whose config links a collection by a relative path archives cleanly in place. On the plugin's copy, the archive stops with `preset_collection_missing` ("The preset collection at <temp>/team-presets isn't on this machine."). It stops for every change in the project, including changes that name no preset. So the sync preview and the sync state show a refusal the CLI would never give the user.

## What Changes

- **The copy's links name the project's folders.** From 2.4.0, each relative `path:` under `presets:` in the copied `config.yaml` (and `config.yml`) is replaced with the absolute folder the CLI resolves in the project, written as a double-quoted YAML string. The folder is resolved as `resolveFolder` does it: from the project root's real path plus `openspec/`, since the CLI canonicalises the root it finds, with backslashes read as slashes, and the value used as written, untrimmed. Nothing else in the file changes. An anchored value keeps its anchor, and a link given by alias rewrites the value it names, so every alias to it names the same folder.
- **Left as written:**
  - a link list the CLI refuses before it resolves any folder: a malformed link, or two links naming one preset (`preset_name_conflict` quotes the paths as written);
  - absolute paths (either platform's) and `repo:` links;
  - a config that doesn't parse, or has no `presets` list;
  - every release below 2.4.0.

  The CLI then gives the copy the same verdict it gives the project, in the same words.
- **The copy reads the config file the CLI reads.** The CLI reads `config.yaml` whenever that name exists (`resolveConfigFilePath`). A linked `config.yaml` was left out of the copy, so the copy lost its links. It is now copied as what it holds, and a `config.yaml` that is a folder stays a folder.
- **Unsaved editor text** of the config is rewritten the same way, since the copy takes it in place of the disk text.

## Notes

- **A config that isn't valid UTF-8** is read as the CLI reads it, each bad byte as U+FFFD. When a link is rewritten, the copy is written as UTF-8 with those characters, which the CLI reads the same way.
- **The no-CLI preset reader** (`LinkedPresets.read`, used for task counts) still resolves a relative link from the plugin's own path to `openspec/`, not the root's real path. That is tracked separately.
- **Below 2.4.0** the copy now also follows a linked config and keeps a `config.yaml` folder. Every release from 1.3.0 picks the config this way (`resolveConfigFilePath`, read from the source of 1.3.0, 1.8.0, 2.3.0 and 2.4.x), so the copy reads what the project reads.

## Evidence

`scripts/capture-archive-preset-links.py` captures five projects on 2.3.0, 2.4.0 and 2.4.1 under `<version>/archive-presets/`:
- a relative link, used by the change;
- the same link, with a change that names only a schema;
- the project opened through a symbolic link at another depth;
- an absolute link to a missing folder;
- two links naming one preset.

Each is archived in place, on a copy in the system temp folder as written, and on a copy with absolute links. On 2.4.x every relative case stops on the copy as written (`preset_collection_missing`, naming the temp folder's parent) and archives on the copy with absolute links, writing the same spec bytes as in place. The symbolic-link case archives in place, where the lexical path would miss the collection, so the CLI resolves from the real root. On 2.3.0 every run archives.

## Capabilities

### Modified Capabilities
- `spec-sync`: the CLI's merge copy keeps a project's preset links resolving to the same folders.

## Impact

- `services/CliArchiveMerge.java`: `copyRoot` rewrites relative link paths in the copied config, from 2.4.0.
- `util/LinkedPresets.java`: `withAbsoluteLinkPaths`, sharing the `resolveFolder` and `parsePresetLinks` ports; `util/ConfigYaml.java`: the link values' positions.
- Tests: `CliArchiveMergePresetLinksReplayTest` (every build), `CliArchiveMergePresetLinksContractTest` (the real CLIs, `./gradlew cliMatrix`, which now has the platform's YAML library on its classpath), `LinkedPresetsLinkPathsTest`, `CliArchiveMergeTest`.
- `docs/cli-parity.md`, `CHANGELOG.md`.
