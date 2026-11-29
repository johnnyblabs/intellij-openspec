# Proposal

## Why

When the plugin hands a workflow to the user's AI tool (Explore, Revise, Continue, Propose, Fast-Forward, Verify, Apply in the workflow panel, Ask the Agent), it gives the tool what upstream's `init` tells the user to type: `/opsx:explore`, `/opsx-explore`, `@opsx-explore`, `/openspec-explore`, `$openspec-explore`, `/skill:openspec-explore`, or the skill named in plain words. `WorkflowInvocation.of` applies one rule set to every release, and nothing before 1.15.0 is captured. The full CLI parity sweep found it, and the linked tracker issue records it.

Reading every cached release (`utils/command-references.js`, `core/command-generation/invocation.js`, `core/init.js`) shows where upstream's rules actually change:

| Releases | Upstream's start hint |
|---|---|
| 1.3–1.6 | one fixed line for every tool and delivery: `Start your first change: /opsx:propose "your idea"`. The only `/opsx:`→`/opsx-` rewrite is inside the SKILL.md text for opencode and pi (and oh-my-pi from 1.6). |
| 1.7.0 | per-tool invocation: the command file decides `/opsx:` or `/opsx-`, Amazon Q gets `@`, Codex `$`, Kimi `/skill:`, and Devin's skill wins when it has both. 1.7 calls the fixed hint a bug, because Cursor never registers `/opsx:` (its issue #1307). |
| 1.8 / 1.12 / 1.14 | rovodev, codeassistant and gsd name skills in plain words, each from the release that adds the tool |
| 2.0.0 | skills only. `init` and `update` remove generated command files, keep edited ones with a notice, and the hint always names the skill. |

So:
- **Before 1.7** there is no per-tool rule to follow. Upstream's fixed hint is wrong for most tools, and 1.7 fixed it. The plugin keeps its file-based form there.
- **The plain-words list** needs no release key: a tool isn't in a release before it joins the list.
- **Under 2.x** the plugin still prefers a command file when one exists. On a project with leftover 1.x command files, it hands off `/opsx:` where upstream names the skill.
- **The plain-words handoff** reads `Use the <skill> skill: <text>`. Upstream's hint is `ask <Tool> to use the <skill> skill with "your idea"`, addressed to the user.

## What Changes

- **Captures:**
  - `workflow-invocations.json` on every cached release from 1.7.0 to 1.14.3, with the existing script;
  - real `init` start hints on 1.3.0 and 1.6.0 for a set of tools, which prove the fixed line;
  - start hints at 1.7.0 and 2.0.0, which cross-check the matrix;
  - a leftover-commands case on 2.0.0 and 2.2.0: a project set up by 1.17.0 with commands, then 2.x `init` and `update`, including an edited command file.
- **On 2.x, the skill is preferred over a command file;** the command is used only when the tool has no skill, which happens in a 1.x commands-only project not yet updated. Before 2.0, a command file decides, as now. Every caller passes the detected release: Explore, Revise, Continue, Propose and Fast-Forward, Verify, Ask the Agent, and Apply in the workflow panel. With no CLI, the target release's rules apply.
- **The plain-words handoff follows upstream's wording,** minus the part addressed to the user: `Use the <skill> skill with "<text>"`, or `Use the <skill> skill.` with no text.
- **Before 1.7, the file-based form is recorded as a deliberate difference.**
- **The copied-text notice escapes the handoff** (notifications render HTML) and quotes it, so the text reads as what was copied.
- **The unused `ToolGuidance.promptPrefix`** (`/opsx:`, `/opsx-`), which nothing reads, is removed.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `explore-context`: the short handoff prefers the skill on 2.x, scopes the command forms to 1.x, and follows upstream's plain-words wording.
- `ai-integration`: tool guidance no longer carries a slash-command prefix; the handoff's invocation comes from upstream's rules.

## Impact

- **Code:** `WorkflowInvocation` (`of`, `find`, `handoff`); its callers (`ExplorePromptService`, `ReviseChangeAction`, `OpenSpecContinueAction`, `OpenSpecProposeAction`, `OpenSpecFfAction`, `VerifyHandoff`, `OpenSpecAskAgentAction`, `WorkflowActionPanel`); `WorkflowHandoffDelivery` and `ExploreContextAction`'s notices; `AiToolRegistry`/`AiToolDetectionService` (the unused prefix).
- **Scripts and fixtures:** `scripts/capture-workflow-invocations.py` (`CAPTURE_VERSION`), a new init-hint and leftover capture script, and the new fixtures.
- **Tests:**
  - `WorkflowInvocationContractTest`, over every captured release with an exact guard;
  - new init-hint and leftover contract tests;
  - handoff wording tests;
  - the callers' tests.
- **Docs:** `docs/cli-parity.md`, the fixture README, the feature reference, the CHANGELOG. The handoff text is UI-visible, so it joins the batch uiSmoke list.
- **Compatibility:** no platform API change. Handoff text changes on 2.x projects with leftover commands, and for tools named in plain words.
