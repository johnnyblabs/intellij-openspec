# CLI contract fixtures — provenance manifest

Every file here is **real output captured from the OpenSpec CLI** (never hand-authored), per
the project's contract-test discipline: captures run under an isolated environment
(`HOME`/`XDG_DATA_HOME`/`XDG_CONFIG_HOME`/`XDG_STATE_HOME` pointed at fresh temp dirs,
telemetry off) and machine-specific absolute paths are sanitized to the `/fixture/...`
convention before commit.

## Layout rules

- **Version-named directories** (`1.5.0/`, `1.6.0/`, …) hold captures whose CLI generation is
  known exactly. All **new** captures go into the directory matching the capturing CLI version.
- **The versionless root is frozen.** Its files are legacy-generation captures with mixed
  provenance (recorded below). They are retained verbatim as parse coverage for the CLI
  generations the plugin still supports, and are never moved, re-pointed, or re-captured in
  place. A root file may be deleted only when the plugin drops support for its generation
  (a spec-level change).
- **Pinned fixtures** are captures of commands that no longer exist in the current CLI. They
  can never be refreshed and remain the only coverage for the generation that provided the
  command. Their consuming tests carry the same note.

## Root (frozen legacy captures)

| File | Capturing CLI | Recapturable | Notes |
|---|---|---|---|
| `status.json` | ≈1.3 era (committed 2026-03-07) | yes — 1.6.0 twin exists | Verify completeness-gate contract |
| `status-with-context.json` | 1.5.0 (committed 2026-07-04) | yes — 1.6.0 twin exists | `actionContext` + `missingDeps` shape |
| `instructions-{proposal,specs,tasks}.json` | ≈1.3 era (committed 2026-03-07) | yes — 1.6.0 twins exist | staged artifact-DAG states |
| `validate.json` | ≈1.3 era (committed 2026-03-07) | yes — 1.6.0 twin exists | mixed valid/invalid items |
| `schema-validate-{clean,broken,missing-template}.json` | 1.4.1 | yes — 1.6.0 twins exist | per `SchemaToolingContractTest` javadoc |
| `schema-which-{builtin,project,shadowing}.json` | 1.4.1 | yes — 1.6.0 twins exist | |
| `templates-builtin.json` | 1.4.1 | yes — 1.6.0 twin exists | |
| `update-{clean,legacy-pending,legacy-pending-regenerated}.txt` | 1.4.1 (noted byte-identical on 1.5.0) | yes — 1.6.0 twins exist | legacy project initialized by CLI 1.3.1 |
| `coordination-{workspace-list,initiative-list,context-store-list,context-store-doctor}.json` | 1.4.x | **NO — PINNED** | `workspace`/`context-store`/`initiative` commands were removed upstream at 1.5.0; these are the only parse coverage for the still-supported 1.4.x line |

## `1.3.0/` — floor-version parity guard

