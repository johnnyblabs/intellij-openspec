# Proposal

## Why

Under 2.x rules the plugin's tool detection treats the `openspec` router as one of OpenSpec's skills on every 2.x release. Upstream's detection probes read a single list, `OPENSPEC_SKILL_NAMES` (`dist/core/config.js`), and that list gains `openspec` only in 2.2.0. So on 2.0.0–2.1.1 the plugin is laxer than the CLI. A tool folder holding nothing but the router can make a tool detected or set up, or be taken as OpenSpec's link, where the CLI says otherwise. The set-up rule already says a skill counts only under a name the release uses. Detection breaks that rule. The parity sweep recorded this as a known gap, and the linked tracker entry tracks it.

## What Changes

- Every 2.x detection probe counts only the detected release's skill names, using the release-aware list the set-up check already uses. The probes are:
  - a home-directory skills folder;
  - a tool's own `skills` folder when the list names other tools;
  - the listed tool's presence check for an `own-files` tool;
  - a link folder's links into `.agents/skills`;
  - inferring the tool for an unlisted shared folder, from released wording and from `skills-lock.json`.
- The plugin's "set up through the shared folder" hint uses the same names.
- With no CLI detected, the newest release's names still apply, as before.
- New detection captures where the router is the only skill, on 2.0.0, 2.1.0, 2.1.1 and 2.2.0. The layouts are:
  - an `own-files` tool's link folder holding the router file;
  - the same folder holding a link to the shared router;
  - an unlisted tool's own `skills` folder beside a list naming another tool;
  - an unlisted shared folder holding only the released router;
  - `skills-lock.json` recording only the router.
  The existing `router-skill-*` cases gain 2.0.0 and 2.1.0.
- The known-gap row in `docs/cli-parity.md` is removed.

## Capabilities

### New Capabilities

### Modified Capabilities

- `plugin-core`: 2.x tool detection counts a skill only under a name the detected release uses, so the router counts from 2.2.0.

## Impact

- `services/Detector2x.java`: its context carries the release's skill names, and the inference helpers take them. `services/AiToolDetector.java`, `SkillLocator.java`, `AiToolDetectionService.java` and `SkillToolList.java` pass the release they already hold.
- `scripts/capture-ai-tools-fixtures.py`: the new cases and their release ranges. `fixtures/cli/<v>/detect/` on 2.0.0–2.2.0. `AiToolDetectionContractTest` and `ConfiguredToolsContractTest` replay them.
- `docs/cli-parity.md`: the detection rows and the known gap. CHANGELOG entry.
- No platform API change, so IntelliJ 2024.2+ compatibility is unaffected.
