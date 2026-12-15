# Design

## Context

`ConfigValidationInspection` adds an INFORMATION advisory to an `openspec/config.yaml` with no root `schema:` key. The plugin invented this advisory (`openspec validate` says nothing about a config), so it must be right whenever it's shown, and its text claims the schema "defaults to 'spec-driven'".

Today it's skipped for a `store:` key, whatever the folder holds, and on every release.

## The CLI's rule, from the capture

```mermaid
flowchart TD
    A["config.yaml has no schema:"] --> B{"release reads store pointers<br/>(1.5.0+) and store: is set?"}
    B -- no --> D["root is local: schema defaults to spec-driven<br/><b>advisory</b>"]
    B -- yes --> C{"openspec/ has a planning shape<br/>(specs/ or changes/)?"}
    C -- yes --> D
    C -- no --> E{"pointer usable?"}
    E -- yes --> F["root is the store: its config sets the schema<br/>no advisory"]
    E -- no --> G["run stops (unknown_store, invalid_store_pointer, unbound checkout)<br/>no advisory"]
```

- `classifyOpenSpecDir` (`project-config.js`) reads the pointer and the folder's shape. `root-selection.js` follows the pointer only when there is no planning shape; beside one it's read but not followed (it names it in its "the declaration is ignored" warning).
- `readProjectConfig` separately drops a `store:` the release can't parse, with "Warning: ignoring invalid store: field". That warning appears beside a planning shape and changes nothing about the schema.
- `readProjectConfig` warns "Invalid 'schema' field in config (must be non-empty string)" for a `schema:` that isn't a non-empty string, and the schema defaults. The workflow commands read it only when the root is local, but `doctor` (from 1.5.0) re-reads a pointer folder's own config, and `update` (from 2.3.0, `project-skills-scope.js` `keepsProjectSkills`) reads it whatever the root. The capture runs both on every layout.
- The capture (`config-schema-default/`) shows each case. The store names its own schema, `store-flow`, so `status` tells a store-governed run (`store-flow`) from a defaulted one (`spec-driven`). The change folder is the project's, and `status` is `spec-driven`, for every pointer form beside `changes/` or `specs/`, and for everything on 1.3.0. Store-metadata folders count as planning through 1.13.0 and not from 1.13.1.

## Decisions

- **Gate on the folder's shape, not the pointer's validity.** Whether a pointer is valid decides only between the store and a stopped run, and neither defaults the schema. So the inspection needs no pointer parsing, and can't drift from `parseStoreDeclaration`'s rules across releases.
- **The resolver's planning-shape rule, on the in-memory file system.** `OpenSpecFileUtil.hasPlanningShape` is the check the root lookup already uses: `specs/` or `changes/` is a folder and, from 1.13.1, holds no `.openspec-store/store.yaml`. It reads VFS children only, no disk and no CLI, as an inspection must. The release is asked for only when a folder holds store metadata. The method becomes public, and nothing else changes.
- **The config's own folder.** The check uses the folder holding the inspected `config.yaml`, which is the folder the CLI classifies when it starts from that project.
- **Releases before stores.** Below 1.5.0 (`RootResolver.STORE_POINTER`), `store:` exempts nothing. With no detected release, the plugin follows its target release, as the other release-gated checks in the inspection do (`ValidationRelease.followed`).
- **A config-only folder with an unusable pointer keeps no advisory.** The CLI stops there, and the root resolver already shows that problem with the CLI's code. Adding "defaults to 'spec-driven'" would be false.
- **The advisory's gate.** "The local config is the one the CLI uses for the schema": no `store:` key, or a release before 1.5.0, or a planning shape. The advisory needs that and no `schema:` key, and on 2.4 no linked presets.
- **The schema warning has no gate.** A `schema:` key whose value isn't a non-empty string is flagged wherever the config parses, presets or not, with the CLI's text word for word, as for `skillsScope`. Some command warns in every case but one: on 1.5.0 through 2.2.x, a config-only folder whose pointer the CLI can't follow fails every command before any reads the schema (`schema-empty-bad-pointer-config-only`). Matching that would mean judging the pointer and the store registry in the inspection; the config already fails for its pointer, and the value is one the CLI refuses wherever it reads it, so the plugin flags it there too. Recorded in tasks.
- **A config that doesn't parse gets its syntax error only**, as today: through 2.2.0 an alias only the `lifecycle:` block holds makes the whole config unreadable, and the CLI ignores it.
- **The built-in validator is unchanged.** It validates the resolved root's config, which is the store's own when a pointer is followed, so it already reports what the CLI defaults.

## Not changed here

- **`config.yml`.** The CLI reads `openspec/config.yml` when there's no `config.yaml`; the inspection checks only `config.yaml`. Pre-existing, recorded in tasks.
- **The ignored pointer.** Beside a planning tree the CLI prints "…declares store '<id>', but this directory is a real OpenSpec root; the declaration is ignored." The plugin only logs it. After this change such a user is told to add a schema, but not that their pointer is ignored. Tracked as a follow-up.

## Risks

- **A stale in-memory tree.** A `specs/` folder created outside the IDE shows up after the next refresh, which re-runs the inspection. The root lookup has the same lag.
