# Design

## Context

`UpdateMigration` reads the CLI's own plan (`openspec update --dry-run --json`); it never plans anything itself. It decides three things for the preview:
- **the kind of each change:** a shared skill, a replaced tool-folder copy, a 1.x command file, a tool-folder link, or anything else;
- **whether the plan is a migration**, which shows the banner;
- **which files are at risk:** ones OpenSpec can't confirm it generated, which the update deletes or overwrites.

## Decisions

1. **Captures come first and decide the rules.** Each new case runs on 2.0.0, 2.1.1 and 2.2.0: all offline, with 2.1.1 standing for 2.1.0's rules. The seed release is per case. The script's `CAPTURE_CASES` filter leaves the other cases' fixtures alone, and `texts.json` keeps only the texts some layout names.
2. **The command-file list covers every 1.x release.**
   - **How:** `commandPaths()` takes the union of `AiToolRegistry.commandPath(tool, id, release)` at each release where a path can change (`AiToolRegistry.COMMAND_PATH_RELEASES_1X`, beside the registry's switch) and the newest, plus each tool's former root (`FORMER_ROOTS`, upstream's `LEGACY_TOOL_ROOTS`). The registry already gives Kilo Code's path below 1.13.2 and Qwen's below 1.7.0.
   - **Why the union:** the plan is made by a 2.x CLI, but the files on disk come from whichever 1.x release last ran, and upstream's `legacy-cleanup.js` (since 1.17.0) lists every release's paths too.
   - **Deliberate difference:** upstream also lists pre-rename `openspec-*` commands and `.opencode/command/` (singular), which no 1.3+ release wrote. The plugin supports 1.3.0 up, so these stay out and are recorded in `docs/cli-parity.md`.
3. **A shared skill without OpenSpec's authorship is at risk.**
   - **The evidence:** every shared `SKILL.md` that 1.x or 2.x writes carries `metadata.author: openspec` (captured on 2.0.0, 2.1.0, 2.1.1 and 2.2.0). A skill of the user's own at an OpenSpec name doesn't. From 2.1.0 the plan overwrites it with no note (`shared-own-skill`).
   - **The rule:** a shared-folder `SKILL.md` that isn't a released file is at risk when its `generatedBy` names a 1.x release (unchanged), or when its front matter lacks `metadata.author: openspec`.
   - **What still can't be judged:** an edited 2.x-written shared copy carries the author line and no 1.x `generatedBy`. It stays unflagged, as before, since the plugin can't reproduce a 2.x rendering.
4. **Links in a former tool root: no rule change.** On 2.0.0 the plan deletes `.kimi/skills/openspec-*/SKILL.md` through the links and rewrites the shared copies. Unedited, nothing is lost. Edited, 2.0.0 skips that skill's delete, and the shared copy's overwrite is judged at its own path, which the plugin already flags. So skipping a linked path stays right. Its comment is corrected: on 2.0.0 the update deletes through the link, but the same plan rewrites the target, so nothing beyond the shared path's own judgement is lost.
5. **The forced legacy cleanup needs no change.** An edited legacy command file is deleted only by `--force` or by the plugin's consented cleanup. That flow lists each file with a checkbox, never runs `--force`, and deletes undoably. On 2.x the boxes start unchecked: they start checked only when the CLI certifies the files hold no user content (the pre-1.14 "No user content" line), and the `legacy-artifacts` note certifies nothing. Naming which file is edited, as upstream judges each by its fingerprint, would be on-model but is outside this change.
6. **No new UI.** The groups, the banner and the at-risk warning already exist.
