#!/usr/bin/env python3
"""Capture how OpenSpec 2.3+ reads and reports lifecycle actions (`lifecycle:` in openspec/config.yaml).

2.3.0 added lifecycle actions: named agent instructions attached to workflow hooks. The CLI only resolves and reports
them (dist/core/lifecycle.js); it runs nothing. They reach the plugin through four outputs, each captured here for
every case:

    validate --all --json / text     a `config` item with id `lifecycle` when a block exists (only with --all)
    validate --changes --json        the same project without --all: no config item
    lifecycle actions --json / text  the configured actions by hook; also `--at change.apply.before`
    instructions create|apply|archive --json   the `lifecycle` / `lifecycleError` fields an agent acts on

Each case is one project in a fresh isolated HOME (scripts/lib/openspec_capture.py): a main spec, one complete change
(`demo`) and a config.yaml with the case's lifecycle block, so only the lifecycle block differs between cases.
Writes, under src/test/resources/fixtures/cli/<v>/lifecycle/<case>/:

    config.yaml                         the input
    <command>.json|.txt, <command>.exit the output and exit code; stderr, when any, in <command>.stderr

Paths are sanitized to /fixture/demo-project and /fixture/home. Packages come from the shared scratch cache, never npx.

2.2.0 is captured too, as the baseline: it has no lifecycle actions, so its runs show how the release before them
treats the same config files (an unknown top-level key, and the YAML errors 2.3.0 now confines to the block).

Store cases, under <v>/lifecycle-store/<case>/: which config file `validate --all` reads the block from when the root is a
store. Each case registers a healthy store `demo` (kept at /fixture/home/stores/demo) in its isolated HOME and runs from
the project directory. Where two files carry a block, each carries a different broken one (an unknown hook beside the
pointer, a bad mode in the store), so the captured message shows which file the CLI read. Each folder holds
`validate-all.json|.txt` with `.exit` (and any `.stderr`), and `layout.json`: the directory the CLI ran in, and every
directory and file of the project and the store, so a replay can rebuild the tree.

Apply cases, under <v>/lifecycle-apply/<case>/: the apply state for spec-driven and hand-written custom schemas (a
tracked file other than tasks.md, a glob, no tracking, an artifact named `create`), with layout.json for a replay. The
`ok` and `unconfigured` cases also capture plain artifact reads (`instructions proposal|tasks`), which carry no lifecycle
keys.

Usage: scripts/capture-lifecycle.py 2.2.0 2.3.0 2.4.0 2.4.1 [later releases ...]
       scripts/capture-lifecycle.py --apply-only 1.3.0 1.8.0 1.14.0 2.1.1   (the apply cases alone, any release)
       scripts/capture-lifecycle.py --presets-only 2.3.0 2.4.0 2.4.1   (the preset cases alone, 2.3.0+)
       CAPTURE_CASES=<case>,<case> with --presets-only re-captures only those preset cases
       scripts/capture-lifecycle.py --new-change-only 2.3.0 2.4.0 2.4.1   (new change with linked presets alone)

New-change preset captures, under <v>/new-change-presets/: one project linking two presets (`team` on spec-driven,
`other` on a schema only its collection has) beside a project schema, and what `new change` and `instructions create`
do with no flag, --schema, --preset, both, and an unlinked preset, with the `.openspec.yaml` each change gets.
"""
import json
import os
import re
import shutil
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "scripts" / "lib"))
from openspec_capture import assert_sanitized, cli, key, run, sanitize, write_fixture  # noqa: E402

FIXTURES = REPO / "src/test/resources/fixtures/cli"
FIRST = "2.2.0"  # the baseline; lifecycle actions arrived in 2.3.0

BASE = "schema: spec-driven\ncontext: |\n  Demo project context.\n"

SPEC = """# cap-a Specification

## Purpose
Demo capability for lifecycle captures.

## Requirements
### Requirement: Demo behaviour
The system SHALL do the demo thing.

#### Scenario: Demo works
- **WHEN** the demo runs
- **THEN** it succeeds
"""

PROPOSAL = """## Why
The demo needs a second behaviour so lifecycle actions have a change to report on.

## What Changes
- Add a second demo behaviour.

## Capabilities
### Modified Capabilities
- `cap-a`: adds a second behaviour.

## Impact
Demo only.
"""

DELTA = """## ADDED Requirements
### Requirement: Second behaviour
The system SHALL do the second demo thing.

#### Scenario: Second works
- **WHEN** the second demo runs
- **THEN** it succeeds
"""

TASKS = "## 1. Work\n\n- [x] 1.1 Do the second thing\n"

OK = """lifecycle:
  actions:
    overlap-check:
      title: Check overlapping changes
      description: Look for active changes that touch the same capability.
      instructions: List active changes and report any that modify the same capability.
    start-issue:
      instructions: Move the linked issue to In Progress.
    release-notes:
      title: Draft release notes
      instructions: Offer to draft release notes for the archived change.
    security-review:
      instructions: Review the change for security impact.
  triggers:
    - on: change.create.before
      action: overlap-check
      mode: auto
    - on: change.create.completed
      action: start-issue
      mode: suggest
    - on: change.apply.before
      action: start-issue
      mode: auto
    - on: change.apply.before
      action: overlap-check
      mode: suggest
    - on: change.archive.completed
      action: release-notes
      mode: suggest
    - on: custom.security-review.completed
      action: security-review
      mode: auto
"""

