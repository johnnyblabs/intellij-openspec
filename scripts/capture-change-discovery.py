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
                           outside changes/ (`links` in the case: path -> target), with the same status and apply runs,
                           `validate` and `show` of it with and without `--type change`, `validate --changes`, and last
                           `archive linked --yes` (`after`: the main spec and the archive's entries once it ran)
    archived-link          an active change and, under changes/archive/, a symbolic link to an archived change folder
    changes-dir-linked     openspec/changes itself a symbolic link to a real folder holding a change and an archive
    target-link-live       an active change and, at the name its archive folder gets, a symbolic link to a folder;
                           then `archive add-visible --yes` (`archiveName` in the case: the name the link was made at)
    target-link-broken     the same, with the link pointing at nothing

Captures run with TZ=UTC, so the local date the CLI names an archive with from 1.7 is the UTC date before it, and a
run near midnight still makes the link at the name the release computes.

Paths are sanitized to /fixture/demo-project and /fixture/home. Packages come from the shared scratch cache, never npx.

Usage: scripts/capture-change-discovery.py 1.3.0 1.5.0 1.6.0 1.7.0 1.8.0 1.13.2 1.14.0 2.3.0 2.4.0 2.4.1
"""
import datetime
import json
import os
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
    "archived-link": {**BASE, **change("add-visible"),
                      **{f"elsewhere/archived/{rel}": text for rel, text in CHANGE_FILES.items()}},
    "changes-dir-linked": {**BASE, **{f"store/changes/add-visible/{rel}": t for rel, t in CHANGE_FILES.items()},
                           **{f"store/changes/archive/2026-01-01-archived/{rel}": t for rel, t in CHANGE_FILES.items()}},
    "target-link-live": {**BASE, **change("add-visible"), "elsewhere/old/notes.md": "Old.\n"},
    "target-link-broken": {**BASE, **change("add-visible")},
}
# Symbolic links, relative to the project: path -> target (relative to the link's folder). `{target}` is the name the
# change's archive folder gets on the release being captured.
LINKS = {"symlinked-change": {"openspec/changes/linked": "../../elsewhere/linked"},
         "archived-link": {"openspec/changes/archive/2026-01-01-linked": "../../../elsewhere/archived"},
         "changes-dir-linked": {"openspec/changes": "../store/changes"},
         "target-link-live": {"openspec/changes/archive/{target}": "../../../elsewhere/old"},
         "target-link-broken": {"openspec/changes/archive/{target}": "../../../elsewhere/missing"}}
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
                              "applyLinked": ["instructions", "apply", "--change", "linked", "--json"],
                              "validateLinked": ["validate", "linked", "--json"],
                              "validateLinkedType": ["validate", "linked", "--type", "change", "--json"],
                              "showLinked": ["show", "linked", "--json"],
                              "showLinkedType": ["show", "linked", "--type", "change", "--json"],
                              "validateChanges": ["validate", "--changes", "--json"],
                              # Last, since it may move the link: whether archive takes a linked change by name.
                              "archiveLinked": ["archive", "linked", "--yes"]},
         "target-link-live": {"archiveVisible": ["archive", "add-visible", "--yes"]},
         "target-link-broken": {"archiveVisible": ["archive", "add-visible", "--yes"]}}
# Cases whose last run changes the tree: the state after it is recorded.
AFTER = {"symlinked-change", "target-link-live", "target-link-broken"}


def archive_name(version, change_name):
    """The archive folder name the release gives an undated change (UTC date before 1.7, local from 1.7; TZ=UTC)."""
    return f"{datetime.datetime.now(datetime.timezone.utc).date().isoformat()}-{change_name}"


def entry(path):
    if path.is_symlink():
        return {"link": os.readlink(path), "resolves": path.exists()}
    return "folder" if path.is_dir() else "file"


def after(project):
    """What a run that may archive left: the main spec, and each entry of changes/ and the archive."""
    changes = project / "openspec/changes"
    state = {"mainSpec": (project / "openspec/specs/demo/spec.md").read_text(),
             "changes": {p.name: entry(p) for p in sorted(changes.iterdir()) if p.name != "archive"}}
    archive = changes / "archive"
    state["archive"] = {p.name: entry(p) for p in sorted(archive.iterdir())} if archive.is_dir() else {}
    return state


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
        target = archive_name(version, "add-visible")
        links = {rel.format(target=target): t for rel, t in LINKS.get(name, {}).items()}
        for rel, link_target in links.items():
            (project / rel).parent.mkdir(parents=True, exist_ok=True)
            (project / rel).symlink_to(link_target, target_is_directory=True)
        runs = {run_name: outcome(run(cli(version) + argv, project, home, check=False, TZ="UTC"), project, home)
                for run_name, argv in {**RUNS, **NAMED.get(name, {})}.items()}
        cases[name] = {"files": dict(sorted(files.items())), "runs": runs}
        if links:
            cases[name]["links"] = links
        if "{target}" in "".join(LINKS.get(name, {})):
            cases[name]["archiveName"] = target
        if name in AFTER:
            cases[name]["after"] = json.loads(sanitize(json.dumps(after(project)), project, home))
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
