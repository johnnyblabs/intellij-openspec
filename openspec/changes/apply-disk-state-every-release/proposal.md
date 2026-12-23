## Why

With no CLI, Apply reads a change's state from disk (`OpenSpecApplyAction.diskState`, over `TaskFiles.applySide` at a release's reading). Its only replay, `ApplyDiskStateTest`, covers two preset cases on the newest release. `TaskProgressContractTest` compares the apply `state` (`ready`, `blocked`, `all_done`) at the target release only; its per-release preset replay compares only the counts, and neither goes through `diskState` itself. A wrong state would let Apply go ahead on a change the CLI calls blocked, or stop on one it calls ready.

## What Changes

- `ApplyDiskStateTest` replays every `task-progress` project whose reading the release decides through `diskState`: each preset project on 2.3.0, 2.4.0 and 2.4.1, and `no-schema` on every captured release. Where the CLI answered, the state, total and complete must equal the capture's. Where it exited non-zero or gave no progress, `diskState` must give no state.
- The `lifecycle-apply` layouts on the newest release are replayed through `diskState` as well, for the `blocked` answers the task-progress projects don't hold.
- The projects the port can't replay are named with their reason: `preset-bad-settings` and `preset-bad-schema` (a recorded difference: the port counts where 2.4 stops), and `preset-symlinked-project` (it needs the link it ran from; `TaskProgressPresetTest` replays it).
- The grammar trees (`grammar`, `markers`, `edges`, `tracks`) are not replayed per release. With no CLI the plugin counts with the target's grammar on every release, and with a CLI it reads the CLI's counts, which `TaskProgressContractTest` replays per release; only the file choice (which file Apply's prompt and the panel name) is read from disk at the detected release, and its pre-1.13.2 glob difference is tracked separately. The target's counts and state are already compared there.
- No behaviour changes.

## Capabilities

### New Capabilities
<!-- none -->

### Modified Capabilities
<!-- none: tests only -->

## Impact

- `src/test/java/com/johnnyblabs/openspec/actions/ApplyDiskStateTest.java`.
