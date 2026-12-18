## 1. Evidence

- [x] 1.1 Capture forty-one preset projects on 2.3.0, 2.4.0 and 2.4.1 with `scripts/capture-task-progress.py` (path and repo links, each link rule alone, refused and accepted repo addresses with a decoy commit where the plugin looks, and every case the CLI-fidelity audits raised), plus a `no-schema` project on every captured release with 1.4.0 added, and document them in the fixtures README

## 2. Implementation

- [x] 2.1 Read a project's preset links without a CLI: each link's collection (a `path:` from config.yaml's folder, a `repo:` from the CLI's downloads), every linked preset's schema, and whether the CLI would stop
- [x] 2.2 `TaskFiles`: take the release; from 2.4.0 resolve a preset change's schema through its link, and tell "no answer" apart from "no tracking configured"
- [x] 2.3 Callers: `TaskProgress` (list and apply counts) and `OpenSpecApplyAction` with the target release, and the workflow panel's tracked file with the detected release; "no answer" is never read as "no tracking configured"

## 3. Tests

- [x] 3.1 Contract test: replay every captured preset project's `list` and `apply` counts through the no-CLI port on each captured release, with the two deliberate differences (bad settings, invalid schema) asserted as such; the release-set test names the preset projects
- [x] 3.2 A `repo:` link: the captured download placed at `PresetDownloads.collectionDir` under a test data folder counts; a missing one gives no count
- [x] 3.3 Callers: the tree count, Apply's state and the workflow panel's tracked file for a preset change
- [x] 3.4 Mutations through `scripts/mutation-check.py`

## 4. Docs and checks

- [x] 4.1 `docs/cli-parity.md` and the CHANGELOG
- [x] 4.2 `openspec validate --all --strict`, the full build

## Notes

- The no-CLI port doesn't check a preset's settings, a collection `schema.yaml`'s validity, a preset file or schema folder that leads outside its collection through a link, or the change-file fields besides `schema`, `preset` and `created`. These are recorded in `docs/cli-parity.md`.
- With no apply count, Apply goes on as it does when a CLI's answer can't be read. That behaviour predates this change and is recorded in `docs/cli-parity.md`.
- From 2.4.0 the root's links are read once per change on each refresh. That doesn't matter while the target is 2.3.0; revisit it when the target moves to 2.4.
- Mutations that can't fail a test on a case-sensitive file system, or with no folder to plant: dropping the exact-case preset or schema match (on macOS the listing still differs), the schema-name-as-path check (the exact listing already rules such a name out), dropping the `schema.yaml` check for a collection schema folder (a null schema and the built-in `spec-driven` both count `tasks.md`), and a root-relative `\collection` path (on macOS it resolves to `/collection`, which isn't there). Equivalent mutations: dropping the folder check on a `path:` collection (listing a missing folder also fails) and dropping the duplicate-name check within one link's `use` (the check across links refuses the same name).
