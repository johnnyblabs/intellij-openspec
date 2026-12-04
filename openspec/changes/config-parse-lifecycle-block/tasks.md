# Tasks

## 1. Captures

- [ ] 1.1 Add cases to `scripts/capture-lifecycle.py` for the design's probe table:
  - `store-beside-alias`, `anchor-in-block-alias-outside`, `alias-in-block-to-anchor-outside`;
  - `flow-root`, `quoted-key`, `nested-lifecycle-key`, `alias-outside-block`, `unknown-tag-in-block`;
  - `two-blocks-one-broken`, `merge-key-from-block`, `tab-indent-in-block`, `multiple-documents`, `complex-key`.

  Re-run the script on 2.2.0 and 2.3.0, check that only the new cases' files appear, and record them in the fixtures README.
- [ ] 1.2 Capture a store pointer beside a block with an alias that has no anchor, on 2.2.0 and 2.3.0. Use `context --json` with the store registered and healthy, in the store-root capture or a new case of it. Confirm that 2.3.0 resolves the store and 2.2.0 reports `invalid_store_pointer` before writing the root-resolution code. If it doesn't, revise the root-resolution delta first.

## 2. Reader

- [ ] 2.1 Add `ConfigYaml.load(String, LoaderOptions, boolean withoutLifecycle)`, following design D1: events, root-pair removal counted by finished nodes, a list-backed `Parser`, `Composer`, `Constructor.getSingleData`.
- [ ] 2.2 Add `ValidationRelease.LIFECYCLE_BLOCK_APART = "2.3.0"`, and a helper deciding `withoutLifecycle` with `from(release, ...)`.
- [ ] 2.3 Unit-test `ConfigYaml` on every probe case, both with and without removal. Include a complex root key, an empty file, a non-mapping root, and `lifecycle` as a value rather than a key.

## 3. Call sites

- [ ] 3.1 `ConfigService`: `load(Source, release)`. `reload` passes `ValidationRelease.followed(project)`, and `load(Source)` follows the target.
- [ ] 3.2 `ConfigValidationInspection`: parse with the followed release, keeping the `MarkedYAMLException` highlight.
- [ ] 3.3 `RootResolver.readPointer(config, release)`, passed `inputs.followedRelease()` from `resolveNearest`.
- [ ] 3.4 Grep `src/main/java` for other readers of `config.yaml` (`new Yaml(` on a config path). Route any that read `config.yaml` through the helper, or record why not.

## 4. Contract and behavioural tests

- [ ] 4.1 `LifecycleBlockConfigParseContractTest`:
  - Flip the alias assertions.
  - Replay every case on 2.2.0 and 2.3.0, with the verdict read from each capture's `validate --specs` result.
  - Assert the exact case set per release.
- [ ] 4.2 A root-resolution contract test on the store-pointer capture, with 2.3.0 resolving and 2.2.0 giving `invalid_store_pointer`.
- [ ] 4.3 A behavioural test that the built-in validator gives no `config-unparseable` warning for the alias case when following 2.3.0, and does give it when following 2.2.0.
- [ ] 4.4 A behavioural test that the editor inspection gives no YAML syntax error for the alias case when following 2.3.0, and does when following 2.2.0. Keep the highlight on a syntax error inside the block.
- [ ] 4.5 Run the mutations from the test-engineer audit with `scripts/mutation-check.py`:
  - removal off;
  - nested keys removed;
  - the gate inverted;
  - a `null` release counted as oldest;
  - the key/value count not advanced after a collection.

## 5. Docs

- [ ] 5.1 `docs/cli-parity.md`:
  - Move the "unresolved alias on 2.3" Known gaps row to a port row for config parsing by release, naming `parseConfigYaml` and the new tests.
  - Keep the no-CLI block-check gap and the duplicate-key gap.
- [ ] 5.2 CHANGELOG Unreleased: with no CLI installed, the built-in validator follows 2.3.0's rules for specs and changes, and from CLI 2.3 a YAML problem inside the `lifecycle:` block no longer makes the plugin treat `config.yaml` as unparseable.
- [ ] 5.3 Check the feature reference and `docs/openspec-support.md` for config-parse wording that this change makes wrong.

## 6. Verification

- [ ] 6.1 Run `./gradlew build`, `./gradlew verifyPlugin` and `openspec validate --all --strict` on the branch.
