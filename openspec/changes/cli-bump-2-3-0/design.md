# Design

## Context

Plugin v2.2.0 targets CLI 2.2.0. CLI 2.3.0 was compared with 2.2.0 by running both packages from the capture cache under isolated home and XDG directories, by running every capture script that captured 2.2.0, and by diffing their dists.

- **Identical apart from version stamps and `durationMs`:**
  - validation verdicts, default and strict, on all four parity corpora;
  - the workflow set and the workflow invocations;
  - the tool registry, and every detection verdict (`configured.json`, `detected.json`) in `detect/`;
  - store-root resolution;
  - upstream's released-file set (`RELEASED_GENERATED_FINGERPRINTS`, 2867 fingerprints, same digest);
  - `engines.node >=22.20.0`.
- **New: lifecycle actions.**
  - `dist/core/lifecycle.js` reads a `lifecycle:` block from `openspec/config.yaml` with a strict reader of its own. `dist/core/project-config.js` removes the block before its lenient parse, so a broken block never breaks the rest of the config.
  - `openspec lifecycle actions [--at <hook>] [--json]` lists the configured actions by hook, and runs nothing.
  - `openspec instructions create --json` is the project check before a change is created. `instructions apply` and `instructions archive` gain optional `lifecycle` and `lifecycleError` fields.
  - `validate --all` adds a `{"id": "lifecycle", "type": "config"}` item, and a `config` entry in `summary.byType`, whenever a block exists. A broken block fails the run (exit 1) even when every spec and change is valid. `--specs`, `--changes` and single items never check it.
- **Changed: skill texts.** Most workflow templates gain lifecycle checkpoints (`dist/core/templates/workflows/create-checkpoint.js` is a shared fragment, not a workflow). `dist/core/profiles.js` is unchanged.
- **Changed: the router.** It drops `references/without-skills.md` and rewords `answers.md`. Updating a 2.2.0 project plans a `delete` for the dropped file, and deletes it even when the user edited it (`update-migration/router-dropped-reference-edited-from-2.2.0`, update exit 0).
- **Help.** `openspec --help` lists `lifecycle`; `instructions --help` says "artifacts, create, apply, or archive"; `archive --help` adds that the CLI's deterministic spec merge is in maintenance mode.

For validation this is neither Branch A nor Branch B: no validator rule moves.

## Goals / Non-Goals

**Goals:**
- Target 2.3.0 with every release from 1.3.0 still supported and proven by the captured matrix.
- Keep the update preview honest about the router file 2.3.0 deletes.
- Capture 2.3.0's lifecycle outputs so the changes that handle them build on real shapes.

**Non-Goals:**
- Handling the `config/lifecycle` validate item, the `lifecycle`/`lifecycleError` instruction fields, the direct-action gap, surfacing lifecycle actions, and the archive wording. Each is its own tracked change.
- Porting the lifecycle reader into the built-in validator. Whether it should is decided with the validate item; the precedent (1.14's warnings) keeps CLI-only checks out of it.
- The two detection differences found while capturing (Antigravity beside an `agents` owner, and the built-in add dropping AiderDesk). Upstream's verdicts are the same on 2.2.0, so they predate this bump and are tracked separately.

## Decisions

### D1. Captures in the repository, from the cache

Every capture script that captured 2.2.0 runs for 2.3.0 from `$OSP_CAPTURE_CACHE/2.3.0`, never a pinned `npx`. Scripts with a fixed release list gain 2.3.0. The set matches 2.2.0's: `errors/` keeps the `init-*` cases only, and detection cases pinned to boundary releases stay on those releases. `released-2x-skill-fingerprints.txt` is rebuilt from every 2.x release, 2.0.0 through 2.3.0, since the script writes the set from the releases it is given.

`scripts/capture-lifecycle.py` is new. It captures 17 `lifecycle:` blocks, four valid and 13 each with one family of problem upstream reports, against `validate --all`, `validate --changes`, `lifecycle actions` and `instructions create|apply|archive`. Nothing in this change reads them; they are the evidence for the lifecycle changes.

A difference from 2.2.0 beyond the items above is a signal to investigate, never a fixture to edit.

### D2. The router's dropped reference needs a contract test, not new code

`UpdateMigration` already judges a router file the plan deletes: `ROUTER_FILE` matches it, and it is at risk unless `ReleasedSkillFingerprints.isReleasedRouterReference` recognizes its content. 2.2.0's `without-skills.md` fingerprint is already in `router-reference-fingerprints.txt`, which now also carries 2.3.0's reworded `answers.md`.

**Contract:** `router-from-2.2.0` (the file as 2.2.0 wrote it) must show no warning, and `router-dropped-reference-edited-from-2.2.0` must name the file. If either fails, the fix goes in `UpdateMigration`, not in the capture.

### D3. No catalog entries for commands the plugin doesn't run

`CliFlags` records the commands and flags the plugin passes, and `CliFlagLiteralHygieneTest` keeps flags out of the rest of the code. `lifecycle actions` and `instructions create` enter it in the change that first runs them. `CliFlagTableContractTest` compares the existing entries with 2.3.0's `--help`, which changes no flag the plugin passes.

### D4. Target version and guards

- `openspecTargetVersion=2.3.0`, guarded by `TargetVersionSingleSourceTest`.
- 2.3.0 joins `ValidatorVerdictVersionStabilityTest.FLOOR` and `CliVersionAtLeastTest`, with an anti-lexical pair (`2.3.0 > 2.2.10` style).
- Contract tests that replay captured releases with a per-release count or set gain 2.3.0's: the tool registry and detection replays, workflow invocations, explore paths, skill-folder shapes, update plans and the bulk-archive template's release set. Each count comes from the capture, and each test must still fail when a 2.3.0 case goes missing.
- **Effect without a CLI:** the built-in validator follows 2.3.0, whose rules equal 2.2.0's, so users without a CLI see no change.
- **CHANGELOG:** says so in plain words, and says that 2.3.0's lifecycle actions are not yet handled by the plugin.

### D5. This repository's own update

The installed CLI must equal the target (CLAUDE.md), so install 2.3.0 globally and run `openspec update`. It rewrites the managed skills under `.agents/skills/` with 2.3.0's texts and deletes the router's `references/without-skills.md`. The update lands in its own commit. The custom skills in `.claude/skills/` are untouched. This repository adds no `lifecycle:` block: `openspec/config.yaml` is published, and its tracker steps stay in the local skills.

### D6. The 2.x layout journey

The 2.x layout uiSmoke journey moves from CLI 2.2.0 to 2.3.0 from the capture cache. It fails rather than skips when the cache lacks 2.3.0, as now.

## Risks / Trade-offs

- **Projects with a broken `lifecycle:` block see Validate fail on CLI 2.3**, from the new `config/lifecycle` item, whatever the plugin version. Until its own change lands, the plugin lists it as an error at `config/lifecycle`. Mitigation: that change is scheduled in the same release.
- **The skill texts in this repository change.** Mitigation: the update lands in its own commit; the files are generated, not edited.
- **Screenshots may go stale.** Mitigation: retake any the screenshot tour shows changed.

## Migration Plan

None for users.

## Open Questions

None.