# One case per family of problem upstream's strict reader reports, plus the edge shapes it treats as configured.
CASES = {
    "unconfigured": "",
    "ok": OK,
    "empty-block": "lifecycle:\n",
    "actions-without-triggers": "lifecycle:\n  actions:\n    a:\n      instructions: Do a.\n",
    "unknown-key": "lifecycle:\n  actions: {}\n  hooks: []\n",
    "unknown-hook": ("lifecycle:\n  actions:\n    a:\n      instructions: Do a.\n"
                     "  triggers:\n    - on: change.verify.before\n      action: a\n      mode: auto\n"),
    "bad-custom-hook": ("lifecycle:\n  actions:\n    a:\n      instructions: Do a.\n"
                        "  triggers:\n    - on: custom.Bad_Name\n      action: a\n      mode: auto\n"),
    "missing-action": ("lifecycle:\n  actions:\n    a:\n      instructions: Do a.\n"
                       "  triggers:\n    - on: change.apply.before\n      action: b\n      mode: auto\n"),
    "bad-mode": ("lifecycle:\n  actions:\n    a:\n      instructions: Do a.\n"
                 "  triggers:\n    - on: change.apply.before\n      action: a\n      mode: always\n"),
    "policy-key": ("lifecycle:\n  actions:\n    a:\n      instructions: Do a.\n"
                   "  triggers:\n    - on: change.apply.before\n      action: a\n      mode: auto\n      policy: x\n"),
    "empty-instructions": "lifecycle:\n  actions:\n    a:\n      instructions: '  '\n",
    "bad-action-id": "lifecycle:\n  actions:\n    Bad_Id:\n      instructions: Do it.\n",
    "duplicate-action-id": ("lifecycle:\n  actions:\n    a:\n      instructions: One.\n"
                            "    a:\n      instructions: Two.\n"),
    "duplicate-trigger": ("lifecycle:\n  actions:\n    a:\n      instructions: Do a.\n"
                          "  triggers:\n    - on: change.apply.before\n      action: a\n      mode: auto\n"
                          "    - on: change.apply.before\n      action: a\n      mode: suggest\n"),
    "duplicate-lifecycle-key": "lifecycle:\n  actions: {}\nlifecycle:\n  triggers: []\n",
    "not-a-mapping": "lifecycle: [a, b]\n",
    # 2.3.0 parses the rest of config.yaml without the lifecycle: block (dist/core/project-config.js parseConfigYaml),
    # so a YAML error inside the block no longer makes the whole file unparseable; one outside it still does.
    "unresolved-alias": "lifecycle:\n  actions: *nope\n",
    "duplicate-key-outside-block": "context: Again.\nlifecycle:\n  actions: {}\n",
    "syntax-error-in-block": "lifecycle:\n  actions: [unclosed\n",
    "duplicate-key-in-block": "lifecycle:\n  actions: {}\n  actions: {}\n",
    "many-problems": ("lifecycle:\n  actions:\n    Bad_Id:\n      instructions: ''\n      extra: 1\n"
                      "  triggers:\n    - on: change.nope\n      action: missing\n"),
    # Edge shapes of that rule: what 2.3.0 leaves out of the parse (only the root mapping's `lifecycle` pairs, before
    # aliases resolve) and what it still refuses.
    "alias-in-block-to-anchor-outside": "rules:\n  proposal: &r [Keep it short.]\nlifecycle:\n  actions: *r\n",
    "anchor-in-block-alias-outside": "lifecycle: &a\n  actions: {}\nrules:\n  proposal: *a\n",
    "merge-key-from-block": "lifecycle: &a\n  actions: {}\nrules:\n  <<: *a\n",
    "alias-outside-block": "rules:\n  proposal: *nope\nlifecycle:\n  actions: {}\n",
    "nested-lifecycle-key": "rules:\n  lifecycle: *nope\n",
    "quoted-key": "\"lifecycle\": *nope\n",
    "tagged-key": "!!str lifecycle: *nope\n",
    "explicit-key": "? lifecycle\n: *nope\n",
    "complex-key-before-block": "? [a, b]\n: 1\nlifecycle: *nope\n",
    "unknown-tag-in-block": "lifecycle: !!int abc\n",
    "two-blocks-one-broken": "lifecycle:\n  actions: {}\nlifecycle: *nope\n",
    "tab-indent-in-block": "lifecycle:\n\tactions: {}\n",
    "multiple-documents": "---\nlifecycle: *nope\n",
    "multiple-documents-clean": "---\nschema: spec-driven\n",
    "value-named-lifecycle": "notes: lifecycle\nlifecycle:\n  actions: *nope\n",
    "anchored-key-used-outside": "? &k lifecycle\n: {}\nnotes: *k\n",
    "alias-key": "notes: &k lifecycle\n*k : *nope\n",
    "null-block": "lifecycle: ~\n",
    "doc-end": "lifecycle: *nope\n...\n",
    "alias-bomb-in-block": "lifecycle:\n  a: &a [x, x, x, x, x, x, x, x, x, x]\n  b: &b [*a, *a, *a, *a, *a, *a, *a, *a, *a, *a]\n  c: &c [*b, *b, *b, *b, *b, *b, *b, *b, *b, *b]\n  d: &d [*c, *c, *c, *c, *c, *c, *c, *c, *c, *c]\n  e: [*d, *d, *d, *d, *d, *d, *d, *d, *d, *d]\n",
    # Outside the block, on every release: the CLI's parser warns about a tag it can't resolve and keeps the value,
    # and keeps a scalar merge value; the plugin's YAML loader refuses both (a recorded difference).
    "local-tag-outside": "notes: !foo Demo.\n",
    "int-tag-outside": "notes: !!int abc\n",
    "merge-scalar-outside": "rules:\n  <<: 5\n",
    # The CLI's parser refuses many aliases in one file; SnakeYAML's limit is higher (a recorded difference).
    "alias-bomb-outside": "notes:\n  a: &a [x, x, x, x, x, x, x, x, x, x]\n  b: &b [*a, *a, *a, *a, *a, *a, *a, *a, *a, *a]\n  c: &c [*b, *b, *b, *b, *b, *b, *b, *b, *b, *b]\n  d: &d [*c, *c, *c, *c, *c, *c, *c, *c, *c, *c]\n  e: [*d, *d, *d, *d, *d, *d, *d, *d, *d, *d]\n",
    # A collection used as a root key: a lifecycle pair inside it is nested, and `lifecycle` as its value is a value.
    "complex-key-holding-lifecycle": "? {lifecycle: *nope}\n: 1\n",
    "complex-key-valued-lifecycle": "? {k: v}\n: lifecycle\nlifecycle: *nope\n",
    # One hook family each, so a reader that picks the hooks a flow bypasses can be checked per family.
    "create-only": ("lifecycle:\n  actions:\n    a:\n      title: Check overlap\n      instructions: Do a.\n"
                    "    b:\n      instructions: Do b.\n"
                    "  triggers:\n    - on: change.create.before\n      action: a\n      mode: auto\n"
                    "    - on: change.create.completed\n      action: b\n      mode: suggest\n"),
    "archive-only": ("lifecycle:\n  actions:\n    a:\n      title: Validate strictly\n      instructions: Do a.\n"
                     "    b:\n      title: Draft release notes\n      instructions: Do b.\n"
                     "  triggers:\n    - on: change.archive.before\n      action: a\n      mode: auto\n"
                     "    - on: change.archive.completed\n      action: b\n      mode: suggest\n"),
    "apply-completed-only": ("lifecycle:\n  actions:\n    a:\n      title: Run the PR review\n      instructions: Do a.\n"
                             "  triggers:\n    - on: change.apply.completed\n      action: a\n      mode: suggest\n"),
    "custom-only": ("lifecycle:\n  actions:\n    a:\n      instructions: Do a.\n"
                    "  triggers:\n    - on: custom.security-review.completed\n      action: a\n      mode: auto\n"),
    # A valid block whose instructions carry markup and markdown, which a reader must show verbatim.
    "markup-instructions": ("lifecycle:\n  actions:\n    markup:\n      title: Check <b>bold</b> & co\n"
                            "      description: Uses **markdown** and [a link](https://example.com).\n"
                            "      instructions: |\n        Line one with <i>tags</i> & ampersands.\n"
                            "        Line two: `code` and **bold**.\n"
                            "  triggers:\n    - on: change.apply.before\n      action: markup\n      mode: suggest\n"),
}

# Cases that need the whole file: their config.yaml is exactly this, with no BASE in front.
WHOLE_FILE = {
    "flow-root": "{schema: spec-driven, context: Demo project context., lifecycle: *nope}\n",
    "anchored-root": "&root\nschema: spec-driven\ncontext: |\n  Demo project context.\nlifecycle:\n  actions: *nope\n",
    "alias-block-first": "lifecycle: *nope\nschema: spec-driven\ncontext: |\n  Demo project context.\n",
    "bom": "\ufeffschema: spec-driven\ncontext: |\n  Demo project context.\nlifecycle:\n  actions: *nope\n",
    "sequence-root": "- lifecycle\n- *nope\n",
    "lifecycle-first": "lifecycle:\n  actions: *nope\nschema: spec-driven\ncontext: |\n  Demo project context.\n",
}

COMMANDS = [
    ("validate-all.json", ["validate", "--all", "--json"]),
    ("validate-all.txt", ["validate", "--all"]),
    ("validate-changes.json", ["validate", "--changes", "--json"]),
    ("validate-specs.json", ["validate", "--specs", "--json"]),
    ("lifecycle-actions.json", ["lifecycle", "actions", "--json"]),
    ("lifecycle-actions.txt", ["lifecycle", "actions"]),
    ("lifecycle-actions-at-apply-before.json", ["lifecycle", "actions", "--at", "change.apply.before", "--json"]),
    ("instructions-create.json", ["instructions", "create", "--json"]),
    ("instructions-apply.json", ["instructions", "apply", "--change", "demo", "--json"]),
    ("instructions-archive.json", ["instructions", "archive", "--change", "demo", "--json"]),
]


# Plain artifact reads, which never carry lifecycle keys, captured beside and without a lifecycle block.
ARTIFACT_READS = [
    ("instructions-proposal.json", ["instructions", "proposal", "--change", "demo", "--json"]),
    ("instructions-tasks.json", ["instructions", "tasks", "--change", "demo", "--json"]),
]
EXTRA_COMMANDS = {"ok": ARTIFACT_READS, "unconfigured": ARTIFACT_READS}


