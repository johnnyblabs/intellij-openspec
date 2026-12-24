# openspec-root-resolution Specification

## Purpose
Find the project's OpenSpec root the way the OpenSpec CLI does, so every surface works on the files the CLI works on: the project's own `openspec/`, one in a parent folder, a registered store the project's config points at, or the machine-wide default store. Resolution reads only files on disk, runs off the UI thread, and reports why a named store can't be used.

## Requirements

### Requirement: Root resolution order

The plugin SHALL resolve the project's OpenSpec root in the CLI's order: the nearest qualifying `openspec/` in the project directory or its ancestors, then the `store:` pointer in that directory's config, then the global `defaultStore`, then no root. A directory qualifies when it holds a `specs/` or `changes/` directory or a `config.yaml` or `config.yml` file. Artifacts SHALL be read from `<root>/openspec`.

#### Scenario: A local planning tree is the root
- **WHEN** `<project>/openspec` has a `specs/` or `changes/` directory
- **THEN** the resolved root SHALL be the project with source `nearest`

#### Scenario: An ancestor's planning tree is the root
- **WHEN** the project directory has no qualifying `openspec/` and its parent directory's `openspec/` has a `changes/` directory
- **THEN** the resolved root SHALL be the parent directory with source `nearest`, as the CLI run from the project directory resolves it

#### Scenario: A local planning tree wins over a store pointer
- **WHEN** `<project>/openspec` has a `changes/` directory and its config also declares `store: demo`
- **THEN** the resolved root SHALL be the project with source `nearest`, and the plugin SHALL log the CLI's warning that the declaration is ignored

#### Scenario: A config-only directory with a pointer resolves to the store
- **WHEN** `<project>/openspec` holds only a config declaring `store: demo`, and `demo` is registered at `<store>`
- **THEN** the resolved root SHALL be `<store>` with source `declared` and store id `demo`

#### Scenario: The global default store applies when nothing local qualifies
- **WHEN** no local `openspec/` qualifies and the global config sets `defaultStore` to a registered store
- **THEN** the resolved root SHALL be that store with source `global_default`

#### Scenario: A bare directory does not qualify
- **WHEN** `<project>/openspec` exists but is empty, and no default store is set
- **THEN** the plugin SHALL resolve no root and SHALL treat the project as not set up

### Requirement: Resolution reads only files on disk

The plugin SHALL resolve the root from files alone: the project config, the global config `<config-dir>/openspec/config.json`, and the store registry `<data-dir>/openspec/stores/registry.yaml`. It SHALL NOT need the CLI. The config dir SHALL be `$XDG_CONFIG_HOME` when set, otherwise `~/.config` on macOS and Linux and `%APPDATA%` on Windows. All paths SHALL be compared after canonicalization.

#### Scenario: Resolve without a CLI
- **WHEN** no CLI is installed and the project declares a registered store
- **THEN** the plugin SHALL resolve the store root from the files on disk

#### Scenario: Matches the CLI's resolution
- **WHEN** a captured CLI `context --json` reports a root for a fixture layout
- **THEN** the plugin's resolution of the same layout SHALL report the same path, source and store id

#### Scenario: Paths are canonicalized
- **WHEN** the registered store path and the actual path differ only by a symlink such as `/tmp` and `/private/tmp`
- **THEN** the plugin SHALL treat them as the same root

### Requirement: Store sources follow the CLI release

The plugin SHALL honor a `store:` pointer only from CLI 1.5.0 and the global `defaultStore` only from CLI 1.7.0, judged against the release it follows: the detected CLI, or its target release when no CLI is detected. Below 1.5.0 only a local root SHALL resolve.

#### Scenario: Pointer ignored before 1.5.0
- **WHEN** the followed release is 1.4.1 and the project config declares a registered store
- **THEN** the plugin SHALL NOT resolve the store

#### Scenario: Default store ignored before 1.7.0
- **WHEN** the followed release is 1.5.0, nothing local qualifies, and `defaultStore` is set
- **THEN** the plugin SHALL NOT resolve the default store

#### Scenario: Default store honored from 1.7.0
- **WHEN** the followed release is 1.7.0 or later, nothing local qualifies, and `defaultStore` names a registered store
- **THEN** the plugin SHALL resolve that store with source `global_default`

### Requirement: Store root checks and problems

