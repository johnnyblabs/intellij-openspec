# Tasks

## 1. The router rule and the notice

- [x] 1.1 Add `MissingWorkflow.stops(project)`: find the `openspec` router skill (project, then machine, through `SkillLocator`) and stop only when it has no `references/without-skills.md`. Contract-test it (`@CliFixtureSuite`) on the layouts OpenSpec itself wrote, by exact case-name sets with a minimum per set: the 2.3.0 `detect/` init cases stop and the same cases under 2.2.0 continue; 2.3.0 `router-released-shared-unlisted` (2.2's router) and a 2.1.1 case with no router continue; the hand-built `router-*` cases stop, as a named set; `2.3.0/update-migration/router-from-2.2.0` continues before and stops after; `skills-scope/machine-only` stops on 2.3.0 and continues on 2.2.0 with the home scanned, and continues with `HomeSkills.NONE` (cache not loaded). Every test pins a temporary home
- [x] 1.2 Add `MissingWorkflow.message` (text and at most one button) with tests for each cause, in order: another tool has it (Manage AI Tools…), no CLI (no button), no saved profile with skills in the project (choose the workflows first; Open Settings), the saved profile leaves it out (add it, then Update OpenSpec…; Open Settings), and otherwise Update OpenSpec…. Read "a profile is saved" from the raw global `config.json` as upstream's migration does (no file or no `profile` key: not saved; a file that doesn't parse, or whose root isn't an object: saved, since the migration then skips), contract-tested on `config.json` files captured from `update` runs, project- and machine-scoped
- [x] 1.3 Record in `docs/cli-parity.md`: the router's rule adopted deliberately (2.3.0 `router.js`), the `without-skills.md` signal to re-check at every CLI bump, the plugin's prompt kept where 2.2's `without-skills.md` ran `openspec instructions apply`, no "send the prompt anyway" (stricter than the router), Artifact Generate out of scope, Explore's any-tool lookup; verify `DocumentationHygieneTest` passes

## 2. Apply

- [x] 2.1 In `WorkflowActionPanel.onApplyTasks`, when clipboard or editor-tab delivery finds no apply workflow for the selected tool and `MissingWorkflow.stops`, warn with `MissingWorkflow.message` and copy or open nothing; otherwise keep the full prompt and its lifecycle line. Route the Direct API stop through the same message. Verify with panel tests on a 2.3 layout (clipboard unchanged, no tab; the text for each cause), a 2.2 layout (prompt copied as before) and Direct API (the new text)
- [x] 2.2 Route `ApplyGate.needsWorkflowMessage` (menu Apply, tasks outside `tasks.md`) through `MissingWorkflow.message`, with its button; verify with the existing `ApplyGate`/`ApplyActionStateTest` cases updated to the new text

## 3. Explore

- [x] 3.1 Make `ExplorePromptService.build` report a stop for AGENT delivery when no tool has the explore workflow and `MissingWorkflow.stops`; keep Direct API on the built-in default. Verify with service tests on a 2.3 layout (stopped), a 2.2 layout (default prompt), no router (default prompt) and Direct API (default prompt)
- [x] 3.2 Make the Explore panel's sends, `ExploreContextAction`, and its Direct API path with no provider set (which copies an agent prompt) show the notice and deliver nothing on a stop; verify with tests that the clipboard is unchanged, no tab opens and the notice names the explore workflow
- [x] 3.3 Make `ExplorePanel.BUILT_IN_DEFAULT_NOTE` name the profile step when the profile leaves explore out; verify with a test of each wording

## 4. Docs and integration

- [x] 4.1 Update `docs/feature-reference.md` (Apply, Explore), `docs/cli-parity.md` (the missing-workflow rows by release) and `CHANGELOG.md`; verify `DocumentationHygieneTest` passes
- [x] 4.2 Run `./gradlew build` and `openspec validate --all --strict`; both pass
- [x] 4.3 Hand the PR to the maintainer for the uiSmoke run (notifications, the tool window) and merge only after it reports green

## Review

- The PR review's findings were fixed: the "no saved profile" remedy applies only when the project has skills of its own (captured `profile-migration/machine-unsaved` on 2.1.1 to 2.3.0: machine-wide skills are restored by Update); the profile causes offer Open Settings rather than an Update that adds nothing; "another tool has it" is checked before "no CLI"; with no tool picked, Apply hands off to the tool that has the workflow; the Explore panel shows a stop once, in the panel; the panel test no longer leaves files in the shared test project.
- Mutation run (`scripts/mutation-check.py`, 34 mutations over `MissingWorkflow`, the panel's Apply, menu Apply, `ExplorePromptService`, `ExploreContextAction` and `ExplorePanel`): all killed, after one survivor (the Settings button replaced by an action looked up by id) got a test.
- Not changed, with reasons: `MissingWorkflow.cause` and `stops` look up services on a pooled thread without a disposed-project check, as the Apply paths around them already do; `setProfileSavedForTest` is a static test seam, reset in every test's `tearDown`; the router check counts routers for every tool, not only the selected one, so a 2.2 router anywhere carries on (the laxer side: the plugin's prompt is sent as before).
