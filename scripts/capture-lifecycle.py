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

Usage: scripts/capture-lifecycle.py 2.2.0 2.3.0 [later releases ...]
"""
import shutil
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "scripts" / "lib"))
from openspec_capture import cli, key, run, sanitize, write_fixture  # noqa: E402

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
        for fname, args in COMMANDS:
            r = run(argv + args, project, home, check=False)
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


if __name__ == "__main__":
    main()
