# Proposal

## Why

After Manage AI Tools sets a tool up, the plugin passes on the setup note OpenSpec prints, such as Hermes's "trust the repo" note. It decided whether to show the note from the command's flags: with no `--scope` on CLI 2.1+, it assumed the skills stayed on the machine and showed none.

But upstream's `init` picks its own scope (`resolveSkillScope`). It stays in the project when the project already has skills of its own, or when a saved scope says project, and there it prints the note. Captured runs on 2.1.0, 2.1.1 and 2.2.0 show the plugin hiding Hermes's note in exactly those cases. Found by the full parity sweep. Tracked in the linked tracker entry.

## What Changes

- **The note is the CLI's own.** After a successful `init`, the plugin reads the "Setup required for <tool>: <note>" line from the CLI's output and passes the whole line on, as printed, the tool named as the CLI names it. It shows none when the CLI printed none.
- **The guessing rule is removed.** `setupNoteAfter` re-derived from the flags when the CLI would print a note; it's gone.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `ai-integration`: the setup note passed on after a tool is set up is the one the CLI printed.

## Impact

- **Code:** `AiToolRegistry.setupLineFrom` replaces `setupNoteAfter`, and the plugin's own copy of the notes (`setupNote`, `UNIVERSAL_INSTALLER_TOOLS`) and `CliCommands.asksForProjectScope`, now unused, are removed; `ManageAiToolsDialog` reads the run's output.
- **Fixtures:** `scripts/capture-skills-scope.py` adds the "keep-existing" and "saved-project" cases and keeps each run's output (`setup-notes/*.out`), on 1.17.0, 2.0.0, 2.1.0, 2.1.1 and 2.2.0.
- **Tests:** `SetupNoteReaderContractTest` replays every captured run.
- **Platform:** none; IntelliJ 2024.2+ support is unaffected.
