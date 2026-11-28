## 1. Evidence

- [x] 1.1 `scripts/capture-explore-fixtures.py` runs any cached release (only the init flags and tools it offers; samples it can't produce skipped). Listings on 1.3.0, 1.4.0, 1.6.0, 1.7.0, 1.8.0, 1.9.0, 1.10.0, 1.11.0, 1.12.0, 1.13.1, 1.13.2, 1.14.0 and 1.14.3, beside the existing 1.15.0–2.2.0. The tool filter applies only below 2.1, where `init --help` lists ids; a release with no registry dump takes the list from its refusal of an unknown tool.

## 2. Fix

- [x] 2.1 `skillPath` and `commandPath` by release:
  - 1.x skill folders from `asOf1x`;
  - command files by the release that moved or added them: Trae 1.6, Qwen and Devin 1.7, Antigravity 1.11, Kilo Code 1.13.2;
  - 2.x as before;
  - no CLI as before.
- [x] 2.2 Workflow invocation and the explore prompt (instructions, prompt build, candidate paths) pass the detected version.
- [x] 2.3 `ExplorePathsContractTest` over all 21 captured releases (both ways per tool and delivery mode, the home files, the named boundaries; a 2.x link-folder copy such as Eve's accepted by the plugin's link-folder table); `PathsByReleaseCallersTest` (a handoff for Antigravity on 1.10 and Kilo Code on 1.13.1, the explore prompt for Qwen's TOML on 1.6). Mutations, each failing tests: each of the five command boundaries moved; 1.x skills ignoring the release; 2.x given 1.x paths; the handoff and the explore prompt passing no release.

- [x] 2.4 After review:
  - skill lookup (`SkillLocator`) also checks the release's own folder for the tool (Kimi's `.kimi`, Windsurf's `.windsurf` before 1.7), tested through the handoff on 1.6;
  - the unused `ExplorePromptService.candidatePaths` is removed;
  - the replay checks home files exactly and maps a listing id to a tool only when the release has it;
  - 1.13.2's tool list is checked against 1.13.1's dump;
  - the capture's tool filter reads `init`'s own list.

  Mutations, each failing tests: the release's folder never checked; the handoff's skill lookup passing no release.

## 3. Docs and verification

- [x] 3.1 The parity inventory (the explore-paths row; the known gap closed), CHANGELOG.
- [x] 3.2 `./gradlew build`, `openspec validate --all --strict`.
