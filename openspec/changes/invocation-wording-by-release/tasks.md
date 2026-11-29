# Tasks

## 1. Captures

- [x] 1.1 `scripts/capture-workflow-invocations.py`: `CAPTURE_VERSION` through the shared cache, never npx. Capture every cached release from 1.7.0 to 1.14.3.
- [x] 1.2 `scripts/capture-init-hints.py`:
  - real isolated `init --tools <t>` per delivery, recording the start-hint line and the generated files;
  - 1.3.0 and 1.6.0 (claude, cursor, opencode, amazon-q, windsurf, codex, kimi where present), 1.7.0 and 2.0.0 (the same), and 1.14.0 (rovodev, codeassistant, gsd).
- [x] 1.3 The leftover case: 1.17.0 `init` (delivery both: claude, cursor, amazon-q) with one edited command, then 2.0.0 and 2.2.0 `init --tools` and `update`; record stdout, the file listing and the skill bodies' references.
- [x] 1.4 Read every capture against the proposal's table. A difference outside it reopens the design.

## 2. Code

- [x] 2.1 `WorkflowInvocation.of` takes the release: from 2.0, the skill wins over a command file when the skill exists, with the `dist/` evidence; the command stays the fallback. `handoff`'s plain-words wording.
- [x] 2.2 Every caller passes the release: `ExplorePromptService`'s direct `of`, Revise, Continue, Propose/Ff, Verify, Ask the Agent, and the workflow panel's Apply (`applyHandoff` with the release).
- [x] 2.3 The copied-text notice in `WorkflowHandoffDelivery` and `ExploreContextAction`: quoted, HTML-escaped, first line only.
- [x] 2.4 Remove the unused `ToolGuidance.promptPrefix` and the tests that only pin it.

- [x] 2.5 After review: `rulesRelease` (no CLI reads the line from disk; blank counts as unknown); `find` and Explore skip a tool the release lacks; Explore reads the release once; the panel notice isn't escaped twice.

## 3. Tests

- [x] 3.1 `WorkflowInvocationContractTest`: every captured release's rows against `of(…, release)`, with an exact guard over the releases that have a capture (no `atLeast(target)`), and the explore path through the release-aware command path.
- [x] 3.2 `WorkflowInvocationInitHintContractTest`:
  - 1.3.0 and 1.6.0 print the fixed `/opsx:propose` line for every tool, which pins the deliberate difference;
  - from 1.7.0, the matrix's propose invocation equals each tool's printed hint.

  `WorkflowInvocationLeftoverContractTest`: what 2.x refers to, the skill, while a leftover command exists.
- [x] 3.3 Behavioural tests:
  - the plain-words handoff with text, without, and with a quote;
  - a caller per handoff path given a release (2.2 with a leftover command against 1.17);
  - no CLI uses the target release;
  - the notice escapes `<` and `&` and shows only the first line.
- [x] 3.4 Mutations through `scripts/mutation-check.py`:
  - the 2.0 gate moved to 1.17.0 and 2.0.1;
  - the skill preferred even with no skill;
  - the release ignored;
  - the no-CLI fallback below 2.0;
  - the old wording;
  - the escape dropped.

## 4. Docs and verification

- [x] 4.1 `docs/cli-parity.md`: the invocation row; the deliberate difference "1.7's rules applied to 1.3–1.6" (file-based names, Amazon Q `@`, Codex `$`, Kimi `/skill:`, Devin's skill when it has both); the gap removed. The fixture README, the feature reference's handoff examples (including a plain-words one), and the CHANGELOG.
- [x] 4.2 `./gradlew build` and `openspec validate --all --strict`.

The uiSmoke checks for the handoff text and the "Copied …" notice are deferred, by the maintainer's choice, to the batch run after the last v2.2.0 parity fix and before the release cut. They're tracked on the linked issue.
