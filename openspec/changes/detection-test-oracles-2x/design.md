# Design

## Context

Upstream (2.3.0, the same since 2.0.0 by source):
- `getConfiguredTools` counts a tool set up when any folder `skillDirsForTool` returns holds an OpenSpec skill. For a tool that isn't listed, that's its own folder (or link folder) plus every legacy folder; Antigravity's `skillsDir` is `.agents` and its legacy folder `.agent`, and it is `universal` in the bundled installer, so the alias filter never removes it.
- `getAvailableTools` (`available-tools.js:48-49`): when the project lists its tools and leaves one out, a `/skills` detection path counts only if it holds an OpenSpec `SKILL.md`.

Plugin: `AiToolDetectionService` (set-up verdict) and `Detector2x` (detection, legacy folders included) port both rules; the set-up replay passes on the new captures.

## Goals / Non-Goals

**Goals:** the two tests check upstream's verdicts, held by 2.x captures.

**Non-Goals:** changing detection or the built-in add, which already match upstream; the 1.x-only note that `SkillLocator` locates no skill for a configured tool that doesn't own its shared root (a separate question, not raised by these captures).

## Decisions

**1. The list test accepts an unlisted set-up tool only through its own older folders.** For each set-up tool the list leaves out, the test requires an OpenSpec `SKILL.md` under one of that tool's `legacySkillsDirs` in the captured layout. Naming the one case in an exception list was rejected: the rule is upstream's, so a future capture that meets it passes and one that doesn't still fails.

**2. The add test's "set up" is upstream's set-up verdict.** For a captured layout, "before" is the case's `configured.json`; a tool upstream only detected is not "set up", so losing it isn't a loss. Derived layouts (the list-deleted variant) have no capture, so they keep comparing detected lists, as today.

## Risks / Trade-offs

- **[The add test now checks fewer tools on some layouts]** → Only tools upstream never counted as set up drop out of the check; every configured tool is still held.