def write(root, rel, text):
    p = root / rel
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(text)


def capture(version, name, lifecycle):
    argv = cli(version)
    out_dir = FIXTURES / version / "lifecycle" / name
    tmp = Path(tempfile.mkdtemp(prefix="osp-lifecycle-"))
    try:
        project, home = tmp / "demo-project", tmp / "home"
        home.mkdir()
        config = WHOLE_FILE[name] if name in WHOLE_FILE else BASE + lifecycle
        write(project, "openspec/config.yaml", config)
        write(project, "openspec/specs/cap-a/spec.md", SPEC)
        write(project, "openspec/changes/demo/.openspec.yaml", "schema: spec-driven\ncreated: 2026-12-02\n")
        write(project, "openspec/changes/demo/proposal.md", PROPOSAL)
        write(project, "openspec/changes/demo/specs/cap-a/spec.md", DELTA)
        write(project, "openspec/changes/demo/tasks.md", TASKS)
        write_fixture(out_dir / "config.yaml", config)
        for fname, args in COMMANDS + EXTRA_COMMANDS.get(name, []):
            r = run(argv + args, project, home, check=False)
            stem = fname.rsplit(".", 1)[0]
            write_fixture(out_dir / fname, sanitize(r.stdout, project, home))
            write_fixture(out_dir / f"{stem}.exit", f"{r.returncode}\n")
            stderr = sanitize(r.stderr, project, home).strip()
            if stderr:
                write_fixture(out_dir / f"{stem}.stderr", stderr + "\n")
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


# Apply cases, under <v>/lifecycle-apply/<case>/: the state `instructions apply` reports for the change `demo`
# (dist/commands/workflow/instructions.js: blocked / ready / all_done, from the schema's apply.requires and apply.tracks),
# with the `ok` lifecycle block so each answer also carries the lifecycle fields. Custom schemas are written by hand
# with one artifact, so only the apply section differs. Each folder holds instructions-apply.json, status.json (with
# .exit) and layout.json, so a replay can rebuild the tree and compare its own gate with the CLI's state.
def custom_schema(name, apply, extra_artifact=""):
    return (f"name: {name}\nversion: 1\ndescription: Lifecycle apply capture\nartifacts:\n"
            "  - id: proposal\n    generates: proposal.md\n    description: The proposal\n"
            "    template: proposal.md\n    instruction: Write the proposal.\n" + extra_artifact + apply)


TODO_TRACKED = custom_schema("todo-tracked", "apply:\n  requires: [proposal]\n  tracks: todo.md\n"
                                             "  instruction: Work through todo.md.\n")
GLOB_TRACKED = custom_schema("glob-tracked", "apply:\n  requires: [proposal]\n  tracks: todo/*.md\n"
                                             "  instruction: Work through the todo files.\n")
UNTRACKED = custom_schema("untracked", "apply:\n  requires: [proposal]\n  instruction: Implement the proposal.\n")
CREATE_ARTIFACT = custom_schema(
    "create-artifact", "apply:\n  requires: [create]\n  tracks: create.md\n  instruction: Work through create.md.\n",
    "  - id: create\n    generates: create.md\n    description: An artifact named create\n    template: create.md\n"
    "    instruction: Write the create artifact.\n    requires: [proposal]\n")

SPEC_DRIVEN_FILES = {"proposal.md": PROPOSAL, "specs/cap-a/spec.md": DELTA}

# name -> (schema name, schema text or None for the built-in spec-driven, the change's files)
APPLY_CASES = {
    "ready": ("spec-driven", None, {**SPEC_DRIVEN_FILES, "tasks.md": "## 1. Work\n\n- [x] 1.1 One\n- [ ] 1.2 Two\n"}),
    "all-done": ("spec-driven", None, {**SPEC_DRIVEN_FILES, "tasks.md": TASKS}),
    "requires-missing": ("spec-driven", None, dict(SPEC_DRIVEN_FILES)),
    "tasks-no-checkbox": ("spec-driven", None, {**SPEC_DRIVEN_FILES, "tasks.md": "## 1. Work\n\nNo checkboxes yet.\n"}),
    "custom-tracks-file": ("todo-tracked", TODO_TRACKED,
                           {"proposal.md": PROPOSAL, "todo.md": "- [x] a\n- [ ] b\n"}),
    "custom-tracks-all-done": ("todo-tracked", TODO_TRACKED, {"proposal.md": PROPOSAL, "todo.md": "- [x] a\n"}),
    "tracks-missing": ("todo-tracked", TODO_TRACKED, {"proposal.md": PROPOSAL}),
    "tracks-glob": ("glob-tracked", GLOB_TRACKED,
                    {"proposal.md": PROPOSAL, "todo/a.md": "- [x] a\n", "todo/b.md": "- [ ] b\n"}),
    "tracks-glob-all-done": ("glob-tracked", GLOB_TRACKED,
                             {"proposal.md": PROPOSAL, "todo/a.md": "- [x] a\n", "todo/b.md": "- [x] b\n"}),
    "no-tracks": ("untracked", UNTRACKED, {"proposal.md": PROPOSAL}),
    # Every spec-driven artifact, two capabilities and a stray file: the order and extent of contextFiles.
    "full-spec-driven": ("spec-driven", None,
                         {**SPEC_DRIVEN_FILES, "design.md": "## Context\nDemo design.\n", "specs/cap-b/spec.md": DELTA,
                          "tasks.md": "## 1. Work\n\n- [x] 1.1 One\n- [ ] 1.2 Two\n", "notes.md": "Stray notes.\n"}),
    # A tracked todo.md beside a stray tasks.md the schema doesn't track.
    "custom-tracks-decoy-tasks": ("todo-tracked", TODO_TRACKED,
                                  {"proposal.md": PROPOSAL, "todo.md": "- [x] a\n- [ ] b\n",
                                   "tasks.md": "- [ ] decoy\n"}),
    # A custom artifact named `create`: with --change, `instructions create` is an artifact read, not the create surface.
    "custom-create-artifact": ("create-artifact", CREATE_ARTIFACT,
                               {"proposal.md": PROPOSAL, "create.md": "- [ ] a\n"}),
}

APPLY_COMMANDS = [("instructions-apply.json", ["instructions", "apply", "--change", "demo", "--json"]),
                  ("status.json", ["status", "--change", "demo", "--json"])]
APPLY_EXTRA = {"custom-create-artifact": [("instructions-create-artifact.json",
                                           ["instructions", "create", "--change", "demo", "--json"])]}


def capture_apply(version, name, case):
    schema_name, schema_text, files = case
    argv = cli(version)
    out_dir = FIXTURES / version / "lifecycle-apply" / name
    tmp = Path(tempfile.mkdtemp(prefix="osp-lifecycle-apply-"))
    try:
        project, home = tmp / "demo-project", tmp / "home"
        home.mkdir()
        write(project, "openspec/config.yaml", BASE + OK)
        write(project, "openspec/specs/cap-a/spec.md", SPEC)
        if schema_text:
            write(project, f"openspec/schemas/{schema_name}/schema.yaml", schema_text)
            write(project, f"openspec/schemas/{schema_name}/templates/proposal.md", "## Why\n")
            if "generates: create.md" in schema_text:
                write(project, f"openspec/schemas/{schema_name}/templates/create.md", "- [ ] item\n")
        write(project, "openspec/changes/demo/.openspec.yaml", f"schema: {schema_name}\ncreated: 2026-12-02\n")
        for rel, text in files.items():
            write(project, f"openspec/changes/demo/{rel}", text)
        for fname, args in APPLY_COMMANDS + APPLY_EXTRA.get(name, []):
            r = run(argv + args, project, home, check=False)
            stem = fname.rsplit(".", 1)[0]
            write_fixture(out_dir / fname, sanitize(r.stdout, project, home))
            write_fixture(out_dir / f"{stem}.exit", f"{r.returncode}\n")
            stderr = sanitize(r.stderr, project, home).strip()
            if stderr:
                write_fixture(out_dir / f"{stem}.stderr", stderr + "\n")
        text = json.dumps(layout(project, [project], project, home), indent=2) + "\n"
        assert_sanitized(out_dir / "layout.json", text)
        write_fixture(out_dir / "layout.json", text)
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


