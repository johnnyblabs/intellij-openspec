## ADDED Requirements

### Requirement: CLI runs wait for linked preset downloads

From CLI 2.4.0, a run of a command the CLI gets linked presets ready for SHALL start its CLI timeout only once the commit folder of each git preset its root links exists, as the CLI places it. The wait SHALL end at the CLI's own Git time limits. While it waits, the progress text SHALL be the CLI's download line. Other commands, older releases and runs with nothing to download SHALL keep the plain timeout.

#### Scenario: A first download longer than the timeout completes
- **WHEN** the followed release is 2.4.0, a `list` run's root config links `repo` and `sha` whose commit folder is missing, and the CLI timeout is 30 seconds
- **THEN** the plugin SHALL NOT stop the run while that folder is missing and within the Git time limits
- **AND** the CLI timeout SHALL count from the moment the folder appears

#### Scenario: A commit already downloaded
- **WHEN** the commit folder for every git link already exists in the CLI's data folder
- **THEN** the run's CLI timeout SHALL apply from its start

#### Scenario: A command that downloads nothing
- **WHEN** a `doctor` run's root links a git preset whose commit folder is missing
- **THEN** the run's CLI timeout SHALL apply from its start

#### Scenario: A store root's own links
- **WHEN** the project points at a store whose config links a git preset whose commit folder is missing
- **THEN** a `list` run SHALL wait for that store's download

#### Scenario: The download folder is found as the CLI finds it
- **WHEN** a git link's repo is an HTTPS URL, an SSH URL or a short SSH form such as `git@host:acme/presets.git`
- **THEN** the plugin SHALL look for the commit folder at the path the captured CLI release downloads it to

#### Scenario: Progress shows the CLI's line
- **WHEN** a run waits for a download of `https://example.com/acme/presets`
- **THEN** its progress text SHALL read `Downloading the preset collection https://example.com/acme/presets...`

#### Scenario: A run stopped during a download says so
- **WHEN** a run is stopped while a commit folder is still missing
- **THEN** the message SHALL name the preset collection, say the download starts again on the next run and may have left a partial download, and give the CLI's fix for a failed download

#### Scenario: Older releases keep the plain timeout
- **WHEN** the followed release is 2.3.0 and the config links a git preset
- **THEN** the run's CLI timeout SHALL apply from its start
