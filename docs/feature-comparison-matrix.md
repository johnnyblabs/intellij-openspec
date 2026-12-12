# OpenSpec IDE Extension — Feature Comparison Matrix

A comprehensive comparison of the OpenSpec IntelliJ plugin against known VS Code extensions.

> **Maintenance: Snapshot** — reviewed per release, not per-change. This plugin's own row is kept current; the VS Code extension data (versions, install counts, features) is a point-in-time competitive survey and may lag reality. **Last reviewed: 2026-12-11** (plugin v2.3.0 — the OpenSpec 2.3-support release: supports CLI 1.3.0 through 2.3.x and targets 2.3.0; the tool window lists the project's lifecycle actions, and New Change, Apply, Archive and Bulk Archive say which ones they skip and offer your AI tool's workflow; task counts are your CLI's own; OpenSpec's YAML files are read with the CLI's YAML 1.2 rules; Archive asks the question that fits where your delta specs stand; row changes: AI tool detection (87 tools on 2.1 through 2.3). Previously v2.2.0 — the OpenSpec 2.2-support release: supports CLI 1.3.0 through 2.2.x and targets 2.2.0; Ask the Agent reaches OpenSpec 2.2's `/openspec` router; Continue is on the change menu and workflow panel; Verify reports without archiving and hands the full check to your AI tool; Sync Specs previews your CLI's own archive and retires capabilities; Bulk Archive archives oldest first and asks before archiving unfinished changes; row changes: Continue, Verify, Sync, Bulk archive, AI tool detection (87 tools on 2.1 and 2.2). Previously v2.1.0 — the OpenSpec 2.x-support release: supports CLI 1.3.0 through 2.1.x and targets 2.1.1; skills are found in OpenSpec 2's shared `.agents/skills` folder; the update preview explains the move to OpenSpec 2 and protects edited skills; Propose does what OpenSpec's propose does; projects whose specs live in a store work; row changes: Propose, AI tool detection (87 tools on 2.1). Previously v0.17.0 — the OpenSpec 1.17.x-support release: on 1.15+ a legacy-file cleanup is checked with a dry run instead of a real `openspec update`, the update preview names the files an earlier release left behind, and a retired Direct API model says so and points to the model setting; no row changes. Previously v0.16.1 — the OpenSpec 1.16.1 patch release: Settings shows the plugin, target CLI and detected CLI versions; Archive is enabled once artifacts are complete, and with tasks open it asks first; Apply follows the CLI's apply gate and hands the change to your AI tool when it has the apply skill; unrecognized and closing-`#` headings are read as OpenSpec reads them. Previously v0.16.0 — the OpenSpec 1.16.x-support release: Continue and Apply hand the change to your AI tool when you copy or open its prompt, Continue and Verify ask which change to use, Archive asks whether to sync delta specs first, Validate fails on a broken `config.yaml`, and the install hints follow OpenSpec's new installer; competitive changes: the CLI update, Explore, revise, regenerate-review, regenerate-note, Local History, diff-vs-spec, provider-errors, Change Deltas, auto-refresh, per-change validation and CLI path rows. Previously v0.14.1 — a Direct API fix release: Claude Workspace ID for keys not scoped to a workspace, thinking-first replies, specs over Direct API, refreshed default models; no row changes. Previously v0.14.0 — the OpenSpec 1.14.x-support release; archiving runs through `openspec archive` on CLI 1.5+, the plugin's own merge follows 1.14's archive rules, artifact status follows `openspec status`, and all 50 AI tools OpenSpec supports are known; 1.14's new warnings surface through CLI validation and are deliberately not copied into the built-in validator; competitive changes: the archive, unfilled-template and propose rows). For the version-by-version support matrix (what the plugin covers vs. the OpenSpec client), see [OpenSpec Client Coverage](openspec-support.md) instead.

---

## Extensions Compared

