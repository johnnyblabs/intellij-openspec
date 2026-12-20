## ADDED Requirements

### Requirement: Terminal hand-offs run the plugin's CLI

A command the plugin hands to the terminal, or copies when no terminal can open, SHALL start with the executable the plugin's own CLI runs use: the detected CLI, which is the path set in Settings when that path works. It SHALL be quoted for the terminal's shell when it needs quoting. The command SHALL use the bare `openspec` with no detected CLI, in a WSL terminal, or where the shell can't take the path safely.

#### Scenario: A configured CLI that isn't on the PATH
- **WHEN** the CLI path in Settings is `/opt/openspec 2.4/bin/openspec`, which the shell's PATH doesn't find, and the user chooses Update in Terminal
- **THEN** the terminal SHALL get `'/opt/openspec 2.4/bin/openspec' update`, not `openspec update`

#### Scenario: Every hand-off builds the command the same way
- **WHEN** the user chooses Update in Terminal, Run in Terminal for the legacy cleanup, Run openspec init in Terminal, or Customize workflows
- **THEN** each command SHALL start with the same executable

#### Scenario: No terminal can open
- **WHEN** the terminal can't open for a hand-off
- **THEN** the clipboard SHALL get the same command the terminal would have got

#### Scenario: No detected CLI
- **WHEN** no CLI was detected
- **THEN** the command SHALL start with the bare `openspec`

#### Scenario: PowerShell
- **WHEN** the terminal's shell is PowerShell and the detected CLI is `C:\Program Files\nodejs\openspec.cmd`
- **THEN** the terminal SHALL get `& 'C:\Program Files\nodejs\openspec.cmd' update`, since a quoted path alone runs nothing there

#### Scenario: A WSL terminal
- **WHEN** the terminal's shell is `wsl.exe`, or the project is in a WSL folder
- **THEN** the command SHALL start with the bare `openspec`, which the WSL shell finds on its own PATH
