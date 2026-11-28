# Proposal

## Why

The plugin looks for each tool's OpenSpec skills and command files where CLI 1.17 writes them. Several tools' paths moved across 1.x. Captured `init` runs on 1.3.0, 1.4.0, 1.6.0, 1.7.0, 1.8.0, 1.9.0, 1.10.0, 1.11.0, 1.12.0, 1.13.1, 1.13.2, 1.14.0, 1.14.3 and 1.15.0–1.17.0 show where each moved. The adapters' source in the cached packages confirms each boundary:

| Tool | Kind | Before | From |
|---|---|---|---|
| Codex | skills | `.codex` | 1.8.0: `.agents` |
| Kimi | skills | `.kimi` | 1.7.0: `.kimi-code` |
| Antigravity | skills and command | `.agent` | 1.11.0: `.agents` |
| Kilo Code | command | `.kilocode/workflows/` | 1.13.2: `.kilo/command/` |
| Qwen | command | `opsx-explore.toml` | 1.7.0: `opsx-explore.md` |
| Devin (Windsurf before 1.7) | command | `.windsurf/workflows/` | 1.7.0: `.devin/workflows/` |
| Trae | command | none | 1.6.0: `.trae/commands/` |

On an older 1.x CLI, a workflow handoff or the explore prompt therefore misses these tools' files. The captures for 1.15.0–2.2.0 also existed but weren't replayed: only 1.17.0 was. Found by the full parity sweep. Tracked in the linked tracker entry.

## What Changes

- **Paths by release.** `AiToolRegistry.skillPath` and `commandPath` take the detected release. On 1.x, skill folders come from the release's own tool shapes (`AiToolRegistry.asOf1x`, which already models the Codex, Kimi, Devin and Antigravity moves for detection). Command files follow the releases that moved or added them (1.6.0, 1.7.0, 1.11.0, 1.13.2).
- **Codex's home prompts are left as they are.** On 1.3–1.6 Codex also wrote `~/.codex/prompts/opsx-*.md`. The plugin doesn't read them; its handoff uses Codex's project skill, which those releases also write. Recorded as a deliberate difference.
- **Every reader passes the release.** Workflow invocation and the explore prompt already have the detected version from the tool-list change. They now pass it to the path functions, and to skill lookup (`SkillLocator`), which also checks the release's own folder for the tool.
- **With no CLI, unchanged.** The newest release's paths apply, as before.
- **Every capture is replayed.** The contract test checks the listings of every captured release, not only 1.17.0.
- **Not in this change: update migration.** Under 2.x, the update preview's 1.x leftovers need every 1.x release's paths, and upstream's cleanup also removes Kilo Code's `.kilocode/workflows` and Qwen's `.toml` commands. That is inferred from source and needs its own capture; it is recorded on the update-migration parity entry.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `plugin-core`: skill and command paths follow the detected release.

## Impact

- **Code:** `AiToolRegistry` (path functions), `SkillLocator`, `WorkflowInvocation`, `ExplorePromptService` (instructions lookup and prompt build; the unused `candidatePaths` removed).
- **Fixtures:** `scripts/capture-explore-fixtures.py` now runs on any release from the package cache:
  - it passes only the `init` flags that release offers;
  - below 2.1 it captures only the tools `init` takes, with the release's own list where there is no registry dump;
  - it skips samples the release can't produce.

  New listings for 1.3.0, 1.4.0, 1.6.0, 1.7.0, 1.8.0, 1.9.0, 1.10.0, 1.11.0, 1.12.0, 1.13.1, 1.13.2, 1.14.0 and 1.14.3.
- **Tests:** `ExplorePathsContractTest` replays every captured release.
- **UI:** none.
- **Platform:** none; IntelliJ 2024.2+ support is unaffected.
