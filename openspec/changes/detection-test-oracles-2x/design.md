# Design

## Context

Upstream (2.3.0; the legacy-folder rule and the `available-tools.js:48` rule are the same in the 2.0.0, 2.1.0, 2.1.1 and 2.2.0 sources, while link folders and the alias filter arrived in 2.1.0):
- `getConfiguredTools` counts a tool set up when any folder `skillDirsForTool` returns holds an OpenSpec skill. For a tool that isn't listed, that's its own folder (or link folder) plus every legacy folder; Antigravity's `skillsDir` is `.agents` and its legacy folder `.agent`, and it is `universal` in the bundled installer, so the alias filter never removes it.
- `getAvailableTools` (`available-tools.js:48-49`): when the project lists its tools and leaves one out, a `/skills` detection path counts only if it holds an OpenSpec `SKILL.md`.

Plugin: `AiToolDetectionService` (set-up verdict) and `Detector2x` (detection, legacy folders included) port both rules; the set-up replay passes on the new captures.

## Goals / Non-Goals

**Goals:** the two tests check upstream's verdicts, held by 2.x captures.

**Non-Goals:** changing detection or the built-in add, which already match upstream; the 1.x-only note that `SkillLocator` locates no skill for a configured tool that doesn't own its shared root (a separate question, not raised by these captures).

## Decisions

**1. The list test accepts an unlisted set-up tool only through its own older folders, deliberately narrowly.** The listed tools must be a subset of `configured.json`; for each set-up tool the list leaves out, the test requires `<legacy>/skills/<name>/SKILL.md` in the captured layout, with `<legacy>` from the tool's `legacySkillsDirs` and `<name>` from the release's skill names (`AiToolRegistry.skillNames`, so the router counts only from 2.2.0). Upstream also sets up an unlisted tool through its link folder, a former own folder outside `.agents`, command files or skill links; the test accepts none of those, so a future case set up that way fails until it is looked at. The exempted cases are counted and pinned to the Antigravity case on each 2.x capture, so the exception can't widen quietly.

**2. The add test keeps comparing detected lists, and excuses only upstream's own drop.** A blanket switch to `configured.json` was rejected: detected and set-up differ on about fifteen cases per release (Cursor beside Claude, Warp, Copilot's instructions file, router layouts), which would stop being checked, and on 1.x a detected-only tool the plugin's add hides would go unnoticed. A lost tool is excused only when all three hold: it isn't in the case's `configured.json`, this add created the tool list, and the list doesn't name it after the add. That is `available-tools.js:48-49`, which exists only on 2.x, where only the list is written. Releases with no `configured.json` (1.14.3, 1.16.1) and the derived list-deleted layouts excuse nothing. The test also checks that `configured.json` is a subset of the detected list.

## Risks / Trade-offs

- **[An excuse that widens over time]** → It needs all three conditions, and a production mutation that drops a set-up tool on add must still fail the test.
