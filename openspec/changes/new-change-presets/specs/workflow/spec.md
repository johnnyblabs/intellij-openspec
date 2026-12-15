## ADDED Requirements

### Requirement: Creating a change keeps the project's linked preset

When `openspec/config.yaml` links presets and the CLI is 2.4.0 or later, or undetected, the flows that create a change SHALL offer each linked preset in order, the first as the default, then each schema as using no preset, reading the presets from the root the CLI resolves. The default SHALL be preselected and pass neither `--preset` nor `--schema`. Another preset SHALL pass `--preset`, a schema SHALL pass `--schema`, and the lifecycle read SHALL use the same flag.

#### Scenario: The default
- **WHEN** the project links the presets `team` then `other` and the user creates a change without changing the selection
- **THEN** the plugin SHALL run `openspec new change <name>` with neither flag, and the change SHALL record `preset: team`, as the agent's workflow would

#### Scenario: Another preset
- **WHEN** the user selects the preset `other`
- **THEN** the plugin SHALL run `openspec new change <name> --preset other` and read `instructions create --preset other --json` for its lifecycle notice

#### Scenario: A schema, with no preset
- **WHEN** the user selects a schema
- **THEN** the plugin SHALL pass `--schema <schema>` and no `--preset`, and the change SHALL use no preset

#### Scenario: One schema and linked presets
- **WHEN** the project has one schema and links presets
- **THEN** the selector SHALL still be shown, since there is more than one way to create the change

#### Scenario: A project pointing to a store
- **WHEN** the project's `config.yaml` only points to a store whose config links `other` then `team`
- **THEN** the selector SHALL offer `other` as the default, as the CLI resolves it

#### Scenario: Linked presets the plugin can't read
- **WHEN** `config.yaml` has a `presets` key whose names the plugin can't read
- **THEN** the selector SHALL still offer and preselect the default, passing neither flag

#### Scenario: The Settings default schema
- **WHEN** the project links presets and the Settings default schema is set
- **THEN** the default preset SHALL still be preselected, as upstream ranks a preset ahead of the project's schema

### Requirement: Creating a change says when linked presets won't apply

When `openspec/config.yaml` links presets but the change will be created by a CLI below 2.4.0, or without the CLI, the flows that create a change SHALL name the linked presets. They SHALL say the change gets a schema and none of the presets' rules or actions. They SHALL offer schemas only, and SHALL NOT block creation, since those releases create the change without a warning.

#### Scenario: A 2.3 CLI
- **WHEN** the detected CLI is 2.3.0 and the project links `team`
- **THEN** the New Change dialog SHALL show the notice naming `team` and OpenSpec 2.3.0, and creating SHALL run `openspec new change <name>` as today

#### Scenario: No CLI
- **WHEN** the CLI is unavailable and the project links presets
- **THEN** the notice SHALL say the plugin's own scaffold can't apply presets, and the change SHALL record a `schema:`

## MODIFIED Requirements

### Requirement: New Change action

New Change SHALL do what OpenSpec's `new` workflow does: create the change without any artifact. It SHALL be gated on the `new` workflow, so on a profile without it the action is disabled with the profile suffix. It SHALL ask for a name and, when there is more than one way to create the change, a preset or schema, and leave every artifact, the proposal first, for Continue or the workflow panel. Creation SHALL run off the EDT.

#### Scenario: Scaffold a change
- **WHEN** the user runs New Change with `new` in the active profile and submits the dialog
- **THEN** the plugin SHALL create the change as `openspec new change` does (through the CLI when it is available, without `--description`), with no artifact file, select the change in the workflow panel, and generate nothing

#### Scenario: Not in the profile
- **WHEN** the active profile does not include `new`, as on core
- **THEN** New Change SHALL be shown disabled with the profile suffix, as Fast-Forward and Continue are

### Requirement: Propose action

Propose SHALL do what OpenSpec's `propose` workflow does: create a change and produce every artifact it needs before apply. It SHALL ask for a description. With Direct API it SHALL also offer a change name and a preset or schema, create the change and generate the artifacts needed before apply from the description, and stop there. With clipboard or editor tab it SHALL hand the description to the AI tool's own propose workflow. Creation SHALL run off the EDT.

#### Scenario: Change creation
- **WHEN** the user proposes a change with Direct API as the delivery method
- **THEN** the plugin SHALL create the change off the EDT, as `openspec new change` does (through the CLI when it is available, without `--description`), switch the workflow panel to it, and generate the artifacts the change needs before apply, using the description as the request, leaving any other artifact ungenerated

#### Scenario: Schema selection during propose
- **WHEN** multiple schemas are available or presets are linked, and the user proposes a change with Direct API
- **THEN** the Propose dialog SHALL display the creation selector, and a chosen schema SHALL be passed as `--schema "<schema>"` and a chosen preset other than the default as `--preset "<preset>"` when the change is created

#### Scenario: No template design or tasks files
- **WHEN** a change is created without the CLI
- **THEN** no template `design.md` or `tasks.md` SHALL be written, because upstream never creates them and the CLI would report them as done

#### Scenario: Handoff to the AI tool's propose workflow
- **WHEN** the user proposes a change with clipboard or editor tab as the delivery method, and the project has the tool's generated propose skill or command
- **THEN** the dialog SHALL ask only for the description, and the plugin SHALL deliver that tool's propose invocation followed by the description, and SHALL NOT create the change itself

#### Scenario: Empty description in a handoff
- **WHEN** the user proposes with clipboard or editor tab and leaves the description empty
- **THEN** the plugin SHALL deliver the propose invocation alone, so the agent asks what to build

#### Scenario: Propose workflow not installed
- **WHEN** the user proposes with clipboard or editor tab and the project has no generated propose skill or command for any candidate tool
- **THEN** the plugin SHALL warn that the propose workflow is missing and offer **Update OpenSpec…**, and SHALL NOT create a change

#### Scenario: Direct API needs a description
- **WHEN** the user proposes with Direct API and the description is empty
- **THEN** the dialog SHALL NOT allow the request to be submitted