A store root SHALL be used only when the id is registered, `<store>/.openspec-store/store.yaml` names the same id, and `<store>/openspec` is healthy as the followed release judges it. Otherwise the plugin SHALL resolve no root and show the problem with the CLI's code (`unknown_store`, `invalid_store_pointer`, `store_identity_mismatch` or `unhealthy_store_root`) and a fix; a run the CLI fails gives its `context_failed` error. A dedicated checkout follows its own requirement.

#### Scenario: Declared store is not registered
- **WHEN** the project config declares `store: demo` and no store `demo` is registered
- **THEN** the plugin SHALL show an `unknown_store` problem naming the config file, and SHALL NOT show an empty tree as if the project had no specs

#### Scenario: Malformed pointer
- **WHEN** the project config's `store:` value is neither an id nor a map the followed release accepts, or the config does not parse
- **THEN** the plugin SHALL show an `invalid_store_pointer` problem

#### Scenario: Store identity mismatch
- **WHEN** the registered path's `.openspec-store/store.yaml` is missing or names a different id
- **THEN** the plugin SHALL show a `store_identity_mismatch` problem

#### Scenario: Unhealthy store root
- **WHEN** the registered store has no `openspec/` directory or no config file in it
- **THEN** the plugin SHALL show an `unhealthy_store_root` problem

#### Scenario: A store without its planning folders before OpenSpec 1.6.0
- **WHEN** the followed release is older than 1.6.0 and the store's `openspec/` has a config but has no `specs/`, `changes/` or `changes/archive/`
- **THEN** the plugin SHALL show an `unhealthy_store_root` problem; from 1.6.0 the store SHALL resolve

#### Scenario: A planning path that isn't a folder
- **WHEN** `openspec/specs` or `openspec/changes`, or `openspec/changes/archive` when `changes/` is a folder, exists as something other than a folder
- **THEN** the plugin SHALL show an `unhealthy_store_root` problem, except as the next scenario says

#### Scenario: A changes path that is a file before OpenSpec 1.6.0
- **WHEN** the followed release is older than 1.6.0 and the store's `openspec/changes` is a file
- **THEN** the plugin SHALL show the CLI's `context_failed` error, `ENOTDIR: not a directory, stat '<store>/openspec/changes/archive'`, with no fix and no origin prefix

#### Scenario: Every reason the CLI gives
- **WHEN** a store root has more than one problem, such as no config and `specs` as a file
- **THEN** the problem SHALL list every reason in the CLI's order and words, joined by a space

### Requirement: Every surface uses the resolved root

The spec tree, the changes list, validation, archive, Sync Specs, the workflow panel, Explore's context, new-change creation, file icons and inspections SHALL read and write artifacts under the resolved root. Project initialization SHALL keep writing the local `<project>/openspec`. When `<project>/openspec` has a planning tree, the resolved root SHALL be the project, so behavior SHALL be unchanged.

#### Scenario: The tree shows the store's specs
- **WHEN** the project declares a registered store that has specs and changes
- **THEN** the spec tree and changes list SHALL show the store's specs and changes

#### Scenario: Built-in validation reads the store
- **WHEN** the project resolves to a store and validation runs without a CLI
- **THEN** the built-in validator SHALL validate the store's changes and specs

#### Scenario: Sync Specs writes into the store
- **WHEN** the user syncs a change in a store project
- **THEN** the merged main spec SHALL be written under `<store>/openspec/specs`

#### Scenario: Unchanged without a store
- **WHEN** the project has a local `openspec/` with specs and changes
- **THEN** every surface SHALL read the same paths as before this change

#### Scenario: A pointer-only config is not nudged to add a schema
- **WHEN** the followed release is 1.5.0 or later, and `<project>/openspec/config.yaml` declares `store: demo` and no `schema:`, and that `openspec/` folder has no planning shape
- **THEN** the config inspection SHALL NOT suggest adding a `schema` field, because the CLI follows the pointer and the store's config governs the schema

#### Scenario: A pointer beside a planning tree is nudged to add a schema
- **WHEN** `<project>/openspec/config.yaml` declares any `store:` value and no `schema:`, and that `openspec/` folder has a `specs/` or `changes/` folder the followed release counts as planning (from 1.13.1, not one holding `.openspec-store/store.yaml`)
- **THEN** the config inspection SHALL suggest adding a `schema` field, because the CLI ignores the pointer there and defaults the schema to `spec-driven`

