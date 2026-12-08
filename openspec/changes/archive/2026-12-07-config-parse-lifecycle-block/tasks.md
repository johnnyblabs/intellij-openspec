# Tasks

## 1. Captures

- [x] 1.1 Add cases to `scripts/capture-lifecycle.py` for the design's probe table:
  - `anchor-in-block-alias-outside`, `alias-in-block-to-anchor-outside`;
  - `flow-root`, `quoted-key`, `nested-lifecycle-key`, `alias-outside-block`, `unknown-tag-in-block`;
  - `two-blocks-one-broken`, `merge-key-from-block`, `tab-indent-in-block`, `multiple-documents`, `complex-key-before-block`, and the plan reviews' additions (the fixtures README lists all 29).

  Re-run the script on 2.2.0 and 2.3.0, check that only the new cases' files appear, and record them in the fixtures README.
- [x] 1.2 Capture a store pointer beside a block with an alias that has no anchor, on 2.2.0 and 2.3.0. Use `context --json` with the store registered and healthy, in the store-root capture or a new case of it. Confirm that 2.3.0 resolves the store and 2.2.0 reports `invalid_store_pointer` before writing the root-resolution code. If it doesn't, revise the root-resolution delta first.

## 2. Reader

- [x] 2.1 Add `ConfigYaml.load(String|Reader, boolean withoutLifecycle)` with the default loader every call site used, following design D1: events, root-pair removal counted by finished nodes, a list-backed `Parser`, `Composer`, `Constructor.getSingleData`.
- [x] 2.2 Add `ValidationRelease.LIFECYCLE_BLOCK_APART = "2.3.0"`, and a helper deciding `withoutLifecycle` with `from(release, ...)`.
- [x] 2.3 Unit-test `ConfigYaml` on every probe case, both with and without removal. Include a complex root key, an empty file, a non-mapping root, and `lifecycle` as a value rather than a key.

## 3. Call sites

- [x] 3.1 `ConfigService`: `load(Source, release)`. `reload` passes `ValidationRelease.followed(project)`, and `load(Source)` reads as the newest release (a `null` release).
- [x] 3.2 `ConfigValidationInspection`: parse with the followed release, keeping the `MarkedYAMLException` highlight.
- [x] 3.3 `RootResolver.readPointer(config, release)`, passed `inputs.followedRelease()` from `resolveNearest`.
- [x] 3.4 Grep `src/main/java` for other readers of `config.yaml` (`new Yaml(` on a config path). Route any that read `config.yaml` through the helper, or record why not.
  - Done: `ConfigValidationInspection.declaresStore` (the pointer-only check), and `SkillsScopeLine.recordsProjectScope`, which now passes the detected CLI version. `CoordinationService`, `ChangeMetadataParser`, `RetirementMarkers` and `UpdateMigration` read other files, and `RootResolver`'s other loader reads store metadata.
  - From the plan review: `BuiltInValidator.validateConfig` reloads the config as the release its run follows (`ConfigService.reload(release)`), not the detected one.
  - The inspection no longer throws on a value SnakeYAML can't construct (`!!int abc`, no mark), which the CLI only warns about, and keeps a mark at the end of the file on the last line rather than the first. The YAML 1.1 against 1.2 difference itself is tracked separately.

## 4. Contract and behavioural tests

- [x] 4.1 `LifecycleBlockConfigParseContractTest`:
  - Flip the alias assertions.
  - Replay every case on 2.2.0 and 2.3.0, with the verdict read from each capture's `validate --specs` result.
  - Assert the exact case set per release.
- [x] 4.2 A root-resolution contract test on the store-pointer capture, with 2.3.0 resolving and 2.2.0 giving `invalid_store_pointer`.
- [x] 4.3 A behavioural test that the built-in validator gives no `config-unparseable` warning for the alias case when following 2.3.0, and does give it when following 2.2.0.
- [x] 4.4 A behavioural test that the editor inspection gives no YAML syntax error for the alias case when following 2.3.0, and does when following 2.2.0. Keep the highlight on a syntax error inside the block.
- [x] 4.5 Run the mutations from the test-engineer audit with `scripts/mutation-check.py` (19, all killed; the nested-key mutation first survived, and a nested pair inside a mapping used as a root key now pins it):
  - removal off;
  - nested keys removed;
  - the gate inverted;
  - a `null` release counted as oldest;
  - the key/value count not advanced after a collection.

## 5. Docs

- [x] 5.1 `docs/cli-parity.md`:
  - Move the "unresolved alias on 2.3" Known gaps row to a port row for config parsing by release, naming `parseConfigYaml` and the new tests.
  - Keep the no-CLI block-check gap and the duplicate-key gap.
- [x] 5.2 CHANGELOG Unreleased: with no CLI installed, the built-in validator follows 2.3.0's rules for specs and changes, and from CLI 2.3 a YAML problem inside the `lifecycle:` block no longer makes the plugin treat `config.yaml` as unparseable.
- [x] 5.3 Check the feature reference and `docs/openspec-support.md` for config-parse wording that this change makes wrong.

## 6. Verification

- From the PR reviews (folded in before the PR):
  - `ConfigService` keeps which reading its cached load used, and reads the file again when the release the project follows reads it differently (detection finishing, a changed CLI, or a validation run that followed another release). `reload(release)` returns its load, and the validator uses that rather than the shared cache.
  - Validate names OpenSpec 2.3 in the warning for a file only 2.3 refuses (an alias outside the block to an anchor inside it), instead of "1.16 and later".
  - The editor inspection marks an unmarked YAML error (SnakeYAML's alias limit) as a syntax error at the top of the file; only the `!!int` construction failure stays lenient. The missing-schema nudge reads `schema` and `store` from the parsed root, and a mark is converted from code points to editor offsets.
  - Captures `alias-bomb-outside`, `complex-key-holding-lifecycle` and `complex-key-valued-lifecycle`; the alias-count difference is a Known gap with its own tracker entry, and the YAML 1.2 row says `!!int` reads as defaults.
  - A second mutation round (11) covers the cache, the off-UI-thread reload, the scope line's call site and the inspection changes.

- [x] 6.1 Run `./gradlew build`, `./gradlew verifyPlugin` and `openspec validate --all --strict` on the branch.
