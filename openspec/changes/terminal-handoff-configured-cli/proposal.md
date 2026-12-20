## Why

Every terminal hand-off sends a bare `openspec …` to the shell. The plugin's own runs use the CLI it detected, which puts a path set in Settings first. When that CLI isn't on the terminal's PATH, or PATH finds another release, the hand-off fails with "command not found" or runs a release that plans and writes differently from what the plugin just showed. On CLI 2.4.1, for example, Update in Terminal is offered so a guarded update can ask about edited machine-wide skills, and an older release on PATH would overwrite them without asking.

## What Changes

- The command each terminal hand-off sends starts with the executable the plugin's own runs use: the detected CLI, which is the Settings path when one is set and works. With no detected CLI it stays the bare `openspec`.
- The executable is quoted for the terminal's shell when it needs quoting (a space, for example), on Unix and on Windows.
- All four hand-offs build the command the same way: Update in Terminal in the update preview, Run in Terminal for the legacy cleanup, Run openspec init in Terminal after the global-skill guard, and Customize workflows in Settings. When no terminal can open, the clipboard gets the same command.

## Capabilities

### New Capabilities

### Modified Capabilities
- `plugin-core`: terminal hand-offs run the CLI the plugin uses.

## Impact

- `util/OpenSpecTerminalLauncher` (or a small helper beside it) builds the command line; `services/UpdatePreviewService`, `services/UpdateLegacyCleanupService`, `dialogs/ManageAiToolsDialog` and `settings/OpenSpecSettingsPanel` use it.
- `util/CliRunner`: the executable it resolves is shared rather than private.
- UI-visible: the command shown in the terminal and in the clipboard notice now names the configured CLI. The uiSmoke run is required before merge.