#### Scenario: A pointer the CLI can't follow in a config-only folder is not nudged
- **WHEN** the followed release is 1.5.0 or later, and a config-only `openspec/config.yaml` declares a `store:` value the CLI can't follow (malformed for that release, an unregistered id, or an unbound dedicated checkout), and no `schema:`
- **THEN** the config inspection SHALL NOT suggest adding a `schema` field, because the CLI stops with its own error rather than defaulting the schema

#### Scenario: Before stores, a store key is nudged
- **WHEN** the followed release is earlier than 1.5.0, and `openspec/config.yaml` declares `store:` and no `schema:`
- **THEN** the config inspection SHALL suggest adding a `schema` field, because that release ignores the key and defaults the schema

#### Scenario: Init writes locally
- **WHEN** the user initializes OpenSpec in a project
- **THEN** the plugin SHALL create the local `<project>/openspec`, never a store tree

### Requirement: Root resolution stays off the UI thread

Resolution SHALL run on a background thread and be cached. Reading the cached root SHALL never touch the disk, refresh the file system or run the CLI, so actions, inspections and file-event handlers may read it. Until the first resolution finishes, the tool window SHALL show a resolving state rather than an empty or local tree.

#### Scenario: Reading the root does no work
- **WHEN** an action update, an inspection or a file-event handler reads the root
- **THEN** it SHALL get the cached value without file-system refresh, disk reads or a CLI run

#### Scenario: Resolving state at startup
- **WHEN** the tool window opens before the first resolution finishes
- **THEN** it SHALL show a resolving state and then the resolved tree, without first showing a different root

### Requirement: Root changes are picked up

The plugin SHALL re-resolve when the local `openspec/` or its config changes, when the global config or the store registry changes, when the resolved root is deleted, and on Refresh. It SHALL watch the resolved `<root>/openspec` for file changes even when it lies outside the project, and stop watching a root it no longer uses.

#### Scenario: Adding a pointer switches to the store
- **WHEN** the user adds `store: demo` to a config-only `openspec/config.yaml` and saves
- **THEN** the plugin SHALL re-resolve and the tree SHALL show the store

#### Scenario: Store file changes appear
- **WHEN** a change is created in the store's `openspec/changes` outside the IDE
- **THEN** the changes list SHALL show it after the file system reports the change, or after Refresh

#### Scenario: Old watch released
- **WHEN** the resolved root changes from one store to another
- **THEN** the plugin SHALL stop watching the old store's tree

### Requirement: Root paths come from the resolver

Plugin code SHALL obtain OpenSpec root paths only from the resolver. A hygiene test SHALL fail when code outside the resolver and an allow-list builds an `openspec` root path by hand.

#### Scenario: A hand-built path fails the build
- **WHEN** a class outside the allow-list builds `basePath + "/openspec/changes"`
- **THEN** the hygiene test SHALL fail naming the file and line

### Requirement: Where the specs live is shown

When the resolved root isn't the project's own `openspec/`, the Browse tree's root label SHALL name it: a store by id with its source (`declared` or `global default`), or `parent folder`. Its tooltip SHALL give the root's path and, for a root outside the project, say to commit changes from that folder's own repository. A project's own root SHALL keep the plain label.

#### Scenario: A declared store is named
- **WHEN** the project's config points at the registered store `demo`
- **THEN** the tree's root label SHALL read `OpenSpec · store demo (declared)` and its tooltip SHALL give the store's path and the commit advice

#### Scenario: The global default store is named
- **WHEN** the root resolves from the global `defaultStore` `demo`
- **THEN** the tree's root label SHALL read `OpenSpec · store demo (global default)`

#### Scenario: A parent folder's root is named
- **WHEN** the root is a parent folder's `openspec/`
- **THEN** the tree's root label SHALL read `OpenSpec · parent folder` and its tooltip SHALL give that folder's path

#### Scenario: A project's own root is unchanged
- **WHEN** the project has its own planning tree
- **THEN** the tree's root label SHALL read `OpenSpec` with no provenance

### Requirement: An ignored store pointer is shown

When the project's config has a `store:` key that the followed release reads but the project's own planning tree wins, the plugin SHALL show a hint in the Browse tree saying the store is ignored and why. For a value the release refuses, the hint SHALL give the CLI's reason for that release. The plugin SHALL notify once when that state begins, and again only when it turns from an accepted value to a refused one or back.

