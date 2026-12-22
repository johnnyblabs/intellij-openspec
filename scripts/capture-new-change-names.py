#!/usr/bin/env python3
"""Capture which change names `openspec new change <name>` accepts on each release, and its words when it refuses one.

Upstream checks the name with `validateChangeName` (dist/utils/change-utils.js) before anything is written:
    before 1.7.0   /^[a-z][a-z0-9]*(-[a-z0-9]+)*$/: kebab-case starting with a letter
    from 1.7.0     at most 200 characters, then `isKebabId` (/^[a-z0-9]+(?:-[a-z0-9]+)*$/u), so a leading digit is
                   allowed
A refused name gets the first matching reason, in a fixed order (uppercase, whitespace, underscore, leading hyphen,
trailing hyphen, consecutive hyphens, other characters, and before 1.7.0 a leading digit), else the kebab-case reason.

Each name runs in its own fresh project (config.yaml and one spec) in an isolated HOME (scripts/lib/openspec_capture.py).
Written to src/test/resources/fixtures/cli/<v>/new-change-names/cases.json:

    {cliVersion, names: [{name, args (after `new change`), exit, stdout, stderr,
                          created: [folders under openspec/changes/ afterwards]}]}

The names starting with `-` run twice: as typed, where the argument parser refuses them as an unknown option, and
after `--`, where they reach the name check.

Paths are sanitized to /fixture/demo-project and /fixture/home. Packages come from the shared scratch cache, never npx.

Usage: scripts/capture-new-change-names.py 1.3.0 1.5.0 1.6.0 1.7.0 1.13.2 1.14.0 2.3.0 2.4.0 2.4.1
"""
import json
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "scripts" / "lib"))
from openspec_capture import cli, run, sanitize, write_fixture  # noqa: E402

FIXTURES = REPO / "src/test/resources/fixtures/cli"

SPEC = """# demo Specification

## Purpose
Demo capability used to capture which change names each release accepts.

## Requirements
### Requirement: Works
The system SHALL work.

#### Scenario: Works
- **WHEN** used
- **THEN** it works
"""
BASE = {"openspec/config.yaml": "schema: spec-driven\n", "openspec/specs/demo/spec.md": SPEC,
        "openspec/changes/archive/.gitkeep": ""}

NAMES = [
    "add-auth", "a", "add-auth-2", "v2", "2fa-login", "123",
    "Add Auth", "add auth", "add\tauth", "ADD", "add_auth", "-add", "add-", "add--auth", "add.auth", "add/auth",
    "café", "add-auth!", "Add_Auth", "-Add", "add -auth", "add-a" + "b" * 195, "add-a" + "b" * 196,
    # JS \s takes Unicode spaces; the length is counted in UTF-16 units and checked first from 1.7.0.
    "add\u00a0auth", "add\u2028auth", "add\ufeffauth", "add\u3000auth",
    "A" + "b" * 200, "a" * 198 + "\U0001F600", "a" * 199 + "\U0001F600",
]
# Names starting with `-` are taken as options before the name check; after `--` they reach it.
AFTER_DASHES = ["-add", "-Add"]


def capture(version, tmp):
    results = []
    for i, (name, argv) in enumerate([(n, [n]) for n in NAMES] + [(n, ["--", n]) for n in AFTER_DASHES]):
        project, home = tmp / version / str(i) / "demo-project", tmp / version / str(i) / "home"
        home.mkdir(parents=True)
        for rel, text in BASE.items():
            p = project / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text)
        result = run(cli(version) + ["new", "change"] + argv, project, home, check=False)
        changes = project / "openspec" / "changes"
        created = sorted(str(p.relative_to(changes)) for p in changes.rglob("*")
                         if p.is_dir() and p.parent == changes and p.name != "archive")
        results.append({"name": name, "args": argv, "exit": result.returncode,
                        "stdout": sanitize(result.stdout, project, home),
                        "stderr": sanitize(result.stderr, project, home), "created": created})
    write_fixture(FIXTURES / version / "new-change-names" / "cases.json",
                  json.dumps({"cliVersion": version, "names": results}, indent=1, ensure_ascii=False) + "\n")
    print(version)


def main(versions):
    with tempfile.TemporaryDirectory() as tmp:
        for v in versions:
            capture(v, Path(tmp))


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    main(sys.argv[1:])
