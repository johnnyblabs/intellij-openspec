# Tasks

## 1. The release rule and the notice

- [ ] 1.1 Add `MissingWorkflow.stops(project)`: find the `openspec` router skill (project, then machine, through `SkillLocator`) and stop only when it has no `references/without-skills.md`. Contract-test it against the captured `fixtures/cli/2.2.0/detect/*/layout.json` (continue) and `2.3.0/detect/*/layout.json` (stop), a project with no router (continue), and a machine-scoped 2.3 install whose cache isn't loaded yet (continue, no false stop)
- [ ] 1.2 Add `MissingWorkflow.message(workflow, tool, otherTool, cliAvailable)` with tests for both causes (another tool has it: set up or pick; none has it: profile then Update OpenSpec…) and the no-CLI wording, with no Update action without a CLI
- [ ] 1.3 Record in `docs/cli-parity.md`: the router's rule adopted deliberately (2.3.0 `router.js`), the plugin's prompt kept where 2.2's `without-skills.md` ran `openspec instructions apply`, Artifact Generate out of scope, Explore's any-tool lookup; verify `DocumentationHygieneTest` passes

## 2. Apply

- [ ] 2.1 In `WorkflowActionPanel.onApplyTasks`, when clipboard or editor-tab delivery finds no apply workflow for the selected tool and `MissingWorkflow.stops`, warn with `MissingWorkflow.message` and copy or open nothing; otherwise keep the full prompt. Route the Direct API stop through the same message. Verify with panel tests on a 2.3 layout (no copy; each cause's text), a 2.2 layout (prompt copied as before) and Direct API (the new text)
- [ ] 2.2 Remove the full-prompt lifecycle line (`LifecycleNotice.applyGuidanceLine`, `fullApplyPromptLine`, the panel's `withLine`) and its tests; verify the build compiles and no caller remains

## 3. Explore

- [ ] 3.1 Make `ExplorePromptService.build` report a stop for AGENT delivery when no tool has the explore workflow and `MissingWorkflow.stops`; keep Direct API on the built-in default. Verify with service tests on a 2.3 layout (stopped), a 2.2 layout (default prompt) and Direct API (default prompt)
- [ ] 3.2 Make the Explore panel's sends and `ExploreContextAction` show the notice and deliver nothing on a stop; verify with tests that nothing is copied and the notice names the explore workflow

## 4. Docs and integration

- [ ] 4.1 Update `docs/feature-reference.md` (Apply, Explore), `docs/cli-parity.md` (the missing-workflow rows by release) and `CHANGELOG.md`; verify `DocumentationHygieneTest` passes
- [ ] 4.2 Run `./gradlew build` and `openspec validate --all --strict`; both pass
- [ ] 4.3 Hand the PR to the maintainer for the uiSmoke run (notifications, the tool window) and merge only after it reports green
