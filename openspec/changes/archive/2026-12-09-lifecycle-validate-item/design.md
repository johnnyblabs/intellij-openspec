## Context

See proposal.md for the why. Current state:

- `CliOutputParser.parseJsonOutput` turns every failing CLI item into issues at the pseudo-path `type + "/" + id`, line 0, and skips valid items. It is called for whole-project Validate (`OpenSpecValidateAction.cliOrFallback`) and for a single change (`SpecPreviewRenderer`'s validation line). Only `validate --all` ever carries the `config` item.
- `ValidationConsoleFormatter` groups issues by exact path string. Absolute paths are links; pseudo-paths sort last as plain text. Counts come from the issues' severities, never from the CLI's `summary`.
- For a whole-project run, `combineWithCli(validator, target, cli)` merges the built-in config check (`BuiltInValidator.validateConfig`), whose issues sit at the root config's VFS path. It has no project or base path today.
- The plugin runs the CLI with the project's base path as its working directory (`CliRunner.run`), and never passes `--store` to `validate` (`CliCommands.validateAll`).
- Upstream 2.3.0:
  - `validate --all` reads the block through `readLifecycleConfigForRoot(root)`, with the process working directory as the start path (`commands/validate.js:424`, `core/lifecycle.js:127-142`).
  - For a store-selected root, `findDeclaringProjectRoot` (`core/root-selection.js:354-363`) returns the nearest qualifying root from the working directory, but only when it has no planning shape and its pointer names the store. If that root's config has a `lifecycle` key (`hasLifecycleKey`, `lifecycle.js:215-224`: a key-only check on the parse tree, so an empty value or a broken alias still counts), the item is invalid with one issue naming that file.
  - Otherwise the file is `resolveConfigFilePath(root.path)` (`core/project-config.js:574-581`): `openspec/config.yaml`, else `openspec/config.yml`.
  - Root precedence (`root-selection.js:289-300`): a nearest root wins over the global `defaultStore`. So, for the plugin's runs, the pointer check happens exactly when the reported `root.source` is `declared`.
  - The JSON output carries `root: {path, source, store_id?}` (`validate.js:523`, `root-selection.js:334-340`). The item's issues are all `level: "ERROR"`, `path: "lifecycle"`, with no line; a valid item has no issues (`validate.js:425-432`).
- `ConfigYaml.withoutLifecycle` already finds the root mapping's `lifecycle` pairs in SnakeYAML's event stream, with the same key predicate as upstream's `topLevelLifecyclePairs` (scalar key `lifecycle`; an alias key doesn't count; quoted, explicit and tagged keys do). The events carry start marks.

## Goals / Non-Goals

**Goals:**
- Pick the file the CLI read, from the CLI's own resolution, checked against captures.
- Keep the mapping out of the parse of each item.

**Non-Goals:**
- Lines for individual problems inside the block. The CLI reports none, and deriving them would mean porting its strict reader.
- Any change to `SpecPreviewRenderer` or single-item Validate, which never see the item.
- The CLI's text-mode `Details: openspec lifecycle actions` hint (`validate.js:377-378`). The plugin's console is built from the JSON, which doesn't carry it.

## Decisions

**D1. Map after parsing, in the whole-project combine step.** A `LifecycleConfigLocator` rewrites issues whose path is `config/lifecycle` into issues at the located file and line. `combineWithCli` applies it for whole-project targets only, and gains the project's base path and openspec path as arguments. The run's `root` object is read from the same output by a small reader beside `parseJsonOutput`; `parseJsonOutput`'s result is unchanged. *Alternative:* teach `parseJsonOutput` to resolve paths. Rejected: it would need disk context, and its contract tests replay captures without a project.

**D2. Choose the file from the CLI's reported root, as upstream does.**
1. If the root is store-selected (it has a `store_id`, which is upstream's own test, `isStoreSelectedRoot`, `root-selection.js:342-348`; for the plugin's runs, which never pass `--store`, that is `source: declared`, since a global default applies only with no root on the walk): find the nearest qualifying root from the canonical base path with `RootResolver.findQualifying`, the existing port of upstream's walk, already captured by `StoreRootContractTest`. If it has no planning shape (`RootResolver.hasPlanningShape`) and its config (`RootResolver.configFile`) has a top-level `lifecycle` key, use that file. The pointer's value isn't re-read: a `declared` root already means the nearest root's pointer names the store (`root-selection.js:193-212`), and re-reading it through SnakeYAML could refuse a file the CLI reads.
2. Otherwise use `root.path`'s `openspec/config.yaml`, then `openspec/config.yml`.
3. If neither exists, or the output has no `root`, leave the issues as they are.

