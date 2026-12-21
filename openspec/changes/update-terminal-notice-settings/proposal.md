## Why

When the update preview's Update in Terminal opens the terminal while a modal dialog is showing, the terminal sits behind that dialog and the user can't see it. Manage AI Tools already says so. A profile switch made in Settings opens the same preview, and its Update in Terminal (offered when an edited machine-wide skill stops the update on OpenSpec 2.4.1) opens the terminal behind Settings with no word.

## What Changes

- When Update in Terminal opens the terminal from a profile switch while Settings is still showing, the plugin says the command is ready in the terminal and to close Settings to answer its questions.
- Whether Settings is showing is judged when the user chooses Update in Terminal, so Settings closing while the preview is prepared gives no stale notice.
- No notice when Settings had already closed, or when the switch came from the status bar: nothing hides the terminal then.
- Manage AI Tools keeps its notice. When the command could only be copied, the copied notice is the only one, as today.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `cli-update`: Update in Terminal says when a dialog hides the terminal.

## Impact

- `services/UpdatePreviewService` (the hand-off's notice); tests in `UpdatePreviewServiceTest`.
- A uiSmoke journey for the Settings path, if the existing journeys can reach it.
- No CLI behaviour, flags or captures change.
