# Design

## Context

- **`SkillLocator.find`** returns the `SKILL.md` a tool's workflow skill is read from. Explore reads its text through it; the handoff asks it whether a skill exists.
- **Upstream answers the same two questions** in `tool-detection.js`:
  - `getToolSkillStatus` counts a skill in any folder of `skillDirsForTool`;
  - `getToolVersionStatus` reads the first `SKILL.md` in that order;
  - `getConfiguredTools` adds the alias rule (2.1+).
- **On 1.x** `getToolSkillStatus` lists the folders itself and adds the shared-root owner rule (`isSharedSkillTargetActive`, `shared-skill-target.js`).

## Decisions

0. **Built from the plugin's existing ports, not a second copy of upstream.** Each upstream function the lookup depends on already has a contract-tested port:
   - the tool list per release, with the 1.8–1.17 owner and its fallback chain (`SkillToolList.listed`, `AiToolDetector.sharedRootOwner`) and 2.x inference, `own-files` and `skills-lock.json` (`Detector2x.listedTools`);
   - `isListedToolPresent` (`Detector2x`);
   - the link folder per line (`SkillLinkDirs.linkDir`);
   - the per-release folders (`DetectionRules`, `AiToolRegistry.asOf1x`).

   The lookup assembles them in upstream's `skillDirsForTool` order, and the new captures check the whole lookup. Where an existing port turns out wrong, it's fixed there, with its own capture.
1. **Upstream's own functions are the oracles, per release.**
   - **What runs:** the script imports each release's `tool-detection.js` and calls `getToolSkillStatus` and `getConfiguredTools` for each case, plus `getToolVersionStatus` for which copy is read. That one reports no path, so each copy carries its own `generatedBy` stamp, and the stamp it returns names the copy.
   - **The candidates:** derived from that release's `AI_TOOLS` and `skill-paths.js`, never typed in.
   - **The setup:** HOME and USERPROFILE are isolated per case; MiniMax's home folder is a case.
   - **What's recorded:** each case's layout (in the layout format, with links as data) and the verdicts.
2. **The releases captured are the ones where the rules, the folders or the shared roots change:** 1.6.0 (the pre-1.7 Kimi and Windsurf folders), 1.7.0, 1.8.0, 1.10.0, 1.11.0, 1.14.0, 1.17.0, 2.0.0, 2.1.0, 2.1.1 (`skills-lock.json` inference) and 2.2.0. A release between two captured ones follows the earlier one's rules (1.9, 1.12, 1.13, 1.15 and 1.16 change nothing here, diffed), and the per-release ports already say so.
3. **With a CLI detected, the lookup is a port of that release's rules:**
   - **the folders, in order:** link folder; listed shared folder; former own folder; legacy folders. On 1.x: own folder, then legacy folders;
   - **the 1.8–1.17 owner rule:** a non-owner counts nothing, its legacy folders included. With no marker the owner is inferred from the files' content, as `shared-skill-target.js` infers it;
   - **`isListedToolPresent` for the shared folder:** an `own-files` entry needs the tool's own files;
   - **the link shapes as upstream reads them:** a link or copy counts, a broken link doesn't, and a link-text file only leads to the shared copy when the shared folder counts;
   - **from 2.1, the alias rule:** an unlisted second alias of a shared project folder has no skill.

   The plugin checks the one skill it needs, where upstream counts any; that's a finer reading of the same folders.
3a. **Which copy is read, when the two oracles differ.** A skill must first count (`getToolSkillStatus`); among the counted folders, the copy is the first `getToolVersionStatus` reads. On 1.8–1.17 `getToolVersionStatus` has no owner gate, so it can read a copy that doesn't count; there the lookup finds nothing, because the CLI doesn't call the tool set up. On 2.0.0 `getToolVersionStatus` skips copies that don't speak for a version (kept shared copies, MiniMax link spots); the stamps show which, and the lookup follows.
4. **With no CLI, the project's line as its files show it** (`WorkflowInvocation.rulesRelease`): a 1.x layout follows 1.17.0, a 2.x layout the target release. The lookup and the handoff then agree. Recorded as a deliberate difference.
5. **The home folder follows upstream's own data, nothing more:**
   - **MiniMax's home folder** on 1.8–2.0.0 is part of upstream's project lookup (`resolveToolSkillsDir`, `USERPROFILE ?? HOME`).
   - **The machine step is per project:** only a project with no skill of its own (`projectHasOwnSkills`, every tool and skill) gets there, after every candidate's project skill was tried. The shared `~/.agents/skills` is `readGlobalSkills`' `universal` agent, so it goes to upstream's universal entry or the preferred tool, never to the first universal tool in the registry.
   - **On 2.1+, skills installed for the machine:** upstream accepts machine skills as a setup (`update.js` stops before "No configured tools" when `readGlobalSkills` finds any). `installGlobalSkills` installs a tool's machine skills for the agent `installerAgent(tool)` names, and `globalDirectories()` says where that agent reads them: `~/.agents/skills` for a universal agent, its own folder otherwise (Antigravity reads its own). So a tool's machine skill is the `SKILL.md` in that folder, under `CliMachineEnvironment`. The mapping is upstream's install mapping; using it to find one tool's copy is the plugin's step, recorded. Only a project with no skill of its own gets there.
   - **Before 2.1** there is no machine scope (unchanged), and no other home step.
   - **Removed:** the home link folders from every line, and the preferred tool's `~/.agents/skills` step. Neither has an upstream counterpart.
   - **`HomeSkills`** gains the machine folders' files, so the lookup stays a snapshot read.
6. **The cache:** `scripts/lib/openspec_capture.py` writes a manifest of every installed file, checks it on each use, and reinstalls on a miss. This is defensive tooling, with no plugin effect.

## Risks

- **A handoff can disappear,** where the only copy is in a folder the CLI doesn't count, or where a non-owner's legacy folders held it. That is the CLI's verdict ("not set up"); the CHANGELOG says so.
- **Content-based owner inference** is ported as `shared-skill-target.js` does it (`AiToolDetector.sharedRootOwner`), and no simplified rule stands in for it. The skill-lookup captures use neutral wording, so they prove the no-marker fallback, not the inference by wording. The detection captures (`detect/`) prove that, and so did 1.10.0 and 1.17.0 on the Explore test's `$openspec-` copy.
- **A lost handoff is not always "not set up".** Upstream still calls a tool with link text configured (`hasSkillLinks`); only its copy isn't read. The CHANGELOG says the copy isn't used.
