## ADDED Requirements

### Requirement: A link at the archive target counts as taken

When the plugin checks whether a change's archive folder exists, a symbolic link at that name SHALL count as an existing folder on every release, whether or not it resolves, so the change is never moved or renamed onto it. The refusal SHALL follow the release's order: before any spec is written from 1.8.0 and with no CLI, after the specs are written before 1.8.0.

#### Scenario: A broken link at the target from 1.8.0
- **WHEN** CLI 1.8.0 or later is detected, or no CLI, and the archive folder's name is a symbolic link to nothing
- **THEN** the archive SHALL be refused before any spec is written, as that release's `archive` refuses it ("Archive '<folder>' already exists.")

#### Scenario: A broken link at the target before 1.8.0
- **WHEN** CLI 1.3 or 1.4 is detected, the plugin archives the change itself with spec sync, and the archive folder's name is a symbolic link to nothing
- **THEN** the specs SHALL be written and the archive refused, leaving the change active, as 1.3.0 to 1.7.0 write the specs and then fail to move the change onto the link

#### Scenario: A link that resolves
- **WHEN** the archive folder's name is a symbolic link to an existing folder
- **THEN** the target SHALL count as existing on every release, as every release's `archive` refuses it: after writing the specs before 1.8.0, before any spec write from 1.8.0

#### Scenario: Bulk Archive's early check
- **WHEN** CLI 1.8.0 or later is detected, or no CLI, and a selected change's archive folder name is a symbolic link, resolving or not
- **THEN** Bulk Archive SHALL block that change before any spec is written
