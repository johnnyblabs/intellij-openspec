# Design

## Context

`UpdateMigration.atRiskFiles` names the files in skill folders that a planned `openspec update` deletes or overwrites and that OpenSpec can't confirm it generated. For a `SKILL.md` in the shared `.agents/skills/` folder it decides like this:
- released, by upstream's set (`ReleasedSkillFingerprints.isReleased`): not at risk;
- front matter without `metadata.author: openspec`: at risk, as a skill of the user's own;
- a 1.x `generatedBy`: at risk, as an edited 1.x copy;
- anything else: not at risk.

The last branch holds every 2.x-written copy, edited or not. Upstream's `RELEASED_GENERATED_FINGERPRINTS` lists releases 0.12.0 to 1.16.1 even in 2.2.0.

How each 2.x release treats the shared skills (read from each release's dist):
- **2.1 and later** plan a shared skill only when its text differs from the release's current rendering, then replace the skill's folder whole (`2.2.0 dist/core/shared/shared-skill-install.js:106,118-128`). The applied run says only that a tool's "skill files differ from the generated content" (`2.2.0 dist/core/update.js:799`). The line names no file, isn't in the `--dry-run` JSON, and can't tell an edit from an older release's unedited text. So on the same release every planned shared `SKILL.md` was edited. After an older release, unedited text is planned too.
- **2.0.0** writes every wanted shared skill, so unedited ones appear as `update` rows. It tells its own edits apart by checking every 2.0.0 rendering, then upstream's set (`2.0.0 shared-skill-install.js:131-137`). Its dry run adds an `edited-skills` note naming the file, which the preview already shows (`UpdatePreviewModel`). With this change, 2.0.0's edited file is also named in the at-risk list and gates Apply, consistent with its own note.

The router's reference files (2.2.0) had the same hole. The plugin fills it with `router-reference-fingerprints.txt`, captured from the release's own `expectedSkillFiles`.

What changes a 2.x shared `SKILL.md`'s text, checked with each release's own render functions:
- **By release:** yes. 2.0.0's texts differ from 2.1.x's. 2.1.0's `continue-change` and `archive-change` differ from 2.1.1's. 2.1.1 and 2.2.0 write the same 12 workflow skills.
- **By profile:** on 2.0.0 only. Its templates use `optionalWorkflow(...)` conditionals, giving 292 distinct texts over the 4095 workflow subsets. `everySkillRendering` produces exactly that set. On 2.1.0, 2.1.1 and 2.2.0, each skill has one text across workflow sets.
- **By tool, delivery or scope:** no. Eve's front-matter rewrite touches only Eve's own folder, and machine skills sit outside the project, so their rows are skipped.
- **By `generatedBy`:** 2.0.0 writes its version and normalization replaces it; 2.1 and later write no `generatedBy` line.
- **By line endings:** LF on write. CRLF and a BOM are normalized as upstream does.

## Goals / Non-Goals

**Goals:**
- An edited shared `SKILL.md` that 2.0.0, 2.1.0, 2.1.1 or 2.2.0 wrote is named in the warning when a plan updates or deletes it.
- An unedited one is not named, on every captured seed and update pair.

**Non-Goals:**
- Tool-folder copies. They are already judged against the shared copy.
- Files other than `SKILL.md`. They are unchanged: at risk unless router references or OS junk.
- The 1.x narrow-profile false warning (`NARROW_PROFILE_UNCONFIRMED`).
- An edit that changes only a valid `generatedBy` version. It reads as released, which is upstream's own limit.

## Decisions

**A plugin-captured set of 2.x skill texts, from each release's own renderer.** `scripts/capture-2x-skill-fingerprints.py` loads each release's dist under node, renders its shared skill texts, and fingerprints them with that release's `fingerprintGeneratedContent`:

| Release | Rendering |
|---|---|
| 2.0.0 | `everySkillRendering(dirName, '2.0.0', transformToSharedSkillReferences)` for every skill: all workflow-subset renderings |
| 2.1.0, 2.1.1 | `expectedSkillContents(version, ALL_WORKFLOWS)`; the capture also renders core and each workflow alone, and fails if a skill has two texts |
| 2.2.0 | `expectedSkillFiles(version, ALL_WORKFLOWS + router)`'s `SKILL.md` files, with the same one-text check |

- **A real `init` must land on the set.** Each release also runs `init --tools claude` (with `--scope project` from 2.1.0) in a scratch project and HOME under the core profile and one with every workflow, and 2.0.0 also under a custom profile. 2.1.0's `init` downloads its skills from the repository at its tag, so this is the check that those texts are the renderer's. Every shared `SKILL.md` it writes must be in the set, so a rendering that doesn't match the disk fails the capture.
- **Outputs:**
  - `src/main/resources/openspec/released-2x-skill-fingerprints.txt`: a header naming the releases, then the sorted unique fingerprints.
  - `fixtures/cli/<v>/skill-2x/init-texts.json`: the real `init`'s texts, so a Java test recomputes their fingerprints with the plugin's port and checks the normalization.

*Alternatives:*
- *Compare with the CLI's current rendering.* The plugin can't produce one. Rejected.
- *Treat every OpenSpec-authored shared skill as at risk.* That would warn on every unedited 2.x project after an upgrade. Rejected.
- *Fingerprint only a few `init` profiles.* That misses most of 2.0.0's texts. Rejected after the audit.

**`ReleasedSkillFingerprints.isReleased2xSkill(content)`** looks a file up in the new set, with upstream's normalization. A separate `size2x()` serves tests.

**The shared-folder rule becomes "released or at risk".** A shared `SKILL.md` is not at risk only when `isReleased` or `isReleased2xSkill` holds. The author and `generatedBy` checks are subsumed. The router's `SKILL.md` comes under the same rule. Under the new rule, 70 existing captured plan rows of unedited 2.x text keep "not at risk" only through the set: `after-2.0.0-kept`, `profile-empty`, `profile-shrink` and `eve-from-2.1.0`. So the existing contract test is the large negative control.

**Captures prove both directions.** New cases in `capture-update-migration-fixtures.py`, one directory per seed:

| Case | Seed | Updated by | Expected |
|---|---|---|---|
| `shared-2x-edited` | the same release, `openspec-explore` edited | 2.0.0, 2.1.0, 2.1.1, 2.2.0 | named |
| `shared-2x-edited-from-2.0.0` | 2.0.0, edited | 2.1.0, 2.1.1, 2.2.0 | named |
| `shared-2x-edited-from-2.1.1` | 2.1.1, edited | 2.2.0 | named |
| `shared-2x-unedited-from-2.0.0-custom` | 2.0.0 under a custom profile (explore and propose, no apply) | 2.1.0, 2.1.1, 2.2.0 | planned, nothing named |
| `shared-2x-unedited-from-2.1.0` | 2.1.0, core profile | 2.1.1, 2.2.0 | archive-change planned (under core; `continue-change` too where it is installed), nothing named |
| `router-skill-edited` | 2.2.0, the router's `SKILL.md` edited | 2.2.0 | named |

`UpdateMigrationAtRiskContractTest` derives the expected names from before and after, as now. Each unedited case asserts that its plan does update a shared `SKILL.md`, so it can't pass empty.

**The independent oracle is the update output.** `ReleasedSkillFingerprintsContractTest` hashes every shared `SKILL.md` in each 2.x release's captured `after.json` with the plugin's own `fingerprint`, and asserts each is in the 2.x set, with at least 6 per release. It also asserts that every seeded edit in `before.json` is not in the set. Those texts come from `update`, in another script, not from the renderer.

## Risks / Trade-offs

- [A patch released after the plugin writes text outside the set] → The plugin supports CLI releases up to its own minor, including later patches. A file written by an uncaptured patch gets a false warning, never a lost edit. The capture is re-run at each CLI bump, as the router set is.
- [2.0.0 now shows its own `edited-skills` note and the at-risk list for the same file] → Both say the same thing. The list adds the backed-up confirmation the preview asks for every other overwritten edit.
- [The 2.x set is the plugin's, not upstream's] → It is recorded as a deliberate difference in `docs/cli-parity.md`, beside the router-reference set.
