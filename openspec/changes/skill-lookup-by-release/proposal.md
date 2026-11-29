# Proposal

## Why

Explore, Revise, Continue, the workflow panel and the workflow handoff find a tool's OpenSpec skill with `SkillLocator.find`. It says it mirrors upstream's `skillDirsForTool` (`dist/core/shared/tool-detection.js`), but `docs/cli-parity.md` has no row for it and nothing captures it. The full CLI parity sweep found the differences, and the linked tracker issue records them. Read against the released source:

Upstream answers both questions the plugin asks, in `dist/core/shared/tool-detection.js`. Which folders count for a tool is decided by `getToolSkillStatus`, which counts a skill found in any of them. Which copy is read is decided by `getToolVersionStatus`, which takes the first `SKILL.md` in the same list's order. The list changes with the release:

| Releases | Folders, in order |
|---|---|
| 1.3–1.7 | the tool's own `<skillsDir>/skills` (no legacy folders yet) |
| 1.8–1.17 | the same, then its legacy folders. For a tool in a shared root (`.agents`: Codex from 1.8, Zed from 1.10, Antigravity from 1.11, Amp and GSD from 1.14), nothing counts unless the tool owns the root: the owner named in `.openspec-target`, or with no marker the owner inferred from the files' content |
| 2.0.0 | the shared `.agents/skills` when `isListedToolPresent`, then the former own folder, then the legacy folders. A tool rooted in its home folder (MiniMax Code) counts its home folder instead (`resolveToolSkillsDir`, 1.8–2.0.0) |
| 2.1.0–2.2.0 (same file) | the link folder (`installerAgent().projectSkillsDir`), then the same three |

`isListedToolPresent` is not just "the list names the tool": a tool listed with `own-files` also needs files of its own. And from 2.1, `getConfiguredTools` drops an unlisted second alias that shares a project folder (`qoder-cn` with `qoder`).

Where the plugin differs:
- **Which folders count.** It looks in every release's folders whatever CLI is installed, with link folders from every line (`linkDirsAnyLine`). On 1.8–1.17 it still checks a non-owner's legacy folders. It reads a released link file (a link checked out as text) as the shared copy, even for an unlisted tool. And it ignores `own-files` and the alias rule.
- **Which copy wins.** It checks the listed shared folder first, where upstream checks the link folder first.
- **The home folder.** It adds home link folders, the 1.x home folder and `~/.agents/skills` steps. Upstream's lookup has only MiniMax's home folder, on 1.8–2.0.0. `readGlobalSkills` only counts machine skills, for `init`'s scope choice and `update`'s "no tools" message; no 2.1+ path reads a home skill for a handoff.

## What Changes

- **Captures** (a new `scripts/capture-skill-lookup.py`, on 1.6.0, 1.7.0, 1.8.0, 1.10.0, 1.11.0, 1.14.0, 1.17.0, 2.0.0, 2.1.0, 2.1.1 and 2.2.0, where the folders, the rules or the shared roots change):
  - **Each case:** per tool, a project with the skill in one candidate folder.
  - **The candidates:** the link, shared, own, former own, legacy and home folders, in each link shape (copy, link, broken link, link text), with the tool listed, listed as `own-files`, or absent.
  - **Ownership:** marker present, or ownership inferred from the content.
  - **Oracles:** that release's own `getToolSkillStatus` (whether it counts), `getToolVersionStatus` (which copy it reads) and `getConfiguredTools` (the alias rule).
- **The lookup follows the detected release:**
  - its folders, in its order;
  - its owner rule;
  - its `isListedToolPresent`;
  - its link shapes;
  - from 2.1, its alias rule.

  With no CLI it follows the project's line as the files on disk show it, as the handoff already does, recorded as a deliberate difference.
- **Home steps follow upstream's own data only.** MiniMax's home folder on 1.8–2.0.0 is part of upstream's lookup. On 2.1+, a skill installed for the machine is read from the folder `globalDirectories()` gives the tool's agent: `~/.agents/skills` for a universal agent, its own folder otherwise. That mapping is `readGlobalSkills`' own, under `CliMachineEnvironment`. The plugin's other home steps (home link folders from every line, the preferred tool's `~/.agents/skills`) are removed, as nothing upstream matches them.
- **An inventory row** in `docs/cli-parity.md`, taking the lookup out of its "Not CLI ports" list.
- **The capture cache** checks that every installed file is still there and reinstalls a release when one isn't. The system temp folder it lives in is purged by macOS.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `plugin-core`: the skill lookup follows the folders the detected release counts, and takes the copy the tool reads first.

## Impact

- **Code:** `SkillLocator`; `HomeSkills`, if the machine folders' skill files need a lookup; and callers' plumbing of the release and the CLI environment (`ExplorePromptService`, `WorkflowInvocation`).
- **Scripts and fixtures:** `scripts/capture-skill-lookup.py`, `fixtures/cli/<v>/skill-lookup/`, and the cache check in `scripts/lib/openspec_capture.py`.
- **Tests:** a contract test replaying the captures, `SkillLocatorTest`, `SkillPathResolutionContractTest`.
- **Docs:** the inventory row and the deliberate differences in `docs/cli-parity.md`, the fixture README, the CHANGELOG.
- **Compatibility:** no new platform API. On a detected CLI, a skill copy in a folder that release doesn't count is no longer used; a handoff then names the copy the CLI installed, or none.
