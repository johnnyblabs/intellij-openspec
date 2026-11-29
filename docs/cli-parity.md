# CLI Parity Inventory

What in the plugin re-implements the OpenSpec client, which upstream code it mirrors, where that code's behavior changes by release, and the captured runs that prove the plugin matches each side of each change.

> **Maintenance: Living** — a change that adds, alters or removes a port updates its row in the same pull request. A full sweep re-checks every row at each CLI bump and before each release (see [CONTRIBUTING](../CONTRIBUTING.md)). The feature-level view is the [OpenSpec Client Coverage](openspec-support.md) matrix; this page is the layer beneath it.

The rule behind it: **the CLI decides.** A port follows the detected release, cites the upstream file it mirrors, and has a capture on both sides of every release where that file's behavior changes. Plugin behavior with no upstream counterpart is either removed or recorded under [Deliberate differences](#deliberate-differences).

`InventoryContractTest` holds this page to the tree: every test class and fixture path it names exists, and every contract test appears here.

## Ports

Plugin code that re-implements upstream logic. "Release changes" lists each release where the upstream behavior changes; "Captures" names the fixtures on each side. *Swept* is the newest release the row was last checked against, at the last full sweep.

| Upstream | Plugin | Release changes | Captures | Contract test | Swept |
|---|---|---|---|---|---|
| `dist/core/available-tools.js` `getAvailableTools`, with `shared-skill-target.js` | `AiToolDetector`, `Detector2x`, `DetectionRules` | 1.4.0–1.14.0 tool additions; 1.7.0 Kimi and Devin folders; 1.8.0 home tools and shared-folder reconciliation; 1.11.0 own detection path beside a shared folder; 1.15.0 file-view seam (same behavior); 2.0.0, 2.1.0, 2.1.1 2.x lines | `fixtures/cli/<v>/detect/` on 1.3.1–2.2.0 | `AiToolDetectionContractTest` | 2.2.0 |
| `dist/core/shared/tool-detection.js` `getConfiguredTools` | `AiToolDetectionService` (set-up verdict) | 1.7.0 commands count; 1.8.0 shared-folder ownership; 1.11.0 adapter-backed tools' older-folder skills; 1.17.0 older-folder commands; 2.0.0 tool list | `fixtures/cli/<v>/detect/` `configured.json` on 1.3.1–2.2.0 | `ConfiguredToolsContractTest` | 2.2.0 |
| `SKILL_NAMES` (`tool-detection.js`; `config.js` `OPENSPEC_SKILL_NAMES` from 1.8.0) | `AiToolRegistry.skillNames` | 1.6.0 adds `openspec-update-change`; 2.2.0 adds `openspec` | `fixtures/cli/<v>/skill-names.json` on 1.3.0–2.2.0 | `SkillNamesContractTest` | 2.2.0 |
| `dist/core/command-surface.js` adapter-backed tools with older folders | `AiToolRegistry.countsLegacySkillsRegardlessOfOwner` | 1.11.0 Antigravity | `fixtures/cli/<v>/skill-names.json` on 1.10.0–2.2.0 | `SkillNamesContractTest` | 2.2.0 |
| `dist/core/config.js` `AI_TOOLS`, `TOOL_ID_ALIASES` | `AiToolRegistry`, `AiToolRegistry.asOf1x` | each `ai-tools.json` release; 1.7.0, 1.8.0, 1.11.0 tool shapes; 2.0.0 Amazon Q retired; 2.1.0 installer tools | `fixtures/cli/<v>/ai-tools.json` on 1.3.0–2.2.0 | `AiToolRegistryContractTest` | 2.2.0 |
| `dist/core/config.js` `agentsByProjectFolder` | `AiToolRegistry.folderGroup` | 2.1.0 | `fixtures/cli/<v>/ai-tools.json` `agentsByProjectFolder` | `AiToolRegistryContractTest` | 2.2.0 |
| `dist/core/init.js` `resolveSkillScope`; `global-skills.js` `supportsGlobalSkills` | `AiToolDetectionService.installsForMachine`, `SavedSkillsScope` | 2.1.0 machine scope | `fixtures/cli/<v>/machine-wide/` on 2.1.0–2.2.0 | `ConfiguredToolsContractTest` | 2.2.0 |
| `dist/core/global-skills.js` `projectHasOwnSkills` (:28), `readGlobalSkills` (:44), `globalDirectories` (:33) | `AiToolDetectionService.projectHasOwnSkills`, `HomeSkills.holdsAnyOnMachine`, `MachineSkillFolders`, `ProjectSkillsScope` | 2.1.0 introduced; 2.2.0 router name; the folder list is the same on 2.1.0–2.2.0; `projectHasOwnSkills`' `!globalSkillsDir` filter matches no tool on 2.1.0–2.2.0, so it isn't ported | `scope-verdict.json` beside each `skills-scope/`, `detect/scope-*` and `machine-wide/` layout on 2.0.0–2.2.0; `machine-wide/global-directories.json` | `ProjectSkillsScopeContractTest` | 2.2.0 |
| `dist/core/init.js` `detectAgents` (:622), the picker's preselection (:600–645) | `MachineToolMarkers`, `InstallToolTicks` | 2.1.0 introduced; unchanged to 2.2.0 | `fixtures/cli/<v>/skills-scope/` on 2.1.0–2.2.0 | `MachineToolMarkersContractTest` | 2.2.0 |
| `dist/core/shared/skill-paths.js` `resolveSkillLinkDir` with `SKILL_LINKED_TOOL_IDS` | `SkillLinkDirs` | 2.0.0 fixed list; 2.1.0 the installer's project folder; 2.2.0 none | `fixtures/cli/<v>/ai-tools.json` `effective` on 2.0.0–2.2.0 | `SkillLinkDirsContractTest` | 2.2.0 |
| `dist/core/shared/skill-paths.js` `resolveToolSkillsDir`, command adapters' `getFilePath` | `AiToolRegistry.skillPath(tool, skill, release)`, `exploreCommandPath(tool, release)`, `commandPath(tool, workflow, release)` | 1.6.0 Trae's command; 1.7.0 Kimi's skills, Qwen's `.md`, Devin's workflows; 1.8.0 Codex into `.agents`; 1.11.0 Antigravity into `.agents`; 1.13.2 Kilo Code's `.kilo/command`; 2.0.0 shared folder, commands retired; 2.1.0 home for global tools | `fixtures/cli/<v>/explore/` listings on 1.3.0–2.2.0 (21 releases) | `ExplorePathsContractTest`, `PathsByReleaseCallersTest` | 2.2.0 |
| `dist/core/shared-skill-target.js` `readSkillToolList`, `readListedToolsWithOwnFiles` (2.x); `readSharedSkillTarget`, `isSharedSkillTargetActive` (1.x) | `SkillToolList.listed` | 1.8.0 the `.agents` owner marker; 1.10/1.11/1.14 the `.agents` group grows; 2.0.0 lines, first token, `own-files`, `keep`; 2.1.0 aliases; 2.1.1 `skills-lock.json` inference; JavaScript trimming | `fixtures/cli/<v>/tool-list.json` on 1.8.0–2.2.0; `fixtures/cli/<v>/detect/` | `SkillToolListReleaseContractTest`, `OpenSpecTargetListContractTest`, `ToolListReadersTest` | 2.2.0 |
| `dist/core/shared/skill-links.js` `classifySkillLinkSpot` (:54) | `SkillSpot` | 2.0.0 introduced; 2.1.0 no behavior change | `fixtures/cli/<v>/skill-spots/` on 2.0.0–2.2.0 | `SkillFolderShapeTest` | 2.2.0 |
| `dist/core/shared/generated-fingerprint.js`, `released-generated-fingerprints.js` | `ReleasedSkillFingerprints` | 1.17.0 introduced; 2.1.0 refactor, same behavior | `fixtures/cli/<v>/fingerprints/` on 2.0.0–2.2.0 | `ReleasedSkillFingerprintsContractTest` | 2.2.0 |
| `dist/core/specs-apply.js`, `parsers/requirement-blocks.js` | `SpecMerge` | many releases from 1.3.1; 1.11.0 retirement; 1.16.1 refuses a misplaced section, Purpose closing run; 2.1.1 front matter, raw-HTML interrupt, Purpose blank line | `fixtures/cli/archive-1.14.3/`, `archive-2.1.0/`, `archive-2.1.1/`, `archive-2.2.0/` | `ArchiveMergeContractTest`, `NestedCapabilitySyncContractTest` | 2.2.0 |
| `dist/core/archive.js` archive target and collision; the bulk-archive template's target checks | `ArchiveRules`, `ChangeService.archiveTargetName`, `archiveConflict`, `archiveItself`, `BulkArchiveDialog` archiver | 1.7.0 keeps a dated name and dates in local time (UTC before); 1.8.0 checks the target before writing any spec (after, before); 1.13.1's template blocks an existing or shared target before syncing | `archive-<v>/existing-target-*`, `already-dated-name` (1.3.1–2.2.0); `bulk-archive-template/<v>/` | `ArchiveRulesContractTest`, `BulkArchiveTemplateContractTest`, `ArchiveTargetOrderTest` | 2.2.0 |
| `dist/core/archive.js` `contentTheMergeCannotName` | `RetirementAudit` | 1.8.0 retirement; 1.13.0 and 2.1.1 check variants; 1.11.0 description | `fixtures/cli/<v>/retire/` on 1.7.0–2.2.0 | `RetirementContractTest` | 2.2.0 |
| `dist/utils/change-metadata.js` `readBooleanMarker`, `ChangeMetadataSchema` | `RetirementMarkers` | 1.8.0 `retire_capabilities`; 1.11.0 reason sanitizing | `fixtures/cli/<v>/retire/` `marker-*` | `RetirementContractTest` | 2.2.0 |
| `dist/core/archive.js` `retireSpec` | `SpecSyncService.deleteAndPrune`, `retiredWarning` | 1.8.0 | `fixtures/cli/<v>/retire/` | `RetirementApplyTest` | 2.2.0 |
| retirement fix text (`archive.js` hint) | `RetireMarkerFix` | 1.8.0 | `fixtures/cli/<v>/retire/` | `RetireMarkerFixContractTest` | 2.2.0 |
| `dist/core/validation/validator.js`, `constants.js`, `parsers/requirement-blocks.js`, `schemas/base.schema.js` | `BuiltInValidator` and its rule ports | 1.7.0 skip_specs; 1.11.0 placeholder Purpose; 1.13.0 `*`/`+` rename bullets; 1.13.1 orphan warning; 1.16.0 scenario steps; 1.16.1 unrecognized delta section is an error; 2.1.1 MODIFIED growth, delta front matter | `fixtures/cli/1.3.0/`, `fixtures/cli/1.13.2/`, `fixtures/cli/1.14.3/`, `fixtures/cli/1.16.0/`, `fixtures/cli/1.16.1/`, `fixtures/cli/2.1.1/parity-corpus-2x/` | `ValidatorRulePortsContractTest`, `BuiltInValidatorRulesTest`, `RenamedVerdictContractTest`, `Validate116ContractTest`, `Validate1161ContractTest`, `ClosingRunHeadingContractTest`, `UnrecognizedDeltaSectionContractTest`, `CliConfigToleranceContractTest` | 2.2.0 |
| `dist/utils/task-progress.js` `TASK_LINE_PATTERN`, `getTaskProgressForChange` | task lines | 1.6.0 tracked task files; 1.8.0 indented lines, `X`; 1.13.1 `+`, ordered, `[~]`, `[]`, link guard; 2.0.0 wrapped lines | `fixtures/cli/1.13.2/` | `TaskLinesContractTest` | 2.2.0 |
| `schemas/spec-driven/templates/*.md`, `schema.yaml` | scaffolding templates, `ScaffoldingDetectionService` | proposal 1.7.0, 1.8.0, 1.13.1, 1.14.0; spec and design 1.7.0, 1.13.1; tasks 1.13.1 | `fixtures/cli/1.12.0/` | `ScaffoldingContractTest`, `StatusPassThroughContractTest` | 2.2.0 |
| `dist/core/profiles.js` `CORE_WORKFLOWS`, `ALL_WORKFLOWS`, `getProfileWorkflows`; `dist/core/shared/skill-generation.js` template filter | `WorkflowProfileService.coreWorkflows`, `allWorkflows`, `resolve` | 1.4.0 core gains `sync`; 1.6.0 core and all gain `update`; 1.10.0 a custom profile with `archive` or `bulk-archive` gains `sync`; init installs only ids with a template (= `ALL_WORKFLOWS`); 2.2.0 router (not a profile workflow) | `<v>/workflows.json` on every release 1.3.1–2.2.0 (1.3.0 and 1.4.0's `profiles.js` equal 1.3.1 and 1.4.1's); `<v>/config-list/` on 1.3.1, 1.4.0, 1.4.1, 1.5.0, 1.6.0, 1.9.0, 1.10.0, 1.15.0. 2.x installs (skills only, plus the 2.2 router) are read from source, not captured | `CoreWorkflowsContractTest`, `ProfileWorkflowsContractTest`, `WorkflowParityContractTest` | 2.2.0 |
| `dist/core/profiles.js` `ALL_WORKFLOWS`; `core/templates/workflows/*.js` | workflow-gated actions | ids 1.6.0; templates most releases (archive: the target check moves before syncing at 1.8.0) | `<v>/workflows.json` on 1.3.1–2.2.0 | `WorkflowParityContractTest` | 2.2.0 |
| `dist/utils/command-references.js`, `core/command-generation/invocation.js`, `init.js` start hints | `WorkflowInvocation.of` (release-aware), `handoff`, `OpenSpecAskAgentAction` | 1.3–1.6 one fixed hint for every tool; 1.7.0 per-tool invocation; 1.8.0, 1.12.0, 1.14.0 plain-words tools (each with the tool); 2.0.0 skills only, a skill wins over a leftover command; 2.2.0 router (`openspec` skill) | `<v>/workflow-invocations.json` on every release 1.7.0–2.2.0; `<v>/init-hints/` on 1.3.0, 1.6.0, 1.7.0, 1.14.0, 2.0.0; `<v>/leftover-commands/` on 2.0.0, 2.2.0 | `WorkflowInvocationContractTest`, `WorkflowInvocationInitHintContractTest`, `WorkflowInvocationLeftoverContractTest`, `VerifyHandoffTest` | 2.2.0 |
| `dist/core/migration.js` (plan, `LEGACY_TOOL_ROOTS`), `core/legacy-cleanup.js` (every 1.x release's command paths), `core/update.js` | `UpdateMigration` | 2.0.0; 2.1.0 kept shared skills removed, link guard; 2.1.1; 2.2.0 `SKILL_WORKFLOWS` | `fixtures/cli/<v>/update-migration/` on 2.0.0–2.2.0; older 1.x setups (Kilo Code 1.13.1, Qwen 1.6.0), a user's own shared skill and former-root links on 2.0.0, 2.1.1 and 2.2.0 (2.1.1 stands in for 2.1.0, whose rules it has and which needs the network) | `UpdateMigrationTest`, `UpdateMigrationAtRiskContractTest`, `MigrationNoticeTest` | 2.2.0 |
| `dist/core/root-selection.js` `resolveOpenSpecRoot`, `project-config.js` `readStorePointer` | `RootResolver` | 1.5.0 created; 1.7.0 `defaultStore`; 1.13.1 a store marker inside `specs/` or `changes/` isn't planning | `fixtures/cli/<v>/` store-root on 1.5.0–2.2.0 | `StoreRootContractTest` | 2.2.0 |
| `dist/cli/index.js`, `commands/` | `CliFlags`, `CliCommands` | 1.4.0, 1.5.0, 1.7.0–1.12.0, 1.14.0, 1.15.0, 2.1.0 | `fixtures/cli/<v>/help/` | `CliFlagTableContractTest`, `HelpSweepContractTest` | 2.2.0 |

## Readers of CLI output

Plugin code that parses what the CLI prints. It must match every release's shape; it doesn't re-implement a rule.

| CLI output | Plugin | Captures | Contract test |
|---|---|---|---|
| `init`'s "Setup required for" note | `AiToolRegistry.setupLineFrom` | `fixtures/cli/<v>/setup-notes/` on 1.17.0–2.2.0 | `SetupNoteReaderContractTest` |
| `archive --json` | `ArchiveJson` | `fixtures/cli/1.14.3/` and the floor releases | `ArchiveJsonContractTest` |
| `update --dry-run --json` | `UpdatePlanParser` | `fixtures/cli/<v>/update-dry-run/` | `UpdatePlanContractTest` |
| `update` legacy cleanup | update output parser | `fixtures/cli/1.4.1/` | `UpdateOutputParserContractTest` |
| `instructions <artifact> --json` | artifact instructions | `fixtures/cli/<v>/` | `ArtifactInstructionsVersionStabilityTest` |
| `init` failures | failed-init notice | `fixtures/cli/<v>/` | `FailedInitNoticeContractTest`, `InitNoToolsContractTest` |
| `show <change> --json` | `ChangeDeltaModel`, change preview | `fixtures/cli/1.6.0/` | `ChangeDeltasContractTest`, `ChangeShowOutcomeContractTest` |
| `show <spec> --json` structure | `SpecParsingService` | `fixtures/cli/1.6.0/spec-structure/` | `SpecParserCliStructureContractTest` |
| `.openspec.yaml` | `ChangeMetadataParser` | `fixtures/cli/1.7.0/` | `ChangeMetadataContractTest` |
| `validate --json` | validate line, `CliJson` | `fixtures/cli/<v>/` | `ValidationLineContractTest`, `CliJsonReadContractTest` |
| `status --json` | apply readiness | `fixtures/cli/<v>/` | `ApplyReadinessContractTest` |
| `list`, `status` for Explore | Explore context | `fixtures/cli/<v>/` | `ExploreContextContractTest` |
| coordination JSON | coordination parsers | `fixtures/cli/` | `CoordinationContractTest`, `StoreWorksetContractTest`, `StoreWorksetWriteContractTest` |
| `schema` commands | schema tooling | `fixtures/cli/` | `SchemaToolingContractTest` |
| `skillsScope` in `config.yaml` | `ConfigService` | `fixtures/cli/<v>/` | `SkillsScopeConfigContractTest` |
| general CLI JSON | CLI parsers | `fixtures/cli/` | `CliContractTest` |

## Not CLI ports

Contract tests for other sources: Direct API provider responses (`DirectApiErrorsContractTest`, `DirectApiModelsContractTest`, `DirectApiResponseContractTest`), on-disk lookup on a real project (`SkillPathResolutionContractTest`; the "via shared .agents skills" note in Manage AI Tools is the plugin's own presentation), the CLI argument catalog itself (`CliArgsVersionMatrixTest`, `CliCommandsTest`), and the known-gap guard (`KnownGapsTest`).

## Deliberate differences

Plugin behavior with no upstream counterpart, kept on purpose. Each names its reason and tracker entry.

| Difference | Why | Entry |
|---|---|---|
| With no CLI detected, the tool list is read the newest way (2.1+), without the 2.x inference (`SkillToolList.listed`) | Nothing says which release wrote it; a one-line list naming a tool outside `.agents` can only be 2.x's, and the readers keep their earlier behaviour | tool-list-by-release |
| With no CLI detected, 1.x detection keeps 1.17's rules and tool list, with no release filter | Upstream has no no-CLI mode; this keeps the plugin's behavior unchanged where nothing can be checked | detection-1x-release-rules |
| With no CLI detected, the core workflow set falls back to six workflows (`WorkflowProfileService.coreWorkflows`) | No CLI answers; the plugin needs a working set | parity sweep |
| With a CLI whose version can't be read (available, no version, or one that can't be parsed), a custom profile resolves by the newest rules: the newest `ALL_WORKFLOWS` and the 1.10 `sync` rule; a change between that and no CLI re-resolves | Upstream always knows its own version; the plugin matches its newest-release fallback for the core set | profile-workflow-captures |
| Ask the Agent is shown with no CLI detected | Upstream has no mode without a CLI; the click-time lookup of the router skill decides | ask-the-agent |
| The `sync` workflow has no action of its own | Sync Specs covers it in the plugin's UI | parity sweep |
| Adding a tool with no CLI (`AiToolRegistry.builtInAdd`) | Upstream needs the CLI to add a tool; the plugin offers a built-in add that approximates `writeSharedSkillTarget`, held by `BuiltInAddContractTest` to leave a layout the CLI then reads as intended | parity sweep |
| Add passes `--scope project` when no skills are installed anywhere and no saved scope says `global` (`ManageAiToolsDialog.addArgs`) | Upstream's plain `init` would install for the machine; the plugin keeps a new project's skills in the project, as it did before 2.1, and yields to a saved choice | parity sweep: skills scope |
| Below CLI 2.1 the scope line counts `~/.agents/skills` as machine skills, and a tool set up in the home folder as the project's own (`AiToolDetectionService.skillsScope`) | The older CLI has no machine scope and no home-folder rule; the line says where a 2.1 install left skills | parity sweep: skills scope |
| Codex's home-folder prompts (`~/.codex/prompts/opsx-*.md`, written on 1.3–1.6) aren't read | Those releases also write Codex's project skill, which the handoff uses | paths-by-release |
| The preferred tool is ticked in the install dialog (`InstallToolTicks`) | A plugin preference; upstream preselects from detection only | parity sweep |
| A blocked change's row keeps "Blocked" after the run; the bulk-archive workflow (1.13.1+) shows it as Blocked before the run and records it as Failed after | The dialog has one status column, which serves as the workflow's pre-run table, and the run's summary counts the change as not archived | archive-target-order |
| Bulk Archive blocks an existing target early from 1.8 to 1.13.0, where the bulk-archive template only fails it at move time | Each change's `openspec archive` refuses it before writing from 1.8, so the early block leaves the same files; the wording is the archive's | archive-target-order |
| After an existing-target refusal, the plugin adds a lead ("The main specs were updated, but … is still active.") when the release wrote specs first, and the next step "Rename or remove the existing archive folder, then archive again." (before 1.7, "…then archive again without syncing…", because those releases' merge refuses an applied delta) | Neither is CLI text: no release sets a `fix` for `archive_target_exists`, and the `--json` refusal on 1.5–1.7 doesn't say specs were written; the CLI's own message stays between them | archive-target-order |
| 1.7's invocation rules applied to 1.3–1.6: file-based command names, Amazon Q's `@`, Codex's `$`, Kimi's `/skill:`, and Devin's skill when it has both | 1.3–1.6 print one fixed `/opsx:propose` for every tool and delivery (captured in `init-hints/`), which Cursor never registers and skills-only projects don't have; 1.7 fixed it upstream (`invocation.js`, issue #1307) | invocation-wording-by-release |
| The migration preview's command-file list covers only paths a 1.3+ release wrote; upstream's legacy cleanup also lists pre-rename `openspec-*` commands and `.opencode/command/` (singular) | The plugin supports CLI 1.3.0 up, and no supported release writes those paths | update-migration-by-release |
| A shared-folder `SKILL.md` without `metadata.author: openspec` is named as at risk before a 2.1+ update overwrites it | Upstream overwrites it with no note from 2.1 (2.0.0 kept it through a `keep` line in the tool list); every release's skill generator writes that author, so a skill without it is the user's own | update-migration-by-release |
| The router's reference files are recognized as released (`isReleasedRouterReference`) | Upstream's released fingerprint set holds no `references/*.md`; without it a 2.2 project would read as edited | parity sweep |

## Known gaps

Divergences found and not yet fixed. Each has a tracker entry; `KnownGaps` keys hold the captured ones.

| Gap | Entry |
|---|---|
| Machine skill folders moved by a tool's variable (`CLAUDE_CONFIG_DIR`, `CODEX_HOME`, `HERMES_HOME`, ...) are read at their default spot; on Windows, Reasonix's (`%APPDATA%/reasonix/skills`) too | parity sweep: skills scope |
| The archive merge applies 1.14.3's behavior on every release: the 1.16.1 misplaced-section refusal and Purpose closing run are ungated; nothing before 1.14.3 is captured | parity sweep: archive merge |
| Validator: orphan level and scope by release; ungated rename bullets and `skip_specs`; no port of 1.11.0's placeholder-Purpose rule | parity sweep: validator |
| Task counting uses 1.13.1's grammar on every release and reads only the top-level `tasks.md` | parity sweep: task counting |
| Scaffolding templates follow pre-1.7 wording; the delta template's shape and the template-hint list aren't upstream's | parity sweep: scaffolding |
| Root resolution applies 1.13.1's store-marker rule on every release | parity sweep: root resolution |
| An edited shared skill that a 2.x release wrote isn't named before a 2.1+ update overwrites it silently; only 1.x-written copies and skills of the user's own are | update preview: 2.x-written shared skills |
