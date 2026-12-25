## MODIFIED Requirements

### Requirement: Cross-platform data-dir resolution

The global-data-dir resolver SHALL follow upstream's `getGlobalDataDir` over the CLI's environment, platform and home: `$XDG_DATA_HOME/openspec` when that variable is not empty; else on Windows `%LOCALAPPDATA%\openspec` when not empty, else `<home>\AppData\Local\openspec`; else `<home>/.local/share/openspec`. The store and workset directories SHALL resolve under the data dir on every platform, verified through the parameterized resolver.

#### Scenario: Windows data dir uses LOCALAPPDATA with backslashes

- **WHEN** the resolver is invoked with the Windows platform flag set and `LOCALAPPDATA` present
- **THEN** the resolved global data dir SHALL be `<LOCALAPPDATA>\openspec` and its string form SHALL use backslash separators

#### Scenario: XDG_DATA_HOME overrides the Windows branch

- **WHEN** the resolver is invoked with the Windows platform flag set and `XDG_DATA_HOME` present
- **THEN** the resolved global data dir SHALL be derived from `XDG_DATA_HOME` rather than `LOCALAPPDATA`

#### Scenario: Store and workset directories resolve under the data dir

- **WHEN** the resolver is invoked on either the Windows or the non-Windows leg
- **THEN** the store directory and the workset directory SHALL resolve as children of the resolved global data dir

#### Scenario: Windows with no LOCALAPPDATA uses the profile's AppData

- **WHEN** the resolver is invoked with the Windows platform flag set, no `XDG_DATA_HOME`, and `LOCALAPPDATA` unset or empty
- **THEN** the resolved global data dir SHALL be `<home>\AppData\Local\openspec`, not `<home>/.local/share/openspec`

#### Scenario: A variable of only white space is used as given

- **WHEN** `XDG_DATA_HOME`, or on Windows `LOCALAPPDATA`, is set to a value of only white space
- **THEN** the resolver SHALL use it, as upstream's truthiness test does, and the relative folder it gives SHALL resolve against the folder the CLI runs in
- **AND** an empty value SHALL be treated as unset
- **AND** where the platform can't hold the result as a path, the plugin SHALL read no data folder rather than another one

#### Scenario: Each case matches the release's own answer

- **WHEN** the plugin's rule is given the environment, platform and home of a captured case
- **THEN** its string SHALL equal the one that release's `getGlobalDataDir` returned for that case, Windows separators included from 1.4.0

#### Scenario: The resolver reads the CLI's environment

- **WHEN** the plugin resolves the global data dir for a reader with no explicit environment
- **THEN** it SHALL read the environment, platform and home the CLI it runs is given, the same source the global config file is read by, not the IDE process's own environment
