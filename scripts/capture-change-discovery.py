#!/usr/bin/env python3
"""Capture which change folders each OpenSpec release finds, active and archived, hidden or not.

Upstream has two rules for a folder whose name starts with `.`:
    `list` (dist/core/list.js) keeps hidden active folders on every release; from 1.14.0 `list --archived` drops
        hidden archived folders.
    `validate --all` (item-discovery.js `getActiveChangeIds`, which also needs a proposal.md, before 1.6.0;
        `commands/workflow/shared.js` `getAvailableChanges` from 1.6.0), `show` and completion drop hidden folders, active and archived.

Each case's project is built in a fresh isolated HOME (scripts/lib/openspec_capture.py), and the cases are written
to src/test/resources/fixtures/cli/<v>/change-discovery/cases.json:

    {cliVersion, cases: {<case>: {files: {path: text}[, links: {path: target}], runs: {<run>: {exit, stdout, stderr}}}}}

The tree is stored as a files map, not as folders, because git keeps neither `.DS_Store` (gitignored) nor an empty
folder. `listArchived` runs on every release, so the releases before 1.14.0 record their refusal of the option.

Cases:
    mixed                  an active change, a hidden active change (`.draft`), an active change with only tasks.md
                           (`no-proposal`), an archived change, a hidden archived folder (`.trash`), a hidden file in
                           the archive (`.DS_Store`) and a file directly in changes/ (`README.md`)
                           (and `validate .draft --type change --json`, which validates it on every release, plus
                           `status --change .draft --json` and `instructions apply --change .draft --json`, which the
                           Apply, Continue and Verify workflows run, and last `archive .draft --yes`)
    archive-hidden-only    no active change, and an archive holding only hidden entries
    symlinked-change       an active change (`add-visible`) and `linked`, a symbolic link to a change folder kept
                           outside changes/ (`links` in the case: path -> target), with the same status and apply runs

Paths are sanitized to /fixture/demo-project and /fixture/home. Packages come from the shared scratch cache, never npx.

Usage: scripts/capture-change-discovery.py 1.3.0 1.5.0 1.6.0 1.7.0 1.13.2 1.14.0 2.3.0 2.4.0 2.4.1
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
Demo capability used to capture which change folders each release finds.

## Requirements

### Requirement: Works
The system SHALL work.

#### Scenario: It works
- **WHEN** used
- **THEN** it works
"""
PROPOSAL = "## Why\n\nA capture of which change folders the release finds.\n\n## What Changes\n\n- Add a requirement.\n"
DELTA = ("## ADDED Requirements\n\n### Requirement: More\nThe system SHALL do more.\n\n"
         "#### Scenario: More\n- **WHEN** used\n- **THEN** it does more\n")
META = "schema: spec-driven\ncreated: 2026-12-10\n"
TASKS = "- [x] one\n- [ ] two\n"

CHANGE_FILES = {".openspec.yaml": META, "proposal.md": PROPOSAL, "specs/demo/spec.md": DELTA, "tasks.md": TASKS}


def change(folder, files=CHANGE_FILES):
    return {f"openspec/changes/{folder}/{rel}": text for rel, text in files.items()}


BASE = {"openspec/config.yaml": "schema: spec-driven\n", "openspec/specs/demo/spec.md": SPEC}
CASES = {
    "mixed": {**BASE, **change("add-visible"), **change(".draft"), **change("no-proposal", {"tasks.md": TASKS}),
              **change("archive/2026-01-01-archived"), **change("archive/.trash"),
              "openspec/changes/archive/.DS_Store": "", "openspec/changes/README.md": "Notes.\n"},
    "archive-hidden-only": {**BASE, **change("archive/.trash"), "openspec/changes/archive/.DS_Store": ""},
    "symlinked-change": {**BASE, **change("add-visible"),
                         **{f"elsewhere/linked/{rel}": text for rel, text in CHANGE_FILES.items()}},
}
# Symbolic links, relative to the project: path -> target (relative to the link's folder).
LINKS = {"symlinked-change": {"openspec/changes/linked": "../../elsewhere/linked"}}
RUNS = {"list": ["list", "--json"], "listArchived": ["list", "--archived", "--json"],
        "validateAll": ["validate", "--all", "--json"]}
# A hidden change named outright: `--type` skips the discovery, so the CLI validates it.
NAMED = {"mixed": {"validateDraft": ["validate", ".draft", "--type", "change", "--json"],
                   "statusDraft": ["status", "--change", ".draft", "--json"],
                   "applyDraft": ["instructions", "apply", "--change", ".draft", "--json"],
                   "statusVisible": ["status", "--change", "add-visible", "--json"],
                   "applyVisible": ["instructions", "apply", "--change", "add-visible", "--json"],
                   "statusNoProposal": ["status", "--change", "no-proposal", "--json"],
                   "applyNoProposal": ["instructions", "apply", "--change", "no-proposal", "--json"],
                   # Last, since it moves the change: whether archive takes a hidden change by name.
                   "archiveDraft": ["archive", ".draft", "--yes"]},
         "symlinked-change": {"statusLinked": ["status", "--change", "linked", "--json"],
                              "applyLinked": ["instructions", "apply", "--change", "linked", "--json"]}}


def outcome(result, project, home):
    return {"exit": result.returncode, "stdout": sanitize(result.stdout, project, home),
            "stderr": sanitize(result.stderr, project, home)}


def capture(version, tmp):
    cases = {}
    for name, files in CASES.items():
        project, home = tmp / version / name / "demo-project", tmp / version / name / "home"
        home.mkdir(parents=True)
        for rel, text in files.items():
            p = project / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text)
        for rel, target in LINKS.get(name, {}).items():
            (project / rel).symlink_to(target, target_is_directory=True)
        runs = {run_name: outcome(run(cli(version) + argv, project, home, check=False), project, home)
                for run_name, argv in {**RUNS, **NAMED.get(name, {})}.items()}
        cases[name] = {"files": dict(sorted(files.items())), "runs": runs}
        if name in LINKS:
            cases[name]["links"] = LINKS[name]
    write_fixture(FIXTURES / version / "change-discovery" / "cases.json",
                  json.dumps({"cliVersion": version, "cases": cases}, indent=1, ensure_ascii=False) + "\n")
    print(version)


def main(versions):
    with tempfile.TemporaryDirectory() as tmp:
        for v in versions:
            capture(v, Path(tmp))


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    main(sys.argv[1:])
