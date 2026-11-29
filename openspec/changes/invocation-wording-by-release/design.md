# Design

## Context

See proposal.md (Why), whose table is read from each cached release's `dist/`. `WorkflowInvocation.of(toolId, workflowId, skillName, commandPath, hasCommand, hasSkill)` is release-independent, and follows 1.7's rules:
- Codex `$`;
- Devin's skill wins when it has both;
- a command file decides `/opsx:` or `/opsx-`, with `@` for Amazon Q;
- plain words for gsd, rovodev and codeassistant;
- Kimi `/skill:`;
- otherwise `/<skill>`.

`find(base, cliVersion, …)` uses the release to locate files. `ExplorePromptService` calls `of` directly, and `WorkflowActionPanel`'s three-argument `applyHandoff` passes no release. `scripts/capture-workflow-invocations.py` re-applies `init`'s start-hint rules through a release's own exports; it needs `invocation.js` and `command-surface.js`, so it runs from 1.7.0.

## Goals / Non-Goals

**Goals:**
- Every release from 1.7 captured. Before 1.7, the fixed hint captured from real `init` runs.
- On 2.x, the skill preferred over a leftover command, with the command kept as the fallback.
- The plain-words wording aligned with upstream.
- The copied-text notice escaped and quoted.

**Non-Goals:**
- Porting 1.3–1.6's fixed hint. It names `/opsx:propose` for every tool, which Cursor never registers and which skills-only projects don't have; 1.7 fixed it upstream. The plugin applies 1.7's rules to 1.3–1.6, recorded as a deliberate difference: file-based command names, Amazon Q's `@`, Codex's `$`, Kimi's `/skill:`, and Devin's skill when it has both.
- A release key on the plain-words tools. Each joins the list in the release that adds the tool (rovodev 1.8.0, codeassistant 1.12.0, gsd 1.14.0), and the registry already gates tools by release.
- File locations by release (the paths-by-release change).

## Decisions

1. **`of` gains the release, for one rule.** On 2.x (`>= 2.0.0`, and with no CLI the target release), a tool with the skill gets the skill's form even when a command file exists. The command is used only when the skill doesn't exist, as in a 1.x commands-only project not yet updated: it still runs, while a missing skill would not. Below 2.0, the current rules stand. Evidence: 2.0.0 `core/init.js:1005-1030` (the hint always uses `getSkillReferenceTransformer`), and `core/update.js:323-331` with `core/shared/command-reconcile.js:109-147` (generated commands removed, edited ones kept with a notice).
2. **Every caller passes the release.** These include `ExplorePromptService` (a direct `of`) and the workflow panel's Apply (the three-argument `applyHandoff` becomes release-aware; its test uses the release form).
3. **Captures.**
   - `capture-workflow-invocations.py` gains `CAPTURE_VERSION` through the shared cache, and runs on every cached release from 1.7.0 to 1.14.3.
   - A new `scripts/capture-init-hints.py` runs real isolated `openspec init --tools <t>` per delivery and records the start-hint line and the generated files. It runs:
     - on 1.3.0 and 1.6.0 for claude, cursor, opencode, amazon-q, windsurf, codex and kimi, where each exists;
     - on 1.7.0 and 2.0.0 for the same tools;
     - on 1.14.0 for rovodev, codeassistant and gsd.
   - The leftover case lives in the same script: a 1.17.0 `init` with delivery `both` (claude, cursor, amazon-q), plus one edited command file, then 2.0.0 and 2.2.0 `init --tools` and `update`. It records stdout, the file listing, and the `/opsx` against `/openspec-` references in the regenerated SKILL.md.
4. **Plain words.** Upstream's hint is `ask <Tool> to use <skillReference> with "your idea"`, where `skillReference` is "the <skill> skill" (1.8.0 `init.js:879-880`, 2.2.0 `:1115-1116`), and the SKILL.md text uses the same phrase. The plugin speaks to the agent, so it drops "ask <Tool> to": `Use the <skill> skill with "<text>"`, or `Use the <skill> skill.` with no text. A quote inside the text is left as typed.
5. **The notice.** `WorkflowHandoffDelivery` and `ExploreContextAction` show `Copied “<handoff>” for <tool>.` with the handoff HTML-escaped. Only its first line is shown when it has several. The clipboard and the editor tab hold the exact text.
6. **`ToolGuidance.promptPrefix` is removed:** nothing reads it, and it has no upstream counterpart.
7. **After review: no CLI, and tools a release lacks.**
   - With no CLI, or a blank version, `rulesRelease` reads the project's line from disk, as detection does (`DetectionRules.fromDisk`). A 1.x layout follows 1.x, so the handoff doesn't flip when detection finishes, and Amazon Q keeps `@opsx-<id>`. A 2.x layout follows the target release.
   - `find` and Explore skip a tool the detected release doesn't have (`AiToolRegistry.acceptedBy`). On 2.x, Amazon Q's leftover `.amazonq/` prompts get no handoff, since 2.x removes them on its next `init` or `update` (captured in `leftover-commands/init.txt`).

## Risks / Trade-offs

- **[1.3–1.6 differ from upstream's printed hint]**: deliberate, recorded in `docs/cli-parity.md` with the 1.7 evidence. The init-hint capture pins upstream's fixed line, so the record can't drift.
- **[A 2.x project with a stale command and no skill]**: the command is still handed off, and it runs. Only the skill is preferred when both exist.
- **[Handoff wording changes]**: users of rovodev, codeassistant and gsd see a new sentence; the CHANGELOG says so. The text is UI-visible, so it joins the batch uiSmoke run.
