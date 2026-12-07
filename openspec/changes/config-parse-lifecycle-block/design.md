# Design

## Context

See proposal.md, Why. Upstream 2.3.0's `parseConfigYaml` (`dist/core/project-config.js` 2.3.0:214-236) does three things in order:

1. It parses the file to a document and throws any error other than a duplicate key.
2. It removes the root mapping's pairs whose key is the scalar `lifecycle`.
3. It converts the rest to values. Aliases resolve only in this step, so an alias inside a removed pair is never resolved, and an alias left outside that points into a removed pair fails.

Running that function on 2.3.0 gave these results:

| Input | 2.3.0 |
|---|---|
| alias with no anchor in the block; `store:` beside it; flow-style root; quoted `"lifecycle"` key; unknown tag in the block; two `lifecycle:` keys, one broken | parses, block left out |
| alias in the block to an anchor outside | parses |
| alias or merge key outside the block to an anchor inside it | refused (unresolved alias) |
| `lifecycle:` nested under another key, with an alias that has no anchor | refused |
| syntax error (empty anchor, tab indent) inside the block | refused |
| a second document | refused |
| a root that isn't a mapping | parses as before |

The captures add the 2.2.0 column for each case (`fixtures/cli/{2.2.0,2.3.0}/lifecycle/`); it is what shows the cases where 2.3.0 is the stricter release.

Today every plugin reader calls `new Yaml().load(...)` on the whole file. SnakeYAML resolves aliases while it composes the node graph, so the alias error comes before any chance to drop the block. The release the plugin follows is `ValidationRelease.followed(project)`: the detected CLI's version, or the target when no CLI is detected. `RootResolver` gets the same release through `Inputs.followedRelease`.

## Goals / Non-Goals

**Goals:** one reader that matches upstream's three steps, used by all four call sites, gated on the release.

**Non-Goals:**
- Checking the block's contents with no CLI. That is the Known gap "the no-CLI validator doesn't check the `lifecycle:` block", tracked separately.
- Duplicate keys. SnakeYAML accepts them on every release, where the CLI refuses them outside the block. That is tracked separately as laxer than the CLI.
- Error wording. The plugin keeps SnakeYAML's messages.

## Decisions

### D1. Drop the block at event level, then compose

`ConfigYaml.load(String text, boolean withoutLifecycle)` does the following:

1. It reads every event with SnakeYAML's `ParserImpl`. A scanner or parser error anywhere in the file throws here, as upstream's step 1 does.
2. With `withoutLifecycle`, it removes the root mapping's `lifecycle` key event and every event of that key's value node.
3. It feeds the remaining events to a `Composer` through a small list-backed `Parser`, and constructs the result with a `Constructor` via `setComposer` and `getSingleData`.

An alias whose anchor sat in a removed node then fails in the composer, as in upstream's step 3. A second document fails with SnakeYAML's single-document check.

Key and value positions in the root mapping are tracked by counting finished nodes. A scalar, an alias or a whole collection at depth 1 each count as one node. So a complex key (`? [a]`) doesn't shift the count, and only a scalar key event in a key position is matched.

- *Alternative: cut the block's text range out by its start and end marks, then load the rest.* Rejected. A flow-style root such as `{schema: s, lifecycle: *x}` leaves a stray comma, and the marks of block scalars and comments make the ranges fragile.
- *Alternative: compose with an alias-tolerant composer.* SnakeYAML has no such option, and tolerating aliases would also accept an alias outside the block, which 2.3.0 refuses.
- *Alternative: snakeyaml-engine.* It is a second YAML stack for one file, and it lacks a node-removal step too.

### D2. Gate on `ValidationRelease.from(release, LIFECYCLE_BLOCK_APART = "2.3.0")`

The plugin follows each release's reading. For almost every config the 2.3.0 reading is the laxer one, but not for all: an alias or merge key outside the block whose anchor is inside it is accepted by 2.2.0 and refused by 2.3.0 (captured as `anchor-in-block-alias-outside`, `merge-key-from-block` and `anchored-key-used-outside`). An unreadable version counts as the newest, as for bullets and `skip_specs`, so it reads as the target does. The residual: with an unreadable version string from a CLI older than 2.3.0, the plugin refuses that rare family where the CLI would accept it.

How each reader learns the release:
- `ConfigService.reload` takes the release from `ValidationRelease.followed(project)` and passes it to `load(Source, release)`. The existing `load(Source)` follows the target, so its current callers keep compiling.
- `ConfigValidationInspection` reads the release from `ValidationRelease.followed(file.getProject())`. That reads a cached detection snapshot and never runs the CLI, so it is safe inside an inspection.
- `RootResolver.readPointer(config, release)` is passed `inputs.followedRelease()` from `resolveNearest`. Its rule matches the others: a `null` release counts as the newest.

`BuiltInValidator` needs no change, because it reports `ConfigService`'s load problem.

### D3. Keep the exact loader each site uses today

- `ConfigService` and `RootResolver` use `new Yaml()`'s default `Constructor`.
- `ConfigValidationInspection` passes a fresh `LoaderOptions`, and relies on `MarkedYAMLException` for its marks. Composer and scanner errors are both `MarkedYAMLException`, so the highlight still lands on the problem mark.

The helper takes a `LoaderOptions` and returns `Object`. Below 2.3.0 it takes the same path with no events removed, so the old behaviour is the same loader with nothing removed, not a second code path.

## Risks / Trade-offs

- **SnakeYAML's composer and upstream's `yaml` package may disagree on an edge case** the probe didn't cover. → The probe table becomes captured cases on 2.2.0 and 2.3.0, replayed by a contract test that asserts the exact case set. Each case's 2.3.0 verdict comes from `validate --specs`, the parse that `unparseable_config` reports.
- **The list-backed parser holds every event of the file in memory.** → `config.yaml` is small: its `context` is capped at 50 KB upstream.
- **SnakeYAML internals across platform versions.** `ParserImpl`, `Composer(Parser, Resolver, LoaderOptions)` and `BaseConstructor.setComposer` are public API in SnakeYAML 2.x. The prototype ran on 2.2. → `verifyPlugin` covers the IDE range. The bundled YAML plugin provides the library on every target IDE.
- **The store pointer on 2.3.0 is inferred from the parse, not yet captured.** → The first task captures it (`context --json` with a registered store) before any code depends on it.

## Migration Plan

No migration is needed. The behaviour follows the detected CLI at once, and rollback is a revert.
