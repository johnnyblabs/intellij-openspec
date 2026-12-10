# Proposal

## Why

Two cases captured on CLI 2.3.0 failed when replayed, and the linked tracker entries recorded them as plugin divergences. Capturing both on 2.2.0 and 2.3.0, and reading upstream's rules, shows the plugin agrees with the CLI in both; the tests' oracles are what's wrong.

- **Antigravity's old folder beside an `.agents` folder another tool owns** (`antigravity-legacy-skill-beside-agents-owner`). Upstream counts `[agents, antigravity]` as set up. The plugin's set-up verdict says the same (`ConfiguredToolsContractTest` replays `configured.json` and passes). The failing test, `OpenSpecTargetListContractTest`, asserts that the tool list (`.agents/skills/.openspec-target`) names every set-up tool. The list names only `agents`; Antigravity is set up through its own old folder (`.agent/skills`), which upstream always searches (`skillDirsForTool`, 2.3.0 `dist/core/shared/tool-detection.js:90-101`, legacy folders appended on every 2.x release).
- **An empty AiderDesk skills folder** (`aider-desk-skills`). Upstream detects AiderDesk but doesn't count it as set up (`configured.json` is `[]`). `BuiltInAddContractTest` says the built-in add of Codex or the shared tool "loses a tool that was set up", but its "set up" is the detected list. After the add, the tool list names the added tool, and upstream then detects an unlisted tool's skills folder only if it holds an OpenSpec skill (2.3.0 `dist/core/available-tools.js:48-49`). Upstream's own `openspec init --tools codex` on that layout drops AiderDesk the same way.

## What Changes

- **Capture both cases on 2.2.0 and 2.3.0** (`scripts/capture-ai-tools-fixtures.py`), so the 2.x verdicts are held by real runs; the cases were captured only on 1.x before.
- **`OpenSpecTargetListContractTest`:** a set-up tool the list doesn't name is accepted only when one of its own older folders holds an OpenSpec skill, as upstream's `skillDirsForTool` counts it; every other set-up tool must be listed, as before.
- **`BuiltInAddContractTest`:** "the add loses a tool that was set up" compares against upstream's captured set-up verdict (`configured.json`) for captured layouts; derived layouts with no capture keep the detected list.
- **`AiToolDetectionContractTest`:** its per-release case count grows by the two new captures.
- No plugin code changes: detection and the built-in add already follow upstream.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

None: no requirement changes (`skip_specs`).

## Impact

- **Tests and fixtures only:** `src/test/resources/fixtures/cli/{2.2.0,2.3.0}/detect/`, the three tests above, the fixtures README.
- **Docs:** `docs/cli-parity.md` if a row names these cases.
- **Compatibility:** no behavior change; IntelliJ 2024.2+ unaffected. No UI change, so the PR merges on green CI.
