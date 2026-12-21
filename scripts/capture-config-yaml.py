#!/usr/bin/env python3
"""Capture how each OpenSpec release parses openspec/config.yaml where YAML 1.1 and YAML 1.2 differ.

Every release reads the config with the npm `yaml` package's defaults: the YAML 1.2 core schema, duplicate keys as
errors, at most 100 aliases, no merge keys. A parse error never stops the CLI: the config is ignored with a warning,
except that `validate` fails on it from 1.16 and the store pointer (from 1.5) fails the command. Each case is one
project in a fresh isolated HOME (scripts/lib/openspec_capture.py): a main spec, one change (`demo`) and the case's
config.yaml. Writes, under src/test/resources/fixtures/cli/<v>/config-yaml/<case>/:

    config.yaml                               the input
    instructions-proposal.json|.stderr|.exit  what the release reads from the config (its `context` and `rules`)
    validate-all.json|.stderr|.exit           whether validation accepts the config

Paths are sanitized to /fixture/demo-project and /fixture/home. Packages come from the shared scratch cache, never npx.

Meta cases also write the change's .openspec.yaml (openspec.yaml) and `status --change demo --json` (status.*).

Usage: scripts/capture-config-yaml.py 1.3.0 1.4.1 1.5.0 1.15.0 1.16.0 2.1.1 2.2.0 2.3.0 2.4.0 2.4.1
"""
import re
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "scripts" / "lib"))
from openspec_capture import cli, run, sanitize, write_fixture  # noqa: E402

FIXTURES = REPO / "src/test/resources/fixtures/cli"

BASE = "schema: spec-driven\n"
MANY_ALIASES = "a: &a [x, x, x, x, x, x, x, x, x, x]\n" + "".join(
    f"{n}: &{n} [{', '.join('*' + p for p in [prev] * 10)}]\n" for n, prev in zip("bcdefg", "abcdef"))

# case -> config.yaml text. Each differs from a plain config only in what YAML 1.1 and 1.2 read differently.
CASES = {
    "plain": BASE + "context: Demo project context.\n",
    # YAML 1.1 reads on/yes/off/no as booleans; 1.2's core schema keeps them strings.
    "bool-words-context": BASE + "context: on\n",
    "bool-words-rules": BASE + "rules:\n  proposal:\n    - yes\n    - off\n",
    # The shapes of one artifact's rules, each on `proposal` so `instructions proposal` shows what is kept.
    "rules-list": BASE + "rules:\n  proposal:\n    - Keep the Why short.\n    - Name the users.\n  tasks:\n    - One test per task.\n",
    "rules-scalar": BASE + "rules:\n  proposal: Keep the Why short.\n",
    "rules-mixed-list": BASE + "rules:\n  proposal:\n    - Keep the Why short.\n    - 3\n",
    "rules-empty-strings": BASE + "rules:\n  proposal:\n    - \"\"\n    - Keep the Why short.\n",
    "rules-empty-list": BASE + "rules:\n  proposal: []\n",
    "rules-not-map": BASE + "rules:\n  - Keep the Why short.\n",
    "rules-number-key": BASE + "rules:\n  1:\n    - Numbered.\n  proposal:\n    - Keep the Why short.\n",
    # Keys of every kind, after `proposal`: the "Unknown artifact ID" warnings name each key as the CLI reads it, in its order.
    "rules-odd-keys": BASE + "rules:\n  proposal:\n    - Keep the Why short.\n  zeta:\n    - Z.\n  10:\n    - Ten.\n  2:\n    - Two.\n  true:\n    - T.\n  1.50:\n    - F.\n  ~:\n    - N.\n  ? [x, y]\n  : - C.\n  ? {k: v}\n  : - M.\n  -0:\n    - Z0.\n  007:\n    - Oct.\n",
    "bool-words-store": "store: on\n",
    # Duplicate keys: an error in the CLI's parser; SnakeYAML keeps the last value.
    "duplicate-key": BASE + "context: First context.\ncontext: Second context.\n",
    # Merge keys: YAML 1.1 only. 1.2 keeps `<<` as an ordinary key.
    "merge-map": BASE + "defaults: &d\n  proposal:\n    - From the merge.\nrules:\n  <<: *d\n",
    # A local tag the schema doesn't know, and a core tag on a value that isn't one.
    "local-tag": BASE + "context: !foo Tagged context.\n",
    "int-tag": BASE + "context: !!int abc\n",
    # More aliases than the CLI's parser allows (100).
    "alias-bomb": BASE + MANY_ALIASES + "context: Demo project context.\n",
    # A %YAML 1.1 directive switches the CLI's parser to its YAML 1.1 schema.
    "yaml-1-1-directive": "%YAML 1.1\n---\n" + BASE + "context: on\n",
    # 1.2 octal and 1.1 sexagesimal forms, as a context value (a string either way for the CLI's reader).
    "number-forms": BASE + "context: 1:30\n",
    # The alias limit at its edges: each alias adds one use to its anchor (which starts at 1); the uses times the
    # anchor's alias weight (1 for a scalar, the largest nested alias weight for a collection) may not pass 100.
    "alias-flat-99": BASE + "a: &a x\nlist: [" + ", ".join(["*a"] * 99) + "]\ncontext: Demo project context.\n",
    "alias-flat-100": BASE + "a: &a x\nlist: [" + ", ".join(["*a"] * 100) + "]\ncontext: Demo project context.\n",
    "alias-flat-101": BASE + "a: &a x\nlist: [" + ", ".join(["*a"] * 101) + "]\ncontext: Demo project context.\n",
    "alias-two-anchors-99-each": BASE + "a: &a x\nb: &b y\nlist: [" + ", ".join(["*a", "*b"] * 99)
        + "]\ncontext: Demo project context.\n",
    "alias-collection-60": BASE + "a: &a [x, y]\nlist: [" + ", ".join(["*a"] * 60) + "]\ncontext: Demo project context.\n",
    "alias-nested-8": BASE + "a: &a [x]\nb: &b [" + ", ".join(["*a"] * 10) + "]\nlist: [" + ", ".join(["*b"] * 8)
        + "]\ncontext: Demo project context.\n",
    "alias-nested-9": BASE + "a: &a [x]\nb: &b [" + ", ".join(["*a"] * 10) + "]\nlist: [" + ", ".join(["*b"] * 9)
        + "]\ncontext: Demo project context.\n",
}

