## MODIFIED Requirements

### Requirement: Store root checks and problems

A store root SHALL be used only when the id is registered, `<store>/.openspec-store/store.yaml` names the same id, and `<store>/openspec` is a directory with a config file. Otherwise the plugin SHALL resolve no root and show the problem with the CLI's code (`unknown_store`, `invalid_store_pointer`, `store_identity_mismatch` or `unhealthy_store_root`) and a fix. A dedicated checkout follows its own requirement instead.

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

## ADDED Requirements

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
