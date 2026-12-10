# Tasks

## 1. The router rule and the notice

- [ ] 1.1 Add `MissingWorkflow.stops(project)`: find the `openspec` router skill (project, then machine, through `SkillLocator`) and stop only when it has no `references/without-skills.md`. Contract-test it (`@CliFixtureSuite`) on the layouts OpenSpec itself wrote, by exact case-name sets with a minimum per set: the 2.3.0 `detect/` init cases stop and the same cases under 2.2.0 continue; 2.3.0 `router-released-shared-unlisted` (2.2's router) and a 2.1.1 case with no router continue; the hand-built `router-*` cases stop, as a named set; `2.3.0/update-migration/router-from-2.2.0` continues before and stops after; `skills-scope/machine-only` stops on 2.3.0 and continues on 2.2.0 with the home scanned, and continues with `HomeSkills.NONE` (cache not loaded). Every test pins a temporary home
- [ ] 1.2 Add `MissingWorkflow.message` (text and at most one button) with tests for each cause: another tool has it (Manage AI Tools…), no saved profile (choose the workflows first; no button), the saved profile leaves it out (add it, then Update OpenSpec…), the saved profile has it but no tool does (Update OpenSpec…), and no CLI (no button). Read "a profile is saved" from the raw global `config.json` as upstream's migration does (no file or no `profile` key: not saved; a file that doesn't parse: saved, since the migration then skips), contract-tested on a `config.json` captured from `openspec config profile core` and on the 2.3.0 source rule
- [ ] 1.3 Record in `docs/cli-parity.md`: the router's rule adopted deliberately (2.3.0 `router.js`), the `without-skills.md` signal to re-check at every CLI bump, the plugin's prompt kept where 2.2's `without-skills.md` ran `openspec instructions apply`, no "send the prompt anyway" (stricter than the router), Artifact Generate out of scope, Explore's any-tool lookup; verify `DocumentationHygieneTest` passes

## 2. Apply

- [ ] 2.1 In `WorkflowActionPanel.onApplyTasks`, when clipboard or editor-tab delivery finds no apply workflow for the selected tool and `MissingWorkflow.stops`, warn with `MissingWorkflow.message` and copy or open nothing; otherwise keep the full prompt and its lifecycle line. Route the Direct API stop through the same message. Verify with panel tests on a 2.3 layout (clipboard unchanged, no tab; the text for each cause), a 2.2 layout (prompt copied as before) and Direct API (the new text)
- [ ] 2.2 Route `ApplyGate.needsWorkflowMessage` (menu Apply, tasks outside `tasks.md`) through `MissingWorkflow.message`, with its button; verify with the existing `ApplyGate`/`ApplyActionStateTest` cases updated to the new text

## 3. Explore

- [ ] 3.1 Make `ExplorePromptService.build` report a stop for AGENT delivery when no tool has the explore workflow and `MissingWorkflow.stops`; keep Direct API on the built-in default. Verify with service tests on a 2.3 layout (stopped), a 2.2 layout (default prompt), no router (default prompt) and Direct API (default prompt)
- [ ] 3.2 Make the Explore panel's sends, `ExploreContextAction`, and its Direct API path with no provider set (which copies an agent prompt) show the notice and deliver nothing on a stop; verify with tests that the clipboard is unchanged, no tab opens and the notice names the explore workflow
- [ ] 3.3 Make `ExplorePanel.BUILT_IN_DEFAULT_NOTE` name the profile step when the profile leaves explore out; verify with a test of each wording

## 4. Docs and integration

- [ ] 4.1 Update `docs/feature-reference.md` (Apply, Explore), `docs/cli-parity.md` (the missing-workflow rows by release) and `CHANGELOG.md`; verify `DocumentationHygieneTest` passes
- [ ] 4.2 Run `./gradlew build` and `openspec validate --all --strict`; both pass
- [ ] 4.3 Hand the PR to the maintainer for the uiSmoke run (notifications, the tool window) and merge only after it reports green
