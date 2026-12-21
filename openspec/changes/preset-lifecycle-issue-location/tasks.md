## 1. Captures

- [x] 1.1 `scripts/capture-lifecycle.py --presets-only`: `project-and-preset-invalid`, `repo-preset-invalid-lifecycle`, `repo-shared-action-id` on 2.3.0, 2.4.0, 2.4.1

## 2. Code

- [x] 2.1 `LifecycleConfigLocator.locate`: an issue with the CLI's preset prefix is placed on the named preset file at its `lifecycle` key's line; left at `config/lifecycle` when that file isn't on disk; every other issue as before

## 3. Tests

- [x] 3.1 `LifecycleConfigLocatorContractTest`: replay every `lifecycle-presets/` case on 2.3.0–2.4.1 (2.3.0 the baseline) with its layout; a preset-prefixed issue lands on the preset's file, the shared action id on the project's config
- [x] 3.2 `LifecycleConfigLocatorTest`: a preset file that isn't on disk, a relative path or another file stays at `config/lifecycle`; a project issue beside a preset issue keeps its place; a `): ` in a folder or the problem doesn't cut the path

## 4. Docs and gates

- [x] 4.1 `docs/cli-parity.md` locator row; CHANGELOG
- [x] 4.2 `change-review plan` and `pr`, mutations, `./gradlew build`, `openspec validate --all --strict`

## Notes

- Two mutations survive on macOS and Linux, on purpose:
  - Dropping the absolute-path check survives because a relative path that exists can't be staged without writing into the repository. The CLI always resolves a local link to an absolute path (`links.js` `resolveFolder`), so the check only guards against a relative path resolving from the IDE's working directory.
  - Accepting only `/` before `presets` survives here; the unit tests carry native paths, so the Windows test leg covers the `\\` separator.