# case -> the demo change's .openspec.yaml, read with the same parser (`utils/change-metadata.js`).
META_CASES = {
    "meta-plain": "schema: spec-driven\ncreated: 2026-10-17\n",
    "meta-skip-specs-yes": "schema: spec-driven\ncreated: 2026-10-17\nskip_specs: yes\n",
    "meta-duplicate-key": "schema: spec-driven\ncreated: 2026-10-17\nschema: spec-driven\n",
}

SPEC = """# demo Specification

## Purpose
Demo capability used to capture how each release parses its project config.

## Requirements

### Requirement: Works
The system SHALL work.

#### Scenario: It works
- **WHEN** used
- **THEN** it works
"""


def project(root, config, meta="schema: spec-driven\ncreated: 2026-10-17\n"):
    os_dir = root / "openspec"
    if config.startswith("store:"):
        # A store pointer is read only where the directory isn't itself a planning root (no specs/ or changes/).
        os_dir.mkdir(parents=True)
        (os_dir / "config.yaml").write_text(config)
        return
    (os_dir / "specs" / "demo").mkdir(parents=True)
    (os_dir / "specs" / "demo" / "spec.md").write_text(SPEC)
    change = os_dir / "changes" / "demo"
    change.mkdir(parents=True)
    (change / ".openspec.yaml").write_text(meta)
    (change / "proposal.md").write_text("## Why\n\nA capture of how the release parses its project config.\n\n"
                                        "## What Changes\n\n- Add a requirement.\n")
    (change / "tasks.md").write_text("## 1. Work\n\n- [x] 1.1 Done\n")
    (change / "specs" / "demo").mkdir(parents=True)
    (change / "specs" / "demo" / "spec.md").write_text(
        "## ADDED Requirements\n\n### Requirement: More\nThe system SHALL do more.\n\n"
        "#### Scenario: More\n- **WHEN** used\n- **THEN** it does more\n")
    (os_dir / "config.yaml").write_text(config)


def clean(text, proj, home):
    """The fixture convention, plus the package cache: older releases print a stack trace through it."""
    text = sanitize(text, proj, home)
    return re.sub(r"(/private)?/var/folders/[^\s:()'\"]*?/osp-capture-pkgs", "/fixture/pkgs", text)


def capture(version, name, config, tmp, meta=None):
    root = tmp / f"{version}-{name}"
    proj, home = root / "demo-project", root / "home"
    proj.mkdir(parents=True)
    home.mkdir()
    project(proj, config, *([meta] if meta else []))
    out = FIXTURES / version / "config-yaml" / name
    write_fixture(out / "config.yaml", config)
    commands = [("instructions-proposal", ["instructions", "proposal", "--change", "demo", "--json"]),
                ("validate-all", ["validate", "--all", "--json"])]
    if meta:
        write_fixture(out / "openspec.yaml", meta)
        commands.append(("status", ["status", "--change", "demo", "--json"]))
    for label, args in commands:
        r = run(cli(version) + args, proj, home, check=False)
        write_fixture(out / f"{label}.json", clean(r.stdout, proj, home))
        write_fixture(out / f"{label}.exit", f"{r.returncode}\n")
        if r.stderr.strip():
            write_fixture(out / f"{label}.stderr", clean(r.stderr, proj, home))
    print(f"{version} {name}")


def main(versions):
    with tempfile.TemporaryDirectory() as tmp:
        for v in versions:
            for name, config in CASES.items():
                capture(v, name, config, Path(tmp))
            for name, meta in META_CASES.items():
                capture(v, name, CASES["plain"], Path(tmp), meta)
            write_fixture(FIXTURES / v / "config-yaml" / "version.txt", v + "\n")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    main(sys.argv[1:])
