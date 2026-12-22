## ADDED Requirements

### Requirement: Change names follow the CLI's rule

A change name the plugin creates SHALL pass `openspec new change`'s name check for the followed release (the detected CLI's, else the target's): before 1.7.0 kebab-case starting with a letter, from 1.7.0 kebab-case of at most 200 characters. New Change, Propose and Fast-Forward SHALL refuse any other name with `validateChangeName`'s message before creating anything, and SHALL NOT rewrite it, with or without the CLI.

#### Scenario: A name with spaces and capitals
- **WHEN** the user types `Add Auth` in New Change
- **THEN** the dialog SHALL show "Change name must be lowercase (use kebab-case)" and SHALL NOT create `add-auth` or any other change

#### Scenario: A leading digit follows the release
- **WHEN** the user types `2fa-login` and the followed release is 1.6.0
- **THEN** the plugin SHALL refuse it with "Change name must start with a letter"; from 1.7.0 it SHALL accept it

#### Scenario: Too long from 1.7.0
- **WHEN** the followed release is 1.7.0 or later and the name has 201 characters
- **THEN** the plugin SHALL refuse it with "Change name is too long (200 characters max)"

#### Scenario: No CLI
- **WHEN** no CLI is detected and the name is refused by the target release's rule
- **THEN** the plugin SHALL NOT write a change folder under any name

#### Scenario: A name derived from the description
- **WHEN** Propose or Fast-Forward derives the name from a description such as `Add - OAuth  login!`
- **THEN** the derived name SHALL have no consecutive, leading or trailing hyphen (`add-oauth-login`), and a derived name the rule still refuses SHALL be shown with the reason, so the user can type one