| Extension | IDE | Publisher | Version | Installs | Status |
|---|---|---|---|---|---|
| **OpenSpec IntelliJ Plugin** | IntelliJ IDEA 2024.2+ | johnnyblabs | 2.2.0 | — | Published |
| **OpenSpec** (Codder13) | VS Code | Denis Bolba | 0.0.5 | 1,972 | Community, proposed official |
| **OpenSpec for Copilot** | VS Code | atman-dev | 1.0.0 | 956 | Community |
| **OpenSpec VSCode** | VS Code | AngDrew | 1.3.0 | 592 | Community |
| **OpenSpec for VSCode** | VS Code | AvantMedia | 0.2.0 | 68 | Community |

The IntelliJ plugin supports OpenSpec CLI 1.3.0 through 2.3.x, targeting 2.3.0, and works without the CLI.

---

## Core Workflow

| Feature | IntelliJ | Codder13 | atman-dev | AngDrew | AvantMedia |
|---|---|---|---|---|---|
| Initialize project (`openspec init`) | Yes (menu + toolbar) | No | No | No | No |
| Propose change (create + scaffold) | Yes (describe it; Direct API creates and generates it, or hands it to the AI tool's propose workflow) | No | Yes | No | No |
| Apply change | Yes (panel action) | No | No | No | No |
| Archive change | Yes (panel action; via `openspec archive` on CLI 1.5+) | No | Yes | No | No |
| List specs/changes | Yes (tree + menu) | No | Partial | Yes | Yes |
| Full lifecycle (init -> archive) | Yes | No | Partial | No | No |
| Fast-Forward (create + generate all) | Yes (one-click) | No | No | No | No |
| Continue (generate next artifact) | Yes (menu, change right-click, workflow panel) | No | No | No | No |
| Verify (check completeness) | Yes (report-only dialog; hands the full check to your AI tool's verify workflow) | No | No | No | No |
| Sync delta specs to main specs | Yes (preview runs your CLI's archive on a copy; retires capabilities, adds the retirement marker) | No | No | No | No |
| Bulk archive (multi-change) | Yes (conflict detection, oldest-first order, asks before archiving incomplete changes) | No | No | No | No |
| CLI update (refresh generated skills and commands) | Yes (Update OpenSpec…, previews every planned change on CLI 1.15+) | No | No | No | No |
| Explore (first step, before a change) | Yes (uses your AI tool's own explore command; panel + copy; per-change Explore) | No | No | No | No |
| Ask the Agent (CLI 2.2 router) | Yes (a plain-words request to OpenSpec's `/openspec` router, which answers or runs the right skill) | No | No | No | No |
| Revise a change's plan (agent's own update workflow) | Yes (Revise Change…; optional note or coherence review) | No | No | No | No |
| Coordination surface (1.4 workspaces/initiatives; 1.5 stores/worksets) | Yes (Coordination tab: read + write, CLI-version-gated) | No | No | No | No |

---

## Artifact Generation & DAG

| Feature | IntelliJ | Codder13 | atman-dev | AngDrew | AvantMedia |
|---|---|---|---|---|---|
| Visual artifact pipeline (DAG) | Yes (chip row with arrows) | No | No | No | No |
| Artifact status indicators | Yes (done/ready/blocked icons) | No | No | Partial | Yes (progress) |
| One-click Generate button | Yes (smart default method) | No | No | No | No |
| Generate All (walk full DAG) | Yes (Direct API) | No | No | Yes (fast-forward) | No |
| Delivery: Copy to Clipboard | Yes | Yes (via Copilot) | Yes | No | No |
| Delivery: Open in Editor Tab | Yes | No | No | No | No |
| Delivery: Direct API call | Yes (Claude/OpenAI/Gemini) | No | No | No | No |
| Split button (method dropdown) | Yes | No | No | No | No |
| Post-generation guidance card | Yes (tool-aware) | No | No | No | No |
| Next artifact indicator | Yes | No | No | No | No |
| Unfilled-template flag on done artifacts | Yes ("template" chip, points to Regenerate) | No | No | No | No |
| Review before overwrite (Direct API regenerate) | Yes (per-file diff, Accept/Reject, one undoable step) | No | No | No | No |
| Regenerate with a note | Yes (one-off "What should change?") | No | No | No | No |
| Local History checkpoint per API write | Yes (labelled; Show Local History from the chip) | No | No | No | No |
| Diff vs current spec from the pipeline | Yes | No | No | No | No |

---

## AI Integration

| Feature | IntelliJ | Codder13 | atman-dev | AngDrew | AvantMedia |
|---|---|---|---|---|---|
| Direct API: Claude (Anthropic) | Yes | No | No | No | No |
| Direct API: OpenAI | Yes | No | No | No | No |
| Direct API: Gemini | Yes | No | No | No | No |
| Secure credential storage (OS keychain) | Yes (PasswordSafe) | No | No | No | No |
| API connection test | Yes | No | No | No | No |
| Actionable provider errors | Yes (billing/limit vs retry, request ID) | No | No | No | No |
| AI tool auto-detection | Yes (every tool your OpenSpec CLI supports, 87 on 2.1 through 2.3, detected as the CLI detects them) | No | No | No | No |
| Tool type classification (CLI/IDE panel) | Yes | No | No | No | No |
| Tool-aware guidance text | Yes | No | No | No | No |
| Preferred tool selection | Yes (persisted) | No | No | No | No |
| Save-path hint for CLI tools | Yes | No | No | No | No |
| CodeLens for task-to-AI-chat | No | Yes (core feature) | No | No | No |
| Context injection into AI chat | No | Yes (Copilot Chat) | No | No | No |
| Chat Participant API (@-mention in Copilot Chat) | No | Yes | Yes | No | No |

---

## Tool Window & Tree

| Feature | IntelliJ | Codder13 | atman-dev | AngDrew | AvantMedia |
|---|---|---|---|---|---|
| Dedicated tool window panel | Yes (right sidebar) | No | No | Yes (explorer) | Yes (panel) |
| Specs tree browser | Yes (Project View) | No | Partial | Yes | No |
| Changes tree browser | Yes | No | No | Yes | Yes |
| Archive tree browser | Yes (Project View) | No | No | No | No |
| Artifact nodes in tree | Yes (with status icons) | No | No | Partial | Yes |
| Artifact-status badge overlays on tree icons | Yes (done/ready/blocked + X/Y task progress; check mark + "all tasks done" when a change is finished) | No | No | No | No |
| Change Deltas pane beside the tree (master/detail) | Yes (with the CLI's Validate verdict and an archive-operation legend) | No | No | No | No |
| Consolidated change-deltas view (CLI-sourced) | Yes (grouped by capability/operation, badged) | No | No | No | No |
| Content search (requirement + scenario text) | Yes (Search Everywhere) | No | No | No | No |
| Tree auto-refresh on file changes | Yes (file watcher; keeps selection, expansion and preview) | No | No | No | Yes |
| Context menu actions on tree nodes | Yes (full action set) | No | No | Partial | No |
| Workflow Action Panel (below tree) | Yes | No | No | No | No |
| Change selector (multi-change) | Yes (combo box) | No | No | No | No |
| Status bar (CLI + AI tools) | Yes | No | No | No | No |
| Console output panel | Yes | No | No | No | No |

---

## Editor Integration

| Feature | IntelliJ | Codder13 | atman-dev | AngDrew | AvantMedia |
|---|---|---|---|---|---|
| Inline validation inspections | Yes (3 inspectors) | No | No | No | No |
| Editor annotations | Yes (2 annotators) | No | No | No | No |
| Line markers on specs | Yes | No | No | No | No |
| Click-to-navigate from tree to file | Yes | No | No | Yes | Yes |
| Spec file syntax awareness | Yes | No | No | No | No |

---

## Validation

| Feature | IntelliJ | Codder13 | atman-dev | AngDrew | AvantMedia |
|---|---|---|---|---|---|
| Built-in spec validation | Yes | No | No | No | No |
| CLI-enhanced validation | Yes (merged results) | No | No | No | No |
| Config.yaml validation | Yes | No | No | No | No |
| Delta spec validation | Yes | No | No | No | No |
| Per-change validation | Yes (also as a verdict line in the Change Deltas pane) | No | No | No | No |
| Auto-validation at phase transitions | Yes | No | No | No | No |
| Strict validation | Yes (per-run "Validate (Strict)" action → `--strict`) | No | No | No | No |
| Real-time inline validation | Yes (inspections) | No | No | No | No |
| Validation results in console | Yes (grouped by file, file:line links, per-severity color) | No | No | No | No |
| Validate from Project View context menu (scoped) | Yes (change/spec/whole-project) | No | No | No | No |

---

## Settings & Configuration

| Feature | IntelliJ | Codder13 | atman-dev | AngDrew | AvantMedia |
|---|---|---|---|---|---|
| Dedicated settings panel | Yes (Settings > Tools) | Minimal | No | No | No |
| CLI path configuration | Yes (manual + auto-detect, including your shell's PATH and the standalone installer's locations) | No | No | No | No |
| Profile selection | Yes | No | No | No | No |
| Auto-refresh toggle | Yes | No | No | No | No |
| AI provider/model selection | Yes (live model discovery from your account; also switchable from the tool window) | No | No | No | No |
| Preferred delivery method | Yes (persisted) | No | No | No | No |
| Config profile display | Yes | No | No | No | No |
| Custom schema management (fork/new) | Yes (CLI v1.3.0+) | No | No | No | No |

---

## Scaffolding & Project Setup

| Feature | IntelliJ | Codder13 | atman-dev | AngDrew | AvantMedia |
|---|---|---|---|---|---|
| Init creates full directory structure | Yes | No | No | No | No |
| Propose creates the change (as `openspec new change` does) | Yes (`.openspec.yaml`, then the artifacts needed before apply; New Change creates it with no artifact) | No | Yes | No | No |
| Template-based file generation | Yes | No | No | No | No |
| Scaffolding content detection | Yes (flags unfilled templates; status follows `openspec status`) | No | No | No | No |
| Version-aware scaffolding | Yes (adapts to schema version) | No | No | No | No |

---

## Unique Features Per Extension

### IntelliJ Plugin (This Plugin)
- Full IDE-native experience (inspections, annotations, line markers, tool window)
- Changes-focused tree with a Change Deltas pane: any change or artifact shows the change's consolidated deltas, with a link to open the artifact; specs, archived changes, and config browse in the Project View, and spec content search runs through Search Everywhere (opening the spec in the editor at the matching requirement)
- Consolidated change-deltas view — everything a change modifies at the spec level, grouped by capability/operation and badged, assembled from the CLI, cross-linked to the per-capability delta diff
- Artifact-status badge overlays on tree node icons (done / ready / blocked / not-created) with X/Y task-progress on change nodes, and a check mark plus "all tasks done" when a change's artifacts are complete and every task is done
- Grouped, navigable validation console (by file, clickable file:line links, per-severity color) plus a Project-View context-menu Validate scoped to the clicked change or spec
- Multi-provider Direct API generation with secure credential storage (Claude, OpenAI, Gemini), live discovery of your account's models, and an operation-time model selector in the tool window
- Visual artifact pipeline with DAG-driven workflow
- Artifact status exactly as `openspec status` reports it, with unfilled templates flagged for regeneration
- AI tool detection with type-aware guidance (CLI vs IDE panel)
- Built-in + CLI-enhanced validation with inline results
- Works fully offline without CLI (built-in fallback mode)
- Fast-Forward: one-click change creation + full artifact generation
- Spec sync: merge delta specs into main specs with preview dialog
- Bulk archive with conflict detection, oldest-first order, and a question before archiving incomplete changes
- Explore as the first step: hands your AI tool its own OpenSpec explore command, or assembles full project context (nested capabilities, every artifact) for the Explore tab
- Ask the Agent (OpenSpec CLI 2.2): a plain-words request to OpenSpec's `/openspec` router, which answers or runs the right skill (or several in order)
- Revise Change: send your agent back to a change's plan through OpenSpec's own update workflow
- Direct API regenerations reviewed before they're written, and every API write labelled in Local History
- Custom schema management: fork, create, and switch workflow schemas
- Config profile display and workflow management
- Verify: a report that never archives, plus a handoff to your AI tool's verify workflow for correctness and coherence
- Coordination tab tracking the OpenSpec client's evolving multi-repo model — 1.4 workspaces/context-stores/initiatives and the 1.5 store/workset model — with a read-only listing plus create/manage actions, version-gated to the detected CLI

### Codder13 (VS Code)
- CodeLens integration on `tasks.md` — click a task to open Copilot Chat with full project context injected
- Tight coupling with GitHub Copilot Chat (sends prompt + context automatically)
- Proposed for official OpenSpec adoption (GitHub issue #309)

### atman-dev (VS Code)
- Copilot Chat Participant — registers as @-mentionable in Copilot Chat, can write directly into the chat window
- GitHub Copilot prompt management (`.github/prompts/` generation)
- GitHub issue creation from changes
- Design generation workflow

### AngDrew (VS Code)
- Ralph Loop batch processing (automated artifact generation cycles)
- Live monitoring via localhost:4099
- Tied to OpenCode agentic CLI

### AvantMedia (VS Code)
- Real-time progress badge notifications
- Minimal, focused change/task monitoring panel

---

## Competitive Summary

```
                    Feature Depth
                         |
                    HIGH  |  * IntelliJ Plugin
                         |
                         |
                         |          * AngDrew
                         |
                  MEDIUM  |     * atman-dev
                         |
                         |  * Codder13        * AvantMedia
                    LOW  |
                         |
                         +————————————————————————————————
                         Narrow                    Broad
                              Feature Breadth

IntelliJ Plugin: Deepest AND broadest feature set
Codder13:        Narrow but clever (CodeLens + Copilot Chat)
atman-dev:       Moderate breadth (workflow + prompts + GitHub)
AngDrew:         Moderate (batch processing + monitoring)
AvantMedia:      Narrow and simple (monitoring only)
```

---

## Gap Analysis: What Others Have That We Don't (Yet)

| Feature | Who Has It | Priority | Planned |
|---|---|---|---|
| CodeLens on tasks (click to start AI chat) | Codder13 | High | No — no equivalent on task lines |
| Chat Participant API (write into Copilot Chat) | Codder13, atman-dev | Medium | No IntelliJ equivalent API |
| Auto-inject project context into AI chat | Codder13 | Medium | Investigate |
| GitHub issue creation from changes | atman-dev | Low | — |
| Batch processing loops (Ralph Loop) | AngDrew | Medium | Have "Generate All" |
| Live monitoring server | AngDrew | Low | — |
| Badge notifications | AvantMedia | Low | Have inline status |

**Key gaps**: Codder13's CodeLens + Copilot Chat injection and the Chat Participant API (used by both Codder13 and atman-dev) are the most compelling features missing from our plugin. The Chat Participant API is a VS Code-specific capability — extensions register as @-mentionable participants that can write directly into the Copilot Chat window. IntelliJ has no equivalent public API for Copilot's chat panel. The IntelliJ equivalent for CodeLens would be gutter icons on task lines that trigger AI chat with context, aligning with the "Spec Intelligence" direction in v0.2.0. For chat integration, our Direct API approach serves as the alternative strategy.

---

## Platform Advantages: IntelliJ vs VS Code

| Capability | IntelliJ Advantage | VS Code Equivalent |
|---|---|---|
| Inspections framework | Deep, configurable, per-scope analysis | Basic diagnostics |
| Quick-fixes (LocalQuickFix) | Context-aware, undo-able, batched | Code Actions (simpler) |
| Line markers / gutter icons | Rich, clickable, layered | Limited (decorations) |
| Editor annotations | Inline, severity-based | Decorations (text only) |
| Tool window framework | Dockable, resizable, tabbed, persistent | Webview panels |
| Settings framework | Searchable, grouped, validated | Settings JSON |
| PSI / code analysis | Full AST, cross-reference, refactoring | Language Server (external) |
| Credential storage | OS keychain via PasswordSafe | Secrets API (simpler) |
| File watchers | VFS-level, reliable, batched | fs.watch (less reliable) |
| Progress indicators | Modal/background, cancellable, nested | Limited |
| Chat Participant API | No equivalent — no public API for Copilot Chat | Extensions can register as @-mentionable chat participants |

IntelliJ's platform gives us capabilities that VS Code extensions fundamentally cannot match in depth. However, VS Code's Chat Participant API is a notable counter-advantage — it lets extensions write directly into Copilot Chat, which IntelliJ cannot replicate. The strategy should be to lean into IntelliJ's platform advantages (inspections, gutter icons, tool windows) and our Direct API approach as the alternative to chat participant integration.
