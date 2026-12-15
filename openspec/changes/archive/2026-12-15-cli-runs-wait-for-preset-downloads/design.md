# Design

## Context

From 2.4.0 a planning command's first step may be a download it can't skip: `prepareLinkedPresets` fetches each linked git commit that isn't on the machine yet, before the command's own work. The CLI has no overall limit, only one per Git command. The plugin's CLI timeout is its own guard against a hung run, and today it can't tell a hung run from a download in progress.

## Decisions

### Watch the commit folder, don't guess a longer timeout

The CLI moves a finished download into `<data>/presets/<name>-<hash>/<sha>` in one rename, and that path exists only once the download is complete (`download.js` `getPresetCollection` checks it with `existsSync`, so the plugin also counts any file there as present). So the plugin can tell from disk alone whether a run still has a download to do, and when it has finished one. The timeout's clock starts when every pending path exists. A run with nothing to download behaves exactly as before.

Rejected:
- **A longer timeout whenever presets are linked.** Every run in such a project would be allowed to hang longer, though only the first run per commit downloads.
- **Reading the CLI's stderr for the download line.** `--json` runs, most of the plugin's, print no line (`root-selection.js`: `if (!output.json)`, and the capture shows it).
- **Downloading first with a separate command.** No 2.4 command only gets presets ready, so a separate run would add a whole command's work and still need the same wait.

### Only commands that download wait, as the catalog records

`prepareLinkedPresets` runs from `resolveRootForCommand` unless a command passes `preparePresets: false`, from `archive` directly, and from legacy `change` subcommands. Rather than mirror those call sites, the capture runs every command in the plugin's catalog with a pending link and records whether it downloads. The CLI makes the collection folder before Git runs, so a missing Git or network can't hide a download; each command that doesn't download exits 0 there, or, for the `store` and `workset` write commands, fails on its own arguments, and none of those reaches root resolution in the dist either. `CliFlags` records the same per command (`preparesPresets("2.4.0")`), and a contract test holds the record to the capture. A `doctor` or `store` run that hangs is then still stopped on time.

### The root whose config is read

The CLI reads the links of the root it resolves: for a store root, the store checkout's config, including a dedicated checkout. A project that points at a store and links presets itself is refused before any download (`assertPointerLinksNoPresets`), so its own links are never pending. Before a run of such a command, the plugin resolves the root afresh from the run's own working directory with `RootResolver`, which already resolves as the CLI does, rather than reading the project's cached snapshot, which may not be resolved yet at startup. The archive preview's copy is resolved the same way, from the copy. The store registry and the download folders are both read under the data folder of the run's own environment, the one the CLI will use. No command that downloads takes `--store` in the plugin's catalog.

The links are read as `links.js` reads them, but only far enough to find pending downloads: an entry with a `repo` and a full `sha`, in order. Any link the CLI would refuse makes the run stop at once with the CLI's error, so the plugin doesn't need to judge it, and a list it can't read has no pending downloads. The same holds for a download that fails, which stops the run before later links. Both rely on one rule of the wait: the process exiting always ends it.

### The wait has an upper bound from upstream's constants

A download is at most six Git commands: `config` for a link that isn't `https://`, `init`, `fetch`, a second `fetch` and `cat-file` when the host refuses a bare commit, then `checkout` (`git.js` `downloadCommit`, `configuredGit`). The CLI stops each after `GIT_TIME_LIMIT_MS` (120 s). The plugin's wait is that limit times five for each pending HTTPS link and six for any other, plus its own timeout as a margin for the CLI's start, cleanup and rename, which fall outside the Git limits. So a CLI that never finishes is still stopped. The CLI stops a Git command that runs over its limit itself and reports `preset_download_failed`, so the plugin's stop is a backstop. The constants are recorded beside the code with their upstream file.

### The folder path is computed as the CLI computes it, and captured

`presetCollectionDir`: the repo's name from `repoNameFromGitUrl` (`presets` when it has none), each UTF-16 unit outside `[A-Za-z0-9_.-]` replaced by `-`, cut to 40 UTF-16 units; a dash; the first 12 hex digits of the SHA-256 of the trimmed repo string in UTF-8; then the lowercased sha. Java strings are UTF-16 too, so the rule ports by `char`, not by code point. The data folder is the CLI's, from the environment the run gets (`CoordinationPaths`).

The capture pins each part without going online: links point at `https://127.0.0.1:9/...` and `ssh://...:9/...`, which refuse at once, the short SSH form fails offline through `GIT_SSH_COMMAND=false`, and the CLI has already created the collection folder by then. Each form has a twin with its commit folder placed in advance, which the run uses with no download: that pins the whole path, sha included.

### What the user is told

- **Which runs wait.** Only a run off the UI thread, with a CLI detection found, whose detected release downloads for that command. An unknown release counts as the target one for arguments, but not for holding a run open for minutes. A run without a progress indicator can't be cancelled, so the wait also ends, and the process is stopped, when the run's project is closed.
- **Progress.** A run with a progress indicator shows the CLI's download line, with the repo trimmed as the CLI prints it, while it waits, and gets its earlier text back afterwards. Runs without one (background refreshes) wait the same, without a line.
- **A run still stopped.** The message names the collection, says the next run starts again, says a partial download may be left in OpenSpec's data folder, and gives the CLI's fix for a failed download, whole (`download.js` `toPresetError`: run `openspec list` somewhere with internet access, or clone the repo and link it with `path`).

### What isn't changed

- The temp folder a stopped download leaves behind is not removed: the data folder is the CLI's, and upstream has no cleanup for it. The message and docs say it's there.
- Folder links (`path:`) are never downloaded.
