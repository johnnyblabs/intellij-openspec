# Tasks

## 1. Captures

- [x] 1.1 Add the nine store cases from the design's Captures table to `scripts/capture-lifecycle.py`. Each registers its store with metadata and a healthy root in the isolated data directory, as `capture-store-root` does, and records the full `validate --all --json` output (with `root`), its exit code and text. Each case also records its layout (pointer config, the store's `openspec/`, any planning directories) and the working directory the CLI ran in, with store and global paths sanitized under `/fixture/home/...`, and where two files carry a block, each carries a distinct broken block (design Captures). Run the script on 2.2.0 and 2.3.0. Check that only the new cases' files appear (re-captured existing cases differ only in `durationMs`, and are restored), that `assert_sanitized` passes, and record them in the fixtures README.
- [x] 1.2 Read the new captures before any code. For each case, confirm the `root.source`, which file the item's message names or which block's problem it carries, and the envelope for `pointer-syntax-error-with-block`, all as the design's table says. If any differs, revise the spec's store scenarios and D2 first.
- [x] 1.3 The store cases live in their own folder, `<v>/lifecycle-store/` (they carry a layout and only the `validate --all` runs, so the existing per-folder replays of ten commands don't apply). Add an exact-set guard for them and pin their verdicts: each 2.3.0 case but the envelope fails only through one config item, the envelope is `invalid_store_pointer`, and on 2.2.0 every case but the envelope passes with no config item. The `config/lifecycle` pin in `LifecycleValidateContractTest` stays, as a pin on `parseJsonOutput` alone.

## 2. Line of the `lifecycle` key

- [x] 2.1 Add to `ConfigYaml` the 1-based line of the first root-mapping key that `withoutLifecycle` drops, or 0 when there is none or the events can't be read (design D3). It walks events only. Verify it with unit tests on the 2.3.0 lifecycle captures' `config.yaml`: `unknown-hook`, `quoted-key`, `explicit-key`, `tagged-key`, `flow-root`, `bom`, `lifecycle-first`, `duplicate-lifecycle-key` (first key), `complex-key-before-block`, `doc-end`, `null-block`, `value-named-lifecycle` (the key, not the value on the line before) and `anchored-root` (the key, not the anchored root); and 0 for `unconfigured` and `alias-key`. The expected lines are typed in the test (the CLI reports none, so the line is the plugin's choice), and each test also asserts that the fixture's line at that index contains `lifecycle`, so a re-capture that moves it fails loudly. Run `scripts/mutation-check.py` on the new function.

## 3. Locate the config file and rewrite the issues

- [x] 3.1 Add the reader for the output's `root` (`path`, `source`, `store_id`) beside `CliOutputParser.parseJsonOutput`, returning nothing when it's absent. Verify it with a contract test over the 2.3.0 lifecycle and store captures (values read from each capture, not retyped), and that a pre-2.3 capture still reads.
- [x] 3.2 Add `LifecycleConfigLocator` in `root/` (design D2, D4, D5), reusing `RootResolver.findQualifying`, `hasPlanningShape` and `configFile` on the canonical base path, with 2.3.0's planning rule (design D2). From the reported root, the base path and the openspec path, it moves `config/lifecycle` issues to the located file and line and leaves every other issue alone. Plain `java.nio.file`, no VFS. Verify with `@TempDir` unit tests for: the root's `config.yaml`; `config.yml` only; neither (issues unchanged); no `root` in the output (unchanged); a root config SnakeYAML's scanner refuses (the file, line 0); `declared` with a block in the pointer config; `declared` with none; `declared` where the nearest root has a planning shape; `declared` with a store-marker layout beside the pointer; `declared` whose pointer config also holds a construct SnakeYAML refuses (still picked); and `global_default` (no pointer check).
- [x] 3.3 Add a `@CliFixtureSuite` contract test that rebuilds each failing 2.3.0 capture's layout in a `@TempDir`, rewrites both `/fixture/demo-project` and `/fixture/home` to it, uses the recorded working directory as the base path, and feeds `validate-all` through the parser, the root reader and the locator. The expected file comes from the capture: in `store-pointer-with-block` it is the path the CLI's message names; elsewhere the captured message carries the distinct block's problem, and the test checks the located file holds that block. Assert the line from 2.1, that each issue appears once, and that `pointer-syntax-error-with-block` produces no link. Pin that a valid item (`ok`, `empty-block`, `null-block`, `actions-without-triggers`) produces no issue.
- [x] 3.4 Pass the base path and openspec path into `OpenSpecValidateAction.combineWithCli` (no overload kept for the old signature) and apply the locator for whole-project targets only. Update its callers in `BuiltInValidatorTest` (`ReleaseGatedIssuesTest` and `OpenSpecValidateCliErrorFallbackTest` call `cliOrFallback`, whose signature is unchanged). Verify with tests that:
  - a whole-project combine renders one `ValidationConsoleFormatter` group (header link, `L<line>` row links) when the built-in config issue comes from a real `validator.validateConfig()` on a project with a config problem and the lifecycle issue from the locator, with `root.path` set to the base path's `toRealPath()` form, as the CLI reports it. The case where the two strings differ for the same directory (the CLI's canonical path, the plugin's linked one, as `/private/var` and `/var` on macOS) is pinned by the locator unit test `aFileInTheOpenspecDirectoryIsNamedWithTheOpenspecPath` through a symbolic link, so it holds whatever the test machine's temp directory is. These need a project on disk: the light `OpenSpecIntegrationTestBase` (`BasePlatformTestCase`) uses `temp://`, so use a fixture with an on-disk temp directory;
  - the declared-store pointer case renders two groups;
  - a file found with line 0 renders a header link and no `L` row;
  - a change or spec target is unchanged;
  - `summaryText` counts the item's errors once and nothing else.
- [x] 3.5 Add a platform test (`LifecycleValidatePlatformTest`, a heavy on-disk project, since `OpenSpecValidateCliErrorFallbackTest` is a light fixture) that runs `cliOrFallback` with the 2.3.0 `unknown-hook` capture, its `root.path` rewritten to the test project's on-disk base path, and asserts the issue sits at `openspecPath(project) + "/config.yaml"` at line 4. `OpenSpecIntegrationTestBase` is a light fixture (`temp://`), so this test uses the same on-disk fixture as 3.4. In the same class, pin that `pointer-syntax-error-with-block` falls back to the built-in validator's full result.
- [x] 3.6 Verify the proposal's claim that a YAML syntax error in the block is already reported at the config file: route the 2.3.0 `syntax-error-in-block` capture's `validate-all` output through `cliOrFallback` and assert the result's issue sits at the config path (`configErrorResult`), not at a pseudo-path.
- [x] 3.7 Verify the scenario "The built-in validator doesn't check the block". First confirm the built-in validator raises nothing today for a well-formed file with a broken `lifecycle:` block; if it does, that is a finding about the current code, to settle before the test. Then, in `BuiltInValidatorTest`, copy the 2.3.0 `unknown-hook/config.yaml` into the project, run `validateAll()`, and assert no issue mentions `lifecycle` and the result passes.
- [x] 3.8 Verify the 2.2.0 baseline: on every 2.2.0 lifecycle and store capture, the locator returns `parseJsonOutput`'s result unchanged (`assertEquals`), and the root reader reads `root`.
- [x] 3.9 Run `scripts/mutation-check.py` on: the line function's `+ 1` dropped, and its key/value parity check dropped (2.1, `value-named-lifecycle`); the locator keeping the original issue beside the rewritten one (3.3, 3.4 counts); the `declared` branch skipped (`store-pointer-with-block`); `declared` taken for every source (`global-default-store-broken-block`, `planning-root-beside-pointer`); the `config.yml` fallback dropped (`store-pointer-yml`, the `config.yml` unit test); `cliOrFallback` passing no root or base path (3.5); the locator applied to every target (3.4 change target); the path string taken from `root.path` instead of `openspecPath` (3.4 `/private/var` case); `null` passed as the release to `findQualifying` and `hasPlanningShape` (3.2 store-marker test, using a layout whose answer changes at 1.13.1). Each must be killed by the named test, or the survivor recorded here with its reason. Result: all killed (four in 2.1, ten here, with a pointer-key-check-dropped and a no-line mutation added). `declared` taken for every source is killed by the locator unit test `aGlobalDefaultStoreIsReadAsItsOwnRootWithNoPointerCheck`, not by the two captures named above: in both, the walk finds nothing to pick either way (no root beside the global default store; a planning shape beside the pointer).

## 4. Docs

- [x] 4.1 In `docs/cli-parity.md`:
  - update the Readers-of-CLI-output row for the `config` item (plugin side: parser, root reader, locator; captures include the store cases; the new contract test);
  - add a Ports row for the file choice (design D6's citations), swept at 2.3.0;
  - move "lifecycle validate item" from Known gaps to Deliberate differences with D6's reason;
  - add to the YAML 1.2 Known gap that the locator's `lifecycle` key check can't pick a pointer config SnakeYAML's scanner refuses (design D2).

  Verify `DocumentationHygieneTest` passes.
- [x] 4.2 Add a `CHANGELOG.md` Unreleased line: with CLI 2.3, a problem the CLI's lifecycle check reports in Validate's report opens the config file at its `lifecycle:` line, and the no-CLI validator still doesn't check the block. Check `docs/feature-reference.md` and `README.md` for text saying Validate's CLI rows are never clickable, and update any that does.

## 5. Integration

- [x] 5.1 Run `./gradlew test cliFixtureTest` and `openspec validate --all --strict` on the branch; both pass.
- [x] 5.2 Try it in the sandbox IDE (`lifecycle-testdrive`) with CLI 2.3.0 and a block with an unknown hook: Validate's console shows the error under `config.yaml`, and the link opens the file at the `lifecycle:` line.

## Review before the PR

The PR gates (CLI-fidelity audit of the code, test-engineer audit, code review, IntelliJ platform review) found no blocker. Fixed from their findings:
- the pointer check keys on the root's `store_id`, as upstream's `isStoreSelectedRoot` does, not on `source`;
- the walk follows 2.3.0's planning rule, the first release that emits the item, rather than the release the plugin follows (which is unknown when the CLI's version can't be read);
- tests feed captured JSON with forward-slash paths, and the locator names a file outside the openspec directory with forward slashes, for the Windows leg; a test that needs a symbolic link is skipped where the platform won't make one;
- the openspec path is read inside a read action (`Application.runReadAction`), and a config nested too deep for SnakeYAML gives no line instead of an error;
- new tests for a kept severity and rule, `config.yml` named through the openspec path, a walk from a linked base path, a root with no `source`, and the fallback's full built-in result;
- wording in the spec, CHANGELOG and `docs/cli-parity.md` (the YAML 1.2 note is marked as inferred).

Mutations from this review: eight of nine killed. `backslashes kept` (the locator's `replace('\\', '/')`) survives on macOS and Linux, where a path has no backslash: it is equivalent there, and `aFileOutsideTheOpenspecDirectoryIsNamedWithForwardSlashes` kills it only on Windows.

## Workflow follow-up

- `change-review pr` before the PR.
- After archive, close the linked tracker entry.
