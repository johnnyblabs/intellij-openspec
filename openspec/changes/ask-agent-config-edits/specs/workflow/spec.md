## ADDED Requirements

### Requirement: Ask the Agent says when the router saves a project rule without asking again

When the router saves a lasting project rule to `openspec/config.yaml` without further approval, the Ask the Agent dialog SHALL say so; otherwise it SHALL NOT, since older routers edit the file only after the user approves the wording. The installed router decides, by its project-config reference. With no router found, a detected CLI of 2.4.1 or later, or no CLI detected, decides.

#### Scenario: A 2.4.1 router
- **WHEN** the installed router has its project-config reference and the user opens Ask the Agent
- **THEN** the dialog SHALL say that a lasting project rule is saved to `openspec/config.yaml` without asking again, and that a store asks first unless the rule is for the whole store

#### Scenario: An older router asks first
- **WHEN** the installed router has no project-config reference, whichever CLI is detected
- **THEN** the dialog SHALL NOT mention `openspec/config.yaml`

#### Scenario: No router found
- **WHEN** no router is found and the detected CLI is 2.4.1, or no CLI is detected
- **THEN** the dialog SHALL say it, as a 2.4.1 router would

### Requirement: Getting Started offers Ask the Agent

When the project has no changes yet and Ask the Agent is offered, Getting Started SHALL link to Ask the Agent below Explore, for a user who isn't sure what comes next. When Ask the Agent isn't offered (a CLI older than 2.2.0), the link SHALL NOT be shown.

#### Scenario: No changes on a 2.2 CLI
- **WHEN** the project has no changes and the detected CLI is 2.2.0 or later
- **THEN** Getting Started SHALL show an Ask the Agent link that runs Ask the Agent, whose existing notice covers a missing router

#### Scenario: A CLI without the router
- **WHEN** the project has no changes and the detected CLI is 2.1.1
- **THEN** Getting Started SHALL NOT show the Ask the Agent link

#### Scenario: Detection ends after Getting Started is drawn
- **WHEN** Getting Started showed the link with no CLI detected yet, and detection then finds 2.1.1
- **THEN** Getting Started SHALL redraw without the link
