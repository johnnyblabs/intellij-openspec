# Proposal

## Why

From CLI 2.1, `openspec update` overwrites an edited shared skill in `.agents/skills/` without naming it in its plan: the applied run says only that a tool's "skill files differ from the generated content". The update preview names an edited copy only when a 1.x release wrote it, or when the skill is the user's own. An edited copy that a 2.x release wrote carries OpenSpec's author line and no 1.x `generatedBy`, so the preview names nothing and the user's edit is lost.

Upstream can't tell either: its released fingerprint set (`RELEASED_GENERATED_FINGERPRINTS`) stops at 1.16.1, even in 2.2.0. The plugin already fills the same hole for the 2.2 router's reference files with fingerprints it captures from each release. This change does the same for the skill files every 2.x release writes into the shared folder.

## What Changes

- A capture script records the fingerprint of every shared `SKILL.md` text that CLI 2.0.0, 2.1.0, 2.1.1 and 2.2.0 can write, from each release's own rendering functions (2.0.0 renders a skill differently for each set of installed workflows, so all of its renderings are taken), checked against a real `init` of each release. It ships them as a resource beside the router-reference set.
- The update preview counts a shared `SKILL.md` as OpenSpec's own only when it is a released file: in upstream's set or in the captured 2.x set. Any other shared `SKILL.md` the plan updates or deletes is named in the warning, as an edited copy.
- Captures of `update --dry-run` plans over projects set up by 2.0.0 (core and a custom profile), 2.1.0, 2.1.1 and 2.2.0, with a shared skill edited and unedited, run by each later supported release. A contract test replays them, and the texts each release's own `update` wrote serve as the independent check of the set.
- `docs/cli-parity.md`: the known gap is removed and the captured 2.x set is recorded as a deliberate difference, since upstream has no such set.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `cli-update`: "Files OpenSpec can't confirm as its own are named before the update removes them" gains a scenario for an edited shared skill that a 2.x release wrote, and its "Unedited files" scenario counts a 2.x release's own files as released.

## Impact

- `services/ReleasedSkillFingerprints` (a new set for 2.x skill files), `services/UpdateMigration.atRiskFiles`.
- A new resource under `src/main/resources/openspec/` and a new capture script under `scripts/`.
- New fixtures under `src/test/resources/fixtures/cli/<version>/update-migration/`, and their contract test.
- Docs: `docs/cli-parity.md`, the fixture README, CHANGELOG.
- No UI change: the warning, its list and the backed-up confirmation already exist.
