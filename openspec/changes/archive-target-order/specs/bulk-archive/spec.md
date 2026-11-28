## ADDED Requirements

### Requirement: Archive target collisions follow the release

Before any spec is written, Bulk Archive SHALL block a selected change whose archive folder exists when the release checks the target first (1.8 or later, or no CLI). From 1.13.1, and with no CLI, it SHALL also block every change that resolves to the same folder as another, with the workflow's wording kept verbatim. Below 1.8 it SHALL NOT block, early or just before the archive. Where it checks first, a collision found just before a change's archive SHALL show as Failed.

#### Scenario: Existing target blocked before sync
- **WHEN** CLI 2.2 is detected and a selected change's archive folder already exists
- **THEN** that change SHALL be shown as blocked with "Archive directory already exists", followed by the folder's name, SHALL NOT be synced or archived, and the other changes SHALL still be archived

#### Scenario: Existing target from 1.8 to 1.13.0
- **WHEN** CLI 1.8 to 1.13.0 is detected and a selected change's archive folder already exists
- **THEN** that change SHALL be shown as blocked with the archive's own refusal, "Archive '<folder>' already exists.", before any spec is written

#### Scenario: Two changes resolve to the same folder
- **WHEN** CLI 1.13.1 or later is detected, or no CLI, and two selected changes resolve to the same archive folder
- **THEN** both SHALL be blocked before any spec is written, with the workflow's wording followed by the folder and the other change's name

#### Scenario: Before 1.8 the release decides
- **WHEN** CLI 1.5 to 1.7 is detected and a selected change's archive folder already exists
- **THEN** Bulk Archive SHALL NOT block it, early or just before its archive, and the row SHALL show the CLI's own result for that change

#### Scenario: A collision that appears mid-run
- **WHEN** the release checks the target first, and a selected change passed the early check but its archive folder exists just before its archive runs
- **THEN** its row SHALL show it as Failed with the refusal, and the remaining changes SHALL still be processed
