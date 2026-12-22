## 1. Read the skill the handoff would use

- [x] 1.1 The workflow lookup records the file its handoff runs and whether it's a command file; `LifecycleGate` reads it with the notice's other reads, off the UI thread; `Prepared` records whether it predates lifecycle actions
- [x] 1.2 `offersHandoff` is false for a skill that predates them; an unreadable or missing file keeps the offer

## 2. The notice

- [x] 2.1 `LifecycleNotice` says the workflow predates lifecycle actions and that Update OpenSpec… rewrites the agent's skills, including edited ones (captured: 2.4.1's `update` replaces an edited project skill)
- [x] 2.2 Tests: every gated skill of every captured 2.x release (`skill-2x/init-texts.json`), the notice's text and options, an unreadable file

## 3. Docs and gates

- [x] 3.1 CHANGELOG, `docs/feature-reference.md`, `docs/cli-parity.md`
- [x] 3.2 Gates, mutations, full build, `openspec validate --all --strict`

## Notes

- The text test is a heuristic, since OpenSpec records no release in its skills: a 2.3+ skill edited to drop every mention of `lifecycle` loses the offer, and a hand-written skill that mentions it keeps it.
- The lookup keeps its tool order: when the first tool with the workflow has an older skill, the notice says so even if a later tool has a current one, as the handoff would go to the first.
