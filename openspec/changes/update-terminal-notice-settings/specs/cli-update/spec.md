## ADDED Requirements

### Requirement: Update in Terminal says when a dialog hides the terminal

When Update in Terminal opens the project terminal while a modal dialog hides it, the plugin SHALL say the command is ready there and name the dialog to close: Manage AI Tools for its own preview, Settings for a profile switch while Settings is still showing when the user chooses Update in Terminal. When nothing hides the terminal, or the command was only copied, the plugin SHALL NOT add this notice.

#### Scenario: From Manage AI Tools
- **WHEN** the user chooses Update in Terminal in a preview opened from Manage AI Tools and the terminal opens
- **THEN** the plugin SHALL say `openspec update` is ready in the terminal and to close Manage AI Tools to answer its questions, then reopen it to see the result

#### Scenario: From a profile switch in Settings
- **WHEN** the user switches profile in Settings, Settings is still showing when the user chooses Update in Terminal, and the terminal opens
- **THEN** the plugin SHALL say `openspec update` is ready in the terminal and to close Settings to answer its questions

#### Scenario: Settings already closed, or the status bar
- **WHEN** no modal dialog is showing when the user chooses Update in Terminal for a profile switch, because Settings closed first, even while the preview was being prepared, or the switch came from the status bar
- **THEN** the plugin SHALL NOT say a dialog hides the terminal

#### Scenario: Only copied
- **WHEN** no terminal can open and the command is copied instead
- **THEN** the plugin SHALL give only the copied notice, from any origin