# Store cases: which file `validate --all` reads the block from when the root is a store
# (dist/core/lifecycle.js readLifecycleConfigForRoot, dist/core/root-selection.js findDeclaringProjectRoot).
UNKNOWN_HOOK = CASES["unknown-hook"]
BAD_MODE = CASES["bad-mode"]
POINTER = "store: demo\n"
STORE_BASE = "schema: spec-driven\n"

# name -> (pointer file name or None, pointer text, store config text, a planning tree beside the pointer, defaultStore)
STORE_CASES = {
    "store-pointer-with-block": ("config.yaml", POINTER + UNKNOWN_HOOK, STORE_BASE, False, False),
    "store-with-broken-block": ("config.yaml", POINTER, STORE_BASE + BAD_MODE, False, False),
    "store-pointer-and-store-blocks": ("config.yaml", POINTER + UNKNOWN_HOOK, STORE_BASE + BAD_MODE, False, False),
    "store-pointer-null-block": ("config.yaml", POINTER + "lifecycle:\n", STORE_BASE + BAD_MODE, False, False),
    "store-pointer-yml": ("config.yml", POINTER + UNKNOWN_HOOK, STORE_BASE, False, False),
    "global-default-store-broken-block": (None, "", STORE_BASE + BAD_MODE, False, True),
    "planning-root-beside-pointer": ("config.yaml", POINTER + UNKNOWN_HOOK, STORE_BASE + BAD_MODE, True, False),
    "pointer-syntax-error-with-block": ("config.yaml", POINTER + "lifecycle:\n  actions: [unclosed\n", STORE_BASE, False,
                                        False),
    # A local tag outside the block: the CLI's parser keeps it, SnakeYAML refuses it.
    "store-pointer-local-tag-with-block": ("config.yaml", POINTER + "notes: !foo Demo.\n" + UNKNOWN_HOOK, STORE_BASE,
                                           False, False),
    # A valid block the CLI lists, in a declared store and in the global default store.
    "store-with-valid-block": ("config.yaml", POINTER, STORE_BASE + OK, False, False),
    "global-default-store-with-valid-block": (None, "", STORE_BASE + OK, False, True),
    # A pointer to a store that isn't registered: a root error, not a lifecycle one.
    "unknown-store": ("config.yaml", "store: ghost\n", STORE_BASE + OK, False, False),
}

STORE_COMMANDS = [("validate-all.json", ["validate", "--all", "--json"]), ("validate-all.txt", ["validate", "--all"]),
                  ("lifecycle-actions.json", ["lifecycle", "actions", "--json"]),
                  ("lifecycle-actions.txt", ["lifecycle", "actions"]),
                  ("instructions-apply.json", ["instructions", "apply", "--change", "demo", "--json"])]


def write_planning(root):
    write(root, "openspec/specs/cap-a/spec.md", SPEC)
    write(root, "openspec/changes/demo/.openspec.yaml", "schema: spec-driven\ncreated: 2026-12-02\n")
    write(root, "openspec/changes/demo/proposal.md", PROPOSAL)
    write(root, "openspec/changes/demo/specs/cap-a/spec.md", DELTA)
    write(root, "openspec/changes/demo/tasks.md", TASKS)


def layout(cwd, roots, project, home):
    """The directory the CLI ran in, and every directory and file under `roots`, sanitized."""
    dirs, files = [], {}
    for root in roots:
        for p in sorted(root.rglob("*")):
            if ".git" in p.parts:
                continue
            name = sanitize(str(p), project, home)
            if p.is_dir():
                dirs.append(name)
            else:
                files[name] = sanitize(p.read_text(), project, home)
    return {"cwd": sanitize(str(cwd), project, home), "dirs": sorted(dirs), "files": dict(sorted(files.items()))}


def capture_store(version, name, case):
    pointer_file, pointer, store_config, planning, default_store = case
    argv = cli(version)
    out_dir = FIXTURES / version / "lifecycle-store" / name
    tmp = Path(tempfile.mkdtemp(prefix="osp-lifecycle-store-"))
    try:
        project, home = tmp / "demo-project", tmp / "home"
        home.mkdir()
        project.mkdir()
        store = home / "stores" / "demo"
        run(argv + ["store", "setup", "demo", "--path", str(store), "--no-init-git", "--json"], tmp, home)
        write(store, "openspec/config.yaml", store_config)
        write_planning(store)
        if pointer_file:
            write(project, f"openspec/{pointer_file}", pointer)
        if planning:
            # A full planning tree, change included, so `instructions apply --change demo` answers from this root.
            write_planning(project)
        if default_store:
            run(argv + ["config", "set", "defaultStore", "demo"], tmp, home)
        for fname, args in STORE_COMMANDS:
            r = run(argv + args, project, home, check=False)
            stem = fname.rsplit(".", 1)[0]
            write_fixture(out_dir / fname, sanitize(r.stdout, project, home))
            write_fixture(out_dir / f"{stem}.exit", f"{r.returncode}\n")
            stderr = sanitize(r.stderr, project, home).strip()
            if stderr:
                write_fixture(out_dir / f"{stem}.stderr", stderr + "\n")
        text = json.dumps(layout(project, [project, home / "stores"], project, home), indent=2) + "\n"
        assert_sanitized(out_dir / "layout.json", text)
        write_fixture(out_dir / "layout.json", text)
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


# Preset cases, under <v>/lifecycle-presets/<case>/: lifecycle actions that come from linked presets (2.4.0). A preset
# collection is a folder with presets/<name>.yaml (dist/core/presets/preset.js); config.yaml links it by absolute path
# (`presets: [{path, use}]`, dist/core/presets/links.js). `lifecycle actions` lists each linked preset's actions, or its
# error, under `presets` (dist/commands/lifecycle.js listPresetActions); `instructions create` merges the first linked
# preset unless --schema is given, and `instructions apply|archive` merge the change's own `preset:`
# (dist/core/lifecycle.js loadOperationLifecycle). Each case has two changes: `demo` (schema: spec-driven) and
# `demo-preset` (preset: team, no schema). The collection lives at /fixture/home/collection. 2.3.0 is the baseline.
PRESET_FIRST = "2.3.0"

TEAM_LIFECYCLE = """lifecycle:
  actions:
    team-check:
      title: Run the team checklist
      description: The team's own checks before work starts.
      instructions: Work through the team checklist.
    team-notes:
      instructions: Post the team's archive notes.
  triggers:
    - on: change.create.before
      action: team-check
      mode: auto
    - on: change.apply.before
      action: team-check
      mode: suggest
    - on: change.archive.before
      action: team-notes
      mode: auto
"""

OTHER_LIFECYCLE = """lifecycle:
  actions:
    other-review:
      title: Other review
      instructions: Review with the other team.
  triggers:
    - on: change.archive.completed
      action: other-review
      mode: suggest
"""

PRESET_SCHEMA = "schema: spec-driven\n"
APPLY_COMPLETED_LIFECYCLE = """lifecycle:
  actions:
    team-handover:
      title: Hand over to the team
      instructions: Tell the team the change is implemented.
  triggers:
    - on: change.apply.completed
      action: team-handover
      mode: suggest
"""

SHARED_ID = ("lifecycle:\n  actions:\n    overlap-check:\n      instructions: The team's overlap check.\n"
             "  triggers:\n    - on: change.archive.before\n      action: overlap-check\n      mode: auto\n")


