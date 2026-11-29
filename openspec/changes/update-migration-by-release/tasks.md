# Tasks

## 1. Captures

- [x] 1.1 `scripts/capture-update-migration-fixtures.py`: a seed release per case, `CAPTURE_CASES`, and `texts.json` kept to the texts the layouts name.
- [x] 1.2 Capture `shared-own-skill` on 2.1.1 and 2.2.0, beside 2.0.0's.
- [x] 1.3 Capture `former-root-link` and `former-root-link-edited` (Kimi) on 2.0.0, 2.1.1 and 2.2.0.
- [x] 1.4 Capture `kilocode-1131`, `kilocode-1131-edited`, `qwen-160` and `qwen-160-edited` on 2.0.0, 2.1.1 and 2.2.0.
- [x] 1.5 Read each plan and applied result, and write down what upstream does (proposal table, design 3–5).

## 2. Code

- [x] 2.1 `UpdateMigration.commandPaths()`: the union over every supported 1.x release's command paths, plus the former roots.
- [x] 2.2 The shared-folder at-risk rule: also at risk when the front matter lacks `metadata.author: openspec`.
- [x] 2.3 The link rule's comment, corrected for 2.0.0.

## 3. Tests

- [x] 3.1 An exact case list per release, which the migration contract tests iterate.
- [x] 3.2 The new cases classified, and asserted against each plan: command-file kinds and the banner for Kilo Code and Qwen, including the edited variants' forced plans.
- [x] 3.3 The at-risk oracle covers the new edited cases and `shared-own-skill` on 2.1.1 and 2.2.0.
- [x] 3.4 Every captured 1.x release's command file is a command path, from the captured `explore/listing-commands.txt` listings.
- [x] 3.5 Mutations through `scripts/mutation-check.py`, one per rule this change adds or confirms.

## 4. Docs and checks

- [x] 4.1 `docs/cli-parity.md`: the `UpdateMigration` row (the new cases, the gap closed, the pre-1.3 deliberate difference), the fixture README and the CHANGELOG.
- [x] 4.2 `./gradlew build` and `openspec validate --all --strict`.

The update preview's uiSmoke check (an older Kilo Code project's command-files group, and a skill of the user's own named as at risk) is deferred, by the maintainer's choice, to the batch run after the last v2.2.0 parity fix and before the release cut. It's tracked on the linked issue.