Captured from CLI **1.3.0** (the plugin's supported floor) by the `builtin-validator-cli-parity`
change. `validate.json` is a real `validate --all --json` over a two-spec corpus — one valid spec
whose only issue is a WARNING (`good`, `valid:true`) and one requirement-missing-`SHALL` spec
(`bad`, `valid:false`, one ERROR + one WARNING). It exists to lock in the cross-version stability of
the `validate --json` shape the CLI-authoritative merge depends on: the item's `valid` field,
`issues[].level/message`, `type`, and `id` are byte-identical across 1.3.0 → 1.6.0 (only a top-level
`root` key was added in 1.5, which the parser ignores). Consumed by
`CliContractTest.FloorVersionValidateContractV13`, which asserts the parser derives the per-item
verdict from `valid` on this older, `root`-less shape. Re-capture from a real 1.3.x CLI if the floor
shape ever changes.

## `1.5.0/` — store/workset generation set

Captured from CLI 1.5.0 (store/workset surface work; `stores-registry.yaml`/`worksets.yaml`
are on-disk state files, the rest is command output). Retained as 1.5-generation coverage:
1.5 register refuses a fresh/config-only root (`store_register_root_unhealthy`), which 1.6
no longer does. See `StoreWorksetContractTest`/`StoreWorksetWriteContractTest` javadoc for
per-file recipes. `store-list-native-paths.json` is a real Windows capture
(cross-platform-verification); unrecapturable without a Windows host but the command still
exists — re-capture on Windows if refreshed.

## `1.6.0/` — current-generation set

Captured from CLI 1.6.0. Store family (5 files) captured by the store-health change; the
rest by the fixture-sweep change. Recipes live in the capturing change's `design.md`
(archived under `openspec/changes/archive/`) and the consuming tests' javadoc. Highlights
of what this generation changed:

- `validate --all --json`: new top-level `root`/`summary`/`version` keys; missing-SHALL issue
  path is `requirements[0]` with reworded message; new INFO-level issue (with a `line` field)
  for non-canonical level-3 headers inside change deltas, emitted on `valid: true` items.
- `validate-single-{spec,change,change-invalid}.json` — real single-item
  `openspec validate <id> --type spec|change --json` (the Project-View scoped Validate's CLI call).
  The single-item envelope carries the same `items[]` element shape as `--all` but a one-element
  array plus top-level `summary`/`version`/`root`; `parseJsonOutput` handles it unchanged.
  `-spec` is a valid spec whose only issue is a WARNING (skipped on a `valid:true` item);
  `-change` is a clean change (no issues); `-change-invalid` is a delta-less change (one ERROR).
  Consumed by `CliContractTest.SingleItemValidateContractV16`. `root.path` sanitized to `/fixture`.
- `1.7.0/validate-single-change-no-proposal.json` — a change with a valid ADDED delta but **no
  `proposal.md`** (and no `.openspec.yaml`) validates `valid:true` / `issues:[]`: the CLI resolves
  changes by directory existence, not by requiring a proposal (upstream #1182). Locks that fact behind
  the plugin's `change-proposal-required` ERROR→WARNING demotion — a future CLI that starts requiring
  `proposal.md` breaks `CliContractTest.SingleItemValidateContractV17.proposalLessChangeReadsAsValid`.
  Standalone single-item capture; deliberately NOT added to the parity corpus (its distinct filename
  is invisible to the version-stability guard's exact-filename glob, so the 1.6.0 anchor is untouched).
  Re-capture (per CLI generation): under an isolated `HOME`/`XDG_*` env, `openspec init`, author a
  spec under `openspec/specs/<cap>/spec.md`, a valid change and a delta-less change under
  `openspec/changes/`, then run `validate <id> --type spec|change --json` and `sed` the root path.
- `status --json` / `instructions --json`: additive `planningHome`/`changeRoot`/
  `artifactPaths`/`nextSteps` keys; existing keys unchanged.
- `update`: legacy-migration block unchanged but gains a `Migrated: custom profile ...`
  preamble and profile-note trailers. At 1.6.0, `init --tools junie` still creates legacy
  `.junie/commands/` files that `update` immediately flags (captured as-is); `--force`
  regenerates them without adding `opsx-sync.md` (the migrated "custom profile" preserves
  the old workflow set). The `update-clean.txt` capture uses `--tools claude` (skills-only
  delivery, no migration block).
- `validate-parity-corpus.json` + `parity-corpus/` — verdict-parity pair: the corpus
  (committed markdown, exercising keyword/fence/scenario/skipped-header rule classes) is
  materialized into a test project and judged by the plugin's built-in validator, while the
  fixture is the real 1.6.0 CLI's `validate --all --json` over the same corpus (isolated
  env, minimal proposals present so both sides see identical content). Re-capture: re-run
  `validate --all --json` over `parity-corpus/` seeded into a fresh `openspec init` project.
  See `ValidatorVerdictParityTest`. The `align-spec-parser-with-cli` change grew the corpus
  with five adversarial specs (`indented-code`, `setext-header`, `table-keyword`,
  `html-comment-req`, `nested-list-scenario`) — each a valid spec plus a structural distractor
  (an indented/fenced/tabulated/commented/setext marker the CLI does not treat as structure) —
  so the corpus is now 13 items (11 specs + 2 changes).
- `spec-structure/<id>.show.json` — structure-parity captures: the real 1.6.0 CLI's
  `openspec show <id> --json --type spec` for every spec in `parity-corpus/openspec/specs/`,
  one file per spec. `SpecParserCliStructureContractTest` asserts the plugin's
  `SpecParsingService` recovers the same `requirementCount` and per-requirement scenario count.
  `root.path` is the only sanitized field (→ `/fixture`); note the CLI's `title` field is the
  spec **id**, not the markdown H1. Re-capture (per CLI generation): seed `parity-corpus`'s
  specs into a fresh `openspec init --tools claude` project under an isolated
  `HOME`/`XDG_*` env, run `show` per spec id, and `sed` the project root path to `/fixture`.
- Store family: fresh/config-only roots register successfully and doctor reports
  `healthy: true` with per-directory `present: false`; new refusal codes
  `invalid_store_pointer`, `store_root_pointer_declared`; new
  `store_register_identity_confirmation_required` envelope.
- `change-deltas/{mixed,rename-only,empty}.show.json` — the real 1.6.0 CLI's
  `openspec show <change> --type change --json` (stdout only; the command also prints a
  spurious `Warning: Ignoring flags not applicable to change: scenarios` to stderr on
  success, which is discarded). Consumed by `ChangeDeltasContractTest`. `mixed` spans two
  capabilities (`auth`, `billing`) with all four operations — ADDED+MODIFIED under `auth`,
  REMOVED+RENAMED under `billing` (`deltaCount: 4`); `rename-only` isolates the
  requirement-less RENAMED branch; `empty` is `deltaCount: 0`. Verified shape: every
  non-RENAMED delta carries BOTH a singular `requirement{text,scenarios[].rawText}` and a
  one-element `requirements[]` mirror (so `requirement == requirements[0]`); REMOVED carries
  `requirement.text` with `scenarios: []`; only RENAMED is requirement-less (`rename{from,to}`).
  Re-capture (per CLI generation): under an isolated `HOME`/`XDG_*` env, `openspec init`, seed
  main specs for the MODIFY/REMOVE/RENAME targets under `openspec/specs/<cap>/spec.md`, author a
  change with the four delta operations across two capabilities, then run `show` per change id
  and `sed` the project root path to `/fixture` (`root.path` is the only sanitized field).

## `1.7.0/change-metadata/` — change `.openspec.yaml` shapes (for the tolerant-parse contract)

Real 1.7.0-CLI change-metadata files, consumed by `ChangeMetadataContractTest` /
`ChangeMetadataParserToleranceTest` / `ChangeServiceMetadataToleranceTest`. This dir was the first
(change-metadata-scoped) slice of the 1.7 corpus; the broader 1.7 status/validate/instructions/
schema/store/change-deltas/spec-structure/update capture and the `…V17` contract nests now exist
(see the `1.7.0/` current-generation section below). `.openspec.yaml` files carry
no absolute paths or hostnames, so nothing is sanitized — only the capture-day `created:` value
is fixed (`2026-08-05`) and asserted verbatim.

- `baseline-schema-created.openspec.yaml` / `new-change-goal.openspec.yaml` — **verbatim** output of
  `openspec new change <n>` and `openspec new change <n> --goal "…"` under an isolated
  `HOME`/`XDG_*` env after `openspec init --tools none`. `--goal` is the only `new change` flag that
  writes a metadata field. Note `created:` is **unquoted** — the untyped SnakeYAML resolver turns a
  bare `2026-08-05` scalar into a `java.util.Date`, so the reader must accept String OR Date.
- `rich-all-fields.openspec.yaml` / `skip-specs-only.openspec.yaml` — **derived** (the CLI has no
  writer flag for `affected_areas`/`initiative`/`skip_specs`), shaped per the CLI's Zod schema
  (`core/change-metadata/schema.js`: `affected_areas` array, `initiative` `{store,id}` object,
  `skip_specs` boolean) and **proven reader-accepted**: `openspec validate <n> --strict` → *valid*
  (with `skip_specs: true` making the delta-less change valid).
- `initiative-as-string.openspec.yaml` — **negative control**: same session, `initiative` as a
  string. `openspec validate <n> --strict` → *invalid* with `initiative: Invalid input: expected
  object, received string`. Proves the acceptance oracle actually discriminates field shape (and
  confirms unknown *keys* — vs wrong-shaped known keys — validate clean, i.e. the strip contract).
- `legacy-status-proposed.openspec.yaml` — a **copy** of the archived on-disk
  `openspec/changes/archive/2026-03-18-config-yaml-viewer/.openspec.yaml` (authentic legacy
  `schema: openspec-change` / `status: proposed` / quoted `created`). The backward-compat anchor.
- `malformed.openspec.yaml` — a **deliberately corrupt** file (a user typo, not a CLI shape),
  labeled as such; exercises only the warn branch (a `MarkedYAMLException` at load).

## `1.7.0/` — current-generation set (status/instructions/validate/schema/store/deltas/spec/update)

Real CLI **1.7.0** captures, the twin of the `1.6.0/` set, asserted by the `…V17` contract nests
alongside their `…V16` twins (`CliContractTest`, `SchemaToolingContractTest`,
`StoreWorksetContractTest`, `StoreWorksetWriteContractTest`, `ChangeDeltasContractTest`,
`SpecParserCliStructureContractTest`, `UpdateOutputParserContractTest`) plus the platform-free
`ValidatorVerdictVersionStabilityTest`. Every file was captured under a fresh isolated
`HOME`/`XDG_*` env with `OPENSPEC_TELEMETRY=0`; the only edits are path sanitizations matched to the
`1.6.0/` twins' tokens (`/fixture`, `/fixture/demo-project`, `/fixture/parity-corpus`,
`/fixture/node_modules`, `/fixture/<store-leaf>`). No `archive` was run. **1.6 → 1.7 is a strictly
additive superset** — verdict-parity was explicitly confirmed (the 13-item `validate-parity-corpus`
id→valid map + summary are byte-identical to 1.6.0). The observable differences, all captured
faithfully:

- **status** (`status{,-with-context,-complete}.json`) — 1.7 adds a per-artifact `requires: string[]`
  and reorders `artifacts[]`/`missingDeps[]` to schema order `proposal, specs, design, tasks`. The
  `…V17` status nest keys assertions by artifact **id** (never index) so the reorder is inert, and
  adds one JSON-level check that the `requires` edges are present (`ArtifactInfo` has no `requires`
  field, so Gson drops them — the parser is unaffected). Statuses/`isComplete` are unchanged.
- `status-skipped.json` — a 1.7-only capture of a `skip_specs: true` change's status: the specs
  artifact reports `skipped` and the change is `isComplete: true`. The plugin's `ArtifactStatus`
  enum has no `SKIPPED`, so it degrades to `UNKNOWN` (graceful — completeness is read from the CLI's
  `isComplete`, never re-derived); the nest locks that contract. Recipe: isolated env, `init`, a
  `new change` whose `.openspec.yaml` sets `skip_specs: true` with proposal/design/tasks present and
  no `specs/` delta, then `status --json`, root → `/fixture/demo-project`.
- **instructions** (`instructions-{proposal,specs,tasks}.json`) — 1.7 reorders `unlocks[]` to schema
  order (proposal now unlocks `["specs","design"]`, was `["design","specs"]`) and rewrites the
  advisory `instruction`/`template` prose (adds `skip_specs` guidance); all structural fields
  (`dependencies`, dep paths/done flags) are unchanged. The `…V17` nest asserts the reordered
  `unlocks` and the unchanged structure.
- **update** (`update-clean.txt`, `update-legacy-pending{,-regenerated}.txt`) — 1.7 dropped the
  `Migrated: custom profile` preamble from a clean `--tools claude` update, and `init --tools junie`
  now scaffolds **six** legacy `opsx-*` command files (adds `opsx-sync.md` + `opsx-update.md`), so
  both the pending and the post-force *regenerated* "Files to remove" lists carry six entries (1.6's
  regenerated list stayed at four). ANSI spinner escapes were stripped post-capture to match the
  ESC-free 1.6 presentation; the version-pin for the legacy-pending capture was reproduced by editing
  the scaffolded skills' `generatedBy` to an older value (no real 1.3.1 CLI on hand).
- **validate** (`validate.json`, `validate-single-{spec,change,change-invalid}.json`,
  `validate-strict-warning-only.json`) — verdicts/counts/paths identical to 1.6.0; the delta-less
  change ERROR gained a trailing `skip_specs` sentence (the asserted `Change must have at least one
  delta` prefix is intact), and `durationMs` is per-run timing noise (asserted by nothing).
- **byte-identical families** — `schema-validate-*`, `schema-which-*`, `templates-builtin.json`, the
  `store-{doctor-healthy-empty,register-*}` set, `change-deltas/{mixed,rename-only,empty}.show.json`,
  and `spec-structure/*.show.json` (11) are unchanged from 1.6.0; their `…V17` nests are verbatim
  twins (forward tripwires). `spec-structure` + `validate-parity-corpus.json` were re-captured by
  **reusing the `1.6.0/parity-corpus` markdown as capture input** (the corpus is authored once);
  `SpecParserCliStructureContractTest` runs the same structure-parity check against both generations'
  `spec-structure/` captures, and `ValidatorVerdictVersionStabilityTest` now **auto-discovers every
  committed `fixtures/cli/*/validate-parity-corpus.json`** (and its `-strict` twin) and asserts each
  carries the anchor (`1.6.0`) `id→valid` map — so a future generation is covered with no test edit.
  Pre-1.6 generations are deliberately NOT in this set: their CLI rules predate the corpus dialect and
  legitimately verdict it differently (fence-aware scenario counting @1.4, multi-line requirement-body
  keyword reading @1.6), so `1.3.0` shape-stability is locked by its own `validate.json` instead.

## `1.7.0/` — CLI-parser fixture-gap closures (schemas / config list / --version / config profile)

Real 1.7.0 output for four parsers that previously shipped with **no captured fixture** — tested only
against inline hand-authored JSON, which encodes the author's assumed shape so the test passes while
the parser can be wrong. Captured under an isolated `HOME`/`XDG_*` env; no machine paths to sanitize.

- `config-list.json` — real `openspec config list --json` after `config profile core`
  (`{featureFlags, profile, delivery, workflows[]}`). Backs `WorkflowProfileServiceTest.ConfigListContract`
  for `WorkflowProfileService.parseSnapshot`. The `workflows` array is present only once a profile has
  been set (a fresh `init` omits it, exercising the parser's `CORE_DEFAULTS` fallback); this capture
  has it, and the test asserts `update` is present — `update` is in the real workflows but NOT in
  `CORE_DEFAULTS`, proving the real array parsed rather than the fallback.
- `version.txt` — real `openspec --version` (bare `1.7.0`). Backs `CliDetectionServiceTest`'s
  version-strip contract (feeds every numeric floor gate) and the floor-no-cap assertion.
- `schemas --json` is backed by the existing `config-validation/schemas-list-with-fork.json` (a project
  fork + the built-in package schema), now also consumed by `SchemaServiceTest` for the full
  `parseSchemaList` contract. Note: real `schemas --json` reports `source` ("package" = built-in,
  "project" = fork) and `artifacts` — the parser previously read the never-emitted `isBuiltIn`/
  `artifactIds` keys (fixed in this change).
- `config-profile-json-rejected.txt` — **pinned, not a JSON fixture.** `openspec config profile --json`
  is rejected on 1.7 (`error: unknown option '--json'`) — the option never existed. Kept as the
  **tombstone** documenting why the Settings Config Profile section does NOT use `config profile --json`:
  it re-sources the active profile name + workflows from `config list --json` (via `WorkflowProfileService`).
  Do not reintroduce a `config profile --json` parser — there is nothing to parse.
- `validate-parity-corpus-strict.json` — real `openspec validate --all --strict --json` over the shared
  `1.6.0/parity-corpus` markdown (13 items, 9 valid). On this corpus no item is valid-with-only-a-CLI
  warning, so the strict `id→valid` map equals the default map. Backs the **strict dimension** of
  `ValidatorVerdictParityTest` (asserts the plugin's built-in strict *fallback* verdict never exceeds
  the CLI's strict verdict, driving the real `applyStrictFallbackVerdict`) and the strict arm of
  `ValidatorVerdictVersionStabilityTest`. `root.path` sanitized to `/fixture/parity-corpus`.

### Durable next-generation capture (both parity twins)

When a new CLI generation ships, capture its parity corpus so the version-agnostic guards pick it up
with **zero test edits** (the discovery globs `validate-parity-corpus.json` and its `-strict` twin per
generation). Install that CLI, then under an isolated env — `HOME`, `XDG_DATA_HOME`, `XDG_CONFIG_HOME`,
`XDG_STATE_HOME` all in a fresh `mktemp -d`, `OPENSPEC_TELEMETRY=0`:

```
cd "$(mktemp -d)" && openspec init --tools none
cp -R <repo>/src/test/resources/fixtures/cli/1.6.0/parity-corpus/openspec/specs/.   openspec/specs/
cp -R <repo>/src/test/resources/fixtures/cli/1.6.0/parity-corpus/openspec/changes/. openspec/changes/
P=$PWD
openspec validate --all --json          | sed "s#$P#/fixture/parity-corpus#g" > validate-parity-corpus.json
openspec validate --all --strict --json | sed "s#$P#/fixture/parity-corpus#g" > validate-parity-corpus-strict.json
```

Reuse the `1.6.0/parity-corpus` markdown as the capture INPUT — the corpus is authored **once**; never
re-author it per generation (that is what reintroduces era mismatch). Commit both under
`fixtures/cli/<gen>/`. On macOS the project path resolves under `/private`, so confirm `root.path` is
exactly `/fixture/parity-corpus` (strip any leftover `/private` prefix). A differing `id→valid` map is
a **real tightened-verdict signal** — investigate the CLI change; never edit a committed fixture to
force a guard green.

## `1.7.0/config-validation/` — 1.7 config-field recognition (operations / rules / defaultStore)

Real 1.7 config shapes the plugin's tolerant reader must ignore without false-flagging (it is never
stricter than the CLI). No code change was needed — captured to *lock* the no-false-flag behavior.

- `operations-and-rules.config.yaml` — a project `openspec/config.yaml` carrying 1.7's optional
  `operations: {apply?/archive?: {guidance: string[]}}` and `rules: {<artifactId>: string[]}` (the
  real record-of-arrays shape). **Proven CLI-accepted**: `openspec validate --all --json` on a clean
  project with this config exits 0 (the CLI parses the config on load, so acceptance = a valid shape).
  `ConfigServiceTest` asserts `fromMap` reads `schema` and skips the list-valued `rules` without
  crashing (it models only String-valued rules); `BuiltInValidatorTest` + `ConfigValidationInspection
  Test` assert neither raises an ERROR or a plugin-invented WARNING on it.
- `global-config-defaultstore.json` — the machine-level global config after `openspec config set
  defaultStore <id>` (`{featureFlags, profile, delivery, defaultStore}`), the same shape
  `config list --json` returns once a default store is set. `defaultStore` is out-of-model
  (machine-level store routing); `WorkflowProfileServiceTest` asserts `parseSnapshot` ignores it
  (reads only `profile`/`workflows`). Paths sanitized to `/fixture`.

## `1.8.0/` — missing-SHALL demotion + duplicate-requirement parity

Real CLI **1.8.0** captures. 1.8 demoted the missing-`SHALL`/`MUST` rule from ERROR to a default
WARNING for a body-carrying requirement (strict re-promotes) and added a main-spec
duplicate-requirement ERROR. These fixtures lock both against the real CLI. Recipes: isolated
`HOME`/`XDG_*`, telemetry off, `root.path` sanitized to `/fixture`.

- `validate-parity-corpus.json` / `validate-parity-corpus-strict.json` — real `validate --all --json`
  (default and `--strict`) over the **existing `1.6.0/parity-corpus` markdown**, re-run through 1.8.0.
  Default = 12 valid / 13, strict = 9 valid / 13 (= the 1.6.0 default anchor). The three items that
  flip valid under 1.8's default (fenced-keyword, header-only-keyword, should-only) are the demotion
  in action. Consumed by `ValidatorVerdictParityTest` (default oracle re-anchored 1.6→1.8) and
  `ValidatorVerdictVersionStabilityTest` (subset-of-laxest default arm, anchor 1.8.0).
- `validate-single-spec-no-body.json` — a requirement with a scenario but **no body prose** stays an
  `ERROR` (`path: requirements[0]`, message "must contain SHALL or MUST"): 1.8's demotion is
  body-conditional. Consumed by `CliContractTest.ValidateContractV18`.
- `validate-single-spec-duplicate-requirement.json` — a main spec that declares `### Requirement:
  Works` **twice**. 1.8's new main-spec duplicate rule (upstream #1484) → one `ERROR`, `path:"file"`
  (a literal string, not the spec path), `line` = the **second** occurrence (15), message naming the
  **first** occurrence's line (8): *Requirement header "### Requirement: Works" duplicates the
  requirement declared on line 8…*. The duplicate emission carries **no machine rule-id** (freeform
  message only), so the parser keys off `level`+`path`+message content. Consumed by
  `CliContractTest.ValidateContractV18`; the CLI-absent fallback mirrors it as rule
  `spec-duplicate-requirement`. Match is case-sensitive and scoped to `## Requirements`; N occurrences
  yield N−1 errors (verified against the real CLI). Delta specs use a **different** CLI rule
  (`Duplicate requirement in ADDED: "…"`, `path: <cap>/spec.md`, no line) that the fallback does not
  reimplement — so the fallback never over-reports on deltas.
- `validate-single-spec-requirement-outside-section.json` — the section-scoping negative, captured to
  lock (against real output, not inference) that a name appearing **once inside `## Requirements` and
  once outside it is NOT a duplicate**: the CLI routes the out-of-section occurrence to a separate
  `requirement-outside-requirements` ERROR (*"…appears outside the main ## Requirements section…"*) and
  never dedups it. Guards the one direction the fallback could over-report; consumed by
  `CliContractTest.ValidateContractV18`.
- `version.txt` — real `openspec --version` (bare `1.8.0`).
- `config-validation/github-copilot.{config.yaml,validate.json}` — 1.8's optional `githubCopilot`
  config block the tolerant reader ignores; `validate` exits 0 on it.
- `validate-single-change-{misplaced-delta,no-deltas,skip-specs,nested-delta}.json` — the
  change-delta **discovery** shapes (the misplaced-delta rule shipped in 1.7.0 #1392/#1385; 1.8 only
  reworded its message). Captured to lock the CLI-absent fallback's discovery parity:
  `misplaced-delta` = a regular file at the change's `specs/` root → ERROR `path:"spec.md"` (*"Delta
  spec found at specs/spec.md…must live under a capability path…"*); `no-deltas` = a change with no
  delta `spec.md` → ERROR `path:"file"` (*"Change must have at least one delta…"*); `skip-specs` = a
  `skip_specs: true` change with no deltas is **valid** with an INFO (not a no-deltas ERROR) — the
  gate the fallback must honor; `nested-delta` = `specs/<area>/<capability>/spec.md` is **valid**
  (a `spec.md` at any depth ≥ 1 is a delta), so the fallback must recurse and must not flag it
  misplaced. Consumed by `CliContractTest`; no machine rule-id on any (freeform, keyed by
  level+path+message). Two boundary locks accompany them:
  `validate-single-change-misplaced-plus-valid.json` (a misplaced root `spec.md` coexisting with a
  valid capability delta → the **sole** misplaced ERROR, never a no-deltas co-fire — "misplaced counts
  as found") and `validate-single-change-misplaced-valid-content.json` (a root `spec.md` whose content
  is a valid delta → still misplaced, proving detection is path-based, not content-based). The
  no-deltas shape is a 1.8 parity twin of the older `1.7.0/validate-single-change-invalid.json`, not a
  novel shape.

## `1.9.0/` — parity corpus (strict additive superset of 1.8)

Real CLI **1.9.0** captures. Verified empirically (run the corpus, don't diff the dist): 1.9 is a
**strict additive superset of 1.8** — `validate --all --json` default (12/13 valid) and `--strict`
(9/13 valid) over the shared `1.6.0/parity-corpus` markdown are **byte-identical** (modulo per-run
`durationMs`) to the `1.8.0` twins. Committed as a forward tripwire the version-stability guard
auto-discovers; `1.9.0` is in `ValidatorVerdictVersionStabilityTest.FLOOR`, so a dropped future
capture fails the vacuity guard loudly. The default verdict-parity anchor stays `1.8.0` (1.9 is not
laxer).

- `validate-parity-corpus.json` / `validate-parity-corpus-strict.json` — real `validate --all --json`
  (default and `--strict`) over the existing `1.6.0/parity-corpus` markdown, re-run through 1.9.0.
  Consumed by `ValidatorVerdictVersionStabilityTest` (both arms).
- `version.txt` — real `openspec --version` (bare `1.9.0`).

**Deliberately not captured** (1.9's real changes are either CLI-stricter-only or not reachable
through the plugin, and are not adopted this cycle): the new `validate --archived` flag and the
task-numbering WARNING (both make the CLI stricter → the lenient fallback stays safe by being laxer),
and the `no_openspec_root` error envelope returned when `validate`/`list --json` run outside a root
(the plugin gates CLI invocation on the on-disk `openspec/` root). The envelope was later captured from
1.14.3 in `1.14.3/errors/`; the flag and the WARNING remain uncaptured. Re-capture recipe: the generic "Durable next-generation capture" block above,
with `<gen>` = `1.9.0`.

## `1.10.0/` — parity corpus (strict additive superset of 1.9)

Real CLI **1.10.0** captures. Verified empirically (run the corpus, don't diff the release notes) and
corroborated by a source diff of the validation engine (byte-identical 1.9→1.10): 1.10 is a **strict
additive superset of 1.9** — `validate --all --json` default (12/13 valid) and `--strict` (9/13 valid)
over the shared `1.6.0/parity-corpus` markdown are **content-identical** (only per-item `durationMs`
timing differs) to the `1.9.0` (and `1.8.0`) twins. Committed as a forward tripwire the version-stability
guard auto-discovers; `1.10.0` is in `ValidatorVerdictVersionStabilityTest.FLOOR`, so a dropped future
capture fails the vacuity guard loudly. The default verdict-parity anchor stays `1.8.0` and the strict
anchor stays `1.6.0` (1.10 is not laxer).

- `validate-parity-corpus.json` / `validate-parity-corpus-strict.json` — real `validate --all --json`
  (default and `--strict`) over the existing `1.6.0/parity-corpus` markdown, re-run through 1.10.0.
  Consumed by `ValidatorVerdictVersionStabilityTest` (both arms). Capture-time discipline: after
  sanitizing, diff each twin against its `1.9.0` counterpart with
  `del(.durationMs, .items[].durationMs)` and confirm the only differences are timing — anything else is
  a real 1.10 behavior change (stop; do not edit the fixture to force a guard green).
- `version.txt` — real `openspec --version` (bare `1.10.0`). Also asserted by `TargetVersionSingleSource
  Test` (must equal `openspecTargetVersion` in `gradle.properties`).

**1.10 is also the first two-digit minor version.** A lexical version compare would misorder `1.10.0`
below `1.9.0`; the plugin's `CliVersion.compare` is numeric (segment-wise), and
`CliVersionTest.twoDigitMinor_ordersNumericallyNotLexically` pins the `1.9`/`1.10` boundary so a
regression to lexical comparison fails loudly.

### `1.10.0/` — store register confirmation-gate captures

Two real `store register` envelopes that pin the confirm-then-`--yes` register flow (the identity
confirmation gate the CLI raises when turning a healthy OpenSpec root into a store). Consumed by
`StoreWorksetWriteContractTest` (parser twins + `identityConfirmationRequired()` coverage) and
`CoordinationPanelRegisterFlowTest` (the probe→confirm→retry orchestration). The prior register
fixtures (`1.6.0`/`1.7.0`) exercised the *parser* but no test asserted the register *argv*, so a
missing `--yes` on the retry — the dead-end this change fixes — slipped past CI; these two lock the
outcome shapes for both phases against the real 1.10.0 CLI.

- `store-register-confirmation-required.json` — the **probe** refusal: `store register <root> --json`
  (no `--yes`) on a healthy OpenSpec root that does not yet carry `.openspec-store/store.yaml`.
  `status[0].code == "store_register_identity_confirmation_required"`, `store`/`registry`/`git` all
  null, `created_files: []`, and a `fix` mentioning `--yes`. The probe leaves the root store-less.
- `store-register-yes-success.json` — the **retry** success: `store register <root> --yes --json` on
  the same class of root. `status: []`, `store.root` set, `registry.already_registered: false`, and
  `created_files` containing `.openspec-store/store.yaml` (the identity metadata the `--yes` retry
  creates).

Capture recipe (isolated env, per the discipline above): under a fresh `HOME`/`XDG_DATA_HOME` with
`OPENSPEC_TELEMETRY=0`, `git init` + `openspec init --tools none` a throwaway root, run
`store register <root> --json` (no `--yes`) FIRST — it reports the confirmation gate and does **not**
write store identity — then `store register <root> --yes --json` on an equivalently fresh root for the
success twin. Sanitize every machine-absolute path: the store root → `/fixture/healthy-root`, the XDG
registry path → `/fixture/registry/openspec/stores/registry.yaml`, and the store id (derived from the
temp folder name) → `healthy-root`. Grep the results for `/Users`, `/var/folders`, `/home/`, and the
temp base before committing — zero machine paths may remain.

**Deliberately not captured / not adopted** (1.10's client-side additions are off-model or inert to the
plugin): the new `init --language` flag and Zed adapter target (`--tools zed`) — off-model AI-tool /
scaffold surfaces; the first-run completion tip relocated to stderr (deferred on `--json` and non-TTY
runs, so it never enters parsed stdout); and the runtime-only `completionTipSeen` global-config field
(the tolerant reader ignores it). Re-capture recipe: the generic "Durable next-generation capture" block
above, with `<gen>` = `1.10.0`.

## `1.11.0/` — parity corpus (safe-direction superset of 1.10) + placeholder-rule positive control

Real CLI **1.11.0** captures. Verified empirically (run the corpus, don't diff the release notes) and
corroborated by a source diff of the validation engine: 1.11 is an **additive, safe-direction superset of
1.10** — `validate --all --json` default (12/13 valid) and `--strict` (9/13 valid) over the shared
`1.6.0/parity-corpus` markdown are **content-identical** (only per-item `durationMs` timing differs) to the
`1.10.0` (and `1.8.0`) twins. Unlike 1.9/1.10 the validation-engine source is **not** byte-identical (1.11
added a `PURPOSE_IS_PLACEHOLDER` rule via a new `purpose-placeholder.js`), but the one functional change
makes the CLI *stricter*, so the default verdict-parity anchor stays `1.8.0` and the strict anchor stays
`1.6.0` (1.11 is not laxer). `1.11.0` is in `ValidatorVerdictVersionStabilityTest.FLOOR`, so a dropped
future capture fails the vacuity guard loudly.

- `validate-parity-corpus.json` / `validate-parity-corpus-strict.json` — real `validate --all --json`
  (default and `--strict`) over the existing `1.6.0/parity-corpus` markdown, re-run through 1.11.0.
  Consumed by `ValidatorVerdictVersionStabilityTest` (both arms). Capture-time discipline: after
  sanitizing, diff each twin against its `1.10.0` counterpart with `del(.durationMs, .items[].durationMs)`
  and confirm the only differences are timing — anything else is a real 1.11 behavior change (stop; do not
  edit the fixture to force a guard green).
- `version.txt` — real `openspec --version` (bare `1.11.0`). Also asserted by
  `TargetVersionSingleSourceTest` (must equal `openspecTargetVersion` in `gradle.properties`).
- `validate-purpose-placeholder.json` / `validate-purpose-placeholder-strict.json` — **positive control
  for the new `PURPOSE_IS_PLACEHOLDER` rule** (the only new 1.11 validation behavior). Real
  `openspec validate <spec> --type spec --json` (default and `--strict`) over a one-spec input whose
  `## Purpose` is the sentence `openspec archive` writes for a new capability (`TBD - created by archiving
  change …`). Default → `valid:true` with **one** `WARNING` on `overview` (the archive sentence is >50
  chars, so the pre-existing "Purpose too brief" WARNING does not co-fire); strict → `valid:false`, level
  stays `WARNING`. Consumed by `CliContractTest.ValidatePurposePlaceholderContractV1_11`: a raw-JSON arm
  pins the captured level/path/valid (the parser drops warnings on valid items and overwrites the issue
  path, so level/path are read from the raw JSON, as in `ValidateContractV18`), and a parser arm asserts
  `parseJsonOutput` reports the default item clean and the strict item failing from the CLI-authoritative
  `valid` field. Capture recipe: isolated `HOME`/`XDG_*`, `OPENSPEC_TELEMETRY=0`, `openspec init --tools
  none`, write the spec under `openspec/specs/placeholder-purpose/spec.md`, then `validate
  placeholder-purpose --type spec --json` (+ `--strict`); sanitize the project root to `/fixture`.
- `instructions-tasks-specs-done.json` — **regression anchor for GitHub #20** (Windows-only
  `buildPrompt` crash). Real `openspec instructions tasks --change … --json` captured with the
  `specs` dependency **completed** (`done:true`, path `specs/**/*.md`) — the crash trigger. The
  shipped `instructions-tasks.json` only carries `done:false`, so it does not exercise the glob-read
  path; this captures the real `done:true` shape rather than hand-flipping that field. Consumed by
  `CliContractTest.InstructionContractV1_11` (anchors the glob `path`/`done` and a no-throw
  `buildPrompt` regression that bites on the Windows CI leg); it also pins the literal
  `specs/**/*.md` that `ModelTest.buildPrompt_globDependencyPathIsSkippedNotReadAsLiteralFile` plants.
  Capture recipe: isolated `HOME`/`XDG_*`, `OPENSPEC_TELEMETRY=0`, `openspec init --tools none`,
  `new change`, materialize `proposal.md`/`design.md` and a `specs/<cap>/spec.md`, then `instructions
  tasks --change … --json`; sanitize the project root (incl. macOS `/private` prefix) to `/fixture`.

**Deliberately not captured / not adopted** (1.11's other client-side additions are off-model or inert to
the plugin): batch `status --all` (a batch of the existing per-change status shape) and `show <change>
--diff` (a rendering of delta-vs-main data the model already holds) — on-model but inert, the plugin's
single-change parse is untouched; the Antigravity adapter directory rename and shell-completion
generation — AI-tool / CLI-UX surfaces; and the transactional `schema init` that now writes `schema:`
(removing legacy `defaultSchema:`) — a config write path the plugin does not drive. Re-capture recipe for
the parity twins: the generic "Durable next-generation capture" block above, with `<gen>` = `1.11.0`.

## `1.12.0/` — parity corpus (safe-direction superset of 1.11) + archive-blocker positive control

Real CLI **1.12.0** captures. 1.12 is an **additive, safe-direction superset of 1.11**: the validation
verdict logic is byte-identical to 1.11, so `validate --all --json` default (12/13 valid) and `--strict`
(9/13 valid) over the shared `1.6.0/parity-corpus` markdown are **content-identical** to the `1.11.0` twins
**except for exactly one added `INFO`** — the new archive-blocker on `nameless-change` — present in **both**
the default and strict twin (`info-change` gains nothing; its delta is ADDED-only, which trips no blocker).
Per-item INFO totals: `info-change` 1, `nameless-change` 2. `nameless-change` stays `valid:true` in both
(INFO never feeds the verdict). `1.12.0` is in `ValidatorVerdictVersionStabilityTest.FLOOR`.

- `validate-parity-corpus.json` / `validate-parity-corpus-strict.json` — real `validate --all --json`
  (default and `--strict`) over `1.6.0/parity-corpus`, re-run through 1.12.0. Consumed by
  `ValidatorVerdictVersionStabilityTest` (both arms). **Capture-time discipline:** after sanitizing
  (`root.path` → `/fixture/parity-corpus`), diff each twin against its `1.11.0` counterpart with
  `del(.durationMs, .items[].durationMs, .root.path)` and confirm the **only** difference is the single
  added `nameless-change` archive-blocker INFO — anything else is a real 1.12 behavior change (stop; do not
  edit the fixture). This is **not** a durationMs-only copy.
- `version.txt` — real `openspec --version` (bare `1.12.0`). Also asserted by `TargetVersionSingleSourceTest`
  (must equal `openspecTargetVersion` in `gradle.properties`).
- `validate-archive-blocker.json` — **positive control for the new verdict-neutral archive-blocker `INFO`**
  (the only new 1.12 validation behavior). The parity-corpus INFO rides `valid:true` items and
  `CliOutputParser.parseJsonOutput` extracts issues only from `valid:false` items, so the corpus alone can't
  exercise the INFO through the parser. This capture is a **constructed** `valid:false` change carrying BOTH
  a structural `ERROR` (a MODIFIED requirement with no scenario, on `beta/spec.md`) AND the archive-blocker
  `INFO` (a well-formed MODIFIED requirement targeting a spec that does not exist, on `alpha/spec.md`) — on
  **different** delta paths (upstream `findArchiveBlockers` dedupes a blocker against any path that already
  carries an ERROR, so they must be separate specIds). Real `openspec validate archive-blocker --type change
  --json`, project root sanitized → `/fixture`. Consumed by `CliContractTest.ArchiveBlockerInfoContractV1_12`:
  a raw-JSON arm pins the captured level/path/message and the different-paths invariant; a parser arm asserts
  the INFO surfaces at `Severity.INFO` on a `valid:false` item while the failing verdict is preserved (the
  parser overwrites the issue path with `type/id`, so delta paths are asserted off the raw JSON only). This is
  the first fixture to positively exercise the `INFO` → `Severity.INFO` JSON mapping.
- `scaffold-delta/` — **contract for the plugin's delta-spec scaffold** (`TemplateProvider.deltaSpecTemplate`,
  written by the Create Delta Spec action). Two minimal projects, each with main spec `auth`
  (`### Requirement: Login`) and change `c`, whose `specs/auth/spec.md` is a scaffold filled in with the
  requirement in `added-requirement.md`, inserted immediately before the `## MODIFIED Requirements` heading:
  - `new-template/` — the **current** template, generated from the real `deltaSpecTemplate("auth")` output (not
    retyped). `validate-new.json` / `validate-new-strict.json` are real `openspec validate c --type change
    --json` (default and `--strict`), both `valid:true`, with the comment-only MODIFIED/REMOVED/RENAMED
    sections left as scaffolded. `ScaffoldingContractTest.filledTemplate_isExactlyTheInputTheCliValidated`
    asserts the template plus the inserted requirement **equals** this input byte for byte, so the capture is
    provably of the shipped template. If the template changes, regenerate the input from the new template and
    re-capture; don't hand-edit the file. `BuiltInValidatorRulesTest.capturedFilledScaffold_hasNoBuiltInError_matchingTheCli`
    and `DeltaSpecQuickFixTest` hold the built-in fallback and the IDE inspection to the same verdict (the
    empty RENAMED section must not be an ERROR).
  - `old-template/` — a **frozen negative control**: the pre-fix template (bare `## ADDED` / `## MODIFIED` /
    `## REMOVED`, bare-name RENAMED guidance) filled the same way. `validate-old.json` /
    `validate-old-strict.json` are `valid:false` ("No deltas found"). It documents why the template changed.
    **Never re-capture it from current code**: the old template no longer exists there.

  Capture recipe: in each project root, `HOME=$T XDG_CONFIG_HOME=$T/c XDG_DATA_HOME=$T/d XDG_STATE_HOME=$T/s
  OPENSPEC_TELEMETRY=0 openspec validate c --type change --json [--strict]` with a throwaway `$T`. Then
  sanitize `root.path` to `/fixture`. Not named `validate-parity-corpus.json`, so the version-stability guard
  ignores this directory.

## `1.13.2/` — parity corpus (identical to 1.12) + positive controls for the 1.13 behaviors

Real CLI **1.13.2** captures, each run in an isolated environment (`HOME`/`XDG_CONFIG_HOME`/`XDG_DATA_HOME`/`XDG_STATE_HOME` set to a throwaway directory, `OPENSPEC_TELEMETRY=0`) with project roots sanitized to `/fixture`. `1.13.2` is in `ValidatorVerdictVersionStabilityTest.FLOOR`.

- `validate-parity-corpus.json` / `validate-parity-corpus-strict.json`: real `validate --all --json`, default and `--strict`, over `1.6.0/parity-corpus` (`root.path` sanitized to `/fixture/parity-corpus`). Default is 12/13 valid and strict is 9/13. **Capture-time check:** with `del(.durationMs, .items[].durationMs, .root.path)`, both twins are **identical to the `1.12.0` twins**. 1.13's new rules fire on nothing in the corpus.
- `version.txt`: bare `1.13.2`.
- `renamed-star/`, `renamed-plus/`, `renamed-star-unpaired/`: RENAMED written with `*` and `+` bullets, which the client parses since 1.13.0. Each holds a project tree plus `validate-change.json`, from `validate c --type change --json`.
  - The star and plus pairs are `valid:true`. The unpaired lone `* FROM:` is `valid:false`; it is the **liveness anchor** that proves the built-in RENAMED rule actually fires on `*` input.
  - `renamed-star/show-change.json` gives the client's rename names.
  - `renamed-star/archived-spec.md` is the main spec after a real `openspec archive c --yes` on a scratch copy.
  - Consumed by `BuiltInValidatorRulesTest`, `DeltaSpecQuickFixTest` and `SpecSyncServiceTest`.
- `removed-star/`: a bullet-form REMOVED (``* `### Requirement: Works` ``) against a main spec with a second, surviving requirement. The archive would otherwise refuse to empty the spec without `retire_capabilities`.
  - `validate-change.json` is `valid:true`.
  - `show-change.json` is the client's own reading of the delta. Upstream quirk: its REMOVED `text` keeps the `Requirement: ` prefix.
  - `archived-spec.md` is the main spec after a real archive.
  - Consumed by `SpecSyncServiceTest`.
- `task-markers/` and `task-grammar/`: task-progress contract. Each change's `tasks.md` plus one `list --json` per project (`completedTasks`/`totalTasks`).
  - `task-markers` (1/6) covers `-`, `1.`, `+`, `[~]`, `[]` and `*`.
  - `task-grammar` covers ordered markers (`t-ordered`), box variants (`t-boxes`), link look-alikes (`t-links`), fenced, commented and indented lines (`t-fenced`), CRLF (`t-crlf`), a UTF-8 BOM (`t-bom`) and lone-CR endings (`t-cr-only`, one line to the client).
  - **`task-grammar/**` is `-text` in `.gitattributes`.** Its line endings and BOM are the test input and must survive Windows checkouts.
  - Consumed by `TaskLinesContractTest` (all controls, plus a CRLF arm) and `VerificationServiceTest`.
  - Expected counts are read from `list.json`, never typed into tests.
- `validate-invalid-item.json`: the item-less error response from `validate a/b --type change --json` (exit 1, `{"status":[{"severity":"error","code":"invalid_item",…}]}`). Consumed by `CliContractTest.ItemlessErrorResponseContractV1_13` and `OpenSpecValidateCliErrorFallbackTest`. The warning-only and items-plus-error edge cases are derived from this capture in-test, not authored.

To re-capture, regenerate in the same isolated way. Never hand-edit a capture; if the CLI's output changes, re-capture and fix the tests.

## `1.14.3/` — parity corpus (one strict divergence) + positive controls for the 1.14 warnings

Real CLI **1.14.3** captures, each run in an isolated environment (`HOME`/`XDG_CONFIG_HOME`/`XDG_DATA_HOME`/`XDG_STATE_HOME` set to a throwaway directory, `OPENSPEC_TELEMETRY=0`) with project roots sanitized to `/fixture`. `1.14.3` is in `ValidatorVerdictVersionStabilityTest.FLOOR` and is the `openspecTargetVersion`.

- `validate-parity-corpus.json` / `validate-parity-corpus-strict.json`: real `validate --all --json`, default and `--strict`, over `1.6.0/parity-corpus` (`root.path` sanitized to `/fixture/parity-corpus`). Default is 12/13 valid, the same verdicts as `1.13.2`. Strict is **8/13**: the one difference from every earlier generation is `nameless-change`, which 1.14.2's new WARNING ("Text before the first requirement in "## MODIFIED Requirements" is not carried into the main spec by archive…") fails under `--strict`. `ValidatorVerdictVersionStabilityTest` pins exactly this divergence for generations ≥ 1.14.2.
- `version.txt`: bare `1.14.3`.
- One positive control per new 1.14 warning. Each holds a project tree plus `validate-all.json` and `validate-all-strict.json`, from `validate --all --json [--strict]`. The change item `c` is valid by default and invalid under `--strict`, with the level staying WARNING:
  - `unknown-meta/`: unrecognized `.openspec.yaml` keys (`skip_design`, `status`) beside an `x-tracker` key. The warning is on path `.openspec.yaml` and names only the two unknown keys (1.14.0).
  - `too-long/`: a delta requirement and a main-spec requirement over 500 characters. The delta draws the new `ADDED "…": Requirement text is very long` warning, and the main spec's rule is now a WARNING instead of INFO, so the `demo` spec item also fails under `--strict` (1.14.1).
  - `archive-dropped-text/`: a note before the first requirement in a delta's `## ADDED Requirements` section, which archive won't carry into the main spec (1.14.2).
  - `xkey-only/`: only an `x-*` key in `.openspec.yaml`. Valid with no issues in both modes, pinning the 1.14.2 exemption.
  - Consumed by `CliContractTest.NewWarningControlsContractV1_14` (CLI shape and parser verdicts) and `BuiltInValidatorWarningControlsV1_14Test` (the built-in fallback adopts none of the warnings).
- `additive-shapes/`: one project whose `.openspec.yaml` carries unknown keys, so the new optional `warnings` list is populated. It holds `show-change.json` (`show c --type change --json`, with requirement and scenario `name`), `status.json` (`status --change c --json`, with `warnings`), `instructions-proposal.json` (`instructions proposal --change c --json`, with `warnings`) and `instructions-apply.json` (`instructions apply --change c --json`, with each task's `sourcePath` and `line`). Consumed by `CliContractTest.AdditiveShapesToleranceContractV1_14` and `ChangeDeltasContractTest.ChangeDeltasV1_14`. The plugin has no `instructions apply` reader, so that capture is cross-checked against the plugin's own task count of the same `tasks.md`.

  The same project is captured on **1.3.0, 2.0.0, 2.1.1 and 2.2.0** under `<version>/additive-shapes/` by `scripts/capture-additive-shapes.py`, which copies this `openspec/` tree into a scratch project (isolated HOME and XDG, `OPENSPEC_TELEMETRY=0`, the project path sanitized to `/fixture`). Run with 1.14.3 it reproduces the committed set byte for byte, and checks that it does. What the releases show:
  - **2.0.0, 2.1.1, 2.2.0:** `show-change.json` and `status.json` are identical to 1.14.3's (including `root`), so the shapes the parsers read haven't moved through 2.2.
  - **1.3.0:** the delta's requirement and scenario objects carry no `name`, and `show` writes no `root`; `status.json` predates `planningHome`, `actionContext` and `warnings`. The parsers read only `text`, `rawText` and the artifact DAG, so every release parses alike, which `parsesTheSameDeltasOnEveryRelease` and `theOlderStatusShapeOf130ParsesTheDag` hold.

To re-capture, regenerate in the same isolated way. Never hand-edit a capture; if the CLI's output changes, re-capture and fix the tests.

## `1.15.0/` — parity corpus (identical to 1.14.3), AI-tool registry, and the standalone binary's version

Real CLI **1.15.0** captures, each run in an isolated environment (`HOME`/`XDG_CONFIG_HOME`/`XDG_DATA_HOME`/`XDG_STATE_HOME` set to a throwaway directory, `OPENSPEC_TELEMETRY=0`) with project roots sanitized to `/fixture`. `1.15.0` is in `ValidatorVerdictVersionStabilityTest.FLOOR` and is the `openspecTargetVersion`.

- `validate-parity-corpus.json` / `validate-parity-corpus-strict.json`: npm `@fission-ai/openspec@1.15.0`, `validate --all --json`, default and `--strict`, over `1.6.0/parity-corpus` using the "Durable next-generation capture" recipe above. Default 12/13 valid, strict 8/13. Apart from `durationMs`, both are identical to the `1.14.3/` twins, including the pinned `nameless-change` strict divergence.
- `version.txt`: bare `1.15.0` from the npm install.
- `ai-tools.json` and `init-help.txt`: from `CAPTURE_VERSIONS=1.15.0 scripts/capture-ai-tools-fixtures.py`. Both are identical to 1.14.3's apart from the version field (50 tools, same aliases). The script's `detect/` cases were also identical to `1.14.3/detect/`, so they weren't duplicated here.
- `standalone/version.txt` and `standalone/version-cmd.txt`: the release asset `openspec-darwin-arm64` from the v1.15.0 GitHub release, checked against the release's `SHA256SUMS` (`16f669ab589174f08f1595f1c13197b4ed9106cd78b31ab941b99e0c3cde8309`), run with a PATH that has no Node. `--version` prints a bare `1.15.0` (consumed by `CliDetectionServiceTest`'s standalone cases); `version` prints `OpenSpec 1.15.0 (standalone)`, kept for provenance only, since the plugin never runs `openspec version`.

To re-capture, regenerate in the same isolated way. Never hand-edit a capture; if the CLI's output changes, re-capture and fix the tests.

## `1.15.0/validate-change/` — one change's `validate --json` verdict

Real CLI **1.15.0** captures of `openspec validate <change> --type change --json`, the command the Validate action and the Change Deltas pane run for one change. They were captured in a fresh scratch project (`openspec/config.yaml` with `schema: spec-driven`, one main spec `auth`) with an isolated `HOME`/`XDG_*` and `OPENSPEC_TELEMETRY=0`, stdout only, with each run's exit code in the matching `.exit` file. The project root is sanitized to `/fixture`.

- `valid-change.json`: one ADDED requirement with a scenario. `valid: true`, no issues, exit 0.
- `error-change.json`: the same requirement with no scenario. `valid: false`, one ERROR, exit 1.
- `warning-change.json`: a valid delta plus an unknown `owner:` key in `.openspec.yaml`. `valid: true` with one WARNING, exit 0. The plugin's parser reports no issues for a valid item, so this reads as a plain pass.
- `error-and-warning-change.json`: the error change plus the unknown key. `valid: false`, one ERROR and one WARNING.
- `no-deltas-change.json`: a change with only `proposal.md`. `valid: false`, one ERROR ("Change must have at least one delta"). A change name the CLI doesn't know gives the same verdict, not an error response.
- `invalid-name-envelope.json`: `validate ../escape --type change --json`. An `invalid_item` error response with no `items`, so there is no verdict. Exit 1.

To re-capture, rebuild the same project in the same isolated way. Never hand-edit a capture.

## `1.3.0/schema-commands/` and `1.14.3/schema-commands/` — schema fork/init/list output

Real captures from CLI **1.3.0** (run through `npx @fission-ai/openspec@1.3.0`, which reported `1.3.0`) and the installed **1.14.3**, each in a fresh scratch project (`openspec/config.yaml` with `schema: spec-driven`) with an isolated `HOME`/`XDG_*` and `OPENSPEC_TELEMETRY=0`. Stdout only: the "Schema commands are experimental" note goes to stderr. Project roots are sanitized to `/fixture`, and fork's `sourcePath` (the CLI's own install location, which the plugin never reads) to `/cli-install/schemas/spec-driven`.

- `schema-fork.json`: `schema fork spec-driven my-fork --json`. The plugin reads `destinationPath`.
- `schema-init.json`: `schema init my-new --json --no-default`. The plugin reads `path`.
- `schema-init-desc-artifacts.json`: the same, with `--description "A custom flow" --artifacts proposal,tasks`.
- `schemas.json`: `schemas --json` after the three commands above, so it lists the package schema plus three project schemas. The settings-panel dialog test uses it.
- `schema-fork.txt` / `schema-init.txt`: the same fork and init **without** `--json`. This is the human-readable output the plugin used to treat as a file path; the tests assert no path is read from it.

All files are byte-identical between the two versions; the key sets were also compared at capture time. Consumed by `SchemaServiceTest` and `OpenSpecSettingsPanelModalityTest`.

## `1.13.2/update-legacy-pending.txt` and `1.14.3/update-legacy-pending.txt` — legacy-cleanup wording change

Real `openspec update` stdout from CLI **1.13.2** (run through `npx @fission-ai/openspec@1.13.2`) and the installed **1.14.3**. Each was captured in a fresh scratch project with isolated `HOME`/`XDG_*` and `OPENSPEC_TELEMETRY=0`, after `init --tools cursor .` and three hand-placed legacy command files (`.cursor/commands/openspec-{proposal,apply,archive}.md`), with stdin closed. The output contains no absolute paths.

The two captures differ only in the block's guidance line and the version on the "up to date" line. 1.13.2 prints `No user content to preserve:`; from 1.14.0 the CLI prints `These files will be deleted entirely. Back up any custom content before proceeding:`. Unlike the Junie-based 1.6.0 and 1.7.0 captures, these use Cursor, whose old command files current CLIs still report as legacy. Consumed by `UpdateOutputParserContractTest`, `UpdateLegacyCleanupFlowTest` and the cleanup dialog test.

## `<version>/skill-names.json` and `<version>/machine-wide/` — what each release counts as an OpenSpec skill, and machine-wide installs

**`skill-names.json`** comes from `scripts/capture-skill-names.py`, captured for every cached release from 1.3.0 to 2.2.0 on 2026-11-27. Each file holds two lists:
- `skillNames`: the release's own `SKILL_NAMES` from `dist/core/shared/tool-detection.js`. That's 11 names on 1.3–1.5, 12 from 1.6.0 (adds `openspec-update-change`), and 13 on 2.2.0 (adds the `openspec` router).
- `adapterBackedWithLegacy` (from 1.10.0): the adapter-backed tools with older skills folders. From 1.11.0 that's only `antigravity`.

`SkillNamesContractTest` holds `AiToolRegistry.skillNames(v)` and `ADAPTER_BACKED_WITH_LEGACY` to them.

**`machine-wide/<case>/`** comes from `scripts/capture-machine-wide.py`, on 2.1.0, 2.1.1, 2.2.0 and 2.3.0. Each case holds:
- `layout.json`;
- `probe.json`: upstream's `readGlobalSkills`, `projectHasOwnSkills`, `getConfiguredTools` and `getAvailableTools`;
- `init.out`/`.exit`: `init --tools <tool>` at the default scope;
- `after.json`: the probe again;
- `update.out`/`.exit`.

Plus `global-support.json`, with two parts:
- `noGlobalSupport`: the tools `supportsGlobalSkills` rejects (`eve`, `promptscript`);
- `machineFolders`: each other tool's machine folder relative to HOME, from upstream's `globalDirectories`. It is for the skills-scope follow-up.

| Case | What the CLI does |
|---|---|
| `agents-global` | Claude's skills only for the machine: not set up before or after `init`, which refreshes the machine-wide copy; `update`: "The N skills for this machine are up to date" |
| `home-copies-only` | real copies only in `~/.claude/skills`: not set up; `init` installs for the machine |
| `links-only` | links with `~/.agents/skills` removed: no machine-wide skills, so `init` creates them |
| `project-is-home` | `init` refuses ("This is your home folder…"); for the follow-up |
| `uncovered-tool` | `eve` has no global support: `init` installs it into the project, and it is set up |
| `project-and-global` | project skills beside machine-wide ones: set up as usual |
| `project-commands-only` | the project's only set-up tool is a command file: it has skills of its own, so `init --tools cursor` installs into the project |
| `saved-scope-project` | `OPENSPEC_SKILLS_SCOPE=project`: `init` installs into the project |

`ConfiguredToolsContractTest.testMachineWideInstallsFollowTheCli` holds the plugin to them. It checks the set-up verdict, and that a detected tool is flagged as installed for the machine exactly when the CLI's own `init` left it not set up for the project.

## `<version>/retire/` — capability retirement, the oracle for the plugin's merge

From `scripts/capture-spec-retirement.py`, on 1.7.0, 1.8.0, 1.11.0, 1.16.1 and 2.2.0 (captured 2026-11-27). Each case is one project: a main spec `openspec/specs/foo/spec.md` (none for `already-retired*`), sometimes with other files, and a change `c` removing its only requirement, with or without `retire_capabilities: true`. Each holds `case.json` (the inputs), `text.out`/`text.exit` and `json.out`/`json.exit` (`archive c --yes`, then a fresh copy with `--json`; the archive date is `<DATE>`), and `after.json` (the `openspec/specs` tree after the text run). `RetirementContractTest` runs the plugin's merge on each case's own inputs and expects that release's outcome: retired where it deleted the spec, otherwise its `archive_spec_validation_failed` message and fix, word for word. One reason is left out: `marker-invalid-project-schema`, whose wording quotes the CLI's schema validator.

What they show:
- 1.7.0 never retires. From 1.8.0 a marked change retires when the spec holds nothing the merge can't account for; three check versions differ: `plus-bullets` and `indented-continuation` are refused on 1.8/1.11 and retire on 1.16.1 and 2.2.0; `args-prose` (`<args> are passed on.`) retires only on 2.2.0; `html-block`, `table-row`, `extra-section` and `prose-after-scenario` are refused everywhere.
- Only `spec.md` is deleted, then empty folders: `folder-with-other-file` keeps the folder and `notes.txt`.
- Without the marker: the hint naming the marker (from 1.8), or, with leftovers, the hint naming them (from 1.11; 1.8 gives the generic fix).
- A marker that can't be honored counts as not declared, with the CLI's reason: invalid YAML (including a duplicate key), `yes` and other non-booleans (YAML 1.2: `yes` is a string), a missing `schema:` or malformed `created:` even when the marker is `true`, an unknown schema.
- `marker-false` (`retire_capabilities: false  # not yet`): refused with the plain "add `retire_capabilities: true`" hint, as for a missing marker. The plugin's marker action names the `false` it would replace.
- `two-capabilities` (marked) and `two-capabilities-without-marker`: a change emptying `foo` and `zoo`. Marked, both specs are deleted; unmarked, the refusal names only `foo` (the CLI stops at the first). `RetireMarkerFixContractTest` uses them to show the marker offer names both.
- `already-retired`: removing from a capability whose spec is gone archives without writing one, with "REMOVED requirement(s) ignored for new spec", when marked; it's refused unmarked.
- **Preset cases**, on 2.3.0, 2.4.0 and 2.4.1 only (`CAPTURE_CASES=marker-preset,… scripts/capture-spec-retirement.py 2.3.0 2.4.0 2.4.1`). A collection `collection/presets/team.yaml` sits beside `openspec/`, linked from `config.yaml` by `path: ../collection`:
  - `marker-preset` (`preset: team`) and `marker-preset-over-unknown-schema` (`preset: team` beside `schema: no-such-schema`) retire on 2.4.x: the preset wins and the schema isn't checked.
  - `marker-preset-unlinked` (`preset: nope`) is refused on 2.4.x before any merge, `preset_not_linked`: "Change 'c' uses the preset 'nope', which isn't linked. Linked presets: team."
  - `marker-preset-empty` and `marker-preset-not-string` are refused before any merge, `preset_unreadable`: "Can't tell which preset the change 'c' uses."
  - On 2.3.0 every case is refused, the marker not honored: `schema: Invalid input: expected string, received undefined`, or `schema: unknown schema 'no-such-schema'` beside the unknown schema.
  - 2.4.x words `marker-true-no-schema`'s reason `schema: schema or preset is required`.
  - `marker-preset-no-links` (the config links nothing): on 2.4.x refused before any merge, "Change 'c' uses the preset 'team', which isn't linked. This project doesn't link any presets."
  - `marker-true-no-schema-bad-created` (neither key, `created: bad`): a field's issue comes before 2.4's refinement, `created: created must be YYYY-MM-DD format` on 2.4.x. On 2.3.0 the missing `schema` comes first.

## `archive-1.14.3/` — real `openspec archive` runs, the oracle for the plugin's spec merge

Captured by `scripts/capture-archive-fixtures.py` (re-run it after a CLI upgrade; it writes `archive-<version>/`). Each case is a one-change project archived three ways in isolated `HOME`/`XDG_*` directories: `archive c1 --yes` (`archive-human.txt`), `archive c1 --yes --json` (`archive.json`, `exit.txt`), and `validate c1 --json` (`validate.json`). When validation refuses the change, `archive --yes --no-validate --json` is captured too (`archive-novalidate.json`): its message is the wording the merge itself uses, which the plugin's refusal must match, since the plugin has no separate validation pass in front of its merge.

Per capability, `<cap>/main-before.md` and `<cap>/delta.md` are the inputs and `<cap>/main-after.md` is upstream's main spec after a successful archive (absent when refused or for an untouched capability). `layout.txt` records where the change went (`changes/archive/<DATE>-c1`, never `openspec/archive/`), and `change.txt` the change's folder name. Set `OPENSPEC_BIN` (e.g. `npx -y @fission-ai/openspec@1.14.3`) to capture from a pinned CLI instead of the one on `PATH`. Machine paths are `/fixture`, the archive date is `<DATE>`.

- Refusal codes in `status[0].code`: `archive_spec_update_failed` (the merge refused; also the novalidate wording), `archive_validation_failed` (pre-archive validation), `archive_target_exists`.
- Warnings that don't block are in `archive.warnings` (e.g. `removed-gone`: "treating it as already removed").
- One deliberate plugin divergence: on a merge refusal upstream leaves an empty `changes/archive/` behind; the plugin creates nothing when it refuses.

## `archive-1.5.0/` and `archive-1.4.1/` — the floor for delegating archives to the CLI

**Every boundary release** (`archive-1.3.0/` to `archive-2.3.0/`: 1.3.0, 1.3.1, 1.4.0, 1.4.1, 1.5.0, 1.6.0, 1.7.0, 1.8.0, 1.9.0, 1.11.0, 1.12.0, 1.13.0, 1.13.1, 1.13.2, 1.14.0, 1.14.2, 1.14.3, 1.16.0, 1.16.1, 2.1.0, 2.1.1, 2.2.0, 2.3.0) now holds the whole case set, 65 cases each. Before 1.5 a validation refusal is followed by the human `--no-validate` run (`archive-novalidate-human.txt`, `exit-novalidate.txt`), and each capability's result after it (`main-after-novalidate.md`, or `main-gone-novalidate.txt`). Specs are written as bytes, so a CRLF spec keeps its line endings: `main-crlf` shows 1.13.2 and later writing an existing spec back with its own line endings, and earlier releases writing LF. Four cases hold the no-CLI fixes: `main-delta-header`, `main-duplicate-requirement`, `delta-misplaced-singular` and `main-crlf`. `CliArchiveMergeContractTest` (`./gradlew cliMatrix`) runs the plugin's CLI-computed merge with each release's real CLI against them; `ArchiveMergeContractTest` replays 2.1.1 and 2.2.0 for the plugin's own merge, used only with no CLI.

`archive-2.1.0/` and `archive-2.1.1/` hold every case, captured with `CAPTURE_VERSION=<v> scripts/capture-archive-fixtures.py`, which installs that release into the shared scratch cache (`scripts/lib`), never a pinned `npx`. `ArchiveMergeContractTest` replayed 1.14.3, 2.1.0 and 2.1.1 until the CLI's own archive took over the merge with a CLI detected; it now replays 2.1.1 and 2.2.0. Three cases were added to all three, to prove 2.1.1's changes on both sides:
- `new-cap-purpose-bom`: a delta starting with a byte-order mark. Only 2.1.1 reads its Purpose; earlier releases write the placeholder.
- `new-cap-purpose-front-matter`: a delta whose front matter holds a `<!--` and a fence. 2.1.1 leaves the front matter with the change, with a warning, and carries the Purpose. 1.14.3 and 2.1.0 refuse it ("Delta parsing found no operations"), because the unclosed comment hides the delta's sections.
- `main-front-matter-purpose`: a main spec whose front matter holds a `<!--`, and a delta with another Purpose. Only 2.1.1 sees the existing Purpose and warns that the delta's is ignored.

2.1.1 also writes a blank line after a new spec's `## Purpose`; earlier releases don't.

`archive-1.5.0/` holds a subset of the archive cases captured from CLI 1.5.0 (`OPENSPEC_BIN="npx -y @fission-ai/openspec@1.5.0" CAPTURE_CASES=… scripts/capture-archive-fixtures.py`). Its `archive --json` shapes match 1.14.3. Its rules are older, which is the point of delegating: `scenario-drop` archives, and `removed-gone` is refused. In human mode a refusal still exits 0 (`exit-human.txt`), while `--json` exits 1, so the plugin always uses `--json`. `skip-specs-ok` (also in 1.14.3) is `--skip-specs`: no `totals`, `specsUpdated: false`, main spec untouched.

`archive-1.4.1/unknown-json/` is 1.4.1 rejecting the flag: `error: unknown option '--json'`, exit 1, empty stdout (`npx`'s npm notice lines removed from `stderr.txt`). It is the real "non-zero exit with no JSON" case for the parser.

## Archive folder names and existing targets, per release (`archive-<version>/existing-target-*`, `already-dated-name`)

Captured by `scripts/capture-archive-fixtures.py` on 1.3.1, 1.4.1, 1.5.0, 1.6.0, 1.7.0, 1.8.0, 1.14.3, 2.1.0, 2.1.1 and 2.2.0, under `TZ=Pacific/Kiritimati` (UTC+14), so the local and UTC dates differ. The script refuses to run while they're equal, or if either changes mid-run. Dates are replaced with `<LOCAL_DATE>` and `<UTC_DATE>`; `dates.txt` in each release folder says which is which. Below 1.5 there is no `--json`, so those releases hold the human run only (`archive-human.txt`, and `exit.txt` from it) and no `archive.json`. `archive.js` is byte-identical between 1.3.0 and 1.3.1, and between 1.4.0 and 1.4.1, so 1.3.1 and 1.4.1 stand for their lines.

- `existing-target-utc` / `existing-target-local` pre-create `<UTC date>-c1` / `<local date>-c1`. The one a release refuses shows its date rule: 1.3–1.6 refuse the UTC folder (and archive past the local one), 1.7 onward the local one.
- `already-dated-name` (`2026-01-02-c1`): 1.3–1.6 add a second date; from 1.7 the name is kept.
- `<cap>/main-after-refusal.md` is the main spec after a refused run. On 1.3–1.7 with spec sync it already holds the delta (the specs are written, then the target is refused, in `--json` too); from 1.8 it equals `main-before.md`.
- `existing-target-skip-specs` pre-creates both folders, so every release refuses it; nothing is written on any release.
- `existing-target-no-delta` (no delta specs) and `existing-target-already-applied` (a rename already in the main spec) write nothing before the refusal. On 1.3–1.6 the already-applied case is refused by the merge, not the target.

`ArchiveMergeContractTest` and `ArchiveRulesContractTest` replay these against the plugin's `ArchiveRules`.

## `bulk-archive-template/<version>/` — the bulk-archive workflow's archive-target and order lines

Captured by `scripts/capture-bulk-archive-template.py` from the released `dist/core/templates/workflows/bulk-archive-change.js`, for 1.3.0 (the first release with the workflow), 1.7.0, 1.8.0, 1.13.0, 1.13.1, 1.13.2 and 2.2.0. Bulk archive is an agent workflow, so the CLI can't be run to show what it does with an existing or shared target; the template's text is the evidence, and CI has no package cache, so the lines are committed (`collision.txt`, `version.txt`). Through 1.13.0 the template fails a change only at move time ("If archive target exists, fail that change but continue with others"). 1.13.1 adds step 3d: an existing target, or two selected changes resolving to the same one, are `Blocked` with `Archive directory already exists` before any spec is written. 1.3.0 dates every name; 1.7.0 keeps a name that already starts with a date. `BulkArchiveTemplateContractTest` pins both sides of each boundary.

`order.txt` holds the lines that set the selection and the order: every release says "1+ works", applies conflicting changes "in chronological order (older first, newer overwrites)", and dates each change by creation in its example ("Checking add-rest-api (created 2026-01-10)"). Bulk Archive follows these rules; the test fails if a release changes them.

`selection.txt` holds the selection and confirmation lines: every release says "Do NOT auto-select", offers "All changes", warns about an incomplete change as "add-verify-skill: 1 incomplete artifact, 3 incomplete tasks" ("No tasks" when there are none), and asks "Archive all N changes", "Archive only N ready changes (skip incomplete)" or "Cancel", making clear incomplete ones are archived with warnings. From 1.7.0 it spells out the routing (Cancel archives nothing; ready-only records the rest as Skipped), from 1.13.1 Blocked changes stay Failed rather than Skipped, and from 1.13.2 the selection shows each change's task status. Bulk Archive's selection and question follow these lines, and `BulkArchiveReadinessTest` checks its warning line against the template's.

## `1.14.3/status-template-artifacts/` — the CLI's status for a change holding the plugin's templates

`change/` is a change whose `proposal.md`, `design.md` and `tasks.md` were generated by the plugin's own `TemplateProvider` (the files the built-in Propose used to write), plus one real delta spec. `status.json` is `openspec status --change c --json` from 1.14.3 on it (isolated `HOME`/`XDG_*`, paths as `/fixture`): every artifact `done` and `isComplete: true`, because upstream decides done-ness by file existence alone. The plugin must pass that through unchanged, and only hint that design and tasks still look like templates.

## `1.14.3/status-propose-upstream-set/` — the CLI's status for what the built-in Propose now creates

`change/` is what `ScaffoldingService.createChange` writes after `trust-cli-artifact-status`: `.openspec.yaml`, `proposal.md` (from the plugin's `TemplateProvider`) and an empty `specs/` (the `.gitkeep` only keeps the folder in git). `status.json` is `openspec status --change c --json` from 1.14.3 on it: proposal done, specs and design ready, tasks blocked on both, `isComplete: false`.

## `1.14.3/validate-renamed/` and `1.3.0/validate-renamed/` — how validate treats rename-only and unpaired renames

Real `openspec validate c1 --json` (isolated `HOME`/`XDG_*`; 1.3.0 via `npx -y @fission-ai/openspec@1.3.0`) on four deltas against the same main spec (`main-spec.md`, `delta.md` per case): `bare-only` (a RENAMED section with only `FROM: Works` / `TO: Working`), `bare-beside-added`, `unpaired-only` (a header-form `FROM:` with no `TO:`), and `unpaired-beside-added`. Both CLIs reject bare-only and unpaired-only ("Delta sections … were found, but no requirement entries parsed" and "Change must have at least one delta") and accept bare-beside-added, ignoring the bare lines. Unpaired-beside-added is accepted by 1.3.0 and refused by 1.14.3 ("RENAMED FROM: "Works" has no matching TO: line…", added in 1.13.1). `bare-file-beside-valid-file` puts the bare-only delta in `specs/demo` beside a valid ADDED delta in `specs/other` (`other-delta.md`): both CLIs report only the per-file "no requirement entries parsed" error on `demo/spec.md`, with no "at least one delta" error, the case that tests the per-file rule on its own.

## `<version>/ai-tools.json`, `<target>/init-help.txt` and `1.14.3/detect/` — the CLI's AI-tool registry and tool detection

Captured by `scripts/capture-ai-tools-fixtures.py`. No CLI command lists the tools, so the script installs each published CLI from 1.3.0 into a scratch prefix and dumps `AI_TOOLS` and `TOOL_ID_ALIASES` from `dist/core/config.js` as `{"version", "tools", "aliases"}`. It keeps a dump only where the registry changed from the previous version (1.3.0, 1.4.0, 1.6.0–1.12.0, 1.13.1, 1.14.0) and always for the target (`openspecTargetVersion`, now 1.15.0, whose registry equals 1.14.3's); a version without a file has the registry of the nearest earlier one that has one. The plugin's tool records must equal the target's (`AiToolRegistryContractTest.TARGET` reads `gradle.properties`), and each tool's first CLI version is the first dump holding the id the plugin passes. `windsurf` is an id up to 1.6.0, and from 1.7.0 an alias for `devin`.

`init-help.txt` is `openspec init --help`, the CLI's own list of `--tools` ids, captured for 1.14.3 and for 1.15.0 (identical). The `detect/` cases stay at 1.14.3: the 1.15.0 run produced byte-identical results, so they weren't duplicated.

Each `detect/<case>/` is a project built by real `openspec init --tools …` runs (the `*-from-1.6` cases with CLI 1.6.0, for the directories tools used before) or by hand for edge cases (`bare-github`, `hermes-file`, the unmarked `.agents` roots). `detected.json` is what upstream's own `getAvailableTools` (`dist/core/available-tools.js`) returned for it. `layout.json` lists every file under the project and the isolated `HOME`, except the `openspec/` tree and the CLI's XDG state. Content is kept for `.openspec-target` ownership markers and, in generated `SKILL.md` files, only for the lines naming a skill (`$openspec-…` or `/openspec-…`), which is what upstream reads to infer an unmarked shared root's owner; other files are empty. All runs use an isolated `HOME`/`XDG_*`.


**1.x release boundaries** (captured 2026-11-27, `CAPTURE_VERSIONS=<v> CAPTURE_CASES=<cases>`): layouts on the releases either side of each change in 1.x detection, which `AiToolDetectionContractTest` replays with the release passed. In each, the first release is before the change and the second is from it:

| Layout | Releases | Verdicts |
|---|---|---|
| `kimi-dir-only` (`.kimi/` alone) | 1.3.1 / 1.4.0 (also 1.6.0, 1.7.0) | none / `kimi` |
| `devin-dir-only` | 1.6.0 / 1.7.0 | none / `devin` |
| `kimi-code-dir-only` | 1.6.0 / 1.7.0 | none / `kimi` |
| `codex-config-only` (a bare `.codex/`) | 1.7.0 / 1.8.0 (also 1.17.0) | `codex` / none |
| `builtin-add-codex-list-on-empty` (a marker alone) | 1.7.0 / 1.8.0 | none / `codex` |
| `agents-generic-skill-by-hand` | 1.7.0 / 1.8.0 | none / `agents` |
| `agents-workflows-only` | 1.10.0 / 1.11.0 | none / `antigravity` |
| `zed-dir-beside-codex` | 1.10.0 / 1.11.0 | `codex` / `codex`, `zed` |
| `amp-dir-only`, `gsd-dir-only` | 1.13.2 / 1.14.0 | none / `amp`, `gsd` |

Other cases:
- `amp-files-from-1.14`: Amp's files as 1.14.3 writes them, read by 1.13.2, which has no Amp. The verdict is `agents`, for detection and set-up alike.
- `aider-desk-skills`: a 2.1 tool. 1.7.0, 1.8.0 and 1.17.0 detect nothing. 2.1.0, 2.1.1, 2.2.0 and 2.3.0 (captured 2026-12-10) detect `aider-desk` from the empty folder and set up nothing (`configured.json` `[]`); by upstream's source (`available-tools.js:48-49`, not a capture), a tool list naming another tool hides it, since an unlisted tool's skills folder then counts only with an OpenSpec skill in it.
- **Set-up boundaries** (`configured.json`, replayed by `ConfiguredToolsContractTest` on every release with captures):
  - `claude-commands-only`: commands with no skills are set up on 1.7.0, not on 1.6.0.
  - `antigravity-legacy-workflows-only`: Antigravity's old `.agent/workflows` are set up on 1.17.0, not on 1.11.0 or 1.14.3.
  - `antigravity-legacy-skill-beside-agents-owner` (1.10.0, 1.11.0, 2.0.0, 2.1.0, 2.1.1, 2.2.0, 2.3.0): an old-folder skill beside an `.agents` folder that `agents` owns. Set up on every capture, so not a boundary. On 2.x the tool list names only `agents`: Antigravity is set up through its own old `.agent/skills` folder, which `skillDirsForTool` always searches.
- `agents-empty-dir`, `agents-unmarked-generic` and `minimax-global` were also captured on 1.7.0 or 1.8.0. Two cases exist only from 1.8.0, because `init --tools agents` and `minimax-code` arrived then.

The 1.x registry dumps from 1.3.0 to 1.17.0 are compared tool by tool against `AiToolRegistry.asOf1x` (`AiToolRegistryContractTest`), reading 1.6's `windsurf` id as `devin`. Only five tools changed shape within 1.x: kimi and devin (1.7.0), codex and agents (1.8.0), and antigravity (1.11.0).

## `1.14.3/errors/` — failure output the CLI response reader is tested against

Captured by `scripts/capture-error-fixtures.py` from the installed CLI 1.14.3. Each case is `<case>.stdout`, `<case>.stderr` and `<case>.exit`. Every run uses an isolated `HOME`/`XDG_*` under one temp dir and the environment the plugin gives the CLI (`OPENSPEC_TELEMETRY=0`, `NO_COLOR=1`, `FORCE_COLOR=0`, `OPENSPEC_NO_UPDATE_CHECK=1`), except the coloured `update` case. Temp paths are `/fixture`, and `config list`'s anonymous id is a zero UUID. Most `--json` failures exit 1 with a `status: [{severity, code, message, target?, fix?}]` envelope on stdout and empty stderr.

| Case | Run from | Shape |
|---|---|---|
| `validate-noroot`, `list-noroot` | an empty dir, no stores registered | `no_openspec_root` envelope (`list` also has `root: null`) |
| `validate-noroot-withstores`, `list-noroot-withstores` | an empty dir, one store registered | the same failure under the code `no_root_with_registered_stores`, with a `fix` |
| `validate-unknown` | a root | `unknown_item` |
| `show-error` | a root, change without `proposal.md` | `show_error` |
| `status-unknown`, `status-badyaml`, `instructions-unknown-artifact` | a root | `change_error`, whatever the cause |
| `archive-unknown` | a root, `archive nosuch --yes --json` | `{archive: null, root, status: [archive_change_not_found]}` |
| `doctor-store-missing-root` | a root, `doctor --store <id> --json` after the store's `openspec/` was removed | top-level `unhealthy_store_root` with `fix`, exit 1 (the Store Doctor action's command) |
| `store-doctor-missing-root` | the same, `store doctor <id> --json` | **exit 0**, top-level `status: []`, the error nested in `stores[].openspec_root.status` (the store listing's command) |
| `update-fail` | an empty dir, `update` | text only: exit 1, empty stdout, `✖ Error: …` on stderr |
| `update-legacy-pending-plain`, `update-legacy-pending-ansi` | the same seeded legacy project (`init --tools cursor .` plus three `.cursor/commands/openspec-*.md`), each with its own fresh global state | the legacy-cleanup block. The `-ansi` run sets `FORCE_COLOR=1` and no `NO_COLOR`; with its escape sequences removed it equals `-plain` byte for byte, and they wrap the anchored `Files to remove` line |
| `config-list-default` | fresh global config | `{featureFlags, profile: "core", delivery}`, **no `workflows` key** |
| `config-list-custom` | after `config set profile custom` and `config set workflows '[…]'` | adds `workflows: [...]` |

Each legacy variant has its own global state because the first `update` also migrates the global config and prints that, which a second run would not.

## `1.15.0/errors/` and `1.3.1/errors/`: why the Browse preview can't show a change's deltas

These are only the two `show <name> --type change --json` cases, the Browse preview's exact args (`ChangeDeltaModel.changeShowArgs`). They come from `scripts/capture-error-fixtures.py`, under the same isolated environment as `1.14.3/errors/`; only those cases are kept from each run. For 1.3.1, run the script with `OPENSPEC_BIN="npx -y @fission-ai/openspec@1.3.1"` and `npm_config_cache` outside the isolated HOME. The run stops at the store cases, which 1.3.1 lacks, after both `show-change` cases have been written.

| Case | 1.15.0 | 1.3.1 |
|---|---|---|
| `show-change-missing` (a renamed or deleted change) | exit 1, `show_error` envelope `Change "nosuch" not found at …/proposal.md` | exit 1, empty stdout. Stderr is `Warning: Ignoring flags not applicable to change: scenarios`, then `✖ Error: Change "nosuch" not found at …` |
| `show-change-noproposal` (a change with no `proposal.md` yet) | exit 1, `show_error` envelope `… has no proposal.md yet. Run "openspec status --change noproposal" …` | the same as missing: 1.3.1 doesn't distinguish the two |
| `show-change-good` (a change with a proposal and no deltas) | exit 0, the change object, empty stderr | exit 0, the change object; stderr still carries the "Ignoring flags" warning |

The "Ignoring flags" warning is printed on success too (1.3.1, 1.5.0), so it is never the reason for a failure.

## `1.15.0/update-dry-run/` and `1.14.3/update-dry-run-unknown-option` — the update preview's plans

Captured by `scripts/capture-update-dry-run-fixtures.py`. Re-run it after a CLI upgrade; it writes `<version>/update-dry-run/`, and with `--older` (and `OPENSPEC_BIN="npx -y @fission-ai/openspec@1.14.3"`) the single older-CLI case. Every case starts from a fresh project and a fresh isolated `HOME`, with `XDG_*` unset (so the global config resolves under that HOME), `CI=1` and `OPEN_SPEC_INTERACTIVE=0`, stdin closed, and npm's cache outside HOME. The script hashes the project and HOME before and after each dry run and stops if anything changed, so every capture is also proof that the dry run writes nothing. Paths: the project is `/fixture/demo-project`, HOME is `/fixture/home`. Each case has `<case>.json` (stdout), `<case>.exit` and, when non-empty, `<case>.stderr`.

| Case | Setup | Captured result |
|---|---|---|
| `up-to-date` | `init --tools claude .`, then a real `update` | exit 0; three empty arrays |
| `first-run-global-config` | as `up-to-date`, then delete `~/.config/openspec/config.json` | one `add ~/.config/openspec/config.json` with `tool:"openspec"`: the global config migration, outside the project |
| `stale-skills` | `init --tools claude .` with CLI 1.14.3, a real 1.15 `update`, then re-scaffold with 1.14.3 | `update` entries for the claude skills |
| `legacy-pending` | `up-to-date`, then `init --tools cursor .` and three hand-placed `.cursor/commands/openspec-{proposal,apply,archive}.md` | a `legacy-artifacts` note and no deletes |
| `legacy-pending-force` | the same, with `--dry-run --force --json` | three in-project `delete` entries with `tool:"openspec"`; still read-only |
| `windsurf-move` | `up-to-date`, then `init --tools devin .` and `mv .devin .windsurf` | a `legacy-tool-directories` note, 12 deletes and 12 adds for devin |
| `read-only-failure` | `stale-skills` with one `SKILL.md` made read-only | exit 0; `failures:[{tool:"claude",error:"EACCES…"}]`; the read-only file is left out of `changes` |
| `no-openspec-dir` | an empty folder | **exit 1**; empty arrays plus `status:[{severity:"error",code:"update_error",…}]` |
| `json-without-dry-run` | `up-to-date`, run with `--json` only | **exit 1**, empty stdout, stderr `--json is only available with --dry-run.` |
| `1.14.3/update-dry-run-unknown-option` | `up-to-date` on CLI 1.14.3 | **exit 1**, empty stdout, stderr `error: unknown option '--dry-run'` |

Consumed by `UpdatePlanContractTest`, the update preview service tests and the legacy-cleanup flow tests.

## `<version>/config-list/` — the workflow profile, as stored and as installed

Captured by `scripts/capture-profile-workflows.py VERSION CASE…` (it reproduces the hand-made 1.15.0 files byte for byte). Real CLI runs, each in a fresh isolated `HOME` and `XDG_*`, `CI=1` and stdin closed, into an empty project folder: one with `openspec/` in it makes `init` migrate the global config. Where a case needs one, a hand-placed `$XDG_CONFIG_HOME/openspec/config.json` sets it up. The script fails rather than writing a fixture when `init` fails, writes anything but `<id>.md` under `.claude/commands/opsx/`, installs a different number of skills than commands, or `config list --json` doesn't report the case's input. Each case has four files:
- `<case>.json`: `openspec config list --json`, which reports the **stored** `profile` and `workflows`;
- `<case>.txt`: the human `openspec config list`;
- `<case>.installed.txt`: the workflows `openspec init --tools claude .` actually installed, one per line, from `.claude/commands/opsx/`. **This is the oracle for the plugin's workflow resolution.**
- `<case>.version`: `openspec --version`.

| Case | Config | `--json` workflows | Installed |
|---|---|---|---|
| `fresh` | none | absent (`profile: core`) | propose, explore, apply, update, sync, archive |
| `stale-core` | `{"profile":"core","workflows":["propose","explore","apply","archive"]}` | the stored four | the six core workflows. Upstream ignores a stored list unless the profile is `custom` |
| `custom-archive-no-sync` | `{"profile":"custom","workflows":["propose","apply","archive"]}` | the stored three | the three plus `sync` (the 1.10+ rule: archiving needs sync) |

Two upstream quirks show here, recorded internally and never filed upstream:
- `config list --json` reports the stored list, not the effective one;
- even the human output's "Profile settings" line leaves out the `sync` that custom archiving pulls in.

On the other releases, each side of a boundary:

| Release | Cases | Shows |
|---|---|---|
| 1.3.1 | `fresh`, `stale-core` | four core workflows |
| 1.4.0, 1.4.1 | `fresh` | five: `sync` from 1.4.0 |
| 1.5.0 | `fresh`, `custom-update-archive` | five; `[propose, update, archive]` installs only `archive` and `propose`: init installs only ids it has a template for, and `update` has none before 1.6.0 |
| 1.6.0 | `fresh`, `custom-update-archive` | six: `update` from 1.6.0, now installed from the custom list too |
| 1.9.0 | `custom-archive-no-sync` | the stored three, no `sync` |
| 1.10.0 | `custom-archive-no-sync`, `custom-bulk-archive-no-sync` | `sync` added for `archive` and for `bulk-archive` |
| 1.15.0 | also `custom-bulk-archive-no-sync`, `unknown-profile` (`{"profile":"team"}`), `custom-misspelled-id` (`[propose, porpose, apply]`) | an unknown profile installs the core six, though the human output says `workflows: (none)`; a misspelled id installs nothing |

For a core profile, the human output's `workflows: … (from core profile)` line prints `CORE_WORKFLOWS` in order. `profiles.js`, `init.js` and `skill-generation.js` are byte-identical between 1.3.0 and 1.3.1 and between 1.4.0 and 1.4.1.

Consumed by `ProfileWorkflowsContractTest`, which replays every case through `WorkflowProfileService` with the captured release detected.

## `<version>/profile-migration/` — what `update` does for a missing workflow, with and without a saved profile

Captured by `scripts/capture-profile-migration.py` for 1.17.0, 2.0.0, 2.1.1, 2.2.0 and 2.3.0 (2026-12-10). Each case is a fresh `init --tools claude .` (`--scope project` from 2.1) in a throwaway home with no global config, then the apply skill deleted, then `openspec update .`. Files: `config-before.json` and `config-after.json` (the raw global `config.json`, or `absent`), `update.stdout`, and `skills-after.txt` (the OpenSpec skill folders left).

| Case | Before update | 1.17.0 | 2.0.0 to 2.3.0 |
|---|---|---|---|
| `unsaved` | no `config.json` | "Migrated: custom profile with 6 workflows": the leftover `/opsx:apply` command still counts as installed, so apply is kept and regenerated | "Migrated: custom profile with 5 workflows": a custom profile without apply is saved, and apply is not restored |
| `saved-core` | `openspec config profile core` | apply is regenerated | apply is regenerated |
| `machine-unsaved` (2.1.1, 2.2.0, 2.3.0) | no `config.json`; `init --scope global`, apply deleted from `~/.agents/skills` | not captured (no machine scope before 2.1) | apply is regenerated and no config is saved: the migration scans only the project's tools |

For project-scoped skills the migration runs on every captured release; only what counts as installed differs. Machine-wide skills are refreshed from the default profile. Consumed by `MissingWorkflowContractTest`: the plugin reads "a profile is saved" from the raw file, as upstream's `computeProfileMigration` does, because `config list --json` fills in `profile: core` when none is saved.

## `<version>/workflows.json`: upstream's workflow set (every release from 1.3.1)

Upstream's exported `CORE_WORKFLOWS` and `ALL_WORKFLOWS`, in upstream's order, as `{cliVersion, core, all}`, on every cached release from 1.3.1 to 2.2.0. Captured by `scripts/capture-workflow-ids.py` (`CAPTURE_VERSION=<v>` uses the shared scratch cache). The CLI has no command that prints them (`config set workflows` accepts any value without validating, and `config profile` is interactive), so the script loads the installed package's own `dist/core/profiles.js` with `node`. It fails rather than writing a guess if the exports move, and the standalone binary can't be used, since it has no JS to load. `CoreWorkflowsContractTest` checks the plugin's core set and full set against every captured release, `WorkflowParityContractTest` checks the plugin's workflow-gated actions against each release's `all`, and both fail when a release in their floor is missing. Capture the new release on every CLI bump.

## `1.15.0/instructions/`: artifact instructions for the regeneration note

These are real CLI 1.15.0 runs in a fresh isolated `HOME` and `XDG_*` environment with `OPENSPEC_TELEMETRY=0`. The project was created with `openspec init --tools none`, then `openspec new change demo`, with a filled `proposal.md` written by hand. The captures are:

- `instructions-design.json`: `openspec instructions design --change demo --json`, a single-file artifact (`design.md`) that depends on `proposal`.
- `instructions-specs.json`: `openspec instructions specs --change demo --json`, the glob artifact (`specs/**/*.md`).

The project root is sanitized to `/fixture/demo-project`. `RegenerationNotePromptTest` reads these, along with every older `instructions-*.json`, to prove that a blank note leaves the prompt byte-identical. It also checks that a noted single-file Direct API prompt carries the current file. To re-capture, repeat the steps above with the new CLI version.

## `1.16.0/` — the target: parity corpus, registry, workflows, instructions, standalone version, and 1.16's two new validate behaviours

Real CLI **1.16.0** captures (npm `@fission-ai/openspec@1.16.0`, released 2026-10-30), each under a fresh isolated `HOME`/`XDG_*` with `OPENSPEC_TELEMETRY=0`, with machine paths sanitized to `/fixture`.

- `validate-parity-corpus.json` / `validate-parity-corpus-strict.json`: the "Durable next-generation capture" recipe above. Default 12/13 valid, strict 8/13. Apart from `durationMs`, both are identical to the `1.15.0/` twins, including the pinned `nameless-change` strict divergence.
- `version.txt`: bare `1.16.0` from the npm install. `TargetVersionSingleSourceTest` requires it, with the twins, for the target.
- `ai-tools.json` and `init-help.txt`: `CAPTURE_VERSIONS=1.16.0 scripts/capture-ai-tools-fixtures.py`. Identical to 1.15.0's apart from the version (50 tools, same aliases). The `detect/` cases equal `1.14.3/detect/`, so they aren't duplicated.
- `workflows.json`: `scripts/capture-workflow-ids.py`. The `core` (6) and `all` (12) sets equal 1.15.0's.
- `instructions/instructions-design.json` and `instructions-specs.json`: the `1.15.0/instructions/` recipe. Design is identical to 1.15.0's. Specs adds exactly one bullet, "Every scenario MUST have a WHEN/GIVEN step (its trigger) and a THEN step (its outcome)…". `RegenerationNotePromptTest` checks that the added lines reach the prompt.
- `standalone/version.txt` and `standalone/version-cmd.txt`: from 1.16.0 the release ships archives rather than a bare binary. Source: `openspec-darwin-arm64.tar.gz` from the v1.16.0 GitHub release, checked against the release's `SHA256SUMS` (`51e9298489a86718e32433ddffbb6d4a29ee9da992bf3bcfaa29a664ec7b4cc2`). The `openspec` binary inside was run with a PATH that has no Node. `--version` prints a bare `1.16.0` (read by `CliDetectionServiceTest`'s standalone cases); `version` prints `OpenSpec 1.16.0 (standalone)` and is kept for provenance only.
- `validate-change/step-warning-change.{json,exit}` and `step-warning-change-strict.{json,exit}`: `openspec validate step-warning-change --type change --json`, without and with `--strict`. The input project is committed beside them as `validate-change/step-warning-project/`, so a built-in validator mirror can be fed the same input. The change adds one requirement whose scenario has a WHEN step and an AND step but no THEN step. Default: `valid: true` with one WARNING ("… is missing a THEN step …"), exit 0. Strict: `valid: false` with the same WARNING, exit 1. `Validate116ContractTest` reads both.
- `explore/`, `update/` and `workflow-invocations.json`: `scripts/capture-explore-fixtures.py` and `scripts/capture-workflow-invocations.py`. `ExploreInstructionsTest` and `WorkflowInvocationContractTest` read the copies for `openspecTargetVersion`; `ExplorePathsContractTest` replays every release's `explore/` listings (see "Explore listings across releases"). Apart from the `generatedBy: "1.16.0"` stamp in the generated skills, every file equals 1.15.0's.
- `errors/validate-unparseable-config.*` and `errors/validate-unreadable-config.*`: `scripts/capture-error-fixtures.py` (cases added for 1.16). `validate --all --json` in a project whose `openspec/config.yaml` is invalid YAML, or mode 000. Both exit 1 with an item-less `status` envelope (`unparseable_config` / `unreadable_config`) carrying a `fix`. `Validate116ContractTest` checks they read as an error response and never as a pass. The `-change` and `-strict` variants run `validate good --type change --json` (and with `--strict`) on the same project. They are byte-identical to the `--all` captures, because the CLI checks the config before it splits by target; the contract test asserts that, which is what lets the routing tests use either. The script's other cases were identical to the latest earlier capture (`1.15.0/errors/` or `1.14.3/errors/`) apart from version strings, including the no-root store-suggestion envelope, so only these cases are committed.
- `parity-corpus/openspec/specs/inline-backtick-req/spec.md` and `spec-structure/inline-backtick-req.show.json`: a single-line triple-backtick span (`` ```npm test``` ``) is inline code, not a fence, per CommonMark. Captured with `openspec show inline-backtick-req --json --type spec` in an isolated project (`root.path` sanitized to `/fixture`). Two requirements, one scenario each. `SpecParserCliStructureContractTest.inlineBacktickCorpusMatchesCaptured116Cli` checks the parser against it. The corpus is kept apart from the 1.6.0 corpus, which has no 1.16 capture and must not gain one.

To re-capture, regenerate in the same isolated way. Never hand-edit a capture; if the CLI's output changes, re-capture and fix the tests.

## `1.17.0/` — the target: the unchanged surfaces, pinned by real captures

Real CLI **1.17.0** captures (npm `@fission-ai/openspec@1.17.0`, released 2026-11-09), each under a fresh isolated `HOME`/`XDG_*` with `OPENSPEC_TELEMETRY=0`, with machine paths sanitized to `/fixture`. Every script ran through the installed package file (`OPENSPEC_BIN` set to its `bin/openspec.js`, or `node` plus that file), not `npx`, so no package-cache path reaches a fixture. 1.17.0 changes only how `openspec update` cleans up old generated files, and every capture below confirms that the parsed surfaces are unchanged.

- `validate-parity-corpus.json` / `validate-parity-corpus-strict.json`: the "Durable next-generation capture" recipe above. Apart from `durationMs`, both are identical to the `1.16.1/` twins.
- `version.txt`: bare `1.17.0` from the npm install.
- `ai-tools.json`, `init-help.txt` and `detect/`: `CAPTURE_VERSIONS=1.17.0 scripts/capture-ai-tools-fixtures.py`. Identical to 1.16.1's apart from the version.
- `workflows.json`: `scripts/capture-workflow-ids.py`. Identical to 1.16.1's apart from `cliVersion`.
- `instructions/instructions-design.json` and `instructions-specs.json`: the `1.15.0/instructions/` recipe. Byte-identical to 1.16.1's.
- `explore/`, `update/`, `explore-context/`, `workflow-invocations.json` and `update-dry-run/`: `scripts/capture-explore-fixtures.py`, `scripts/capture-workflow-invocations.py`, `scripts/capture-explore-context-fixtures.py` and `scripts/capture-update-dry-run-fixtures.py`. Apart from the `generatedBy: "1.17.0"` stamp in the generated skills and `cliVersion`, every file equals 1.16.1's. The update-dry-run cases' seeded legacy files are hand-written, so they match no released file fingerprint and 1.17 plans them exactly as 1.16.1 did.

1.16.1's `behaviours/` positive controls have no 1.17.0 twin, because validation is unchanged.

### `1.17.0/update-dry-run/`: 1.17's cleanup of files an earlier release left

`scripts/capture-update-dry-run-fixtures.py`, with the installed 1.17.0 package as the CLI under test. Each case is seeded by an older CLI through `npx`. The script's longest-first sanitizing keeps macOS's `/private` prefix out of every capture.

- `legacy-unedited`: a project set up by 0.12.0 for `claude` (`LEGACY_BIN`), untouched. The plan deletes the legacy files (`.claude/commands/openspec/*.md`, `openspec/AGENTS.md`) with `tool: "openspec"` and has **no** `legacy-artifacts` note. 1.17 removes unedited legacy files without `--force`; 1.16.1 only noted them.
- `legacy-one-edited`: the same project with one line appended to `.claude/commands/openspec/apply.md`. Cleanup is all-or-nothing, so the plan has only the `legacy-artifacts` note and no changes.
- `legacy-one-edited-force`: the same project with `--dry-run --force`. It lists the cleanup, and is byte-identical to `legacy-unedited`.
- `earlier-release`: Antigravity set up by 1.6.0 (`FORMER_ROOT_BIN`, former root `.agent/`), then `config set delivery skills`. The old `.agent/workflows/opsx-*.md` files reach 1.17's sweep and are deleted with `tool: "earlier-release"`. The old skills move to `.agents/` under `tool: "antigravity"`.

`UpdatePlanContractTest`, `UpdatePreviewModelTest`, `UpdatePreviewDialogTest` and `UpdateCleanupVerificationTest` read these. The legacy cleanup's deletes carry `tool: "openspec"` in every forced plan captured (1.15.0 and 1.17.0), which is how the cleanup flow tells them from other deletes.

## CLI 2.x captures: how they are made

Every 2.x file below was written by a script, never by hand. Each script installs the release into a scratch npm prefix through `scripts/lib/openspec_capture.py` (never `npx`, never the developer's global CLI), runs it under an isolated `HOME`/`XDG_*` with telemetry off, `OPEN_SPEC_INTERACTIVE=0` and stdin closed, and refuses to write a file that still holds the scratch path, the temp directory or the real HOME. Project paths become `/fixture/demo-project` and HOME paths `/fixture/home`. CLI 2.1.x needs Node 22.20 or newer, and 2.1.0 installs skills by cloning the upstream repository, so it needs Git and network access; the scripts check both first.

On 2.1.0 and later a plain `init --tools` installs skills for the whole machine. Every capture that means "set up this project" therefore passes `--scope project`; the cases that mean "the machine-wide default" say so in their name.

| Family | Script |
|---|---|
| `ai-tools.json`, `init-help.txt`, `detect/` | `CAPTURE_VERSIONS=<v> scripts/capture-ai-tools-fixtures.py` |
| `workflows.json` | `OPENSPEC_BIN=<package>/bin/openspec.js scripts/capture-workflow-ids.py` |
| `workflow-invocations.json` | `CAPTURE_VERSION=<v> scripts/capture-workflow-invocations.py` (explore, update, propose, ff and verify; on every release 1.7.0–2.2.0; 1.3–1.6 have no per-tool invocation) |
| `init-hints/<tool>-<delivery>.txt` | `scripts/capture-init-hints.py hints <v> <tools>`: the start hint a real `init --tools <tool>` printed (`(none)` with upstream's reason when it installed nothing) and the files it wrote. 1.3.0 and 1.6.0 print one fixed `/opsx:propose` line for every tool; from 1.7.0 each tool's line is its invocation. On 1.3.0, 1.6.0, 1.7.0, 1.14.0 (the plain-words tools) and 2.0.0 |
| `leftover-commands/` | `scripts/capture-init-hints.py leftover <v>`: a project set up by 1.17.0 (claude, cursor, amazon-q, delivery both, one command edited), then the 2.x `init` and `update`. 2.x removes the generated commands, keeps the edited one, names the skill, and its skills never refer to a command. On 2.0.0 and 2.2.0 |
| `explore/`, `update/` | `OPENSPEC_BIN="node <package>/bin/openspec.js" scripts/capture-explore-fixtures.py` |
| `update-dry-run/` | `CAPTURE_VERSION=<v> scripts/capture-update-dry-run-fixtures.py` |
| `update-migration/` | `CAPTURE_VERSIONS=<v>,... scripts/capture-update-migration-fixtures.py` |
| `version.txt`, `config-list.json`, `errors/init-*`, `home-state/projects.json`, `validate-parity-corpus{,-strict}.json`, `instructions/instructions-{design,specs}.json` | `scripts/capture-cli-generation.py <v>...` |
| `help/` (every supported line, not only 2.x) | `scripts/capture-help-sweep.py` |
| `fingerprints/vectors.json`, and `src/main/resources/openspec/released-skill-fingerprints.txt` | `CAPTURE_VERSION=<v> scripts/capture-released-fingerprints.py` (`--vectors-only` leaves the resource alone) |
| `skill-2x/init-texts.json`, and `src/main/resources/openspec/released-2x-skill-fingerprints.txt` | `scripts/capture-2x-skill-fingerprints.py 2.0.0 2.1.0 2.1.1 2.2.0`: the fingerprints of every shared skill text each 2.x release's own renderer produces (2.0.0: every workflow-subset rendering), checked against a real `init` of each release under the core profile and every workflow (and on 2.0.0 a custom `propose`/`explore` profile), whose texts are kept. 2.1.0's `init` downloads its skills from the repository at its tag, so this is where they meet the renderer |
| `skill-spots/` | `CAPTURE_VERSION=<v> scripts/capture-skill-spot-verdicts.py` |
| `skills-scope/`, `errors/init-home-global.*`, `errors/init-scope-project-no-tools.*`, `errors/init-no-git.*` (2.1.0) | `CAPTURE_VERSIONS=<v> scripts/capture-skills-scope.py` |
| `store-root/` | `CAPTURE_VERSIONS=<v>,... scripts/capture-store-root.py` |
| `preset-download/` | `CAPTURE_VERSIONS=2.3.0,2.4.0,2.4.1 scripts/capture-preset-download.py` |
| `config-schema-default/` | `CAPTURE_VERSIONS=1.3.0,1.5.0,1.13.0,1.13.1,2.2.0,2.3.0,2.4.0,2.4.1 scripts/capture-config-schema-default.py` |

### Configured tools and the tools 2.1 added

Each `detect/<case>/` also has `configured.json`: what upstream's own `getConfiguredTools` (`dist/core/shared/tool-detection.js`) counts as set up there, which `ConfiguredToolsContractTest` holds the plugin's set-up status to on 1.6.0, 1.7.0, 1.17.0, 2.0.0, 2.1.0 and 2.1.1. The 2.1 dumps' `ai-tools.json` gain `agentsByProjectFolder`: the tools sharing an installer project folder (Trae and Trae CN, Qoder and Qoder CN, Zencoder and Zenflow), of which configured detection counts only the first when the tool list names none.

Cases for 2.1.0 and later: `goose` (a link folder), `fx` (reads `.agents/skills`), `openclaw` (skills folder `.`), `astrbot` (`data`), `minimax-project` (MiniMax Code's project `.minimax`), and `trae`, `trae-cn`, `qoder`, `qoder-cn` each set up alone, plus `trae-unlisted` and `qoder-unlisted`, set up by 1.17.0, which writes no tool list. `amazon-q-from-1.17` (1.17.0 and later) is Amazon Q set up by 1.17.0: detected there, and by no 2.x release.

`own-files-links-removed` (2.0.0 and later) is `init --tools claude` with `.claude/skills` then removed (the script's `rmtree` step) and the folder kept: the list still marks Claude `own-files`, so it is detected but not set up. `OpenSpecTargetListContractTest` exempts it from its "list equals verdict" check, like the `builtin-add-*` cases.

`1.6.0/detect/` and `1.7.0/detect/` hold only the cases those registries can run (`claude`, `codex`, `kimi`, `antigravity` and the `*-from-1.6` cases), captured with `CAPTURE_VERSIONS=<v> CAPTURE_CASES=<cases> scripts/capture-ai-tools-fixtures.py`, which writes just those cases and leaves the release's registry and help alone. They prove the 1.7 boundary: `.kimi` and `.windsurf` count as set up on 1.6.0 and not on 1.7.0, where Kimi Code and Devin Desktop moved to `.kimi-code` and `.devin`. 1.6.0 still records Devin Desktop as `windsurf`; the tests read it through the alias.

`codex-skills-only-from-1.6` and `antigravity-skills-only-from-1.6` (1.7.0 and 1.17.0) are the 1.6-era Codex and Antigravity set-ups with their commands removed (Codex's HOME prompts by the `home-rmtree` step, Antigravity's `.agent/workflows` by `rmtree`): the older skills folder alone still sets the tool up. `builtin-add-codex-list-on-empty` is also captured on 1.7.0, where it sets up and detects nothing, because the marker rule arrived in 1.8.0. The plugin's 1.x detection follows 1.17 there, so that detection verdict is a `KnownGaps` entry.

### Links in a detection layout

From 2.0, a tool that doesn't read `.agents/skills/` gets one directory link per skill from its own folder into it (`.claude/skills/openspec-explore` → `../../.agents/skills/openspec-explore`). Git never holds a real link: `FixtureNoSymlinkHygieneTest` fails on a link on disk or a mode-`120000` entry in the index. `layout.json` records them as data, in a top-level map present only when a side has links:

```json
{
  "project": {".agents/skills/openspec-explore/SKILL.md": "..."},
  "home": {},
  "links": {"project": {".claude/skills/openspec-explore": "../../.agents/skills/openspec-explore"}}
}
```

The capture walks the tree without following links, so each skill is recorded once, where it really is. A relative target that lands inside the captured tree is recomputed from real paths, because an installer that resolved macOS's `/private/var` differently from `/var` writes a target that climbs through the temp directory. Any other target is kept as written and sanitized (an absolute `/fixture/home/...` target is remapped onto the test's HOME). `FixtureLayout` recreates a layout with each link as a real link, a copy of the target folder, or the plain-text file git writes for a link when `core.symlinks` is off.

### `help/`: the flags each release accepts

`help/<command>.txt` is `openspec <command> --help` and `help/<command>-<sub>.txt` the same for each subcommand the command lists, for the newest patch of every minor from 1.3 (1.3.1, 1.4.1, 1.5.0 … 1.17.0) and for 2.0.0, 2.1.0, 2.1.1, 2.2.0 and 2.3.0. `help/index.json` lists every command asked about, with its exit code and file, or `"file": null` when the release lacks the command. Releases before 1.5 answer an unknown command's `--help` with the top-level help and exit 0, so a help text counts only when its `Usage:` line names the command; 1.3.1 and 1.4.1 record `store`, `workset`, `context` and `doctor` as missing. The 1.4-only `workspace`, `context-store` and `initiative` commands are swept too, and they are captured only under 1.4.1. `HelpSweepContractTest` keeps the record whole. It also pins the facts the plugin gates on:
- `init --scope` exists from 2.1.0, not in 2.0.0 or 1.17.0;
- the coordination commands exist only in 1.4.x;
- `doctor` exists from 1.5.0.

`CliFlagTableContractTest` holds the plugin's command and flag table (`util/CliFlags`) to these captures. `CliArgsVersionMatrixTest` resolves every command line the plugin can build against each release, and checks it against that release's help.

### `detect/builtin-add-*`: what Manage AI Tools' add without the CLI leaves

These cases (1.17.0, 2.0.0, 2.1.0 and 2.1.1) record what the add leaves in a project, judged by the real CLI:
- `builtin-add-cursor-beside-claude`: a set-up Claude project plus `.cursor/`, so both are detected.
- `builtin-add-codex-list-on-empty`: the single-id list `codex` on an empty project, so Codex is detected.
- `builtin-add-codex-folder-beside-claude` (2.x only): `.agents/skills/` alone beside Claude. Codex is **not** detected, which is why the add refuses Codex on a 2.x project.

`BuiltInAddContractTest` holds the plugin's decision to these verdicts, and `OpenSpecTargetListContractTest` exempts them from its "list equals verdict" check, because Cursor is detected from its folder, not the list.

### `fingerprints/`: upstream's "released file" check

On 2.x, upstream reads a shared folder's wording only when a skill file is exactly one a release generated. It hashes a normalized copy of the file and looks it up in `RELEASED_GENERATED_FINGERPRINTS`. The plugin ships that set as `src/main/resources/openspec/released-skill-fingerprints.txt` and ports the normalization. `fingerprints/vectors.json` (2.0.0 and 2.1.1) records, from upstream's own functions:
- `set`: the set's size and the sha256 of its sorted lines. It is 2,867 entries and the same digest in both releases. The set covers releases 0.12.0 through 1.16.1 only, so neither 1.17 nor any 2.x CLI counts its own skills as released.
- `cases`: real `openspec-explore` and `openspec-propose` skills from a 1.16.1 `init`, with their normalized text, fingerprint and verdict.
  - **Released:** the skill as written, with a BOM, with CRLF line endings, and with another valid `generatedBy` version (double-quoted, bare or single-quoted).
  - **Not released:** a one-character edit, and a `generatedBy` that isn't a version.
  - **Also not released:** the capturing release's own `openspec-explore`, and a user-written skill.

### `skill-spots/`: what a tool folder's skill spot holds, by upstream's verdict

Each case (2.0.0 and 2.1.1, the same verdicts in both) builds one shape at `.claude/skills/openspec-explore`, with the shared copy at `.agents/skills/openspec-explore/SKILL.md`. It records upstream's own `classifySkillLinkSpot` verdict in `verdict.txt` and the layout in the detect format, links as data.

- **Links:** `link` and `link-target-missing` are both `link`, because upstream compares paths without checking the target exists. `link-elsewhere` and `skill-file-is-link` are `user`.
- **Link text, as git writes it without link support:** `link-text-slash`, `link-text-slash-newline` and `link-text-backslash` are `released`; `link-text-elsewhere` is `user`.
- **Copies:**
  - `copy`, `copy-crlf` and `copy-beside-os-junk` are `copy`;
  - `copy-released` (the real 1.16.1 skill) is `released`;
  - `copy-edited` and `copy-beside-notes` are `user`.
- **Empty:** `empty-folder`, `os-junk-only` and `absent` are `missing`.

`SkillFolderShapeTest` maps each verdict onto the plugin's shape through the table in `SkillSpot`'s javadoc. Only the link cases need link support.

### `skills-scope/`: where an init puts the skills, and the team's recorded choice

From `scripts/capture-skills-scope.py`, on 2.1.0 and 2.1.1 (2.0.0 has only `env-ignored/`). Layouts use the detect format, links as data; `.agents/.skill-lock.json` is recorded by name only, because it holds per-run timestamps.

- **Recorded choice:**
  - `remembered-config.yaml` is the config upstream's own `rememberProjectSkills` writes (`skillsScope: project`).
  - `config-empty.yaml` is `skillsScope:` with no value; `empty-warning.stderr` and `.exit` show upstream warns about it too (it checks only that the key is present).
  - `config-team.yaml` is the input with an invalid value. `team-warning.stderr` and `.exit` hold what `instructions` prints for it (`Invalid 'skillsScope' field in config (must be "project" or "global")`, exit 0), and `team-context.txt` holds the config's `context`, which is still applied.
- **Layouts:**
  - `tools-none/`: `init --tools none --scope project`, the setup wizard's command when no tool is detected. `exit` is 0 and the layout holds no skills on either side.
  - `env-project/`: `OPENSPEC_SKILLS_SCOPE=project init --tools claude`, skills in the project only.
  - `machine-only/`: `init --tools cursor`, the default, skills in the home folder only.
  - `machine-add-keep/` and `machine-add-project/`: Claude added to that project without and with `--scope project`. Without it, the skills stay on the machine and `~/.claude/skills` links appear; with it, the project gets its own copy.
  - `project-add-keep/`: Claude added with no scope to a project-scoped project, which stays in the project.
  - `home-project/`: `init --scope project` in the home folder, accepted. `errors/init-home-global.*` is the default scope refused there.
  - 2.0.0 `env-ignored/`: an init with the variable, byte-identical to one without (the script fails otherwise).
- **Errors:**
  - `errors/init-scope-project-no-tools.*`: `init --scope project` with no `--tools`, not interactive, on a machine-scoped project.
  - 2.1.0 `errors/init-no-git.*`: no Git on `PATH`. The reason is on stdout (`Failed: Claude Code (… Git is needed …)`), only the tool on stderr, and `openspec/` was already written.
- **`setup-notes.json`** (2.1.0, 2.1.1, and 1.17.0 for Hermes only): the `Setup required for <tool>: <note>` lines `init` printed for Hermes and GSD, with `--scope project` and with the default scope. On 2.1, Hermes, which isn't a universal-folder tool, gets no note when the skills went to the machine; GSD gets one either way.
- **`global-data-dir/cases.json`** (every captured release, by `scripts/capture-global-data-dir.py`): each release's own `getGlobalDataDir` under 32 synthetic cases, POSIX and Windows: `XDG_DATA_HOME` set, empty, white space, with a trailing slash, `..` or a relative value; `LOCALAPPDATA` set, empty, unset, white space, with forward slashes, a trailing separator, `..` or a UNC root; XDG over `LOCALAPPDATA`; an empty home. `options` is the call with `{env, platform, homedir}` (from 1.4.0; `null` at 1.3.x, which takes none): real Windows strings, since `path.win32` is plain JavaScript. `defaults` is the call a real run makes (`getGlobalDataDir()`, no options), with the environment and `process.platform` set before the module loads; at 1.3.x its joins stay the host's (POSIX), and on the capture host `os.homedir()` reads `HOME`, so the Windows home lookup (`USERPROFILE`) isn't shown. Cases include separator-only homes and values (`\`, `/`, `//`), three leading backslashes, a UNC root with no share, a drive-relative `C:Local` and a leading `..`. `functionSha256` is the hash of the function's source: one value for 1.3.x and one from 1.4.0 to 2.4.1.
- **`machine-markers.json`:** every path the `skills` installer (its version recorded) checks to call a tool installed on this machine, probed by patching `fs.existsSync` in a fresh `node` under an empty home. Each `home`, `configHome` or `cwd` (project) path is then created alone (after its parent folder) and recorded with the agents it adds and the OpenSpec tools those map to; the `agent` path also needs an `eve` dependency in `package.json` (`requiresDependency`). `absolute` paths are recorded but not tickable. `scripts/capture-machine-homes.py` ships the `cwd` ones as `project` and `projectDependency:<name>` markers. `skipped` lists the tools that map to the `universal` agent, which the CLI's picker never ticks from the machine.

### `init-records/`: when `init` records the team's skills choice (2.4.0, 2.4.1)

From `scripts/capture-skills-scope.py` (`CAPTURE_GROUPS=init-records CAPTURE_VERSIONS=2.4.0,2.4.1`). Each case runs one `init` in a fresh project and `HOME`. It records:
- `args.json`: the arguments, the environment and the setup;
- `before-<config>` and `after-<config>`: the configs before and after the run;
- `init.{stdout,stderr,exit}`;
- `layout.json`: where the skills went.

`cases.txt` lists the cases.

- **Recording (`init --scope project --tools claude`):**
  - 2.4.1 saves `skillsScope: project` and prints `Saved "skillsScope: project". Commit <file> to share this choice with your team.`. It does this with no config (`scope-project`), with comments (`comments`: reformatted, `  #` becomes ` #`), over `global` or an unknown value, into `config.yml` (`config-yml`), and into `config.yaml` when both exist. It also saves `--tools all`.
  - It stays silent when the value already reads `project`: `already`, an alias to `project` (`alias-project`), and an anchored `project` (`anchored-project`).
  - It also saves over `Project` in capitals (`value-capitalised`), beside a nested `skillsScope` (`nested-key`), and into a config that starts with a BOM (`bom`). A quoted `'project'` counts as already saved (`value-quoted`).
  - It prints `Could not save …` for an anchored `global` (`anchor-global`) or list (`anchored-list`), a read-only config (`read-only`), a list root (`list-root`: "The config must be a valid YAML mapping."), and a config linked to a file outside the project (`outside-link`: "Path is outside the allowed directory").
  - `init` fails before any save, on both releases, for duplicate keys (`duplicate-key`: the config can't be read as YAML), and for a project with no `openspec/` inside a folder whose config points to a store (`under-pointer`). With `specs/` beside that pointer, the CLI doesn't follow it and 2.4.1 saves (`under-pointer+specs`). These outputs name the surrounding folder `/fixture/around`.
  - It prints `Skipped saving …` for a store pointer from an `openspec/` with no planning folder (`store-pointer`). With `specs/` beside the pointer it saves (`store-pointer+specs`).
  - 2.4.0 records nothing in any of these cases.
- **Not recording:** `tools-none`, `no-scope`, and the scope given only through `OPENSPEC_SKILLS_SCOPE=project` (`env-project`, and `env-project+machine-skills`). The skills go into the project in both `env-project` cases, on both releases.
- **Following:** a plain `init --tools claude` against a recorded `skillsScope: project`, with the machine's skills, a saved `global` in the environment or the global config, or `config.yml`. 2.4.1 installs into the project. 2.4.0 installs for the machine.
- **The home folder:** `saved-project+home` runs in the home folder. 2.4.0 refuses there. 2.4.1 installs into it.

`InitRecordsContractTest` replays them.

`skills-scope/tools-none-env/` (2.1.0 to 2.4.1) holds Initialize's no-tools command as the plugin sends it: `init --tools none` with `OPENSPEC_SKILLS_SCOPE=project` and no `--scope`. It exits 0, writes no skills anywhere, and leaves a `config.yaml` with no `skillsScope`. `InitNoToolsContractTest` replays it, along with `env-project/`, the same command with a tool.

### `install-picker/`: what `init`'s tool picker selects (2.1.0, 2.1.1, 2.2.0, 2.3.0)

From `scripts/capture-install-picker.py`. Each case builds a project and an isolated `HOME`, then runs `openspec init --scope project` with no `--tools` in a pseudo-terminal, without `CI` or `OPEN_SPEC_INTERACTIVE=0`, presses Enter on the welcome screen, reads the picker's first screen and cancels with Ctrl-C. `<case>/layout.json` is the project and `HOME` before the run (the `openspec/` tree left out; `picker.json`'s `openspecDir` says whether it was a folder). `<case>/picker.json` holds the CLI version, the header's tool count, the `Selected:` line and the first page's rows (name, tick, label). Every case has a `.cursor` folder and Codex on the machine. The ten cases:
- `extend-machine-wide`: nothing selected, the detected tools listed first.
- `extend-configured` and `first-time-configured`: only Claude selected.
- `first-time`: the detected tools selected.
- `first-time-project-markers`: the installer's project checks (Eve, Jazz) selected with the others.
- `extend-router-lock`: the universal entry selected on 2.2.0 only.
- `extend-project-markers`: Eve, Jazz and Replit detected.
- `extend-alias-pair`: Qoder and Qoder CN both selected.
- `extend-commands-only`: nothing selected.
- `extend-listed-only`: Cursor selected from the tool list alone, with no skill.

`InstallPickerContractTest` replays them.

### Contract tests across releases, and the gaps

The registry, detection, invocation and update-plan contract tests run once per captured release. Where the plugin doesn't yet match a 2.x capture, the case is listed in `KnownGaps` with the change that closes it; a listed case must still fail, so closing a gap forces the entry's removal, and `KnownGapsTest` rejects an entry that names no real case. Every 1.x case passes, including the 1.16.1 and 1.17.0 detection captures, which the detection test had not replayed before.

## `2.0.0/` — the first 2.x layout

Real CLI **2.0.0** captures (npm `@fission-ai/openspec@2.0.0`, released 2026-11-11, `dist.integrity` `sha512-TsGwEAWogMOhuI8npa3o8Y3popwqBIHLdbn80KGUv6rSExvlmY1kYNALMfSZG+qbliH9gffc+CWC4JPlkoFshw==`), captured 2026-11-23.

- `ai-tools.json`: 49 tools. Amazon Q is gone (`errors/init-amazon-q.*`: exit 1, "Amazon Q Developer is no longer supported … Set up Kiro instead"). The dump gains `effective`: per tool, where its skills are written (`.agents/skills` for every project tool) and the folder linked into them (`linkDir`, null for tools that read `.agents/skills/` themselves), from upstream's `shared/skill-paths.js`.
- `init-help.txt`, `help/init.txt`: no `--scope`; `errors/init-scope-project.*` is the rejection (`unknown option '--scope'`).
- `detect/` (35 cases): the 1.x cases plus `mixed-1.17-and-2x`, `global-2.1-read-by-2.0` (a 2.1.1 machine-wide install, which 2.0 doesn't detect: `[]`) and `user-skill-kept`, whose `.openspec-target` is `claude own-files` then `keep openspec-explore`. Only 2.0 writes `keep` lines.
- `detect/agents-unmarked-from-1.17` and `detect/codex-unmarked-from-1.17` (in 2.0.0, 2.1.0 and 2.1.1): a shared folder written by 1.17.0 with its list removed, each `SKILL.md` kept **whole**. 2.x reads the wording only of a file a release generated byte for byte, so these are the cases where its released-file gate opens (`["agents"]`, `["codex"]`); the stripped `agents-unmarked-*` cases stay `[]`.
- `workflows.json`: the same 6 core and 12 workflows as 1.17.0.
- `workflow-invocations.json` (240 rows): one `skills` row per tool and workflow, `commands: false`. The invocation is upstream's own skill reference: `/openspec-<skill>` for most tools, `$openspec-<skill>` for Codex, `/skill:openspec-<skill>` for Kimi, prose ("the openspec-explore skill") for tools with no slash surface. `linkPath` is the tool-folder path linked to the shared skill, if any.
- `explore/`, `update/`: only `listing-skills.txt`, because 2.0 ignores `delivery` ("delivery no longer changes anything"). A linked entry is listed as `<path> -> <target>`.
- `update-dry-run/` (12 cases): the 1.17 set without `windsurf-move`, because 2.0 makes no `.devin` folder to move.
- `version.txt`, `config-list.json` (telemetry id zeroed), `validate-parity-corpus{,-strict}.json` (12 of 13 valid by default, unchanged from 1.17.0).
- `instructions/instructions-{design,specs}.json`: the `1.15.0/instructions/` recipe (the script reproduces 1.17.0's committed pair byte for byte). Identical to 1.17.0's, field for field, in 2.0.0, 2.1.0 and 2.1.1. The plugin reads these live, so users get their own CLI's wording; `ArtifactInstructionsVersionStabilityTest` fails when a release rewords them, and `RegenerationNotePromptTest` builds its prompts from every capture.

## `2.1.0/` — `--scope` and the machine-wide default

Real CLI **2.1.0** captures (released 2026-11-17, `dist.integrity` `sha512-3mVVOU97QmRsqQQYl0Jb7XvIwWES+Jh6nMbGy1tJiQvKVVI1lD7M0PTB2gH2f/ayX4SEoVJGiLKL51Z1pkTHqw==`), captured 2026-11-23. Skills are installed by cloning the upstream repository at the release tag.

- `ai-tools.json`: 87 tools. `init-help.txt` moves the id list out of the `--tools` description into a trailing "Use … comma-separated list of: …" line, and adds `--scope <scope>` (global or project).
- `detect/` (37 cases) adds `scope-project` and `scope-default-global`. With no scope, the skills and the `.claude` links land in HOME and the project detects nothing (`[]`). `minimax-global` is also `[]`: a machine-wide install isn't a project's tool. `skills-lock-agents` is `[]` too, because only 2.1.1 reads `skills-lock.json`. `devin-via-windsurf-id` records `devin own-files`.
- `workflow-invocations.json` (435 rows). One upstream quirk is recorded rather than smoothed over: for `eve` (folder `agent/`) the matrix says link, but init writes a copy of the skill, upstream's own fallback when it can't link (`createSkillLink`). `WorkflowInvocationContractTest` accepts either form.
- `update-dry-run/` (16 cases) adds `global-skills-up-to-date`, `global-skills-added` and `global-skills-removed`. They start from a machine-wide install and change the profile. The dry run plans no project change and reports `global-skills` (refresh of `~/.agents/skills`) and, when workflows are dropped, `removed-skills`. The type list also names `left-alone-skills` and `edited-skills`, but no 2.1 code emits them, so they have no capture. The failure form of `global-skills` needs the network to fail and is not captured.
- `home-state/projects.json`: the projects the machine-wide skills serve, `{"projects": ["/fixture/demo-project"]}`.
- `errors/init-scope-project.*` succeeds (exit 0); `errors/init-amazon-q.*` is the retirement message.
- `version.txt`, `config-list.json`, the parity corpus (unchanged verdicts).

## `2.1.1/` — offline installs and `skills-lock.json`

Real CLI **2.1.1** captures (released 2026-11-19, `dist.integrity` `sha512-GQv1xU4uLrTVJ6MfOKNIxo/BgEk+e8C/XBmjTfzd/W3LNh4v2UMAsfTdn8mjHdjDA/KjfGstwUhZedQW4hdcZQ==`), captured 2026-11-23. Skills install offline. Every family matches 2.1.0's apart from:

- `detect/skills-lock-agents`: `["agents"]`. 2.1.1 infers the `agents` tool from a `skills-lock.json` whose skills come from `Fission-AI/OpenSpec`. The lock file and skill are the shape `npx skills add` leaves (seeded input; the verdict is the CLI's).
- The version stamps.

`1.17.0/errors/init-scope-project.*` (exit 1, `unknown option '--scope'`) was captured alongside, by `scripts/capture-cli-generation.py`.

## `2.2.0/` — the router skill

Real CLI **2.2.0** captures (released 2026-11-24, `dist.integrity` `sha512-tSLMp9NhjF8zqNI53lZcaeVOFxE25pmMA7WZDsHZbK1Rds4R6nXeCm3mSxvBN1DdiDbKPBHuEkoJrBzF3PVacA==`), captured 2026-11-27 with every script that captured 2.1.1, from the shared scratch cache (`scripts/lib`), never a pinned `npx`. `archive-2.2.0/` is the same set as `archive-2.1.1/`. Every family matches 2.1.1's apart from:

- **The router.** 2.2.0 installs an `openspec` skill with every profile that has workflows: `.agents/skills/openspec/SKILL.md` and `references/{answers,where-things-stand,without-skills}.md`, plus a link in each tool folder (`.claude/skills/openspec`). It is a skill, not a workflow: `workflows.json` and `workflow-invocations.json` are 2.1.1's, and upstream appends `openspec` to `OPENSPEC_SKILL_NAMES`. So the update plans in `update-migration/` and `update-dry-run/` gain the router's `add` rows, tagged `openspec`, and `skills-scope/` and `detect/` layouts hold the router's files.
- `durationMs` in the parity-corpus runs. The verdicts are 2.1.1's on all four corpora.

- The version stamps, and the `dist.integrity` in `store-root/world.json`.

`src/main/resources/openspec/released-skill-fingerprints.txt` and `machine-tool-markers.txt` were rewritten from 2.2.0 and changed only in their header line (the same 2867 fingerprints). `src/main/resources/openspec/router-reference-fingerprints.txt` is new: the fingerprints of the router's `references/*.md` as 2.2.0's own `expectedSkillFiles` generates them, written by `scripts/capture-router-references.py`. Upstream's released set covers `SKILL.md` files only, and the update preview needs them to tell an untouched reference from an edited one. `engines.json` is the package's `engines` (`node >=22.20.0`, as 2.1.1). `errors/` holds the `init-*` cases only, as 2.1.1.

### `detect/router-*` on 2.0.0–2.2.0: the router as the only skill

`scripts/capture-ai-tools-fixtures.py` cases, captured on 2.0.0, 2.1.0, 2.1.1 and 2.2.0 with `CAPTURE_VERSIONS=<v> CAPTURE_CASES=<cases>`. Each layout is built by the script the same way on every release, so only the verdicts differ. Upstream's detection reads one list, `OPENSPEC_SKILL_NAMES`, which gains `openspec` in 2.2.0, so each case shows whether a probe counts the router:

- `router-own-files-file`, `router-own-files-link`, `router-own-files-dangling-link`: the list says `claude own-files`, and `.claude/skills/openspec` is the router's file, a link to a shared router, or a link whose target is gone (seen only by `hasSkillLinks`). `configured.json` is `[]` on 2.0.0–2.1.1 and `["claude"]` on 2.2.0; `detected.json` is `["claude"]` on every release, from the `.claude` folder.
- `router-unlisted-own-skills`: the list says `codex`, and AiderDesk's own `.aider-desk/skills/openspec/SKILL.md` exists. AiderDesk is detected on 2.2.0 only.
- `router-skills-lock`: no list, the router in `.agents/skills`, and a `skills-lock.json` recording only `openspec` from OpenSpec. `agents` is inferred on 2.2.0 only; on 2.0.0 and 2.1.0 the case shows only that no lock is read (2.1.1 added that inference).
- `router-released-shared-unlisted`: 2.2.0's own router (whole text, `references/` too), alone and unlisted. No release infers a tool from it: the released-wording inference knows only 0.12.0–1.16.1 output, and the router names no `/openspec-` skill.
- `router-listed-shared-only`, `router-own-beside-shared-skill`: Claude listed, with only the router in the shared folder, or a shared workflow skill beside a dangling router link as Claude's only entry. Claude is set up on every release; `ViaSharedFolderTest` reads the plugin's "set up through the shared folder" hint from them under each release's names.
- `router-skill-only`, `router-skill-shared-only` and `router-skill-minimax-home` were added on 2.0.0 and 2.1.0. On 2.0.0, MiniMax Code's home folder holding only the router detects nothing, as 2.0.0 doesn't know the name; no later release has a home skills folder.

## `2.3.0/` — lifecycle actions

Real CLI **2.3.0** captures (released 2026-12-02, `dist.integrity` `sha512-WhV/S7DBDKW0ukNjfIXV8nNpmUCK6u/1xGvpudWBgztnBNbwMsBCjuwL56InmIwhXQI9iEC8IWo9wrfrcLs6VQ==`), captured 2026-12-02 with every script that captured 2.2.0, from the shared scratch cache (`scripts/lib`), never a pinned `npx`. `archive-2.3.0/` and `bulk-archive-template/2.3.0/` are new; the other releases' bulk-archive captures re-ran byte-identical. The validate parity corpora (default and strict, 1.x and 2x), `workflows.json` and `workflow-invocations.json` are 2.2.0's apart from version stamps and `durationMs`. Every family matches 2.2.0's apart from:

- **Skill text.** Most workflow templates gain lifecycle checkpoints, so the skill texts in `explore/`, `skill-2x/`, `tool-list.json`, `update-migration/texts.json` and the fingerprints in layouts and update plans change. Upstream's released set is unchanged (2867 fingerprints, the same digest in `fingerprints/vectors.json`).
- **The router drops `references/without-skills.md`.** It keeps `answers.md` and `where-things-stand.md`, and `answers.md` is reworded. Layouts in `skills-scope/`, `machine-wide/` and `update-migration/` lose the file. Two new `update-migration/` cases, on 2.3.0, show a 2.2.0 project updated: `router-from-2.2.0` plans a `delete` for the dropped reference, and `router-dropped-reference-edited-from-2.2.0` deletes it even when the user edited it (update exit 0). A third, `shared-2x-edited-from-2.2.0`, is a shared explore skill 2.2.0 wrote and the user edited: 2.3.0's new text overwrites it.
- **Help.** `help/openspec.txt` lists the new `lifecycle` command and "artifacts, create, apply, or archive" for `instructions`; `help/archive.txt` adds the note that the CLI's deterministic spec merge is in maintenance mode.
- `machine-homes/package.json` and `machine-tool-markers.txt`: the bundled skills package is 1.9.0.
- **Machine-wide skills on update.** A project that keeps its own skills no longer refreshes the machine-wide ones (`dist/core/update.js`): `machine-wide/{project-and-global,project-commands-only,saved-scope-project}/update.out` say the machine's skills are out of date instead of up to date. The plans don't change.
- The version stamps, and the `dist.integrity` in `store-root/world.json`.

`update-migration/` holds the cases every offline 2.x release gets (Kilo Code 1.13.1, Qwen 1.6.0, former-root links, a user's own shared skill, and 2.1.0's texts updated), and its "from the previous release" cases start from 2.2.0 (`router-from-2.2.0`, `shared-2x-edited-from-2.2.0`) where 2.2.0's start from 2.1.1.

`src/main/resources/openspec/released-skill-fingerprints.txt`, `machine-tool-markers.txt` and `machine-skills-folders.txt` changed only in their header line. `released-2x-skill-fingerprints.txt` gains 2.3.0's texts (320 fingerprints, from 2.0.0 through 2.3.0). `router-reference-fingerprints.txt` gains 2.3.0's reworded `answers.md`. `engines.json` is the package's `engines` (`node >=22.20.0`, as 2.2.0). `errors/` holds the `init-*` cases only, as 2.2.0.

### `<version>/lifecycle/`: lifecycle actions in `openspec/config.yaml` (2.3.0, with 2.2.0 as the baseline)

`scripts/capture-lifecycle.py 2.2.0 2.3.0`: 58 cases, each a project with one main spec, one complete change (`demo`) and a config whose `lifecycle:` block is the only difference. For each case the folder holds the input `config.yaml` and, with `.exit` and any `.stderr`: `validate --all` (JSON and text), `validate --changes --json`, `validate --specs --json`, `lifecycle actions` (JSON, text, and `--at change.apply.before --json`), and `instructions create|apply|archive --json`.

- `unconfigured`, `empty-block`, `actions-without-triggers`, `ok` and `markup-instructions` are valid. `markup-instructions` holds an action whose title, description and instructions carry HTML tags, `&`, markdown and two lines, which `lifecycle actions` reports verbatim. A block, even an empty one, adds a `{"id": "lifecycle", "type": "config"}` item to `validate --all` and a `config` entry to `summary.byType`; `unconfigured` adds neither. `ok` covers both modes, every built-in checkpoint kind, two actions on one hook in trigger order, an untitled action (its title is its id) and a `custom.` hook.
- 13 are each family of problem upstream's strict reader reports (`dist/core/lifecycle.js`). Each fails `validate --all` (exit 1) with one ERROR issue per problem at path `lifecycle`, even though every spec and change is valid. `validate --changes` ignores the block (exit 0). `lifecycle actions --json` answers with a `status` envelope (`invalid_lifecycle_config`, exit 1). The `instructions` commands still exit 0 and carry a `lifecycleError` (`message`, `issues`, `fix`) instead of `lifecycle`.
- Six cases show the config parse 2.3.0 relaxed, four tolerated and two still refused (`dist/core/project-config.js` `parseConfigYaml`). `unresolved-alias`, `duplicate-key-in-block` and, above, `duplicate-lifecycle-key` and `duplicate-action-id` (also a duplicate key inside the block) pass `validate --specs` on 2.3.0 and fail only `--all`, through the `config/lifecycle` item; on 2.2.0 they are `unparseable_config`. `syntax-error-in-block` and `duplicate-key-outside-block` are `unparseable_config` on both releases.
- 32 more cases pin the edges of that parse. 2.3.0 leaves out only the root mapping's pairs whose key is the scalar `lifecycle`, and does it before aliases resolve. On 2.3.0 and 2.2.0 (`validate --specs`), they fall into four groups.
  - **Parsed on 2.3.0 only.** `quoted-key`, `tagged-key` (`!!str lifecycle`), `explicit-key` (`? lifecycle`), `complex-key-before-block` (a list key first), `two-blocks-one-broken`, `value-named-lifecycle` (`lifecycle` as a value too), `doc-end`, `alias-bomb-in-block` (2.2.0 refuses its many aliases), `bom`, `complex-key-valued-lifecycle` (`lifecycle` as a list key's value), and the whole-file `flow-root`, `anchored-root`, `lifecycle-first` and `alias-block-first`.
  - **Refused on 2.3.0 only.** `anchor-in-block-alias-outside`, `merge-key-from-block` and `anchored-key-used-outside`: an anchor inside the block used outside it. 2.2.0 parses these.
  - **Refused on both.** `alias-outside-block`, `nested-lifecycle-key` (not the root mapping), `alias-key` (an alias as the key isn't left out), `tab-indent-in-block`, `multiple-documents`, `multiple-documents-clean` (a second document, with no alias), `sequence-root`, `complex-key-holding-lifecycle` (a `lifecycle` pair inside a mapping used as a key is nested) and `alias-bomb-outside` (too many aliases; the plugin's loader allows more, a recorded difference).
  - **Parsed on both.** `alias-in-block-to-anchor-outside`, `null-block` (`lifecycle: ~` is a valid empty block on 2.3.0), `unknown-tag-in-block` (`!!int abc`; a config item on 2.3.0), and `local-tag-outside`, `int-tag-outside` and `merge-scalar-outside`. The CLI's YAML 1.2 parser only warns about the tags, and the plugin's loader refuses these three (a recorded difference, `LifecycleBlockConfigParseContractTest`).
- Four valid cases put actions on one hook family each, so a reader picking the hooks a flow bypasses can be checked per family: `create-only` (`change.create.before` and `.completed`), `archive-only` (`change.archive.before` and `.completed`), `apply-completed-only`, and `custom-only` (only a `custom.` hook, which no built-in workflow reaches).
- `ok` and `unconfigured` also hold plain artifact reads, `instructions proposal|tasks --change demo --json`. They carry no `lifecycle` or `lifecycleError` key with or without a block: upstream adds those only to `instructions create|apply|archive`.
- On 2.2.0 every command runs on the same files: `lifecycle` and `instructions create` are unknown there, and the block is an unknown top-level key `validate` ignores.

### `<version>/apply-inputs/`: the prompt inputs `instructions apply` gives (1.3.0, 1.6.0, 1.7.0, 1.14.0, 2.1.1, 2.3.0, 2.4.0, 2.4.1)

From `scripts/capture-lifecycle.py --apply-inputs-only`. Each case is a project whose `config.yaml` is the case's text (kept beside the capture, except the over-limit context's), with one ready spec-driven change `demo`: `instructions-apply.json`, with `.exit` and any `.stderr` (the CLI's warnings).

- **Project cases:** `context-and-guidance` (`operations.apply.guidance` with an empty and a whitespace-only entry: the CLI drops the empty one only), `guidance-only`, `archive-guidance-only` (apply leaves it out), `blank-context`, `large-context` (over 50KB: dropped with a warning), `guidance-string` (not a list: dropped with a warning), `unknown-operation` (warned and dropped; apply's own guidance kept).
- Before 1.7.0 no answer carries `context` or `operationGuidance`; from 1.7.0 each carries what `loadOperationInputs` keeps.
- **Preset cases (from 2.3.0):** `preset-and-project`, `preset-guidance-only`, `preset-without-inputs`, each with a second change `demo-preset` (`preset: team`, no schema) and `instructions-apply-preset.json`. From 2.4.0 its inputs are the preset's merged first (`combineSettings`: contexts trimmed and joined by a blank line, guidance concatenated with no dedupe). 2.3.0 refuses that change (exit 1, a `change_error`: a change needs `schema` there), the baseline for an answer with no inputs to read.

### `<version>/lifecycle-apply/`: the state `instructions apply` reports (1.3.0, 1.8.0, 1.14.0, 2.1.1, 2.2.0, 2.3.0, 2.4.0, 2.4.1)

Also from `scripts/capture-lifecycle.py`: thirteen cases, each a project with `ok`'s lifecycle block and one change `demo`, run on the built-in spec-driven schema or a hand-written one-artifact custom schema, so only the apply section differs. Each folder holds `instructions apply --change demo --json` and `status --change demo --json`, each with `.exit`, and `layout.json` to rebuild the tree. The state follows `apply.requires` and `apply.tracks` (`dist/commands/workflow/instructions.js`).

- **spec-driven:** `ready` (one of two tasks ticked), `all-done`, `requires-missing` (no `tasks.md`: `blocked` with `missingArtifacts: ["tasks"]`, since `tasks` is in `apply.requires`), and `tasks-no-checkbox` (`blocked`: the tracked file holds no task).
- **A tracked file other than `tasks.md`:** `custom-tracks-file` (`todo.md`, `ready`), `custom-tracks-all-done`, and `tracks-missing` (`blocked` with no missing artifact: `todo.md` isn't an artifact).
- **A glob:** `tracks-glob` (`todo/*.md` over two files, one task ticked of two, `ready`) and `tracks-glob-all-done`.
- **No tracking:** `no-tracks` is `ready` with zero tasks.
- **What `contextFiles` lists:** `full-spec-driven` has every spec-driven artifact, two capabilities and a stray `notes.md`; its `contextFiles` follow the schema's artifact order (proposal, specs, design, tasks) and leave out `notes.md`. `custom-tracks-decoy-tasks` tracks `todo.md` beside a stray `tasks.md`: `contextFiles` holds only the proposal, and from 1.14.0 the tasks' `sourcePath` names `todo.md`. On 1.3.0 each value is one path (`specs/**/*.md` for specs), from 1.3.1 a list of files.
- **An artifact named `create`:** `custom-create-artifact` also holds `instructions create --change demo --json`, which reads the artifact (`artifactId: create`), not the create surface.
- `scripts/capture-lifecycle.py --apply-only 1.3.0 1.8.0 1.14.0 2.1.1` captures the same cases on earlier releases, since the Apply action reads the state on every release the plugin supports. The states are the same on all eight except a glob: before 1.13.2 (here 1.3.0 and 1.8.0) `tracks` is one path, so `tracks-glob` and `tracks-glob-all-done` are `blocked`.
- On 2.3.0 every answer carries `lifecycle`, whatever the state, including `blocked` and `all_done`; skipping `before` at those states is left to the agent's workflow. On 2.2.0 the states are the same and no answer carries it.

### `<version>/lifecycle-store/`: which config `validate --all` reads the block from when the root is a store (2.3.0, with 2.2.0 as the baseline)

Also from `scripts/capture-lifecycle.py`: twelve cases, each a project beside a healthy registered store `demo` (at `/fixture/home/stores/demo`, with one spec and one complete change), run from the project directory. Each folder holds `validate --all` and `lifecycle actions` (JSON and text), `instructions apply --change demo --json`, each with `.exit` and any `.stderr`, and `layout.json`, which records the directory the CLI ran in and every directory and file of the project and the store, so a replay can rebuild the tree. Where two files carry a block, the pointer's has an unknown hook and the store's a bad mode, so the message shows which file was read.

- **The pointer config is checked first** (`dist/core/root-selection.js` `findDeclaringProjectRoot`, `dist/core/lifecycle.js` `readLifecycleConfigForRoot`). `store-pointer-with-block`, `store-pointer-and-store-blocks`, `store-pointer-null-block` (`lifecycle:` with no value), `store-pointer-yml` and `store-pointer-local-tag-with-block` (a local tag outside the block, which the plugin's YAML loader refuses) report `root.source: declared` and one ERROR naming the pointer's file (`<file> only points at store 'demo', so its lifecycle: block would be ignored. ...`). The store's own block isn't read.
- **Otherwise the root's config is read.** `store-with-broken-block` (`declared`, no block beside the pointer) and `global-default-store-broken-block` (`global_default`, no project root) report the store block's bad mode. `planning-root-beside-pointer` (a `specs/` folder beside the pointer) is `nearest`: the project is the root, and its own block's unknown hook is reported.
- **`pointer-syntax-error-with-block`** is an `invalid_store_pointer` status envelope, with no items.
- **A valid block is listed.** `store-with-valid-block` (`declared`) and `global-default-store-with-valid-block` (`global_default`) carry `ok`'s block in the store: `validate --all` passes and `lifecycle actions` lists its hooks with the store's root.
- **`unknown-store`** points at a store that isn't registered: every command answers with an `unknown_store` envelope.
- **`lifecycle actions`** answers `invalid_lifecycle_config` wherever `validate --all` fails the config item, and the root's envelope where the root can't be resolved. Wherever `instructions apply` answers, it reports the same root as `lifecycle actions`, and carries `lifecycle` or `lifecycleError` to match.
- On 2.2.0 every case but the envelopes passes with no config item, and `lifecycle` is an unknown command (exit 1, empty stdout).


## `2.4.0/` and `2.4.1/` — presets, dedicated store checkouts, the global-skill guard

Real CLI **2.4.0** captures (released 2026-12-11, `dist.integrity` `sha512-FJTFweSS7fTSRQkK3wPkQk7j+QbBqHi4RX30uGQMJpJVtffaPyM/sIdTXOKwyiNAYFZVV6lOeqqWO8fQVT7eRQ==`) and **2.4.1** captures (released 2026-12-12, `sha512-sHQEVw9/o4K4CVLONr8kt2zIAUqruOw8snOz7AS4SdaXuecGLLJgkyO0/GXC5pD6ad2SLltXkm57+Cs4gGlI+A==`), captured 2026-12-14 with every script that captured 2.3.0, from the shared scratch cache (`scripts/lib`), never a pinned `npx`. `archive-2.4.0/`, `archive-2.4.1/`, `bulk-archive-template/2.4.0/` and `2.4.1/` are new, and no older release's capture changed. `scripts/capture-ai-tools-fixtures.py` writes `detect/` only for the newest release it is given, so 2.4.0's was captured by a second run with `CAPTURE_VERSIONS=2.4.0`. `engines.json` is the package's `engines` (`node >=22.20.0`, as 2.3.0).

These captures re-run the families that existed on 2.3.0. The models 2.4 adds (presets, the `store:` map and dedicated checkouts, the global-skill guard on update and init, the saved `skillsScope`) get their own families in the changes that handle them.

**The same as 2.3.0, apart from version stamps and `durationMs`:**
- the validate parity corpora (default and strict, 1.x and 2x), so validation verdicts are 2.3.0's on both releases;
- `workflows.json` and `workflow-invocations.json`.

**What differs:**
- **Skill text.** 2.4.0 rewrites the project-root guard in every workflow skill. 2.4.1 rewrites the router skill and its description, and the explore skill's `context` line. So the skill texts in `explore/`, `skill-2x/`, `tool-list.json` and `update-migration/texts.json` change, and so do the fingerprints in layouts and update plans. `released-2x-skill-fingerprints.txt` gains both releases' texts: 335 fingerprints, from 2.0.0 through 2.4.1.
- **Router references.** `references/answers.md` is reworded on 2.4.0 and again on 2.4.1, and 2.4.1 adds `references/project-config.md`. `router-reference-fingerprints.txt` gains those three fingerprints.
- **Update dry run.** The plan gains `asks` from 2.4.0 and `globalSkills` from 2.4.1. On 2.4.1, seven cases plan machine-wide skill changes under `globalSkills`: `earlier-release`, `global-skills-added`, `global-skills-removed`, `legacy-one-edited`, `legacy-unedited`, `read-only-failure` and `stale-skills`. `UpdatePlanContractTest` replays every one of them.
- **Help.** `help/openspec.txt` lists `preset`, and `help/store-bind.txt` and `help/store-unbind.txt` are new. On 2.4.1, `--force` also discards affected global skill edits: "Rewrite current skills and discard affected global skill edits" for `update`, and "Clean up legacy files and discard affected global skill edits" for `init` (2.4.0 keeps 2.3.0's wording).
- **Store declarations.** A malformed `store:` now reads "…the store key must be a store id, or a map with id and checkout." From 2.4.0 the plugin says it in that release's words, and follows the map form and dedicated checkouts (`store-dedicated-checkouts`).
- **Retire markers.** A `retire_capabilities` marker with no `schema:` gives "schema: schema or preset is required", because `schema` became optional beside `preset`. The plugin gives it from 2.4.0 (`change-metadata-preset`).
- **Machine lists.** `machine-homes/package.json` records skills 1.9.0 on 2.4.0 and 1.9.1 on 2.4.1, with the same agent table and rules hash as 2.1.0–2.3.0. `machine-skills-folders.txt` and `machine-tool-markers.txt` were rewritten from 2.4.1 and changed only in their header line.
- **`update-migration/`.** It holds 2.3.0's cases except `shared-2x-edited-from-2.2.0`, which only 2.3.0 captures, and adds the `*-from-2.3.0` cases (2.4.0, 2.4.1) and `*-from-2.4.0` cases (2.4.1), each listed in the case table.
- The version stamps, and the `dist.integrity` in `store-root/world.json`.

### `<version>/lifecycle-presets/`: lifecycle actions from linked presets (2.4.0, 2.4.1, with 2.3.0 as the baseline)

`scripts/capture-lifecycle.py --presets-only 2.3.0 2.4.0 2.4.1` (also part of a full run from 2.3.0): thirteen cases. Each is a project with `ok`'s main spec, two complete changes, `demo` (`schema: spec-driven`) and `demo-preset` (`preset: team`, no schema), and a preset collection at `/fixture/home/collection` (`presets/<name>.yaml`), linked by absolute path from `config.yaml` (`presets: [{path, use}]`). For each case the folder holds, with `.exit` and any `.stderr`: `validate --all --json`, `lifecycle actions` (JSON, text, and `--at change.archive.before --json`), `instructions create --json` with and without `--schema spec-driven`, and `instructions apply|archive --json` for both changes; and `layout.json` (the project and the collection, before any command changes it). Then the direct commands the plugin runs, which change the tree: `new change made-here` and `new change made-here-schema --schema spec-driven`, each with the `.openspec.yaml` it wrote (`<stem>.openspec.yaml`, its date replaced by `<date>`), and `archive demo-preset --yes`.

- **`lifecycle actions`** adds `presets: [{name, hooks} | {name, error}]` beside the project's `hooks`, only when the config links presets (`dist/commands/lifecycle.js` `listPresetActions`). The text output prints `Preset: <name>` after the project's hooks, then its hooks, or `Error:` and `Fix:` lines. `--at` gives `{name, actions}` per preset at that hook.
- **`instructions`** merge one preset's actions into `lifecycle`, ahead of the project's (`dist/core/lifecycle.js` `combineLifecycleConfigs`): `create` uses the first linked preset (`preset` names it) and none with `--schema`; `apply` and `archive` use the change's own `preset:`.
- `preset-with-actions` (the preset and `ok`'s block) and `preset-only-actions` (no project block: `hooks: []`, the actions only under `presets`).
- `preset-without-lifecycle`: left out of `presets` (`[]`), yet `instructions create` still names it as the preset used.
- `two-presets`: both listed, in link order; `create` uses only the first.
- `first-preset-without-lifecycle`: `plain` (no lifecycle) is linked before `team`. `presets` lists only `team`, yet `instructions create` uses `plain` and so lists the project's actions alone.
- `change-uses-second-preset`: `team` and `other` linked, and `demo-preset` uses `other`, so its archive read merges `other`'s actions, not the first linked preset's. `CAPTURE_CASES=change-uses-second-preset` re-captures it alone.
- `preset-actions-without-triggers`: a preset block whose action no trigger attaches is left out of `presets`, as a preset with no block.
- **The direct commands.** On 2.4.x a plain `new change` records the first linked preset (`preset: plain` in `first-preset-without-lifecycle`, whose create read lists no preset action), and `--schema` records `schema:` and no preset. `archive demo-preset` succeeds even where the preset's lifecycle can't be used (`shared-action-id`, `preset-invalid-lifecycle`). In `missing-collection` all three fail (exit 1).
- `preset-apply-completed`: the preset's only action is on `change.apply.completed`; the preset change's `instructions apply` lists it under `completed`, the schema change's doesn't.
- `shared-action-id` and `preset-invalid-lifecycle`: the preset carries an `error` (message, issues, fix) while the project's hooks still list, exit 0. Only the reads that use that preset (`create` without `--schema`, the preset change's `apply` and `archive`) carry `lifecycleError`.
- `project-invalid`: `lifecycle actions` answers `invalid_lifecycle_config` (exit 1) with no `presets`; every `instructions` read carries `lifecycleError`.
- `missing-collection`: a link to `/fixture/nowhere`; every command fails with `preset_collection_missing` (exit 1).
- `project-and-preset-invalid`: the project's block and the preset's are both invalid (trigger modes `always` and `never`, so each issue names its own file's token). `validate --all`'s `lifecycle` item lists the project's issue, then the preset's, prefixed `Preset 'team' (<its file>): `.
- `repo-preset-invalid-lifecycle` and `repo-shared-action-id`: a `repo:` link (`https://example.com/team/presets.git` at `sha: "aaa…a"`), captured offline: the script asks the release's own `presetCollectionDir` where a download of that commit goes and writes the collection there, so the CLI reads it as downloaded and never goes online. The CLI names the preset by its path in the repo, `presets/team.yaml in <repo>` (`shownPath`), not by the downloaded copy. Before 2.4.0 the case links a plain folder, which 2.3.0 ignores.
- `add-invalid-lifecycle`: `preset add team <collection>` (text only; it has no `--json`) refuses a preset whose lifecycle block is invalid, exit 1, and `config-after.yaml` shows the config unchanged.
- On 2.3.0, `presets:` is ignored (`lifecycle actions` has no `presets`), `preset` is an unknown command, the reads list the project's actions only, and `instructions create --schema` is refused (`change_error`, "Missing required option --change"): 2.3.0 reads `create` as the create surface only with neither `--change` nor `--schema` (`dist/cli/index.js:745`), while 2.4.0 needs only no `--change`.

### `<version>/new-change-layout/`: what `new change` leaves in an incomplete project (1.3.0 to 2.4.1)

`scripts/capture-new-change-layout.py` on 1.3.0, 1.4.1, 1.5.0, 1.6.0, 2.0.0 and 2.4.1, one `cases.json` each: per case the starting `files` and `folders`, the `argv`, the `run` (exit, stdout, stderr), and the tree `after` it under `openspec/` (a copied project schema's files left out; a change's `.openspec.yaml` reduced to its keys, since `created` is a date). Store cases put the store's tree under `store/`.

- `no-config`, `no-config-schema` (with `--schema alt`, a project schema), `config-yml`, `config-only`: before 1.5.0 only the change is written; from 1.5.0 `specs/` and `changes/archive/` too, and `config.yaml` as `schema: spec-driven` when there's no config, even with `--schema alt`.
- `exists` and `refused-name`: refused on every release, the tree unchanged.
- `store` (from 1.5.0; the store has no config, `specs/` or `changes/archive/`): refused as unhealthy on every release. `store-config` (the store keeps its config): refused on 1.5.0, which needs the folders too; from 1.6.0 the change is created in the store and the store completed, the project's pointer config left as it was.

### `<version>/new-change-skip-specs/`: when `new change` marks a change `skip_specs: true` (1.3.0 to 2.4.1)

`scripts/capture-new-change-skip-specs.py` on 1.3.0, 1.9.0, 1.10.0, 2.0.0 and 2.4.1, one `cases.json` each: per case the project's and the user's schemas (each the release's `spec-driven` renamed, its `specs` artifact's `generates` replaced, and every file's text under `schemaTexts`), the config, the `argv`, the `run`, and the `.openspec.yaml` written (`created:` replaced by `<date>`).

- Before 1.10.0 no case gets the marker. From 1.10.0 `no-specs` (`deltas/**/*.md`), `bare-specs` (`specs`), `nested` (`notes/specs/**/*.md`), `config` (the config's schema) and `user` (only the user's schema) get `skip_specs: true` after `created:`.
- `dot-specs` (`./specs/**/*.md`), `backslash` (`specs\**\*.md`), `shadowed` (the project's schema of the name has specs, the user's doesn't) and `built-in` get none.
- `linked-out` (the project's `schema.yaml` is a link to a file outside its folder, so the user's schema, with specs, is read) gets none; `linked-in` (a link to a file in the same folder) gets the marker. The case's `link` says which.
- Refused: `yaml-suffix` and `config-yaml-suffix` (the name as `nospecs.yaml`) and `unknown` on every release; `up-dir` (`x/../specs/**/*.md`), `absolute` (`/abs/x.md`) and `broken-shadow` (a project schema that doesn't parse over a valid user one) from 1.10.0, which reads the schema.

### `../node/posix-normalize.json`: Node's `path.posix.normalize`

`scripts/capture-posix-normalize.py` runs Node's own `path.posix.normalize` over the paths `SchemaSpecsArtifactTest` checks the plugin's port against, and records each answer and whether OpenSpec's `isSpecsArtifactPath` would count it as specs (backslashes made slashes first). The Node version is recorded; the function hasn't changed across the Node releases OpenSpec supports.

### `<version>/new-change-schema/`: the schema `new change` gives a change with no `--schema` (1.3.0 to 2.4.1)

`scripts/capture-new-change-schema.py` on 1.3.0, 1.4.1, 1.5.0, 1.8.0, 1.9.0, 1.13.0, 2.0.0, 2.2.0, 2.3.0, 2.4.0 and 2.4.1, one `scenarios.json` each. Every layout is a project with a `changes/` folder and three project schemas, `alpha-flow`, `beta-flow` and `zeta-flow` (copies of spec-driven), under one of 27 config forms:
- a schema listed first, second or last, `spec-driven`, quoted;
- no key, no config, an empty config, null, `""`, `" "`, a number, a list, a map, `~`, `0x10`, `yes`, `on`, `"beta-flow "`, an unknown name;
- a list or scalar root, an unparseable config, a `lifecycle:` alias;
- `config.yml` alone, beside an unparseable `config.yaml`, and beside a good one.

Three more add a fourth project schema: `mixed-case-unknown` and `mixed-case-listed` add `Gamma-flow` and name an unknown schema or it, and `broken-schema` adds `broken-flow`, whose `schema.yaml` isn't YAML, and names it.

From 1.5.0 two more point to a store `demo` whose config says `schema: store-flow`: `store-followed` (a config-only `openspec/`) and `store-ignored` (beside `changes/`). Each layout records `schemas --json`, the `new change` run, the `.openspec.yaml` written (`change_yaml`, date as `<DATE>`), its schema, and where the change landed.

- **Every release.**
  - A non-empty string `schema:` is the change's, wherever it's listed, read from `config.yaml`, else `config.yml`.
  - Anything else gives `spec-driven`, with `Invalid 'schema' field in config (must be non-empty string)` for a value it refuses.
  - An unparseable `config.yaml` gives `spec-driven` and isn't replaced by `config.yml`.
  - An unlisted name (including `" "`, `"beta-flow "`, and `yes` and `on`, which are strings in YAML 1.2) stops with `Unknown schema '<name>'. Available: <names>`.
  - That `Available:` list is sorted by code unit (`Gamma-flow` first), while `schemas --json` sorts with `localeCompare` (`Gamma-flow` third).
  - `schemas --json` leaves out `broken-flow`. `new change` doesn't call it unknown: 1.3.0 to 1.9.0 record it, and 1.13.0 on stop with the parse error of its `schema.yaml`.
  - `schemas --json` is sorted by name.
- **2.3.0.** The `lifecycle:` alias no longer makes the config unreadable, so its schema applies.
- **1.9.0.** Beside a followed store, `schemas --json` lists the store's schemas (`spec-driven, store-flow`); before, the project's. The change takes the store's schema on every release from 1.5.0.
- **Tests:** `NewChangeSchemaContractTest` (the reader and the selector, notice included, on every layout and release), `EmptyChangeMatchesNewChangeTest` (the no-CLI scaffold, 2.4.1), `StoreRootPlatformTest` and `ProposeRunPanelTest`.

### `<version>/new-change-names/`: which names `new change` accepts (1.3.0 to 2.4.1)

`scripts/capture-new-change-names.py` on 1.3.0, 1.5.0, 1.6.0, 1.7.0, 1.13.2, 1.14.0, 2.3.0, 2.4.0 and 2.4.1 (2026-12-21), one `cases.json` each: `{cliVersion, names: [{name, args, exit, stdout, stderr, created}]}`. Each name runs `new change <name>` in its own fresh project; `created` lists the folders under `changes/` afterwards.

- 30 names: kebab-case ones, a leading digit (`2fa-login`, `123`), capitals, spaces (including NBSP, U+2028, U+FEFF and U+3000), an underscore, leading, trailing and doubled hyphens, other characters, and lengths of 200 and 201 UTF-16 units (one ending in an emoji, one starting with a capital).
- `-add` and `-Add` run twice: as typed, which the argument parser refuses as an unknown option on every release, and after `--` (`args`), where they reach the name check.
- Before 1.7.0 a leading digit is refused ("Change name must start with a letter"). From 1.7.0 it is accepted, and more than 200 units is refused first ("Change name is too long (200 characters max)").
- Every refusal creates nothing; every accepted name is created as typed.

`ChangeNamesContractTest` judges every row on every release; `EmptyChangeMatchesNewChangeTest` replays the target release's refusals through the no-CLI scaffold.

### `<version>/new-change-presets/`: creating a change in a project that links presets (2.4.0, 2.4.1, with 2.3.0 as the baseline)

`scripts/capture-lifecycle.py --new-change-only 2.3.0 2.4.0 2.4.1` (also part of `--presets-only` and a full run from 2.3.0). One project, captured as `config.yaml`. It has `ok`'s main spec, a project schema `local-flow` (a copy of spec-driven), and a collection at `/fixture/home/collection` linked as two entries:
- `team` on `spec-driven`, with team's lifecycle block;
- `other` on `team-flow`, a schema only the collection has (`schemas/team-flow/`).

The steps run in order, each with `.exit`, any `.stderr`, and for a created change the `.openspec.yaml` it wrote (`<stem>.openspec.yaml`, date as `<date>`):
- `schemas --json`, and `lifecycle actions --json` (the gate's second read when the create read names a preset);
- `new change` with no flag, with `--schema local-flow`, and with `--preset other`, each as JSON and as text;
- `new change` with `--preset team`, with `--preset other --schema local-flow`, and with `--preset nope`, as JSON;
- `instructions create --json` with no flag, `--schema`, `--preset other`, both, and `--preset nope`;
- `instructions proposal --change by-default --preset other --json`;
- `status --json` of the `--preset other` change and of the default one.

- **2.4.x.**
  - With no flag, the change records `preset: team` and no `schema:` (JSON `change.preset: team`, `schema: spec-driven`; text `Preset: team`).
  - `--schema` records `schema: local-flow` and no preset. `--preset other` records `preset: other`, and the change's schema is `team-flow`.
  - Both flags fail with `preset_and_schema`, and an unlinked name fails with `preset_not_linked` ("Linked presets: team, other."). Each exits 1 with `change: null` and a `status` entry. `instructions create` refuses the same two the same way.
  - `--preset` on an artifact read fails (`change_error`: "--preset works only with: openspec instructions create").
  - `schemas --json` lists `local-flow` and `spec-driven`, never the collection's `team-flow`, while `status` of the preset change reports `schemaName: team-flow, preset: other`.
- **The config `preset add` writes.** In a fresh project with `schema: spec-driven`, `preset add team <collection>` then `preset add other <collection>` (`preset-add-team.*` and `preset-add-other.*`) leave `preset-add-config.yaml`. The two adds merge into one link from the same collection, `use: [team, other]` in flow style, written above `schema:`.
- **2.3.0** ignores `presets:` without a warning: a plain `new change` records `schema: spec-driven`. Every `--preset` run fails with commander's `error: unknown option '--preset'` (exit 1, stderr only). `preset add` is an unknown command (exit 1), so its config is unchanged.

**`change-metadata/`** holds hand-written change metadata in the same project, and what `status`, `validate <change> --type change` and `instructions proposal` (JSON, `.exit`) make of it. `other` is on spec-driven:
- `m-preset` (`preset: other`): on 2.4.x every read succeeds, `schemaName: spec-driven, preset: other`.
- `m-both` (`preset: other` and `schema: local-flow`): on 2.4.x the same, since the preset wins. On 2.3.0 `schema: local-flow` is used, and `validate` warns that `preset` is an unrecognized key.
- `m-unlinked` (`preset: nope`): on 2.4.x all three exit 1, `preset_not_linked` "Change 'm-unlinked' uses the preset 'nope', which isn't linked. Linked presets: team, other."
- `m-empty` (`preset: ""`): on 2.4.x all three exit 1, `preset_unreadable`.
- `m-preset-unknown-schema` (`preset: other` beside `schema: no-such-schema`): on 2.4.x `validate` passes with no issue, since the schema beside a preset isn't checked.
- `m-non-kebab` (`preset: Team X`): on 2.4.x `preset_not_linked`, whose fix names `<preset>` rather than a name that isn't kebab-case.
- `m-unparseable` (`preset: [team`, not valid YAML): on 2.4.x `preset_unreadable`, as upstream tests the text for a `preset:` key; on 2.3.0 "Invalid YAML in metadata file".
- `m-neither` (`created:` only): `status` and `instructions` exit 1, "Invalid metadata", whose issue on 2.4.x is the custom `schema or preset is required` and on 2.3.0 `expected string`. `validate` passes on both.
- On 2.3.0 every preset-only change fails `status` and `instructions` the same way, and `validate` passes with the unrecognized-key warning.

**`presets-no-schema/`** is a project whose `config.yaml` links `other` and sets no `schema:`. `new change` records `preset: other` on 2.4.x and `schema: spec-driven` on 2.3.0. `validate --all` (and `--strict`) reports nothing about the config on any release: the CLI has no "no schema" advisory.

Not captured: a `repo:` link whose collection isn't downloaded yet. Capturing it needs network access (a downloaded one is seeded: `repo-preset-invalid-lifecycle`); `lifecycle-presets/missing-collection` covers the local-path case.

### `2.4.0/update-guard/` and `2.4.1/update-guard/` — the global-skill guard, plan beside real run

From `scripts/capture-update-guard.py 2.4.0 2.4.1`, captured 2026-12-14. Each case runs in a fresh project and isolated HOME, since the real runs write. It records the dry run's plan, then runs the real command non-interactively in the same project and HOME:
- `<case>.plan.json`: the plan (`update --dry-run --json`, or `--dry-run --force` for `edited-force`);
- `<case>.stdout`, `<case>.stderr` and `<case>.exit`: what the real run printed, and its exit code;
- `<case>.global`: `changed` or `unchanged`, whether `~/.agents/skills` and `~/.claude/skills` differ afterwards;
- `<case>.args`: the real run's arguments, one per line;
- `<case>.tty` (the `init-terminal-*` cases): the same command in a fresh setup under a pseudo-terminal, as a user's terminal runs it, up to its first question, which is never answered. On 2.4.1, `init --scope global` lists the edited skill and asks "Discard these changes and update the global skills? (y/N)". A bare `init` with Eve detected opens the tool picker instead. 2.4.0's screens are its welcome screen, or a finished run.

| Case | Setup | Real command | 2.4.1 |
|---|---|---|---|
| `definite-clean` | global skills 2.3.0 installed, untouched | `update` | `write: definite`; exit 0, changed |
| `possible-clean` | a project with its own skills, set up by 1.14.3 | `update` | `write: possible`, no `global-skills` note (a setup preview); exit 0, unchanged |
| `edited` | a global skill this release installed, then edited | `update` | `edited`, note "need your approval in a terminal"; **exit 1**, unchanged |
| `unverified` | 2.3.0's install, then edited | `update` | `unknown`; **exit 1**, unchanged |
| `added-file` | a file added to a 2.3.0 skill folder | `update` | `update`/`unknown` and `delete`/`unknown`; **exit 1**, unchanged |
| `edited-force` | as `edited` | `update --force` | forced plan `write: definite`, the file still `edited`; exit 0, changed |
| `switch-edited` | as `edited`, installed from a second folder; the project set up by 2.0.0 keeps its own skills | `update` | `edited`, no note (a switch preview); exit 0, unchanged |
| `init-machine` | as `edited` | `init --tools claude` | **exit 1**, "Global skills were left unchanged." |
| `init-project` | as `edited` | `init --tools claude --scope project` | exit 0, unchanged |
| `init-machine-eve` | as `edited`, and Eve detected (`agent/skills/`: a tool with no machine-wide skills) | `init --tools claude` | **exit 1**, "Global skills were left unchanged." |
| `init-terminal-eve` | as `init-machine-eve` | `init` (no tools named, as a terminal run types it) | exit 0, unchanged: the detected Eve moves the setup into the project (Claude Code and Eve) |
| `init-terminal-global` | as `edited` | `init --scope global` (the guard's terminal hand-off) | **exit 1**, the guard; in a terminal, it asks to discard the edits |
| `init-terminal-global-eve` | as `init-machine-eve` | `init --scope global` | **exit 1**, the guard; in a terminal, it asks to discard the edits |

On 2.4.0 no plan has `globalSkills`, every run exits 0, and the machine-scope runs overwrite the edit (`init-terminal-eve` leaves it). The `init-*-eve` and `init-terminal-*` cases were captured 2026-12-21.

`UpdateGuardContractTest` holds the preview's guard to these outcomes: Apply is refused exactly where the real update exited 1 and left the machine's skills unchanged. `InitGuardContractTest` checks that Manage AI Tools recognizes the guard in exactly those failed runs, and that its terminal hand-off (`init --scope global`) ends as the plugin's run does in the same project.

Not captured: a guarded direct refresh that also has project changes, since no setup produced one without turning the plan into a switch preview.

## `<version>/skill-lookup/` — which folders a release counts for a tool's skill, and which copy it reads

From `scripts/capture-skill-lookup.py`, on 1.6.0, 1.7.0, 1.8.0, 1.10.0, 1.11.0, 1.14.0, 1.17.0, 2.0.0, 2.1.0, 2.1.1, 2.2.0 and 2.3.0, the releases where the folders, the rules or the shared roots change. One node process per release runs every case through that release's own `dist/core/shared/tool-detection.js`, with HOME and USERPROFILE isolated.
- **The candidate folders** come from every captured release's own `AI_TOOLS` and `skill-paths.js`, unioned, so each release is asked about the others' folders too: link, shared, own, former own, legacy, and MiniMax Code's home folder.
- **The cases:** per tool, `openspec-explore` in one candidate folder. Link folders also get the link, broken-link and link-text shapes. The tool list varies: absent, the tool, the tool `own-files`, or another tool; on 1.8–1.17 the owner marker is absent, the tool, or another. Every pair of folders is also captured, each copy stamped, with the tool listed. On 2.x the `own-files-router` cases put the skill in the shared folder, list the tool `own-files`, and put the 2.2 router (`openspec`) alone in one of the tool's project folders: from 2.2.0 it makes the tool present, so the shared skill counts. These cases also record `explore`: whether `openspec-explore` itself counts, measured as a drop in `getToolSkillStatus`' skill count when its copies are removed. Where upstream counts the tool through the router alone (a router in a legacy folder, on 2.2.0), it is false, and `SkillLookupContractTest` expects no skill found.

`cases.json` records each case and:
- `configured`: `getToolSkillStatus`;
- `read`: the `generatedBy` stamp `getToolVersionStatus` returns, which names the copy it reads;
- `listed`: whether `getConfiguredTools` names the tool.

It also records `candidates`, and the sha256 of `tool-detection.js`, `skill-paths.js`, `shared-skill-target.js` and `config.js`. Folders are `p:<path in the project>` or `h:<path in HOME>`. `SkillLookupContractTest` replays every case through `SkillLocator.findInProject` on its release.

## `2.x/machine-homes/` — where the CLI looks on this machine, per environment

From `scripts/capture-machine-homes.py`, on 2.1.0, 2.1.1, 2.2.0 and 2.3.0. Each case is one node run of the release's own modules (the bundled `skills` package, `dist/core/global-skills.js` and `dist/core/global-config.js`) in a fresh scratch folder. HOME, the XDG folders and every moving variable are set only as the case says, and node runs in the project folder, as the CLI does when the plugin starts it. `<case>.json` holds the case's setup and what upstream found:
- `homedir`: `os.homedir()`;
- `configDir`: `getGlobalConfigDir()`;
- `folders`: `globalDirectories()`, agent to folder;
- `globalSkills`: `readGlobalSkills()` after the case's files are written;
- `detected`: `detectAgents({cwd: project})`;
- `isHomeFolder`: `isHomeFolder(project)`.

Paths use `<scratch>` for the case's scratch folder and `<account-home>` for this account's home folder. Only `home-unset` reaches the account's home, and it reads nothing there. `package.json` records the bundled `skills` version and the sha256 of the files the rules live in. It also records the bundled agent table (`agentTable`: each agent's `id`, `projectSkillsDir`, `globalSkillsDir` with the home folder as `~`, and `universal`, sorted by id, read from `getSupportedAgents()` with every moving variable unset), its `agentCount`, and `agentRulesSha256`, the sha256 of the source that decides the folders and the installed check (`remove.mjs` from `const home = homedir();` through the `agents` literal, then `detectInstalledAgents`, `getUniversalAgents` and `isUniversalAgent`). `MachineHomesContractTest` holds every release to the table of the release the shipped lists were written from. The table and the hash are the same on 2.1.0 through 2.3.0 (skills 1.8.1 and 1.9.0).

| Cases | What they show |
|---|---|
| `<var>-moved`, `<var>-default-only`, for `CLAUDE_CONFIG_DIR`, `AUTOHAND_HOME`, `GROK_HOME`, `HERMES_HOME`, `VIBE_HOME`, `REASONIX_HOME`, `CODEX_HOME` and `SARVAM_HOME` | the variable moves that tool's folder and marker; with it set, the default spot no longer counts |
| `claude-config-dir-padded`, `-blank`, `-empty`, `-relative` | a tool variable is trimmed; an empty result means the default; a relative value resolves against the project |
| `xdg-config-home-moved`, `-spaces`, `-empty` | `XDG_CONFIG_HOME` is taken as given: only an empty value means `~/.config`, and spaces are used as is |
| `appdata-zed`, `flatpak-zed` | Zed's extra markers under `APPDATA` and `FLATPAK_XDG_CONFIG_HOME`, on any platform |
| `windows-appdata`, `windows-no-appdata`, `windows-reasonix-home` | with Node's platform set to `win32` before the modules load: Reasonix under `%APPDATA%` (else `~/AppData/Roaming`), and the config under `%APPDATA%/openspec` |
| `openclaw-clawdbot`, `openclaw-moltbot`, `openclaw-both` | OpenClaw's folder is the first of `.openclaw`, `.clawdbot`, `.moltbot` that exists |
| `home-and-userprofile-apart`, `home-empty`, `home-unset`, `project-is-home`, `home-is-link-to-project` | `os.homedir()` is `HOME` (not `USERPROFILE`) on macOS and Linux, the empty string when `HOME` is empty (the project is then the home folder), and the account's home when unset; `isHomeFolder` resolves links |
| `absolute-etc-codex`, `absolute-zcode-app`, `absolute-minimax-app` | the absolute markers, reported as existing to `detectAgents` alone |

The script also writes the plugin's `openspec/machine-skills-folders.txt` and `openspec/machine-tool-markers.txt` from the newest release, the only writer of both. It derives each entry's form (`env:VAR=<default>`, `reasonixHome`, `firstExisting:`, `envOnly:`, `absolute`) from these cases. `MachineHomesContractTest` replays every case through the plugin's readers.

## `2.x/update-migration/` — what a 2.x `update` does to a project an earlier release set up

From `scripts/capture-update-migration-fixtures.py`, on 2.0.0, 2.1.0, 2.1.1, 2.2.0 and 2.3.0. Each case is seeded by CLI 1.17.0 (plain `init`, the core profile) unless it says otherwise. `CAPTURE_CASES=<case>,...` re-captures only those cases and keeps the release's others; `texts.json` keeps only the texts some layout names. `UpdateMigrationTest.CASES` lists every case per release, exactly. The release under test then runs `update --dry-run --json` (`plan.json`, `plan.exit`), `update --dry-run --force --json` (`plan-force.json`) and `update` (`applied.txt`, `applied.exit`, `applied.stderr` when non-empty). Both dry runs are checked to write nothing.

`before.json` and `after.json` are the project and HOME before the dry runs and after the applied run, in the detect format with links as data; the `openspec/` tree is left out. File contents are stored once per release in `update-migration/texts.json`, keyed by the first 16 hex digits of their sha256, and a layout value `"@<key>"` names one. `FixtureLayout.materialize(..., texts)` resolves them.

| Case | Seed | What it shows |
|---|---|---|
| `unedited` | Claude and Cursor | the migration itself |
| `edited` | the same, plus a line appended to `.claude/commands/opsx/explore.md` and both `openspec-explore/SKILL.md` copies | 2.0.0 keeps the edited copies and reports them; 2.1.x deletes them and reports nothing. All three keep the edited command file and report it |
| `notes-beside-skill` | Claude and Cursor, with a `notes.md` and a `.DS_Store` in both `openspec-explore` folders | 2.1.x deletes the files beside a skill |
| `shared-folder` | Claude and Codex, with the shared `openspec-explore/SKILL.md` edited | 1.x already wrote `.agents/skills/.openspec-target`, so the plan updates it; 2.0.0 notes `edited-skills` |
| `nested-commands` | Gemini and Claude | command files in nested `opsx/` folders, `.toml` included |
| `narrow-profile` | Claude, with the workflows `explore` and `apply` only | 1.17 texts the released-file set doesn't hold |
| `after-2.0.0-kept` (2.1.x) | `edited`, then updated by 2.0.0 | 2.1 deletes both copies 2.0.0 kept, with no marker add in the plan |
| `eve-edited` (2.1.1) | Eve set up by 2.1.1, its `agent/skills/openspec-explore/SKILL.md` edited | an edited copy written in place of a link is overwritten: an `update` in the plan |
| `eve-from-2.1.0` (2.1.1) | Eve set up by 2.1.0, untouched | unedited Eve copies refreshed in place: `update`s that are not edits |
| `router-from-2.1.1` (2.2.0, 2.3.0) | set up by 2.1.1 (`--scope project`, Claude), untouched | the router's files and the `.claude/skills/openspec` link are added; on 2.3.0 the six shared skills are updated too, since 2.3.0's texts differ |
| `router-unedited` (2.2.0, 2.3.0) | set up by 2.2.0, untouched | nothing of the router is planned: the at-risk negative |
| `router-reference-edited` (2.2.0, 2.3.0) | set up by 2.2.0, `.agents/skills/openspec/references/answers.md` edited | the edited reference alone is planned as an `update`, which repairs (overwrites) it |
| `router-copy-edited` (2.2.0, 2.3.0) | Eve set up by 2.2.0, `agent/skills/openspec/references/answers.md` edited | the edited copy is overwritten in place: an `update` tagged `eve` |
| `router-skill-edited` (2.2.0, 2.3.0) | set up by 2.2.0, the router's `.agents/skills/openspec/SKILL.md` edited | the edited `SKILL.md` alone is planned as an `update` |
| `router-from-2.2.0` (2.3.0) | set up by 2.2.0 (`--scope project`, Claude), untouched | the shared skills and the router are updated, and `references/without-skills.md`, which 2.3.0 no longer generates, is deleted |
| `router-dropped-reference-edited-from-2.2.0` (2.3.0) | the same, `references/without-skills.md` edited | the edited reference is deleted all the same, with no note (exit 0) |
| `shared-2x-edited` | set up by the release under test (Claude), the shared `openspec-explore/SKILL.md` edited | planned as an `update` on every release; only 2.0.0 notes `edited-skills` |
| `shared-2x-edited-from-2.0.0` (2.1.x, 2.2.0, 2.3.0) | set up by 2.0.0, the shared `openspec-explore/SKILL.md` edited | every shared skill is planned, since 2.0.0's texts differ; only the edited one is the user's |
| `shared-2x-edited-from-2.1.1` (2.2.0) | set up by 2.1.1, the shared `openspec-explore/SKILL.md` edited | 2.2.0 writes 2.1.1's texts, so only the edited skill (and the router's add) is planned |
| `shared-2x-edited-from-2.2.0` (2.3.0) | set up by 2.2.0, the shared `openspec-explore/SKILL.md` edited | 2.3.0's texts differ, so every shared skill is planned; the edited one is overwritten |
| `shared-2x-unedited-from-2.0.0-custom` (2.1.x, 2.2.0, 2.3.0) | set up by 2.0.0 under a custom profile (`propose`, `explore`), untouched | 2.0.0's texts for that profile are planned as `update`s that are not edits |
| `shared-2x-unedited-from-2.1.0` (2.1.1, 2.2.0, 2.3.0) | set up by 2.1.0 (core), untouched | 2.1.0's `openspec-archive-change` differs from 2.1.1's, so it is planned: an `update` that is not an edit |
| `router-from-2.3.0` (2.4.0, 2.4.1) | set up by 2.3.0 (`--scope project`, Claude), untouched | every core skill, the router's `SKILL.md` and `references/answers.md` are `update`s that are not edits; 2.4.1 adds `references/project-config.md`; nothing is at risk |
| `router-from-2.3.0-scope-recorded` (2.4.0, 2.4.1) | the same, with `skillsScope: project` added to `openspec/config.yaml`, as 2.3.0's interactive update saves it | the same project updates, but `asks` is false and 2.4.1 plans no `globalSkills`: the saved choice keeps the skills in the project unasked |
| `router-reference-edited-from-2.3.0` (2.4.0, 2.4.1) | the same, `references/answers.md` edited | the edited reference is overwritten: at risk, as an `update` |
| `router-skill-edited-from-2.3.0` (2.4.0, 2.4.1) | the same, the router's `SKILL.md` edited | the edited `SKILL.md` is overwritten: at risk, as an `update` |
| `shared-2x-edited-from-2.3.0` (2.4.0, 2.4.1) | the same, the shared `openspec-explore/SKILL.md` edited | every shared skill is planned, since 2.4's texts differ; only the edited one is the user's |
| `router-from-2.4.0` (2.4.1) | set up by 2.4.0 (`--scope project`, Claude), untouched | 2.4.1 rewrites explore, the router's `SKILL.md` and `answers.md`: `update`s that are not edits |
| `shared-2x-edited-from-2.4.0` (2.4.1) | the same, the shared `openspec-explore/SKILL.md` edited | the edited skill is overwritten: at risk, as an `update` |
| `profile-shrink` | set up by the release under test, then the profile cut to `propose` and `explore` | shared skills and their links deleted, tagged `openspec` |
| `profile-empty` | the same with no workflows | the marker `.agents/skills/.openspec-target` deleted too |
| `command-left-in-place` | as `unedited`, with `.claude/commands/opsx/` made read-only | `Left N command files in place because they could not be read or removed:` |
| `retired-tool-edited` | Amazon Q, one file edited | `  Kept N file(s) in .amazonq/ that differ …`: the header indented two spaces, the paths four |
| `shared-own-skill` (2.0.0, 2.1.1, 2.2.0, 2.3.0) | Claude, plus a user's own `.agents/skills/openspec-explore/SKILL.md` | 2.0.0: `Kept 1 skill in .agents/skills as your own: …`; 2.1.1 and 2.2.0 overwrite it (an `update` in the plan) and print nothing |
| `kilocode-1131`, `qwen-160` (2.0.0, 2.1.1, 2.2.0, 2.3.0) | Kilo Code set up by 1.13.1; Qwen by 1.6.0 | the plain plan deletes the six old command files (`.kilocode/workflows/opsx-*.md`, `.qwen/commands/opsx-*.toml`), tagged `openspec` |
| `kilocode-1131-edited`, `qwen-160-edited` (2.0.0, 2.1.1, 2.2.0, 2.3.0) | the same, `opsx-explore` edited | the plain plan holds the whole cleanup back (note `legacy-artifacts`); `plan-force.json` deletes all six |
| `former-root-link` (2.0.0, 2.1.1, 2.2.0, 2.3.0) | Codex and Kimi, with `.kimi/skills/openspec-*` links into `.agents/skills` | 2.0.0 deletes the shared skills through the links and rewrites them; 2.1.1 and 2.2.0 leave linked paths alone |
| `former-root-link-edited` (2.0.0, 2.1.1, 2.2.0, 2.3.0) | the same, the shared `openspec-explore/SKILL.md` edited | 2.0.0 skips that skill's delete; every release overwrites the shared copy, and only 2.0.0 notes `edited-skills` |
| `read-only-applied` (2.1.0) | as `unedited`, with one skill folder made read-only | the applied update fails for a reason other than Git (exit 1, `EACCES`) |
| `no-network` (2.1.0) | as `unedited`, with every proxy variable pointed at a closed local port (Git present) | exit 1, the project unchanged; stdout says `Failed to clone https://github.com/Fission-AI/OpenSpec.git` (the temporary clone folder is written as `/tmp/skills-clone`) |
| `no-git` (2.1.0) | as `unedited`, the applied update run with a PATH holding only node | exit 1, the project unchanged; stdout names Git |

What each release does, from these captures:

| | 2.0.0 | 2.1.0 and 2.1.1 |
|---|---|---|
| Cursor's copy deletes | tool `cursor` | tool `openspec` |
| Edited tool-folder skill copy | kept, left out of the plan; `Kept N skill folder(s) with your own changes: …` | deleted, listed in the plan; nothing printed |
| Unedited copies | `Replaced N unchanged skill copies in tool folders with the one shared copy in .agents/skills.` | nothing printed |
| Edited command file | kept, left out of the plan; `Kept N command file(s) that do(es) not match what OpenSpec generated (likely edited):` and the indented paths | same |

The `after-2.0.0-kept` seed is checked against the committed `2.0.0/update-migration/edited/after.json`, and a re-run reproduces every file. The reports of edited or left prompt files in the home folder print only after the legacy-cleanup flow, which a non-interactive run doesn't reach, so they have no capture.

## `2.1.1/parity-corpus-2x/` and `<version>/validate-parity-corpus-2x{,-strict}.json`: the rules releases added after 1.13

From `scripts/capture-validator-parity-2x.py`, on 1.14.0, 1.14.1, 1.14.3, 1.15.0, 1.16.0, 1.16.1, 1.17.0, 2.0.0, 2.1.0 and 2.1.1 (each rule's first release is captured beside the release before it). The corpus is committed once under `2.1.1/parity-corpus-2x/` and copied into a project set up by `init --tools none`, so its root reads `/fixture/parity-corpus-2x`. `ValidatorVerdictReleaseParityTest` holds the built-in validator, following each release, to that release's verdicts.

Each spec or change isolates one rule, so its verdict names the rule:

| Items | Rule | Strict-failing from |
|---|---|---|
| `len-501`, `len-two-lines` (two 250-character lines joined by a newline), `len-comment` (an HTML comment counts), `len-metadata-only` (a body that is only a `**Note**:` line counts), `added-long`, `base-long`; `len-500`, `len-metadata-plus-text` (metadata dropped beside text) and `len-h5-break` (the text ends at a `#####` heading) pass | requirement text over 500 characters | 1.14.1 |
| `step-missing-when`, `step-lowercase-prose`, `step-and-only`, `step-fenced`, `step-header-only`, `step-lower-label` (`#### scenario:`), `step-delta` (an ADDED delta), `step-modified-delta` (a MODIFIED delta); `step-bold-lower`, `step-underscore`, `step-colon-inside`, `step-bare-upper`, `step-and-with-when`, `step-html-comment`, `step-under-h5`, `step-unlabeled-note`, `step-bodiless`, `step-removed` (REMOVED is never checked) and `step-after-section` (a scenario under a later `## Notes` is not the requirement's) pass | a scenario needs a trigger and an outcome | 1.16.0 |
| `grow-short`, `grow-rename` (renamed, then modified under the new name), `grow-chain` (renamed twice); `grow-equal` and `grow-no-main` pass | a MODIFIED requirement that grows past 500 | 2.1.1 |
| `fm-delta`, `fm-bom-crlf`, `fm-comment-title`, `fm-quoted-key`, `fm-empty` | delta front matter: "text above the first `##`" until 2.1.0, accepted on 2.1.1 | 1.14.3 until 2.1.0 (1.14.1 has no such warning) |
| `fm-indented`, `fm-thematic`, `fm-heading-before-close`, `fm-unclosed`, `fm-comment-only` | not front matter, so "text above the first `##`" (and, for a stray `## Notes`, "Section … is not carried") on every release | 1.14.3 |
| `unspaced-header` | invalid on every release (default and strict) | always |
| `inline-fence`, `base-short`, `base-rename` | valid everywhere | never |

1.14.0 passes every item under `--strict` except `unspaced-header`: it has neither length rule nor the "not carried into the main spec" warnings. The plugin leaves those warnings to the CLI, so on the front-matter items it is laxer by design, and the release-parity test pins exactly those items.

`<version>/instructions/instructions-apply-wrapped.json` (2.0.0, 2.1.0, 2.1.1) is `instructions apply --json` over a `tasks.md` with a wrapped task, a hard line break, a task followed by a note bullet and a plain task. The descriptions are joined (the note bullet is not), and the counts are the checkbox counts (4 tasks, 1 done).

## `<version>/store-root/`: how the CLI resolves the OpenSpec root

From `scripts/capture-store-root.py`, on 1.5.0, 1.6.0, 1.7.0, 1.13.0, 1.13.1, 1.15.0, 2.0.0, 2.1.0, 2.1.1, 2.2.0, 2.3.0, 2.4.0 and 2.4.1. Stores and `store:` pointers arrived in 1.5.0 and the global `defaultStore` in 1.7.0. From 1.13.1 a `specs/` or `changes/` folder holding `.openspec-store/store.yaml` is a store kept at that path, not planning (`project-config.js` `isPlanningDirectorySync`); the `marker` phase's layouts, and `global-default-beside-store-marker`, record each side. Upstream's resolver is unchanged from 1.16.0 on. From 2.3.0 the pointer is read without the config's `lifecycle:` block (`parseConfigYaml`): `pointer-beside-lifecycle-alias` (`store: demo` beside a block holding an alias with no anchor) resolves `demo` on 2.3.0 and is `invalid_store_pointer` before; `pointer-beside-lifecycle-syntax-error` is `invalid_store_pointer` on every release.

One scratch world holds every layout. The CLI sets up the healthy store `demo` itself with `store setup`. The broken entries (`impostor`, whose metadata names `demo`, and `sick`, with no `openspec/`) are appended to the registry by hand, because the CLI won't register them. Each scenario runs `context --json` from its directory.

- **`world.json`** holds every directory and file relative to `<W>`, the XDG directories the CLI used, and per phase (`empty`, `stores`, `marker`, `dedicated` from 2.4.0, `default`, `stale-default`, `empty-default`, `broken`) the registry and global config exactly as the CLI wrote them. On 1.5.0, `config set defaultStore` is refused as an unknown key, so it is written with `--allow-unknown`. That records that 1.5.0 ignores it.
- **`scenarios.json`** holds `{name, cwd, phase, default_store, store_flag, context, stderr, exit}`. `store_flag` is the `--store <id>` a run passed, or null. `local_unreadable: true` marks the one run made with the project's `openspec/.local` unreadable (mode 000); the replay sets the same permission, and skips the run where the file system has none or the user reads it anyway.

### Store health (1.6.0)

In the `broken` phase, registered stores whose `openspec/` lacks or misshapes a planning folder (`inspectOpenSpecRoot`): `store-health-config-only`, `store-health-no-archive`, `store-health-no-changes`, `store-health-archive-is-a-file`, `store-health-changes-is-a-file` and `store-health-three-reasons` (no config, `specs` and `changes` as files).
- **1.5.0** requires `specs/`, `changes/` and `changes/archive/`. The first three layouts are `unhealthy_store_root`, naming each missing folder ("Missing openspec/specs/. Missing openspec/changes/. Missing openspec/changes/archive/."). A `changes` that is a file fails the run with `context_failed`, "ENOTDIR: not a directory, stat '…/openspec/changes/archive'", because the archive is looked at through it.
- **From 1.6.0** the first three resolve. The others are `unhealthy_store_root`, with every reason in order, joined by a space ("…/ exists but is not a directory.").

### The store map form and dedicated checkouts (2.4.0)

From 2.4.0 a `store:` key may be a map, `{id, checkout: shared|dedicated}` (`project-config.js` `parseStoreDeclaration`), and a dedicated project resolves through the binding file `openspec/.local/store-checkout.yaml` that `store bind` writes (`root-selection.js` `resolveDedicatedStoreRoot`, `store/binding.js`). 2.4.1 is byte-identical to 2.4.0 here.

- **The `map-*` layouts, on every release** (`stores` phase): an id-only map, `checkout: shared`, an unbound `checkout: dedicated` (registered and unregistered store), an unknown key, an unknown or null `checkout`, no id, a numeric id, an empty map, an invalid id (with and without `dedicated`), an unknown store, a dedicated map beside a planning tree, and an `openspec/.local` that is a file. Before 2.4.0 every map is `invalid_store_pointer` with "the store key must be a single store id string" (none for the planning-tree case, whose malformed pointer gives no warning). From 2.4.0 the valid maps resolve, the invalid ones give the `invalid_map` reason, and `non_string` is reworded ("a store id, or a map with id and checkout"), which `malformed-pointer`, `empty-store-key` and `store-marker-beside-malformed-pointer` show.
- **The `dedicated` phase, 2.4.0 and later.** Copies of the store (`stores/demo-*`), a store `other`, an unhealthy copy and a non-store folder are the checkouts. Each project's binding is written once, by `store bind` or by hand, and never touched again, so `world.json`'s final tree is what every run saw.
  - Resolved: `dedicated-bound` (also from a subfolder), `dedicated-bound-inside-project` (a checkout in the project's own `openspec/.local/demo`, bound with a relative path), `binding-in-original-project`. Their `root` carries `binding`.
  - `store_checkout_unbound` (`recovery: agent`): after a refused bind, after `unbind`, and above a nested Git checkout. The fix names the registered checkout when the store is registered.
  - `store_checkout_binding_invalid` (`recovery: user`): an unparseable binding, missing fields, a binding that is a folder (Node's `EISDIR` text), another store's binding, a copied project (`binding-project-moved`), and a bound checkout that is missing, another store's, unhealthy or not a store.
  - `store_checkout_project_mismatch` (`recovery: user`): a `.git` file in `dnest/sub`, from it and below it.
  - The `dedicated-more` phase: the unbound fix's hint with a remote from the registry entry (`withremote`, hand-added) and from the store metadata (`metaremote`); a bound checkout whose metadata doesn't parse, and one that is a file (Node's `ENOTDIR` inside "has unreadable store metadata"); an empty binding, a non-string `store`, a list `path` and an empty `project` (all "it needs store, path, and project"); a relative `path:` (resolved from the directory the command runs in); and `dlink`, a directory link to `dbound` (`world.json` `links`), which resolves because the binding names the canonical project. `binding-folder-unreadable` (`dnoaccess`): with `.local` unreadable, the binding is unreadable (`EACCES`, recovery `user`), not missing. The hand-added registry entries are taken out again afterwards, so later phases see the registry as the CLI wrote it.
  - The `broken-registry` phase: a registry that doesn't parse drops the unbound fix's hint (`mapded`), and a bound project still resolves (`dbound`).
  - `store-flag-*`: `context --store demo` inside a checkout (source `store`), in dedicated, shared and string-pointer projects, past a malformed or invalid-map pointer, and with another store. The plugin never resolves with `--store`, so these are evidence only.
- **`bind.json`** (2.4.0 and later): each `store bind|unbind --json` run, `{name, cwd, phase, args, result, stderr, exit, binding_before, binding_after}`. The runs cover a bind and its repeat (`changed: false`), `store_bind_already_bound`, a relative path, `store_bind_registered_checkout`, `store_checkout_project_mismatch`, `store_bind_not_a_checkout` (a non-store and another store's checkout), `store_bind_not_dedicated` (a string pointer and a shared map), `store_bind_not_a_pointer_project`, `store_bind_no_project`, and `unbind` (removed, then nothing to remove, nested, no project, a string pointer).
- **`local-state.json`** (every release): `list --specs`, `list` and `validate --all` (all `--json`) in `plocal`, a planning root holding a store checkout with a broken spec and a change in `openspec/.local/demo`; from 2.4.0 also in `dlocal`, bound to such a checkout. On every release the CLI counts only `plocal`'s own spec, never what `.local/` holds.

`StoreRootContractTest` rebuilds the world in a temp directory for each scenario and holds `RootResolver` to the CLI's root path, source, store id and problem code, following that release. `no_openspec_root` and `no_root_with_registered_stores` count as "not set up", since the plugin offers init instead.

## Explore listings across releases (`<v>/explore/`, `<v>/update/`)

`scripts/capture-explore-fixtures.py`, run against each release from the shared package cache (`OPENSPEC_BIN="node <package>/bin/openspec.js"`, never a pinned npx), on 2026-11-28 for 1.3.0, 1.4.0, 1.6.0, 1.7.0, 1.8.0, 1.9.0, 1.10.0, 1.11.0, 1.12.0, 1.13.1, 1.13.2, 1.14.0 and 1.14.3, beside the earlier 1.15.0–2.2.0 captures.

- **Flags and tools.** Each run passes only the quiet `init` flags that release's `init --help` lists (1.7.0 has no `--no-copilot-cloud`). Below 2.1 it captures only the tools that release's `init` takes, read from its refusal of an unknown tool ("Available values: ..."). The registry dump of 1.3.0–1.7.0 holds `agents`, which `init` takes from 1.8 on. 1.13.2 has no `ai-tools.json`, so its whole tool list comes from there; `ExplorePathsContractTest` checks it holds every tool of 1.13.1's dump.
- **Samples.** A sample a release can't produce is skipped: the shared `.agents` skill before 1.8, the custom-profile `claude-skill-explore-only.md` on 1.3.0 and 1.4.0 (no custom profiles yet).
- **What they show.** One change point per tool: Trae gains a command in 1.6.0; Kimi's skills (`.kimi` → `.kimi-code`), Qwen's command (`.toml` → `.md`) and Devin's (`.windsurf/workflows` → `.devin/workflows`) move in 1.7.0; Codex's skills move into `.agents` in 1.8.0; Antigravity's skills and workflows from `.agent` to `.agents` in 1.11.0; Kilo Code's command from `.kilocode/workflows` to `.kilo/command` in 1.13.2. On 1.3–1.6 Codex also writes `~/.codex/prompts/opsx-*.md`, which the plugin deliberately doesn't read (see `docs/cli-parity.md`).
- **`update/` listings** for these releases are captured by the same runs but not yet replayed. They are the 1.x evidence for the update-migration parity entry (leftover command files a 2.x `update` removes).

## `<version>/validator-rules/`: validator rules that arrived by release

From `scripts/capture-validator-rules.py`, on 1.6.0, 1.7.0, 1.10.0, 1.11.0, 1.12.0, 1.13.0, 1.13.1, 1.13.2, 1.14.0, 1.16.0, 1.16.1, 2.1.1 and 2.2.0. `cases.json` holds one small project per case (`files`), run as `openspec validate --all --json` (`exit`, `result`) and again with `--strict` (`exitStrict`, `resultStrict`), the project path replaced by `/fixture/demo-project`.

The cases, by the release each rule arrived in:
- **A requirement outside every delta section** (`orphan-*`): reported from 1.13.1 as a WARNING, and from 1.16.1 an ERROR under `## Deprecated Requirement(s)`. That includes one above the first section.
- **`*`/`+` bullets** (`rename-*`, `removed-*`): read from 1.13.0. An unpaired rename (`rename-lone-from-*`) is an ERROR from 1.13.1.
- **`skip_specs`** (`skip-specs-*`): honored from 1.7.0, with the conflict and invalid-metadata errors.
- **A main spec's Purpose** (`purpose-*`): a missing or empty Purpose stops the spec at one ERROR, and one under 50 characters is too brief, on every release. A placeholder is reported from 1.11.0, a lowercase marker only before punctuation from 1.13.2, and `## Purpose ##` is read from 1.16.1. `delta-purpose-tbd` shows a delta's Purpose isn't checked.

`ValidatorRulesByReleaseContractTest` replays every case's delta and main spec through the validator on its release. `SkipSpecsByReleaseTest` replays the `skip_specs` cases on the platform.

## `<v>/config-yaml/` — how each release parses its YAML (YAML 1.2)

Captured by `scripts/capture-config-yaml.py` on 1.3.0, 1.4.1, 1.5.0, 1.15.0, 1.16.0, 2.1.1, 2.2.0, 2.3.0, 2.4.0 and 2.4.1, each case in a fresh isolated HOME. Every release reads its YAML with the npm `yaml` package's defaults; the cases are where YAML 1.1 (SnakeYAML) and that parser read the same text differently.

- **Config cases** (`config.yaml`): boolean words (`context: on`, rules `yes`/`off`, `store: on` in a bare directory so the pointer is read), a duplicate key, a `<<` merge, a local tag and `!!int abc`, an alias bomb, the alias limit's edges (`alias-flat-99`/`-100`/`-101`, two anchors, a collection, nested anchors), a `%YAML 1.1` directive and `1:30`. Each holds `instructions-proposal.json|.stderr|.exit` (the `context` read, or the "could not parse" warning) and `validate-all.json|.stderr|.exit` (from 1.16 an unparseable config fails it).
- **Rule shapes** (`rules-*`), each on `proposal` so `instructions proposal` shows what is kept: a list (`rules-list`, with a `tasks` list beside it), a string (`rules-scalar`), a list holding a number (`rules-mixed-list`), a list with an empty string (`rules-empty-strings`), `[]` (`rules-empty-list`), a list in place of the mapping (`rules-not-map`) a number key beside `proposal` (`rules-number-key`, warned about as `"1"`), and every kind of key after `proposal` (`rules-odd-keys`: a word, `10`, `2`, `true`, `1.50`, `~`, `? [x, y]`, `? {k: v}`, `-0`, `007`). Its "Unknown artifact ID" warnings name each key as the CLI holds it, in its order: `"0" "2" "7" "10" "zeta" "true" "1.5" "" "[ x, y ]" "{ k: v }"`. Every release reads them alike: only `rules-list` and `rules-empty-strings` (without the empty string) keep proposal rules.
- **Metadata cases** (`meta-*`): the demo change's `.openspec.yaml` (`openspec.yaml`) with `skip_specs: yes` or a duplicate key, plus `status.json|.stderr|.exit`.

Replayed by `ConfigYamlReleaseContractTest` (`cliFixtureTest`) and `CliYamlTest`.

## `<version>/change-discovery/`: which change folders each release finds

From `scripts/capture-change-discovery.py`, on 1.3.0, 1.5.0, 1.6.0, 1.7.0, 1.8.0, 1.13.2, 1.14.0, 2.3.0, 2.4.0 and 2.4.1 (2026-12-10; recaptured 2026-12-21 with the named runs and the symbolic-link case; 2026-12-23 with the link runs and cases below, under `TZ=UTC`, and 1.8.0 added). `cases.json` holds each case's tree as a files map (`files`: git keeps neither `.DS_Store` nor an empty folder), and its runs (`runs`, each with `exit`, `stdout`, `stderr`): `list --json`, `list --archived --json`, `validate --all --json`, and for `mixed` also `validate .draft --type change --json`, `status --change .draft --json` (`statusDraft`) and `instructions apply --change .draft --json` (`applyDraft`), and last `archive .draft --yes` (`archiveDraft`), which archives it on every release. A case with symbolic links lists them in `links` (path to target); a case whose last run may archive records the tree after it in `after` (`mainSpec`, and each entry of `changes/` and `archive/`: `folder`, `file`, or `{link, resolves}`).

- **`mixed`**: an active change, a hidden one (`.draft`), one with only `tasks.md` (`no-proposal`), an archived change, a hidden archived folder (`.trash`), `.DS_Store` in the archive and `README.md` in `changes/`. `list` keeps `.draft` on every release. `list --archived` is refused before 1.14.0, and from it drops `.trash`. `validate --all` skips `.draft` on every release, and skips `no-proposal` before 1.6.0. Named outright, `.draft` is validated on every release.
- **`archive-hidden-only`**: no active change, and only hidden entries in the archive. Every run finds no change.
- **`symlinked-change`**: `add-visible` and `linked`, a symbolic link to a change folder in `elsewhere/linked`. `list` and `validate --all` skip `linked` on every release; `status --change linked` (`statusLinked`) and `instructions apply --change linked` (`applyLinked`) accept it, with the link's target as the change folder. `validate linked` and `show linked` report "Unknown item 'linked'"; with `--type change` they accept it. `validate --changes` skips it. `archive linked --yes` (`archiveLinked`, last) syncs the specs and moves the link itself through 1.7.0, leaving it pointing at nothing from the archive; from 1.8.0 it refuses ("is a symbolic link") and writes nothing.
- **`archived-link`**: an active change and, at `changes/archive/2026-01-01-linked`, a link to an archived change folder. `list --archived` (1.14.0+) and `validate --all` skip it.
- **`changes-dir-linked`**: `openspec/changes` is itself a link to `store/changes`, which holds a change and an archive. `list` finds the change on every release.
- **`target-link-live`** and **`target-link-broken`**: an active change and, at the name its archive folder gets (`archiveName`), a link to a folder, or to nothing; then `archive add-visible --yes` (`archiveVisible`). Before 1.8.0 the specs are written, then the live link is refused ("already exists") and the move onto the broken one fails (`ENOTDIR`); from 1.8.0 both are refused ("already exists") before any spec is written. The change stays active in every run.

`statusDraft` and `applyDraft` refuse `.draft` on every release: before 1.7.0 "Change name can only contain lowercase letters, numbers, and hyphens", from 1.7.0 "Change name cannot start with a dot".

`ChangeDiscoveryContractTest` replays `mixed` and `archive-hidden-only` through `ChangeService` and the built-in validator on each release, and checks that Apply, Continue, Verify and Revise offer exactly the changes `statusDraft` and `applyDraft` accept. Its in-memory project can't hold a symbolic link, so it checks the link cases' runs, and `ChangeDiscoveryOnDiskContractTest` replays them on a real disk: discovery, the archive target check, Bulk Archive's early check, and the plugin's own archive on CLI 1.4 and with no CLI.

## `<v>/archive-presets/` — archive on a copy of a project that links presets by folder

Captured by `scripts/capture-archive-preset-links.py` on 2.3.0, 2.4.0 and 2.4.1. The project is at `root/project/`, its collections beside it at `root/<name>/`, linked as `../../<name>`. Cases: `relative-link` (the change uses the preset), `relative-link-no-preset` (it names only a schema), `relative-link-via-symlink` (the run starts from `root/alias/deeper/project-link`, a link to the project at another depth), `absolute-missing` (`path: /osp-missing-presets`) and `name-conflict` (two links naming `team`).

Each case holds its input (`config.yaml`, `change.txt`, `change-meta.yaml`, `demo/main-before.md`, `demo/delta.md`, `collections/`, `via-link.txt`) and three runs of `archive <change> --yes --json`, each with `archive.json`, `exit.txt` and, when it archived, `main-after.md`:

- `in-place/`: in the project;
- `on-copy-verbatim/`: on a copy in the system temp folder with `config.yaml` as written. On 2.4.x the relative links resolve from the temp folder and every relative case stops with `preset_collection_missing`;
- `on-copy-absolute/`: on such a copy with each relative link the absolute folder, double-quoted, as the plugin writes it (relative cases only). It archives as in place, with the same spec bytes.

On 2.3.0 every run archives. Paths are sanitized to `/fixture/demo-project` (the project, also as reached through the link), `/fixture/copy` (a copy), `/fixture/tmp` (the copy's parent) and `/fixture/root`.

## `<v>/task-progress/` — how each release counts a change's tasks

Captured by `scripts/capture-task-progress.py` on 1.3.0, 1.4.0, 1.5.0, 1.6.0, 1.7.0, 1.8.0, 1.13.0, 1.13.1, 1.13.2, 1.14.0, 2.3.0, 2.4.0 and 2.4.1, each project in a fresh isolated HOME. Projects:

- **`grammar` and `markers`:** the `1.13.2/task-grammar` and `task-markers` trees, replayed byte for byte (CRLF, BOM and lone-CR lines are the input).
- **`edges`:** one change per edge line.
- **`tracks`:** seven custom-schema layouts: a nested glob, a todo file, no apply block, tracks naming no artifact, a glob matching nothing, a glob `apply.tracks` (`work/*.md`) that no artifact generates (`t-glob-tracks-unmatched`: `list` counts `tasks.md`; `apply` reads the value as one path before 1.13.2, blocked as "The *.md file is missing", and `work/a.md` and `work/b.md` from 1.13.2), and `t-unreadable`. That last one's tracked `todo.md` is made unreadable (`chmod 000`) only while the CLI runs, so its stored copy is readable and the no-CLI port isn't compared on it. Before 1.13.2, apply fails the run on it.

- **`tracks-paths`** (every release): twelve changes, each with a schema of its own whose tasks artifact `generates` the value its `apply.tracks` names, so both sides read it, and a `tasks.md` counting 1/1 beside a tracked file counting 1/3. The values: `/todo.md`, `../outside.md` (the file is `changes/outside.md`), `../absent.md`, `../p-tracks-abs` (another change's folder), `sub/../todo.md`, `todo\0.md` (a YAML escape), `""` (tasks.md is generated), `.`, `\todo.md`, and `todo.md` as a folder holding `inner.md`; then `p-generates-abs` (another artifact generates `/notes.md`) and `p-template-outside` (a template `../outside.md`). From 1.8.0 every value but the two folders inside the change fails `instructions apply` (`change_error`, `relativePathSchema`) and `list` counts `tasks.md`. Before 1.8.0 `/todo.md`, `sub/../todo.md` and `../outside.md` are tracked (1/3, and from 1.6.0 on the list side too), `""` is no tracking, the NUL, `\todo.md` (on POSIX, where it's captured) and `../absent.md` are blocked, and the three folders fail the run with EISDIR. From 1.13.2 the two folders inside the change are blocked.
- **`no-schema`** (every release): the config names `todo-local`, a schema of the project's that tracks `todo.md`. The change files: only `created:` (`n-no-schema`), `schema: ""`, a `created:` that isn't `YYYY-MM-DD`, `todo-local.yaml`, `no-such-schema`, `spec-driven` (`n-other-schema`) and `todo-local` (`n-plain-schema`). From 1.4.0 `list` counts the first five from `tasks.md` and `apply` refuses them (in text on 1.4.0, `change_error` from 1.5.0; on 2.4.x a missing schema reads "schema or preset is required"), while the last two count with their own schema. 1.3.0's `apply` counts the change's own schema when it names a real one and the config's otherwise. Before 1.6.0 `list` counts only `tasks.md`.

Each project holds its input tree (`openspec/...`), `list.json|.exit|.stderr` (`list --json`), and `apply/<change>.json|.exit|.stderr` (`instructions apply --change <change> --json`).

On 2.3.0, 2.4.0 and 2.4.1 forty-one more projects hold preset changes. Each also keeps its preset collections (`collection/`, `collection-own/`), linked from config.yaml by a relative `path:`:

- **`presets`:**
  - `team` names `team-flow`, a schema only its collection has, which tracks `todo.md`.
  - `plain` names the built-in `spec-driven`.
  - `own-builtin` names `spec-driven` in a second collection that defines its own, tracking `todo.md`.
  - A plain change sits beside them.
- **`preset-not-linked`:** a change names `ghost`, which no link uses.
- **`preset-project-only-schema`:** the linked preset `shadow` names `todo-local`, which only the project has.
- **`preset-no-file`:** the linked `no-file` has no `presets/no-file.yaml`.
- **`preset-missing-collection`:** the only link points to a folder that isn't there.
- **`preset-repo`:** `team` and `plain` come through a `repo:` link (a refused local address) instead of a path. The commit is placed before the runs where the CLI downloads it, found with a probe run as in `preset-download/`. Its copy is under `data/`, at the path `download.txt` gives relative to the CLI's data folder.
- **`preset-repo-missing`:** the same link with nothing placed. 2.4 tries the download, and every command fails with `preset_download_failed`.
- **`preset-unreadable`:**
  - `preset: ""` and `preset: 3`: `list` counts `tasks.md`, and `apply` fails for that change with `preset_unreadable`.
  - A preset-only change, with no `schema:`. 2.4 counts it with its preset's schema. On 2.3.0 `list` counts `tasks.md` and `apply` fails.
- **`preset-schema-folder-only`:** the collection's `schemas/spec-driven/` has no `schema.yaml`, so the built-in one is used.
- **`preset-no-templates`:** a collection schema with no `templates/` folder counts as usual.
- **`preset-config-unparseable-no-key`:** a config that doesn't parse and has no `presets` key links nothing. The preset change is `preset_not_linked`, while the plain change still counts.
- **Projects whose every command stops on 2.4:**
  - `preset-schema-case`: the schema is named in another case than its folder.
  - `preset-schema-path`: the schema is named as a path.
  - `preset-bad-repo-link`: a short `sha` beside a working `path:` link.
  - `preset-bad-settings`: `context: 1`.
  - `preset-bad-schema`: a `schema.yaml` with no artifacts.
  - `preset-config-unparseable`: a config that doesn't parse and has a `presets` key.
  - `preset-bad-repo-url`: a `repo:` link whose address `repoUrlProblem` refuses.
  - `preset-bad-preset-yaml`: a preset file that doesn't parse.
  - `preset-presets-not-list`: `presets:` is a mapping.
  - `preset-path-with-sha`: a `path:` link with a `sha`.
  - `preset-tilde-path`: a `path:` starting with `~` (the folder it would name under `openspec/` exists).
  - `preset-name-conflict`, `preset-repo-and-path`, `preset-unknown-link-key`, `preset-empty-use`, `preset-non-kebab-use`, `preset-duplicate-use`: one link rule each.
  - `preset-unknown-field`: a preset file with a field a preset can't have.
  - `preset-root-backslash-path`: a `path:` of `\collection`, absolute on Windows only.
  - `preset-url-credentials`, `preset-url-upper-scheme`, `preset-url-space`, `preset-url-ssh-password`, `preset-url-file`: refused repo addresses.
- **Projects that count:** `preset-config-yml` (the config is `config.yml`), `preset-backslash-path` (`..\collection`), and the accepted addresses `preset-url-ssh`, `preset-url-short-ssh` and `preset-url-no-suffix`. `preset-empty-list` (`presets: []`) links nothing: its preset change is `preset_not_linked`.
- **`preset-symlinked-project`:** run from `via/nested/demo-project`, a symbolic link to the project at another depth (`symlink.txt`). The config links `../../team-presets`: beside the real project that is `team-presets/` (schema `team-flow`, tracking `todo.md`); beside the link it would be `via-team-presets/` (stored under that name; its preset names `spec-driven`). 2.4 counts the preset change's `todo.md` (1/3): it resolves the link from the root's real path, then `openspec/`. 2.3.0 ignores presets (1/2).
- **Decoys.** `preset-bad-repo-url`, `preset-bad-repo-link` and every `preset-url-*` project also have a commit planted where the plugin would look for the link's download (`decoy.txt` names each file under `data/`), so a refused link stops the CLI only because of the rule it breaks.

Each broken project also has a plain change. What the captures show:

- **2.3.0 ignores `preset:`.**
- **2.4.x counts a preset change with its preset's schema.** The collection's schema wins over a built-in of the same name.
- **A change whose preset isn't linked:** `list` counts it from `tasks.md`, and only that change's `apply` fails, with `preset_not_linked`.
- **Every other broken project:** `list` returns no changes and every `apply` fails. That includes the plain change, because 2.4 loads every linked preset before either command runs (`prepareLinkedPresets`).

Replayed by `TaskProgressContractTest`, `TaskProgressTest`, `TaskProgressPresetTest` and `ApplyDiskStateTest`. The no-CLI port doesn't check `preset-bad-settings` and `preset-bad-schema` (a deliberate difference in `docs/cli-parity.md`); the contract test asserts it still counts there.

## `<v>/config-schema-default/` — which config sets a run's schema beside a `store:` pointer

Captured by `scripts/capture-config-schema-default.py` on 1.3.0, 1.5.0, 1.13.0, 1.13.1, 2.2.0, 2.3.0, 2.4.0 and 2.4.1. Each of 58 layouts is one project whose `openspec/config.yaml` has no usable schema: every `store:` form (an id, an unregistered id, a map, a dedicated map, a shared map, a map with an unknown key, another `checkout`, an empty `checkout`, a numeric `id` or no `id`, a number, a list, an empty value, `""`, beside a `lifecycle:` block holding an alias with no anchor), each beside `changes/`, beside `specs/` and in a config-only folder; `store: demo` beside a `specs/` or `changes/` folder holding `.openspec-store/store.yaml`, and `store: 42` beside such a `specs/`; a config the CLI can't parse (a duplicate key) with no `store:`, beside `changes/`; a config with no `store:`; and `schema:` values the CLI can't use (none, `""`, `3`), one naming the store's schema, and `""` beside a followed pointer and beside one the CLI can't follow. The store `demo` is set up by the CLI and names its own schema, `store-flow` (spec-driven copied under that name into its `openspec/schemas/`), so `status` tells a run the store governs from one that defaulted.

`scenarios.json` holds `{version, integrity, layouts: [{name, config, planning, runs, change_in}]}`: `planning` is `changes`, `specs`, either with `+metadata`, or null; `runs` are `new change add-<name>`, `status --change add-<name> --json`, `doctor` (from 1.5.0) and `update`, each `{args, exit, stdout, stderr}`; `change_in` says where the change landed (`project`, `store` or null). Machine paths are `<W>`, `<T>`, `<PKG>` and `<INSTALL>`.

What they show:
- Beside a planning shape every pointer is read but not followed: the change lands in the project with `spec-driven`. `new change`, `status` and `doctor` print "… declares store '<id>', but this directory is a real OpenSpec root; the declaration is ignored." for a value the release accepts; `new change`, `doctor` and, from 2.3.0, `update` print "Warning: ignoring invalid store: field in <file> (must be …)" for one it refuses (one wording for every refused value: "a single store id string" before 2.4.0, "a store id, or a map with id and checkout" from it). `doctor` gives its own reason for a refused value, which from 2.4.0 tells a bad map apart. It also calls any config it can't parse an unusable pointer ("the config file could not be read as YAML"), even one with no `store:` key, where `new change` prints "could not parse … ignoring it".
- From 2.4.0 a map of `id` and an optional `checkout` of `shared` or `dedicated` is accepted; another key, another or empty `checkout`, a numeric `id` or no `id` is refused. Before 2.4.0 every map is refused.
- In a config-only folder, from 1.5.0, a pointer the release can follow sends the run to the store (`store-flow`); any other stops it. 1.3.0 has no stores: everything lands in the project.
- A store-metadata `specs/` or `changes/` is planning through 1.13.0 and not from 1.13.1.
- The `lifecycle:` alias makes a config-only pointer unreadable before 2.3.0 and is followed from it.
- "Invalid 'schema' field in config (must be non-empty string)" is printed by the workflow commands where the root is local, by `doctor` from 1.5.0 and by `update` from 2.3.0 even where a pointer is followed (2.2.0's non-interactive `update` reads no config); through 2.2.x nothing prints it beside a pointer the CLI can't follow.

`ConfigSchemaDefaultContractTest` builds each layout in its own folder and holds `ConfigValidationInspection` to it on every release: the missing-schema advisory exactly where the schema defaulted, the CLI's schema warning exactly where a command printed it (but for the recorded case above, before 2.3.0), and the `store:` key's warning exactly where `new change` printed one. `IgnoredStorePointerContractTest` resolves each layout with a planning folder: the warning `new change` printed, and the id or reason `doctor` gave, which the tree hint and notification show.

## `<v>/preset-download/` — where each release downloads a linked git preset, and which commands do

Captured by `scripts/capture-preset-download.py` on 2.3.0, 2.4.0 and 2.4.1, offline. Each project links presets from git repos at local addresses that refuse connections (`https://127.0.0.1:9/...`); SSH links fail at once through `GIT_SSH_COMMAND=false`. From 2.4.0 the CLI makes the collection folder `<data>/presets/<name>-<hash>` before Git runs, so a refused download still names where the commit would have gone. `scenarios.json` holds:

- **`scenarios`:** one project and data folder each. `--version`, then `list --json` and `list`, with their exit, stdout and stderr, and every folder under `presets/` afterwards. The links cover HTTPS, SSH and short SSH repos; names with `.git` or `.git/`, no path, odd and non-ASCII characters, and over 40 characters; a padded repo; upper-case and SHA-256 hashes; links the CLI refuses first (a short sha, an upper-case scheme); two pending links; and a store root's links, alone and with the pointing project linking them too. Each single-link form has a `-preplaced` twin whose commit folder, holding a valid preset, sits at the path a probe run found: the run uses it with no download, which pins the whole path.
- **`commands`:** every command of the plugin's catalog that the release has, run with one pending link: whether it made the `presets/` folder (`downloads`) and printed the download line (`line`). Arguments for `store register` and the commands after it use `{base}` for the run's own folder.
- **`stopped`:** a `list --json` whose fetch a local server holds open, killed with its process tree: what it leaves in the collection folder (`.tmp-<random>`).

2.4.0 and 2.4.1 are identical. 2.3.0 has no presets and downloads nothing. Replayed by `PresetDownloadContractTest`.
