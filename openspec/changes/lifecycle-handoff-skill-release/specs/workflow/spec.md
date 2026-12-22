## ADDED Requirements

### Requirement: The lifecycle notice offers only a workflow that runs lifecycle actions

Before a lifecycle notice offers the agent's workflow, the plugin SHALL read, off the UI thread, the file the handoff would run. A skill that doesn't mention `lifecycle`, as none before OpenSpec 2.3 does, or a command file, which only 1.x writes, predates lifecycle actions: the notice SHALL NOT offer the handoff, and SHALL say the workflow would skip them too and that Update OpenSpec… rewrites the agent's skills. A file it can't read SHALL keep the offer.

#### Scenario: Skills from OpenSpec 2.2
- **WHEN** the project's archive actions would be skipped and the agent's archive skill is the one OpenSpec 2.2 generated
- **THEN** the notice SHALL offer to archive here or cancel, not "Archive with <tool>…", and SHALL say the workflow would skip the actions too and Update OpenSpec… rewrites the agent's skills

#### Scenario: Skills from OpenSpec 2.3 or later
- **WHEN** the agent's skill is one OpenSpec 2.3 or later generated
- **THEN** the notice SHALL offer the handoff as before

#### Scenario: A command file from OpenSpec 1.x
- **WHEN** the handoff would run a tool's command file rather than a skill
- **THEN** the notice SHALL NOT offer the handoff

#### Scenario: A skill file that can't be read
- **WHEN** a tool has the workflow but its file can't be read
- **THEN** the notice SHALL offer the handoff as before
