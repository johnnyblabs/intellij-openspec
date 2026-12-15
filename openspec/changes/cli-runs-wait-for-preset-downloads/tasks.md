## 1. Captures

- [x] 1.1 Write `scripts/capture-preset-download.py`: an isolated data folder and home; projects linking git presets at local addresses that refuse connections, in HTTPS, SSH and short SSH forms (SSH failing offline through `GIT_SSH_COMMAND=false`); `--version`, `list --json` and `list` in each; the exit, stdout, stderr and folders made under `<data>/presets/`
- [x] 1.2 A twin of each single-link form with its commit folder placed in advance; refused links (short sha, upper-case scheme); two pending links; a store root's links and a pointer that links presets too
- [x] 1.3 Every catalog command run with one pending link: whether it downloads and prints the line; a run stopped part way through a download and what it leaves
- [x] 1.4 Capture 2.3.0, 2.4.0 and 2.4.1; document the fixtures in the fixtures README

## 2. Implementation

- [x] 2.1 `CliFlags`: record which commands get presets ready, from 2.4.0
- [x] 2.2 Read the root's git links (repo and full sha, in order) and each commit folder as `presetCollectionDir` names it, under the data folder of the run's environment
- [x] 2.3 `CliRunner`: for such a command on 2.4.0+, start the timeout once every pending folder exists, bounded per download by 5 or 6 × 120 s; show the CLI's download line as progress text and restore the earlier text
- [x] 2.4 A run stopped while a folder is missing gets a message naming the collection, the restart, the partial download, and the CLI's fix
- [x] 2.5 Runs in another working directory (the archive preview copy) read the root resolved from that directory

## 3. Tests

- [x] 3.1 Contract test (`cliFixtureTest`): the folder path of every captured link, the download line, refused links make no folder, the catalog's record against the captured commands, nothing on 2.3.0
- [x] 3.2 Runner tests with a stub child process: a slow download completes; the timeout counts from the folder; a present folder keeps the plain timeout; the bound still stops; two pending wait for both; the message; the progress text
- [x] 3.3 Platform tests: 2.3.0 keeps the plain timeout, 2.4.0 waits, `doctor` doesn't, a store root's links are read, the preview copy's root is read
- [x] 3.4 Mutations through `scripts/mutation-check.py`; record any survivor's reason here. 37 run, 35 killed. Survivors, both equivalent:
  - `empty-segment` (keep an empty last path segment in `repoName`): Java's `split("/")` drops trailing empty strings, so the last segment it gives is never empty.
  - `detected-only` (follow the target release when no CLI is detected): the target is 2.3.0, which never waits. Once the target is 2.4.x, `testOlderReleasesAndCommandsThatDownloadNothingDoNotWait`'s no-CLI assertion kills it.

## 4. Docs and review

- [x] 4.1 `docs/feature-reference.md` (drop the timeout note), `docs/cli-parity.md`, `CHANGELOG.md`
- [x] 4.2 `change-review pr`; fix or record each finding here. Fixed:
  - A run on the UI thread, or before detection, could wait minutes: no wait on the UI thread, and only for a CLI detection found (an unknown release is the target one for arguments only).
  - A run without a progress indicator can't be cancelled: a closed project now ends the wait and stops the process.
  - The bound had no slack for the CLI's start, cleanup and rename: the timeout is added as a margin.
  - Neither caller was under test: platform tests run `run()` for the project and for a copy against a slow stand-in CLI.
  - The SSH bound, both progress restores, the home-folder data path and the refused links were untested; tests added, and `.`/`..` and slash-only repo names captured. The contract test reads the config the capture wrote.
  - `.git` was stripped before a final `\u0085`, unlike JavaScript's `$`: the pattern ends in `\z`.
  - The docs said the first command after linking downloads (`preset add` does it), that the plugin stops at the Git limits (the CLI stops itself; the plugin's stop is a backstop), and that a terminal has as long as it needs.

  Recorded, not fixed:
  - A link the CLI refuses for its URL, keys or `use`, or links beside a store pointer, count as pending until the CLI exits at once with its own error; the progress line may show for that moment. The contract test pins which.
  - Cancelling a waiting run leaves the same partial download as a stopped one, and says nothing: a cancel is the user's own act and has no message.
  - With several downloads pending, the message names the first still missing, the one the CLI is on, since it downloads in order.
  - The data folder's edge cases predate this change (`CoordinationPaths`): Windows without `LOCALAPPDATA`, a whitespace-only or relative `XDG_DATA_HOME`.
- [x] 4.3 Full build and `openspec validate --all --strict`