The locator lives in `root/`, beside the package-private walk it reuses. The key check in step 1 walks parse events and never composes values, so an alias or tag problem in the pointer config can't hide the key. Upstream's `hasLifecycleKey` returns false only when the file can't be read, and step 1 does the same. SnakeYAML's scanner can still fail on YAML 1.2 text the CLI reads; step 1 then doesn't pick the file. That is the same class of difference as the Known gap on YAML 1.2, and is recorded there. The walk follows 2.3.0's planning rule (a store folder isn't planning, from 1.13.1), not the release the plugin follows: only 2.3.0 and later emit the item, so any run that reaches the locator has that rule, even when the CLI's version couldn't be read.

*Alternatives:* (a) re-run the plugin's `RootResolver`. Rejected: it can disagree with the CLI, for instance where SnakeYAML is stricter (`docs/cli-parity.md` Known gaps), and the CLI's answer is in the output. (b) Read the file path out of the CLI's message. Rejected: the message is prose, and names a file only in the pointer case.

**D3. The line is the first top-level `lifecycle` key's line.** `ConfigYaml` gains a function that returns the 1-based line of the first root-mapping key that `withoutLifecycle` would drop, or 0 when there is none or the events can't be read. For duplicate keys upstream reports one issue and no line; picking the first is the plugin's presentation choice, not a parity claim. A 0 line keeps the file heading as a link with no line rows (spec scenario "No line found"). A syntax error never reaches this path: the CLI refuses such a file with `unparseable_config` before any item.

**D4. D2 decides the file; `openspecPath` gives the path string.** The file is the one D2 picks from the CLI's `root`. When that file is the root's config under `OpenSpecFileUtil.openspecPath(project)` (the same file on disk, checked with `Files.isSameFile`, never by comparing strings: the CLI reports canonical paths such as `/private/var/...` while `openspecPath` may be the `/var/...` form), the issue's path string is `openspecPath + "/config.yaml"` (or `.yml`), the string `configErrorResult` uses. `BuiltInValidator.validateConfig` takes its string from the VFS file under the same root (`configFile.getPath()`), so the two agree only as long as the VFS path and `openspecPath` do; a test proves it with a real `validateConfig` run, including a temp directory under `/var` (macOS `/private/var`). Any other file (the pointer config, or a root that isn't `openspecPath`'s) keeps its absolute path, so its heading is rightly separate.

**D5. Background thread, no VFS.** `combineWithCli` already runs inside Validate's background task. The locator reads with `java.nio.file` only. The console resolves the link itself when printing, as it does for `configErrorResult`.

**D6. The no-CLI validator doesn't check the block.** The block's reader is strict and CLI-owned; `instructions` and `lifecycle actions` run it, and `validate` only with `--all`. Porting it would mean following every release's hook list and messages. The precedent is 1.14's CLI-only warnings. `docs/cli-parity.md` moves the Known gap "lifecycle validate item" to Deliberate differences, updates the Readers-of-CLI-output row, and adds a Ports row for the file choice (`lifecycle.js:127-142`, `:215-224`; `project-config.js:574-581`; `root-selection.js:354-363`), swept at 2.3.0.

## Captures

`scripts/capture-lifecycle.py` gains store cases, captured on 2.3.0 with 2.2.0 as the baseline. Each registers the store with metadata and a healthy root in the isolated data directory, as `capture-store-root` does, and records `validate --all --json` in full (including `root`), with exit codes and text, sanitized. Each case also records its layout (the pointer's `openspec/config.y*ml`, the store's `openspec/`, any planning directories), with the store and global paths sanitized under `/fixture/home/...`, so a replay can rebuild the tree in a temporary directory as `StoreRootContractTest` does. Where two files carry a block, each gets a distinct broken block (an unknown hook in one, a bad mode in the other), so the captured message itself shows which file the CLI read:

| Case | Proves |
|---|---|
| `store-pointer-with-block` | the pointer config's block is the one reported, at that file |
| `store-with-broken-block` | the store's config is read when the pointer config has no block |
| `store-pointer-and-store-blocks` | the pointer issue alone is reported (upstream returns early) |
| `store-pointer-null-block` | `lifecycle:` with no value still counts as a key |
| `store-pointer-yml` | a pointer in `config.yml` only |
| `global-default-store-broken-block` | no pointer check: `source: global_default`, the store's file |
| `planning-root-beside-pointer` | the nearest planning root wins and its own config is read |
| `pointer-syntax-error-with-block` | an `invalid_store_pointer` envelope and no item, so no link; the code isn't one of `CliConfigErrorException.CODES`, so Validate falls back to the built-in validator, unchanged by this change |
| `store-pointer-local-tag-with-block` | a pointer config with a block and a local tag outside it (which SnakeYAML refuses) is still the file reported, so D2 must not re-read the pointer |

## Risks / Trade-offs

- [A capture shows the CLI resolving differently than above] → The capture decides; the spec's store scenarios and D2 are revised before code (task 1.2).
- [A path string that differs from the built-in one (symlinks, `/private/var` on macOS) splits a group that should be one] → D4's test takes the built-in issue from a real `validateConfig` run, not a hand-made issue, and covers a `/var` temp directory.
- [Console rows become links] → Covered by the formatter's link tests. Validate's balloon text is unchanged, so the uiSmoke assertions on `passed (`/`failed (` still hold. The maintainer's uiSmoke run is still the release gate.

## Migration Plan

None. CLI releases before 2.3 emit no config item, and the built-in path doesn't change.