# A collection linked from a git repo, at a commit: captured offline by putting the commit where the CLI keeps a download
# (`presetCollectionDir`, which the CLI's own package computes), so it reads it as downloaded and never goes online.
PRESET_REPO = "https://example.com/team/presets.git"
PRESET_SHA = "a" * 40
REPO_LINK = f'presets:\n  - repo: {PRESET_REPO}\n    sha: "{PRESET_SHA}"\n    use: [team]\n'
# A broken trigger mode other than the project's, so each file's issue names its own token.
PRESET_BAD_MODE = CASES["bad-mode"].replace("mode: always", "mode: never")


def downloaded_collection(version, home):
    """The folder the CLI `version` reads PRESET_REPO at PRESET_SHA from, under `home`'s data directory; a plain folder
    for a release with no presets (before 2.4.0), which ignores the link: the baseline."""
    path = Path(cli(version)[1]).parent.parent / "dist" / "core" / "presets" / "download.js"
    if not path.is_file():
        return home / "collection"
    module = path.as_uri()
    script = (f"import({json.dumps(module)}).then(m => process.stdout.write("
              f"m.presetCollectionDir({json.dumps(PRESET_REPO)}, {json.dumps(PRESET_SHA)})))")
    return Path(run(["node", "-e", script], home, home).stdout.strip())


def links(*entries):
    """`presets:` linking the collection by its absolute path; each entry is the list of names one link uses."""
    lines = ["presets:"]
    for use in entries:
        lines += ["  - path: {collection}", f"    use: [{', '.join(use)}]"]
    return "\n".join(lines) + "\n"


# name -> (the project's lifecycle text, {preset name: its file}, the presets config text, or None for no link)
PRESET_CASES = {
    # A linked preset with actions, beside the project's own block.
    "preset-with-actions": (OK, {"team": PRESET_SCHEMA + TEAM_LIFECYCLE}, links(["team"])),
    # The project has no block: the preset's actions alone.
    "preset-only-actions": ("", {"team": PRESET_SCHEMA + TEAM_LIFECYCLE}, links(["team"])),
    # A preset with no lifecycle: left out of `presets`, though the key is there.
    "preset-without-lifecycle": (OK, {"team": PRESET_SCHEMA}, links(["team"])),
    # Two presets, two links: the order they're linked in.
    "two-presets": (OK, {"team": PRESET_SCHEMA + TEAM_LIFECYCLE, "other": PRESET_SCHEMA + OTHER_LIFECYCLE},
                    links(["team"], ["other"])),
    # An action id in both the preset and the project: a per-preset error.
    "shared-action-id": (OK, {"team": PRESET_SCHEMA + SHARED_ID}, links(["team"])),
    # A preset whose lifecycle block is invalid (written by hand: `preset add` refuses it).
    "preset-invalid-lifecycle": (OK, {"team": PRESET_SCHEMA + CASES["bad-mode"]}, links(["team"])),
    # The project's block is invalid: the whole read fails.
    "project-invalid": (CASES["bad-mode"], {"team": PRESET_SCHEMA + TEAM_LIFECYCLE}, links(["team"])),
    # The first linked preset has no lifecycle, the second has actions: create uses the first, which `presets` omits.
    "first-preset-without-lifecycle": (OK, {"plain": PRESET_SCHEMA, "team": PRESET_SCHEMA + TEAM_LIFECYCLE},
                                       links(["plain"], ["team"])),
    # A preset action on change.apply.completed: the preset change's apply read gains it, the schema change's doesn't.
    "preset-apply-completed": (OK, {"team": PRESET_SCHEMA + APPLY_COMPLETED_LIFECYCLE}, links(["team"])),
    # A preset whose actions no trigger attaches to a hook: left out of `presets`, as one with no block.
    "preset-actions-without-triggers": (OK, {"team": PRESET_SCHEMA + "lifecycle:\n  actions:\n    a:\n"
                                                                     "      instructions: Do a.\n"}, links(["team"])),
    # The preset change uses the second linked preset: its actions are that preset's, not the first's.
    "change-uses-second-preset": (OK, {"team": PRESET_SCHEMA + TEAM_LIFECYCLE, "other": PRESET_SCHEMA + OTHER_LIFECYCLE},
                                  links(["team"], ["other"]), "other"),
    # The project's block and the preset's are both invalid: the project's issue, then the preset's.
    "project-and-preset-invalid": (CASES["bad-mode"], {"team": PRESET_SCHEMA + PRESET_BAD_MODE}, links(["team"])),
    # A downloaded (repo-linked) preset whose lifecycle is invalid: the CLI names it by its path in the repo.
    "repo-preset-invalid-lifecycle": (OK, {"team": PRESET_SCHEMA + PRESET_BAD_MODE}, REPO_LINK),
    # An action id in both a downloaded preset and the project.
    "repo-shared-action-id": (OK, {"team": PRESET_SCHEMA + SHARED_ID}, REPO_LINK),
    # A link to a collection that isn't on this machine.
    "missing-collection": (OK, {}, "presets:\n  - path: /fixture/nowhere\n    use: [team]\n"),
}

PRESET_COMMANDS = [
    ("validate-all.json", ["validate", "--all", "--json"]),
    ("lifecycle-actions.json", ["lifecycle", "actions", "--json"]),
    ("lifecycle-actions.txt", ["lifecycle", "actions"]),
    ("lifecycle-actions-at-archive-before.json", ["lifecycle", "actions", "--at", "change.archive.before", "--json"]),
    ("instructions-create.json", ["instructions", "create", "--json"]),
    ("instructions-create-schema.json", ["instructions", "create", "--schema", "spec-driven", "--json"]),
    ("instructions-apply.json", ["instructions", "apply", "--change", "demo", "--json"]),
    ("instructions-apply-preset.json", ["instructions", "apply", "--change", "demo-preset", "--json"]),
    ("instructions-archive.json", ["instructions", "archive", "--change", "demo", "--json"]),
    ("instructions-archive-preset.json", ["instructions", "archive", "--change", "demo-preset", "--json"]),
]


PRESET_DIRECT_COMMANDS = [
    ("new-change.txt", ["new", "change", "made-here"], "openspec/changes/made-here/.openspec.yaml"),
    ("new-change-schema.txt", ["new", "change", "made-here-schema", "--schema", "spec-driven"],
     "openspec/changes/made-here-schema/.openspec.yaml"),
    ("archive-preset.txt", ["archive", "demo-preset", "--yes"], None),
]