#### Scenario: Pointer next to a local planning tree
- **WHEN** `openspec/config.yaml` declares `store: demo` and `openspec/changes/` exists in the project
- **THEN** the tree SHALL show a hint that store `demo` is ignored because the project has its own `openspec/` tree

#### Scenario: Notified once
- **WHEN** the ignored-pointer state begins and the tree then refreshes several times
- **THEN** the plugin SHALL show one notification about it, not one per refresh

#### Scenario: A refused value next to a local planning tree
- **WHEN** the followed release is 1.5.0 or later, `openspec/changes/` exists, and `openspec/config.yaml` holds `store: 42`
- **THEN** the tree SHALL show a hint that the store key can't be used and is ignored, with the CLI's reason: `the store key must be a single store id string` before 2.4.0, `the store key must be a store id, or a map with id and checkout` from 2.4.0

#### Scenario: A map the release refuses
- **WHEN** the followed release is 2.3.0, `openspec/specs/` exists, and the config holds a `store:` map with `id: demo`
- **THEN** the tree SHALL show the refused-value hint, because a map is accepted only from 2.4.0

#### Scenario: A bad map from 2.4.0
- **WHEN** the followed release is 2.4.1, `openspec/changes/` exists, and the config holds a `store:` map with `id: demo` and `checkout: other`
- **THEN** the hint SHALL give the CLI's reason `a store map needs an id, and may only add checkout set to 'shared' or 'dedicated'`

#### Scenario: A refused value is notified once
- **WHEN** the refused-value state begins, and the value is then edited to another refused value
- **THEN** the plugin SHALL show one notification, not two

#### Scenario: Turning from accepted to refused is notified
- **WHEN** the config holds `store: demo` beside `openspec/changes/`, and is then edited to `store: 42`
- **THEN** the plugin SHALL show a second notification, for the refused value

#### Scenario: The notification opens the config at the key
- **WHEN** the user chooses the notification's Open config.yaml action
- **THEN** the plugin SHALL open `openspec/config.yaml` with the caret on the `store:` key

#### Scenario: Before store pointers nothing is shown
- **WHEN** the followed release is 1.3.0 and a config beside `openspec/changes/` holds `store: 42` or `store: demo`
- **THEN** the tree SHALL show no ignored-pointer hint and the plugin SHALL NOT notify, because that release doesn't read the key

#### Scenario: An unreadable config before 2.3.0 is not a refused pointer
- **WHEN** the followed release is 2.2.0, `openspec/changes/` exists, and the config holds `store: demo` beside a `lifecycle:` block the CLI can't parse
- **THEN** the tree SHALL show no ignored-pointer hint, because the CLI reports the whole config as unreadable instead; from 2.3.0 the same config SHALL get the accepted-value hint

### Requirement: Store files are edited without the not-in-project prompt

Files under the resolved root that lie outside the project SHALL be writable without the platform's "file does not belong to the project" prompt. Such a file SHALL show an editor banner naming the store or folder and saying to commit changes from its own repository. The banner SHALL be dismissible for the project. Deciding either SHALL NOT read the disk or run the CLI.

#### Scenario: Typing in a store spec
- **WHEN** the user edits a spec in the resolved store
- **THEN** no "does not belong to the project" prompt SHALL appear

#### Scenario: The banner names the store
- **WHEN** the user opens a file in the resolved store `demo`
- **THEN** an editor banner SHALL say the file is in OpenSpec store `demo`, outside this project, and to commit changes from the store's own repository

#### Scenario: Files elsewhere keep the platform's prompt
- **WHEN** the user edits a file outside both the project and the resolved root
- **THEN** the platform's own prompt SHALL behave as before

### Requirement: A tree hint never initializes over a store

Activating a hint under the Browse tree's root SHALL run Initialize only for the hint that says the project isn't set up. The hints for an unusable store and for an ignored store pointer SHALL NOT initialize, because a new local planning tree would silently override the store.

#### Scenario: The not-set-up hint initializes
- **WHEN** the project resolves no root and has no store problem, and the user double-clicks the tree's hint
- **THEN** the plugin SHALL run Initialize

