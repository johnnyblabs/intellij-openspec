## 1. Evidence

- [x] 1.1 `scripts/capture-tool-list.py`: each release's own list readers over 20 contents (whitespace, BOM, NBSP, tab and duplicate cases included) on 1.8.0, 1.10.0, 1.11.0, 1.14.3, 1.17.0, 2.0.0, 2.1.0, 2.1.1, 2.2.0; on 1.x the `.agents` group and the owner the marker names.

## 2. Fix

- [x] 2.1 The shared reader takes the release (with no CLI it keeps the newest reading, without the inference, as before):
  - below 1.8 nothing;
  - 1.8–1.17 the `.agents` owner (`AiToolDetector.sharedRootOwner`), matched by the release's ids;
  - 2.0 lines without aliases;
  - 2.1+ with aliases;
  - 2.x inference when nothing is listed;
  - JavaScript trimming;
  - the release-blind reading removed.
- [x] 2.2 Pass the release from every reader: set-up status, the shared-folder note, skill lookup, workflow invocation, explore prompt, built-in add.
- [x] 2.3 Tests:
  - a contract test over `tool-list.json`;
  - a test that no reader skips the release;
  - behavioural tests where a wrong rule changes what the user sees (skill lookup on 1.17, a workflow invocation on 2.0, set-up status, built-in add, the explore prompt);
  - mutation checks: the five callers passing no release, the service reporting no version, no 2.x inference, single-space token split, Java trimming, aliases on 2.0, 1.x read as a list, the no-CLI reading filtered by 2.1, a line rule drifting from its release (each fails tests). Two are equivalent and recorded: set-up status without the release (inference never names a shared-folder group such as Trae), and the below-1.8 guard (before 1.8 the owner port finds no shared folder).
- [x] 2.4 After review: with no CLI the list reads exactly as before (any id the plugin knows); with a CLI, ids are kept by the exact release's registry, and a guard test holds detection's line rules equal to it on every captured release.

## 3. Docs and verification

- [x] 3.1 The parity inventory (the reader row; the known gap closed; the shared-folder note recorded as the plugin's), CHANGELOG.
- [x] 3.2 `./gradlew build`, `openspec validate --all --strict`.