def capture_presets(version, name, case):
    lifecycle, presets, linked = case[:3]
    used = case[3] if len(case) > 3 else "team"  # the preset `demo-preset` uses
    argv = cli(version)
    out_dir = FIXTURES / version / "lifecycle-presets" / name
    tmp = Path(tempfile.mkdtemp(prefix="osp-lifecycle-presets-"))
    try:
        project, home = tmp / "demo-project", tmp / "home"
        home.mkdir()
        collection = downloaded_collection(version, home) if linked == REPO_LINK else home / "collection"
        for preset, text in presets.items():
            write(collection, f"presets/{preset}.yaml", text)
        config = BASE + lifecycle + linked.replace("{collection}", str(collection))
        write(project, "openspec/config.yaml", config)
        write_planning(project)
        write(project, "openspec/changes/demo-preset/.openspec.yaml", f"preset: {used}\ncreated: 2026-12-02\n")
        write(project, "openspec/changes/demo-preset/proposal.md", PROPOSAL)
        write(project, "openspec/changes/demo-preset/specs/cap-a/spec.md", DELTA)
        write(project, "openspec/changes/demo-preset/tasks.md", TASKS)
        for fname, args in PRESET_COMMANDS:
            r = run(argv + args, project, home, check=False)
            stem = fname.rsplit(".", 1)[0]
            write_fixture(out_dir / fname, sanitize(r.stdout, project, home))
            write_fixture(out_dir / f"{stem}.exit", f"{r.returncode}\n")
            stderr = sanitize(r.stderr, project, home).strip()
            if stderr:
                write_fixture(out_dir / f"{stem}.stderr", stderr + "\n")
        text = json.dumps(layout(project, [project, collection] if presets else [project], project, home),
                          indent=2) + "\n"
        assert_sanitized(out_dir / "layout.json", text)
        write_fixture(out_dir / "layout.json", text)
        # The direct commands the plugin runs, after the reads (they change the tree): which preset `new change`
        # records with and without --schema, and whether `archive` of the preset change goes ahead.
        for fname, args, metadata in PRESET_DIRECT_COMMANDS:
            r = run(argv + args, project, home, check=False)
            stem = fname.rsplit(".", 1)[0]
            write_fixture(out_dir / fname, sanitize(r.stdout, project, home))
            write_fixture(out_dir / f"{stem}.exit", f"{r.returncode}\n")
            stderr = sanitize(r.stderr, project, home).strip()
            if stderr:
                write_fixture(out_dir / f"{stem}.stderr", stderr + "\n")
            if metadata and (project / metadata).is_file():
                written = re.sub(r"created: .*", "created: <date>", (project / metadata).read_text())
                write_fixture(out_dir / f"{stem}.openspec.yaml", written)
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def capture_preset_add_refusal(version):
    """`preset add` (text only: it has no --json) refusing a preset whose lifecycle is invalid: exit code and message."""
    argv = cli(version)
    out_dir = FIXTURES / version / "lifecycle-presets" / "add-invalid-lifecycle"
    tmp = Path(tempfile.mkdtemp(prefix="osp-lifecycle-presets-"))
    try:
        project, home = tmp / "demo-project", tmp / "home"
        home.mkdir()
        collection = home / "collection"
        write(collection, "presets/team.yaml", PRESET_SCHEMA + CASES["bad-mode"])
        write(project, "openspec/config.yaml", BASE)
        write_planning(project)
        r = run(argv + ["preset", "add", "team", str(collection)], project, home, check=False)
        write_fixture(out_dir / "preset-add.txt", sanitize(r.stdout, project, home))
        write_fixture(out_dir / "preset-add.exit", f"{r.returncode}\n")
        stderr = sanitize(r.stderr, project, home).strip()
        if stderr:
            write_fixture(out_dir / "preset-add.stderr", stderr + "\n")
        write_fixture(out_dir / "config-after.yaml", sanitize((project / "openspec/config.yaml").read_text(),
                                                              project, home))
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


LOCAL_SCHEMA = "local-flow"      # a project schema beside spec-driven, so a project has several to choose from
COLLECTION_SCHEMA = "team-flow"  # a schema only the preset collection has, used by the default preset `team`

# The project for the new-change captures: two linked presets (`team`, the default, on the collection's own schema, so
# a plain `new change` shows the preset's schema winning over config.yaml's; `other` on spec-driven) and a project
# schema. Each step is (file stem, argv, the change it creates or None); they run in order.
NEW_CHANGE_STEPS = [
    ("schemas", ["schemas", "--json"], None),
    ("lifecycle-actions", ["lifecycle", "actions", "--json"], None),
    ("new-change", ["new", "change", "by-default", "--json"], "by-default"),
    ("new-change-text", ["new", "change", "by-default-text"], "by-default-text"),
    ("new-change-schema", ["new", "change", "by-schema", "--schema", LOCAL_SCHEMA, "--json"], "by-schema"),
    ("new-change-schema-text", ["new", "change", "by-schema-text", "--schema", LOCAL_SCHEMA], "by-schema-text"),
    ("new-change-preset", ["new", "change", "by-preset", "--preset", "other", "--json"], "by-preset"),
    ("new-change-preset-text", ["new", "change", "by-preset-text", "--preset", "other"], "by-preset-text"),
    ("new-change-preset-first", ["new", "change", "by-first", "--preset", "team", "--json"], "by-first"),
    ("new-change-preset-and-schema",
     ["new", "change", "by-both", "--preset", "other", "--schema", LOCAL_SCHEMA, "--json"], "by-both"),
    ("new-change-preset-unlinked", ["new", "change", "by-unlinked", "--preset", "nope", "--json"], "by-unlinked"),
    ("instructions-create", ["instructions", "create", "--json"], None),
    ("instructions-create-schema", ["instructions", "create", "--schema", LOCAL_SCHEMA, "--json"], None),
    ("instructions-create-preset", ["instructions", "create", "--preset", "other", "--json"], None),
    ("instructions-create-preset-and-schema",
     ["instructions", "create", "--preset", "other", "--schema", LOCAL_SCHEMA, "--json"], None),
    ("instructions-create-preset-unlinked", ["instructions", "create", "--preset", "nope", "--json"], None),
    ("instructions-proposal-preset", ["instructions", "proposal", "--change", "by-default", "--preset", "other",
                                      "--json"], None),
    # The default change is on the collection's schema: what resolves it from the change, and what can't by name.
    ("instructions-proposal-by-default", ["instructions", "proposal", "--change", "by-default", "--json"], None),
    ("status-by-default", ["status", "--change", "by-default", "--json"], None),
    ("status-by-preset", ["status", "--change", "by-preset", "--json"], None),
    ("templates-collection-schema", ["templates", "--schema", COLLECTION_SCHEMA, "--json"], None),
    ("schema-which-collection-schema", ["schema", "which", COLLECTION_SCHEMA, "--json"], None),
]

# Store cases, from a project whose config.yaml only points to a registered store `demo` that links the presets.
STORE_POINTER_STEPS = [
    ("instructions-create", ["instructions", "create", "--json"], None),
    ("new-change", ["new", "change", "by-default", "--json"], "by-default"),
]


def run_steps(steps, argv, cwd, project, home, out_dir, changes_root):
    """Runs each step in `cwd`, writing its output, exit code, any stderr, and the `.openspec.yaml` a created change got."""
    for stem, args, change in steps:
        r = run(argv + args, cwd, home, check=False)
        write_fixture(out_dir / f"{stem}.{'json' if '--json' in args else 'txt'}", sanitize(r.stdout, project, home))
        write_fixture(out_dir / f"{stem}.exit", f"{r.returncode}\n")
        stderr = sanitize(r.stderr, project, home).strip()
        if stderr:
            write_fixture(out_dir / f"{stem}.stderr", stderr + "\n")
        metadata = changes_root / (change or "-") / ".openspec.yaml"
        if change and metadata.is_file():
            write_fixture(out_dir / f"{stem}.openspec.yaml",
                          re.sub(r"created: .*", "created: <date>", metadata.read_text()))


def write_collection(collection, builtin):
    """team on the collection's own schema (a renamed copy of spec-driven), other on spec-driven."""
    write(collection, "presets/team.yaml", f"schema: {COLLECTION_SCHEMA}\n" + TEAM_LIFECYCLE)
    write(collection, "presets/other.yaml", PRESET_SCHEMA)
    copy_schema(builtin, collection / "schemas" / COLLECTION_SCHEMA, COLLECTION_SCHEMA)


def copy_schema(builtin, dest, name):
    shutil.copytree(builtin, dest)
    (dest / "schema.yaml").write_text((builtin / "schema.yaml").read_text().replace("name: spec-driven",
                                                                                     f"name: {name}", 1))