#### Scenario: The store-problem hint doesn't
- **WHEN** the project points at a store that can't be used and the user double-clicks the tree's hint
- **THEN** the plugin SHALL NOT run Initialize and SHALL NOT create `openspec/specs` or `openspec/changes` in the project

#### Scenario: The ignored-pointer hint doesn't
- **WHEN** the tree shows the ignored-pointer hint and the user double-clicks it
- **THEN** the plugin SHALL NOT run Initialize

### Requirement: Store problems name the store

When a declared or default store can't be used and its id is known, the Getting Started card and the Browse tree hint SHALL name it, for example "The OpenSpec store 'demo' can't be used", followed by the CLI's message and fix.

#### Scenario: Unhealthy store named
- **WHEN** the project points at registered store `sick`, whose root has no `openspec/` directory
- **THEN** the card title SHALL read "The OpenSpec store 'sick' can't be used"

### Requirement: A store kept at specs or changes follows the CLI release

From CLI 1.13.1, the plugin SHALL NOT count a `specs/` or `changes/` directory holding `.openspec-store/store.yaml` as planning content of the `openspec/` above it, judged against the release it follows. Before 1.13.1, or with a release that can't be read, any `specs/` or `changes/` directory SHALL count. For the project directory's `openspec/`, the disk resolver and the in-memory check SHALL agree.

#### Scenario: Store metadata in changes, from 1.13.1
- **WHEN** the followed release is 1.13.1 or later, and `<project>/openspec` has no config and only a `changes/` directory holding `.openspec-store/store.yaml`
- **THEN** that `openspec/` SHALL NOT qualify, and with nothing else qualifying no root SHALL resolve

#### Scenario: Store metadata in changes, before 1.13.1
- **WHEN** the followed release is 1.13.0 and the layout is the same
- **THEN** the resolved root SHALL be the project with source `nearest`

#### Scenario: A store pointer beside store metadata
- **WHEN** `<project>/openspec` has a config declaring a registered store and a `changes/` directory holding store metadata
- **THEN** the plugin SHALL resolve the declared store on 1.13.1 and later, and the project with source `nearest` before 1.13.1

#### Scenario: The default store beside store metadata
- **WHEN** the global `defaultStore` names a registered store and the project's only `openspec/` holds store metadata in `changes/`
- **THEN** the plugin SHALL resolve the default store on 1.13.1 and later, and the project with source `nearest` before 1.13.1

### Requirement: A store pointer beside a lifecycle block resolves from CLI 2.3

From CLI 2.3.0, judged against the release the plugin follows, the plugin SHALL read a project config's `store:` pointer without the config's top-level `lifecycle:` entries, so a YAML problem confined to them SHALL NOT make the pointer malformed. Below 2.3.0 such a config SHALL still give an `invalid_store_pointer` problem.

#### Scenario: Pointer beside a block with an alias that has no anchor
- **WHEN** the followed release is 2.3.0, `openspec/config.yaml` declares `store: demo` beside a `lifecycle:` block whose only problem is an alias with no anchor, and store `demo` is registered and healthy
- **THEN** the plugin SHALL resolve store `demo`

#### Scenario: The same pointer on an older release
- **WHEN** the followed release is 2.2.0 and the project config is the file above
- **THEN** the plugin SHALL show an `invalid_store_pointer` problem

### Requirement: The store map form follows the CLI release

From CLI 2.4.0, judged against the followed release, a `store:` value SHALL be read as the CLI reads it: an id, or a map with a string `id` and an optional `checkout` of `shared` or `dedicated`, and nothing else. Any other map SHALL be an `invalid_store_pointer` problem with the CLI's `invalid_map` message and fix. Below 2.4.0 a map SHALL be malformed in that release's words.

#### Scenario: A map naming a registered store
- **WHEN** the followed release is 2.4.0 and the project config declares `store: {id: demo}` or `store: {id: demo, checkout: shared}`, with store `demo` registered and healthy
- **THEN** the plugin SHALL resolve the registered store `demo` as `declared`

#### Scenario: A map with an unknown key
- **WHEN** the followed release is 2.4.0 and the project config declares `store: {id: demo, colour: blue}`
- **THEN** the plugin SHALL show an `invalid_store_pointer` problem saying a store map needs an id and may only add `checkout` set to `shared` or `dedicated`

#### Scenario: A map on an older release
- **WHEN** the followed release is 2.3.0 and the project config declares `store: {id: demo}`
- **THEN** the plugin SHALL show an `invalid_store_pointer` problem saying the store key must be a single store id string

