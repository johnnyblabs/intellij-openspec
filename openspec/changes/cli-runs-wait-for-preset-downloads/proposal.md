# Proposal

## Why

From CLI 2.4.0, most planning commands first get their root's linked presets ready (`dist/core/root-selection.js` `preparePresetsForRoot`, `dist/core/presets/project.js` `prepareLinkedPresets`): `list`, `validate`, `show`, `status`, `instructions`, `new change`, `archive`, `schemas` and `lifecycle actions`. `init`, `update`, `templates`, the `schema` commands, `config`, `doctor`, and the `store` and `workset` commands don't. A preset linked from a git repo (`repo:` and `sha:` in the root config's `presets` list; for a store root, the store's own config) is downloaded the first time one of those commands needs it, then kept under the CLI's data folder (`dist/core/presets/download.js` `presetCollectionDir`: `<data>/presets/<name>-<hash>/<sha>`). A download runs up to five Git commands for an HTTPS link and six for an SSH link, each limited to 120 seconds (`dist/core/presets/git.js` `GIT_TIME_LIMIT_MS`).

The plugin stops every CLI run after its CLI timeout, 30 seconds by default. A first download over a slow connection is stopped part way, and leaves a partial clone in the CLI's data folder, which nothing removes. The CLI creates the commit's folder only once a download is complete, so the next run starts the download again and is stopped again. Every run of those commands in the project then fails until the user raises the timeout or runs one in a terminal, and nothing tells them why.

## What Changes

- **The catalog records which commands download.** Each command in the plugin's CLI catalog says whether it gets linked presets ready first, and from which release. A contract test holds the record to the capture.
- **A run that must download waits for it.** On 2.4.0 and later, before a run of such a command, the plugin reads the git links in the resolved root's config. For each link whose commit isn't in the CLI's data folder yet, the run's CLI timeout starts only once the commit's folder appears. Upstream's Git time limits bound the wait: 120 seconds for each of the download's Git commands, five for an HTTPS link and six for an SSH link. After that the run stops as before.
- **The wait is shown.** While a download is pending, the run's progress text reads the CLI's own line, `Downloading the preset collection <repo>...`.
- **A run stopped while downloading says so.** The timeout message names the preset collection, says the next run starts the download again and that the stopped one may have left a partial download in OpenSpec's data folder, and gives the CLI's own fix for a download that fails: run `openspec list` somewhere with internet access, such as your own terminal, or clone the repo and link it with `path` instead.
- **Captures.** A new capture records, on 2.3.0, 2.4.0 and 2.4.1, without going online:
  - where the CLI puts a download, for HTTPS, SSH and short SSH links, names it rewrites or shortens, padded repos, upper-case and SHA-256 hashes, each pinned by a commit placed in advance;
  - links the CLI refuses before downloading, a store root's links, and a pointer that links presets too;
  - which catalog command downloads, and whether it prints the download line;
  - what a run stopped part way through a download leaves behind.
- **Docs.** The user docs' store and presets section drops the note about raising the timeout, and the CHANGELOG records the fix.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `plugin-core`: CLI runs wait for the linked preset downloads a run needs.

## Impact

- `util/CliFlags` (which commands get presets ready), `util/CliRunner` (the timeout clock, its progress text and message), a new reader for the linked git presets and their download folders, beside `ConfigYaml` and `CoordinationPaths`.
- New capture script and fixtures under `src/test/resources/fixtures/cli/<release>/preset-download/`, with a contract test.
- `docs/feature-reference.md`, `docs/cli-parity.md`, `CHANGELOG.md`.
- No setting changes: the CLI timeout keeps its meaning for every run that downloads nothing.
