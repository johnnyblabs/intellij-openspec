# Design

## Context

Upstream 2.x reads one skill-name list in every detection probe. `OPENSPEC_SKILL_NAMES` reaches `available-tools.js` (:34, :49) through `tool-detection.js`' `SKILL_NAMES`, and the same list feeds `tool-detection.js` (:60, :75) and `shared-skill-target.js` (:56, :124, :149). The list has 12 names on 2.0.0–2.1.1, and 2.2.0 appends `openspec` (`config.js:17`).

The plugin already has the release-aware list, `AiToolRegistry.skillNames(release)`, and the set-up verdict uses it. `Detector2x` still reads the fixed 13-name `SKILL_NAMES` at six probes. It can't tell 2.1.1 from 2.2.0, because `DetectionRules.V2_1_1` covers both: their rule lines are the same.

## Goals / Non-Goals

**Goals:**
- Every probe in `Detector2x`, and `AiToolDetectionService.viaSharedFolder`, reads the detected release's names.
- Captures prove each probe on both sides of 2.2.0.

- The pre-2.1 skills-scope line (`HomeSkills.holdsAny`, from `SkillsScopeLine` and `AiToolDetectionService.skillsScope`) reads the release's names too. Upstream has no machine scope below 2.1, so this is the plugin's own wording (a recorded deliberate difference). Without the release's names, a lone `~/.agents/skills/openspec/` would say "on this machine" under a 2.0.0 CLI that doesn't know that skill.

**Non-Goals:**
- `DetectionRules.fromDisk`. It runs with or without a CLI (`SkillsScopeLine`, `ManageAiToolsDialog`, `WorkflowInvocation.rulesRelease`), but its router probe only tells a 1.x layout from a 2.x one by the links in tool folders. 1.x never writes links, so a router link can't make a real 1.x layout read as 2.x. The newest names are harmless there.
- `HomeSkills.scan`, which records every name it finds. Its consumers filter by release.
- 2.0.0's `keep <skill>` lines in the tool list. The plugin has no reader for them, so there is no filter to align. If they matter, that is a separate gap.
- Any 1.x path. 1.x detection already takes the release.

**What the captures can and cannot show.** Upstream gives a home skills folder only to MiniMax Code on 2.0.0, so that probe can be shown only on 2.0.0, where the router doesn't count. The released-wording inference knows only 0.12.0–1.16.1 output, so no 2.x release infers a tool from 2.2.0's router. That case proves the absence on every release, not a flip. The `skills-lock.json` inference exists from 2.1.1 only; on 2.0.0 and 2.1.0 its case shows that no lock is read.

## Decisions

**The release's names travel in `Detector2x.Context`, not in `DetectionRules`.** `Context(project, rules, release)` stores `skillNames(release)`, and every probe that has a context reads `ctx.skillNames`. The static inference helpers (`withInference`, `inferPreListTool`, `inferSkillsLockTool`) take the names as a parameter, because `SkillToolList.listed` calls them without a context.
- *Alternative: a `V2_2` rules constant.* It would put a skill-name fact into an enum that models rule lines. It would also widen every `switch` on `DetectionRules` for one difference. Rejected.
- *Alternative: thread `@Nullable String release` everywhere and compute names at each probe.* That means more parameters for the same information. Rejected.

**Callers pass the release they already hold.**
- `AiToolDetector.detect` passes its `release`.
- `SkillLocator.Lookup` passes `release`, which defaults to the newest.
- `AiToolDetectionService.Verdict` passes its known version or `null`.
- `SkillToolList.listed` passes `version`.
- `null` means newest, the existing no-CLI meaning.
- `Detector2x` keeps no release-less overloads: the unused `listedTools(project, rules)` is removed, and every caller reaches detection through `AiToolDetector.detect`. Its three-argument form still means "newest", for callers working from disk with no release. `InstallToolTicks` is one: it picks its rules from the disk, not the CLI, which the install-ticks gap already tracks, so its skill names follow that fix.

**Contract tests decide, not reasoning.** Each new layout is captured from the real CLI on 2.0.0, 2.1.0, 2.1.1 and 2.2.0. If a capture shows upstream accepts the router on a release where this design says it shouldn't, the capture wins and the spec scenario is reworded before archive.

## Risks / Trade-offs

- [Capturing a link layout depends on the capture script being able to write a symlink] → Add a `symlink` step to the script if it has none. On Windows the replay already treats links through `SkillSpot`, so only the capture side changes.
- [The released 2.2.0 router wording is needed for the unlisted shared-folder case] → Capture it from a real `init --tools agents` on 2.2.0, then remove the marker and the other skills. Don't hand-write it, because the released-fingerprint check rejects any edit.
- [A missed call site keeps reading the fixed list] → After the edit, `grep -n SKILL_NAMES Detector2x.java` must return nothing, and mutation checks cover each probe.