def capture_new_change_presets(version):
    """`new change` and `instructions create` with linked presets: the default, --schema, --preset, both, an unlinked
    name, the schema a preset change gets from its preset, and a project pointing to a store that links presets. On
    2.3.0, how a release without presets treats the same projects and flags."""
    argv = cli(version)
    out_dir = FIXTURES / version / "new-change-presets"
    shutil.rmtree(out_dir, ignore_errors=True)
    builtin = Path(argv[1]).parent.parent / "schemas" / "spec-driven"
    tmp = Path(tempfile.mkdtemp(prefix="osp-new-change-presets-"))
    try:
        project, home = tmp / "demo-project", tmp / "home"
        home.mkdir()
        collection = home / "collection"
        write_collection(collection, builtin)
        copy_schema(builtin, project / "openspec" / "schemas" / LOCAL_SCHEMA, LOCAL_SCHEMA)
        write(project, "openspec/config.yaml",
              BASE + links(["team"], ["other"]).replace("{collection}", str(collection)))
        write(project, "openspec/specs/cap-a/spec.md", SPEC)
        run_steps(NEW_CHANGE_STEPS, argv, project, project, home, out_dir, project / "openspec" / "changes")
        write_fixture(out_dir / "config.yaml", sanitize((project / "openspec/config.yaml").read_text(), project, home))
        # The config `preset add` itself writes, in a fresh project: the YAML style the CLI produces for the links.
        added = tmp / "added-project"
        write(added, "openspec/config.yaml", "schema: spec-driven\n")
        for stem, names in (("preset-add-team", ["team"]), ("preset-add-other", ["other"])):
            r = run(argv + ["preset", "add", *names, str(collection)], added, home, check=False)
            write_fixture(out_dir / f"{stem}.txt", sanitize(r.stdout, added, home))
            write_fixture(out_dir / f"{stem}.exit", f"{r.returncode}\n")
            stderr = sanitize(r.stderr, added, home).strip()
            if stderr:
                write_fixture(out_dir / f"{stem}.stderr", stderr + "\n")
        write_fixture(out_dir / "preset-add-config.yaml",
                      sanitize((added / "openspec/config.yaml").read_text(), added, home))
        # A project whose config.yaml only points to a store: the store's links decide (listed other, then team), and a
        # pointer that links presets itself.
        store = home / "stores" / "demo"
        run(argv + ["store", "setup", "demo", "--path", str(store), "--no-init-git", "--json"], tmp, home)
        write(store, "openspec/config.yaml",
              BASE + links(["other"], ["team"]).replace("{collection}", str(collection)))
        write(store, "openspec/specs/cap-a/spec.md", SPEC)
        for case, pointer in (("store-pointer", POINTER),
                              ("store-pointer-links-presets",
                               POINTER + links(["team"]).replace("{collection}", str(collection)))):
            pointing = tmp / case
            write(pointing, "openspec/config.yaml", pointer)
            run_steps(STORE_POINTER_STEPS, argv, pointing, pointing, home, out_dir / case,
                      store / "openspec" / "changes")
            write_fixture(out_dir / case / "config.yaml", sanitize(pointer, pointing, home))
            write_fixture(out_dir / case / "store-config.yaml",
                          sanitize((store / "openspec/config.yaml").read_text(), pointing, home))
            shutil.rmtree(store / "openspec" / "changes" / "by-default", ignore_errors=True)
        # Hand-written change metadata (2.4.0: `preset:` in place of `schema:`): what status, validate and an artifact
        # read make of each. `other` is on spec-driven, so a change naming both shows which one wins.
        for change, metadata in (("m-preset", "preset: other\ncreated: 2026-12-15\n"),
                                 ("m-both", "preset: other\nschema: local-flow\ncreated: 2026-12-15\n"),
                                 ("m-unlinked", "preset: nope\ncreated: 2026-12-15\n"),
                                 ("m-empty", 'preset: ""\ncreated: 2026-12-15\n'),
                                 ("m-neither", "created: 2026-12-15\n"),
                                 ("m-preset-unknown-schema", "preset: other\nschema: no-such-schema\ncreated: 2026-12-15\n"),
                                 ("m-non-kebab", "preset: Team X\ncreated: 2026-12-15\n"),
                                 ("m-unparseable", "preset: [team\ncreated: 2026-12-15\n")):
            write(project, f"openspec/changes/{change}/.openspec.yaml", metadata)
            write(project, f"openspec/changes/{change}/proposal.md", PROPOSAL)
            write(project, f"openspec/changes/{change}/specs/cap-a/spec.md", DELTA)
            write_fixture(out_dir / "change-metadata" / f"{change}.openspec.yaml", metadata)
            run_steps([(f"{change}.status", ["status", "--change", change, "--json"], None),
                       (f"{change}.validate", ["validate", change, "--type", "change", "--json"], None),
                       (f"{change}.instructions-proposal", ["instructions", "proposal", "--change", change, "--json"], None)],
                      argv, project, project, home, out_dir / "change-metadata", project / "openspec" / "changes")
        # A config that links presets and sets no schema: what a new change gets, and what validate says of the config.
        no_schema = tmp / "presets-no-schema"
        config = "context: |\n  Demo project context.\n" + links(["other"]).replace("{collection}", str(collection))
        write(no_schema, "openspec/config.yaml", config)
        write(no_schema, "openspec/specs/cap-a/spec.md", SPEC)
        run_steps([("new-change", ["new", "change", "by-default", "--json"], "by-default"),
                   ("validate-all", ["validate", "--all", "--json"], None),
                   ("validate-all-strict", ["validate", "--all", "--strict", "--json"], None)],
                  argv, no_schema, no_schema, home, out_dir / "presets-no-schema", no_schema / "openspec" / "changes")
        write_fixture(out_dir / "presets-no-schema" / "config.yaml", sanitize(config, no_schema, home))
        # An empty and a bare `presets:` link nothing: the change gets the project's schema.
        for case, presets in (("presets-empty", "presets: []\n"), ("presets-null", "presets:\n")):
            plain = tmp / case
            write(plain, "openspec/config.yaml", BASE + presets)
            write(plain, "openspec/specs/cap-a/spec.md", SPEC)
            run_steps([("new-change", ["new", "change", "by-default", "--json"], "by-default")], argv, plain, plain, home,
                      out_dir / case, plain / "openspec" / "changes")
            write_fixture(out_dir / case / "config.yaml", BASE + presets)
        write_fixture(out_dir / "version.txt", version + "\n")
    finally:
        shutil.rmtree(tmp, ignore_errors=True)
    print(f"{version}: new-change presets -> {out_dir.relative_to(REPO)}")


def capture_all_presets(v):
    only = [c for c in os.environ.get("CAPTURE_CASES", "").split(",") if c]
    if only:
        # Re-capture the named cases alone, leaving the others (and their timings) as they are.
        for name in only:
            shutil.rmtree(FIXTURES / v / "lifecycle-presets" / name, ignore_errors=True)
            capture_presets(v, name, PRESET_CASES[name])
        print(f"{v}: {len(only)} preset cases re-captured")
        return
    shutil.rmtree(FIXTURES / v / "lifecycle-presets", ignore_errors=True)
    for name, case in PRESET_CASES.items():
        capture_presets(v, name, case)
    capture_preset_add_refusal(v)
    write_fixture(FIXTURES / v / "lifecycle-presets" / "version.txt", v + "\n")
    capture_new_change_presets(v)
    print(f"{v}: {len(PRESET_CASES) + 1} preset cases -> {(FIXTURES / v / 'lifecycle-presets').relative_to(REPO)}")


# Apply's prompt inputs (`openspec instructions apply --json` `context` and `operationGuidance`, from 1.7.0:
# dist/core/project-config.js loadOperationInputs; from 2.4.0 merged with the change's preset by combineSettings,
# dist/core/presets/settings.js). Each case is a project whose config.yaml is exactly the case's text, with one
# spec-driven change `demo` that is ready. Written to <version>/apply-inputs/<case>/.
APPLY_INPUTS_GUIDANCE = ("operations:\n  apply:\n    guidance:\n      - Run the linter before each commit.\n"
                         "      - \"\"\n      - \"  \"\n      - Keep commits small.\n")