### Requirement: Dedicated store checkouts resolve through the binding

From CLI 2.4.0, a pointer with `checkout: dedicated` SHALL resolve to the checkout named in `openspec/.local/store-checkout.yaml`, checked in the CLI's order: store id, nested Git checkout, binding, then the checkout's identity and health. Its problems SHALL carry the CLI's code, message, fix and recovery. A resolved root SHALL record its binding file.

#### Scenario: A bound checkout is the root
- **WHEN** the followed release is 2.4.0, the project declares a dedicated `demo`, and its binding names a healthy checkout of `demo` made for this project directory
- **THEN** the plugin SHALL resolve that checkout as `declared` store `demo`, with the binding file recorded

#### Scenario: No binding yet
- **WHEN** the project declares a dedicated `demo` and has no binding file
- **THEN** the plugin SHALL show a `store_checkout_unbound` problem with recovery `agent`, whose fix names the registered checkout of `demo` when one is registered

#### Scenario: A binding made for another directory
- **WHEN** the binding file was made for another project directory, names another store, cannot be read, or names a checkout that is missing, another store's or unhealthy
- **THEN** the plugin SHALL show a `store_checkout_binding_invalid` problem with recovery `user` and the CLI's reason

#### Scenario: A nested Git checkout
- **WHEN** the project directory is a separate Git checkout below the project that declares a dedicated store
- **THEN** the plugin SHALL show a `store_checkout_project_mismatch` problem with recovery `user`

### Requirement: A dedicated checkout problem says who fixes it

For a dedicated checkout problem the plugin SHALL show the CLI's message, keep the CLI's fix word for word and offer to copy it. For recovery `agent` it SHALL say to ask the user's AI agent to create the checkout and run `openspec store bind`, and title the problem as the store needing its own checkout. It SHALL NOT claim an agent is running.

#### Scenario: An unbound dedicated checkout
- **WHEN** the root problem is `store_checkout_unbound` for store `demo`
- **THEN** the Getting Started card SHALL be titled that store `demo` needs its own checkout, show the CLI's message and the advice to ask an AI agent, and offer a button that copies the CLI's fix

#### Scenario: A user recovery
- **WHEN** the root problem is `store_checkout_binding_invalid`
- **THEN** the card SHALL show the CLI's message and fix with no agent advice, and the copy button

### Requirement: A dedicated checkout is named

A root resolved through a binding SHALL never count as the project's own root, even inside the project. The tree's root label SHALL read `OpenSpec · store <id> (declared, dedicated checkout)`, its tooltip SHALL give the checkout and binding file, and the editor banner SHALL name this project's own checkout of the store and say to commit from the store's repository.

#### Scenario: A checkout kept in the project
- **WHEN** the project is bound to a checkout of `demo` under its own `openspec/.local/`
- **THEN** the tree's root label SHALL read `OpenSpec · store demo (declared, dedicated checkout)` and a file in the checkout SHALL show the dedicated-checkout banner

#### Scenario: A checkout elsewhere
- **WHEN** the project is bound to a checkout of `demo` outside the project
- **THEN** the label and banner SHALL be the same

### Requirement: The CLI's local state is not planning

Files under the resolved root's `openspec/.local/` folder SHALL NOT be treated as OpenSpec files by inspections, annotators or line markers, on any release, as the CLI never reads them.

#### Scenario: A clone kept beside a planning tree
- **WHEN** the project has its own planning tree and a store checkout lies in `openspec/.local/demo/`
- **THEN** a spec file in that checkout SHALL NOT be inspected as one of the project's specs

#### Scenario: A spec beside it
- **WHEN** the same project has `openspec/specs/own/spec.md`
- **THEN** that spec SHALL still be inspected

### Requirement: Binding changes are picked up

The resolver SHALL re-resolve when the declaring project's `openspec/.local/` folder or its binding file is created, changed or deleted.

#### Scenario: Binding a checkout
- **WHEN** the project shows `store_checkout_unbound` and the binding file is then written
- **THEN** the plugin SHALL re-resolve and show the bound checkout's specs

#### Scenario: Unbinding a checkout
- **WHEN** the binding file of a resolved dedicated root is deleted
- **THEN** the plugin SHALL re-resolve and show `store_checkout_unbound`
