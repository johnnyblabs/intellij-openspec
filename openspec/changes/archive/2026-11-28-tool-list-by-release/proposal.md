# Proposal

## Why

`.agents/skills/.openspec-target` changed meaning twice upstream (`dist/core/shared-skill-target.js`):

| Release | Reading |
|---|---|
| 1.7.x and older | nothing reads it |
| 1.8.0–1.17.x | the shared `.agents` folder's ownership marker: the whole file, trimmed, is one id (`readSharedSkillTarget`), compared with the tools whose skills folder is `.agents` |
| 2.0.0 | the tool list: one id per line, the first token, kept when the release's registry has it; `own-files` after it |
| 2.1.0+ | the same, with each id resolved through upstream's aliases (`windsurf` → `devin`) |

Detection already reads the list by release. Six other readers don't, and read every list 2.1-style:
- set-up status;
- skill lookup;
- a workflow's invocation;
- the explore prompt;
- the shared-folder note;
- adding a tool without the CLI.

On 1.8–1.17 a two-line file therefore reads as two tools, and a `claude` marker hands Claude the shared skills, where the CLI names no tool either way. On 2.0.0 a `windsurf` line reads as Devin, where the CLI reads nothing. Found by the full parity sweep. Tracked in the linked tracker entry.

## What Changes

- **One reader, by release.** The plugin's list reader takes the detected release and returns the tools the file names, as that release reads it:
  - **below 1.8:** none;
  - **1.8–1.17:** the `.agents` folder's owner by its marker, through the plugin's existing port of upstream's shared-root owner (`AiToolDetector.sharedRootOwner`), so only a tool the release gives the `.agents` folder counts;
  - **2.0:** the list, without aliases;
  - **2.1+:** the list with aliases.
- **2.x inference for every reader.** When the 2.x list names no tool, upstream's `readSkillToolList` infers one from released skill wording, and from 2.1.1 from `skills-lock.json`. Today only detection does this; the shared reader now does it for every caller.
- **Whitespace as JavaScript trims it.** A byte-order mark and a non-breaking space are trimmed, and any whitespace separates tokens (captured).
- **The release-blind reading is removed.** No caller can read the list without saying a release.
- **With no CLI, unchanged.** The readers keep the newest reading (2.1+), without the inference, as before; recorded as a deliberate difference. Detection keeps its own layout guess.
- **Dropping an unlisted tool's `own-files` mark is kept.** Upstream's 2.x readers never ask about a tool its registry lacks, so the result is the same.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `plugin-core`: the tool list is read by the detected release's rules everywhere.

## Impact

- **Code:**
  - `SkillToolList`, `DetectionRules`, `Detector2x` (its inference moves into the shared reader);
  - the readers in `AiToolDetectionService`, `SkillLocator`, `WorkflowInvocation`, `ExplorePromptService` and `AiToolRegistry.builtInAdd`.
- **Fixtures:** `scripts/capture-tool-list.py` records each release's own readers over 20 list contents on 1.8.0, 1.10.0, 1.11.0, 1.14.3, 1.17.0, 2.0.0, 2.1.0, 2.1.1 and 2.2.0 (`tool-list.json`):
  - on 1.x: `readSharedSkillTarget`, the `.agents` group, and the owner it names;
  - on 2.x: `readSkillToolList` and `readListedToolsWithOwnFiles`.
- **Tests:**
  - a contract test replays `tool-list.json` through `SkillToolList.read` for each release;
  - a test that no caller reads the list without the release.
- **UI:** none.
- **Platform:** none; IntelliJ 2024.2+ support is unaffected.