APPLY_INPUTS_CASES = {
    # The project's context and apply guidance; an empty entry and a whitespace-only one.
    "context-and-guidance": BASE + APPLY_INPUTS_GUIDANCE,
    # Guidance with no context.
    "guidance-only": "schema: spec-driven\n" + APPLY_INPUTS_GUIDANCE,
    # Context with no guidance; archive guidance only, which apply leaves out.
    "archive-guidance-only": BASE + "operations:\n  archive:\n    guidance:\n      - Tag the release.\n",
    # A context of whitespace only.
    "blank-context": "schema: spec-driven\ncontext: \"   \"\n",
    # A context over the 50KB limit (dropped with a warning).
    "large-context": "schema: spec-driven\ncontext: |\n" + "".join(f"  Line {i} of a long project context.\n"
                                                              for i in range(1700)),
    # Guidance as a string, not a list (dropped with a warning).
    "guidance-string": BASE + "operations:\n  apply:\n    guidance: Run the linter.\n",
    # An operation id other than apply and archive (dropped with a warning), beside apply's guidance.
    "unknown-operation": BASE + "operations:\n  deploy:\n    guidance:\n      - Ship it.\n"
                         "  apply:\n    guidance:\n      - Keep commits small.\n",
}

# Preset cases (from the 2.3.0 baseline): the change `demo-preset` uses the linked preset `team`; `demo` uses the
# schema. name -> (the project's config text after BASE's schema line, the preset file)
APPLY_INPUTS_PRESET_CASES = {
    # Both sides: the preset's context and guidance first, then the project's.
    "preset-and-project": ("context: |\n  Project context.\n" + APPLY_INPUTS_GUIDANCE,
                           PRESET_SCHEMA + "context: |\n  Team context.\noperations:\n  apply:\n    guidance:\n"
                           "      - Follow the team style guide.\n      - Keep commits small.\n"),
    # The preset has guidance and no context; the project has context only.
    "preset-guidance-only": ("context: |\n  Project context.\n",
                             PRESET_SCHEMA + "operations:\n  apply:\n    guidance:\n      - Follow the team style guide.\n"),
    # The preset has neither: the project's context alone (trimmed from 2.4.0).
    "preset-without-inputs": ("context: |\n  Project context.\n", PRESET_SCHEMA),
}


def capture_apply_inputs(version, name, config, preset=None):
    argv = cli(version)
    out_dir = FIXTURES / version / "apply-inputs" / name
    tmp = Path(tempfile.mkdtemp(prefix="osp-apply-inputs-"))
    try:
        project, home = tmp / "demo-project", tmp / "home"
        home.mkdir()
        roots = [project]
        if preset is not None:
            collection = home / "collection"
            write(collection, "presets/team.yaml", preset)
            config = "schema: spec-driven\n" + config + links(["team"]).replace("{collection}", str(collection))
            roots.append(collection)
        write(project, "openspec/config.yaml", config)
        shown = sanitize(config, project, home)
        if len(shown) > 4096:  # the over-limit context: its size, not 60KB of filler in every release
            shown = f"# {len(config.encode())} bytes: a context over the 50KB limit (see APPLY_INPUTS_CASES)\n"
        write_fixture(out_dir / "config.yaml", shown)
        if preset is not None:
            write_fixture(out_dir / "preset-team.yaml", preset)
        write(project, "openspec/specs/cap-a/spec.md", SPEC)
        changes = {"demo": "schema: spec-driven\ncreated: 2026-12-02\n"}
        if preset is not None:
            changes["demo-preset"] = "preset: team\ncreated: 2026-12-02\n"
        for change, metadata in changes.items():
            write(project, f"openspec/changes/{change}/.openspec.yaml", metadata)
            write(project, f"openspec/changes/{change}/proposal.md", PROPOSAL)
            write(project, f"openspec/changes/{change}/specs/cap-a/spec.md", DELTA)
            write(project, f"openspec/changes/{change}/tasks.md", "## 1. Work\n\n- [x] 1.1 One\n- [ ] 1.2 Two\n")
        for change in changes:
            fname = "instructions-apply.json" if change == "demo" else "instructions-apply-preset.json"
            r = run(argv + ["instructions", "apply", "--change", change, "--json"], project, home, check=False)
            stem = fname.rsplit(".", 1)[0]
            write_fixture(out_dir / fname, sanitize(r.stdout, project, home))
            write_fixture(out_dir / f"{stem}.exit", f"{r.returncode}\n")
            stderr = sanitize(r.stderr, project, home).strip()
            if stderr:
                write_fixture(out_dir / f"{stem}.stderr", stderr + "\n")
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def main():
    versions = sys.argv[1:]
    if versions[:1] == ["--new-change-only"]:
        for v in versions[1:]:
            if key(v) < key(PRESET_FIRST):
                sys.exit(f"{v}: the preset captures start at the {PRESET_FIRST} baseline")
            capture_new_change_presets(v)
        return
    if versions[:1] == ["--presets-only"]:
        for v in versions[1:]:
            if key(v) < key(PRESET_FIRST):
                sys.exit(f"{v}: the preset captures start at the {PRESET_FIRST} baseline")
            capture_all_presets(v)
        return
    if versions[:1] == ["--apply-inputs-only"]:
        for v in versions[1:]:
            shutil.rmtree(FIXTURES / v / "apply-inputs", ignore_errors=True)
            for name, config in APPLY_INPUTS_CASES.items():
                capture_apply_inputs(v, name, config)
            count = len(APPLY_INPUTS_CASES)
            if key(v) >= key(PRESET_FIRST):
                for name, (config, preset) in APPLY_INPUTS_PRESET_CASES.items():
                    capture_apply_inputs(v, name, config, preset)
                count += len(APPLY_INPUTS_PRESET_CASES)
            write_fixture(FIXTURES / v / "apply-inputs" / "version.txt", v + "\n")
            print(f"{v}: {count} apply-input cases -> {(FIXTURES / v / 'apply-inputs').relative_to(REPO)}")
        return
    if versions[:1] == ["--apply-only"]:
        # The apply state on releases before the lifecycle baseline: the plugin's Apply action reads it on every
        # release it supports (1.3.0+), whose rules moved (zero tasks at 1.8.0, unreadable files at 1.14.0).
        for v in versions[1:]:
            shutil.rmtree(FIXTURES / v / "lifecycle-apply", ignore_errors=True)
            for name, case in APPLY_CASES.items():
                capture_apply(v, name, case)
            write_fixture(FIXTURES / v / "lifecycle-apply" / "version.txt", v + "\n")
            print(f"{v}: {len(APPLY_CASES)} apply cases -> {(FIXTURES / v / 'lifecycle-apply').relative_to(REPO)}")
        return
    if not versions:
        sys.exit("name the releases, e.g. 2.3.0")
    for v in versions:
        if key(v) < key(FIRST):
            sys.exit(f"{v}: the captures start at the {FIRST} baseline")
        shutil.rmtree(FIXTURES / v / "lifecycle", ignore_errors=True)
        for name, lifecycle in {**CASES, **{n: None for n in WHOLE_FILE}}.items():
            capture(v, name, lifecycle)
        write_fixture(FIXTURES / v / "lifecycle" / "version.txt", v + "\n")
        print(f"{v}: {len(CASES) + len(WHOLE_FILE)} cases -> {(FIXTURES / v / 'lifecycle').relative_to(REPO)}")
        shutil.rmtree(FIXTURES / v / "lifecycle-store", ignore_errors=True)
        for name, case in STORE_CASES.items():
            capture_store(v, name, case)
        write_fixture(FIXTURES / v / "lifecycle-store" / "version.txt", v + "\n")
        print(f"{v}: {len(STORE_CASES)} store cases -> {(FIXTURES / v / 'lifecycle-store').relative_to(REPO)}")
        shutil.rmtree(FIXTURES / v / "lifecycle-apply", ignore_errors=True)
        for name, case in APPLY_CASES.items():
            capture_apply(v, name, case)
        write_fixture(FIXTURES / v / "lifecycle-apply" / "version.txt", v + "\n")
        print(f"{v}: {len(APPLY_CASES)} apply cases -> {(FIXTURES / v / 'lifecycle-apply').relative_to(REPO)}")
        if key(v) >= key(PRESET_FIRST):
            capture_all_presets(v)


if __name__ == "__main__":
    main()
