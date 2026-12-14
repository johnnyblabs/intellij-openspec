#!/usr/bin/env python3
"""Capture how each OpenSpec release counts a change's tasks, and which files it counts.

Upstream counts task lines in `dist/utils/task-progress.js` (`list`, `view`, archive) and, before 1.8.0, with a parser
of its own in `instructions apply`. The rules change at 1.6.0 (the schema's `apply.tracks` files, not only
`tasks.md`), 1.8.0 (indented lines, no space after the bullet), 1.13.1 (`+` and ordered markers, any single-character
mark, a link guard) and 1.13.2 (apply reads every file `apply.tracks` matches, and reports `taskTrackingConfigured` and
`unavailableTrackingFiles`).

Each project is copied into a fresh isolated HOME (scripts/lib/openspec_capture.py) and its outputs are written under
src/test/resources/fixtures/cli/<v>/task-progress/<project>/:

    openspec/...                          the input tree, byte for byte (CRLF, BOM and lone-CR lines are the input)
    list.json|.stderr|.exit               `openspec list --json`: each change's completedTasks/totalTasks
    apply/<change>.json|.stderr|.exit     `openspec instructions apply --change <change> --json`: its progress

Projects:
    grammar, markers   the 1.13.2 task-grammar and task-markers trees, replayed on every release
    edges              one change per edge line: [X], no space after the bullet or the box, no text, a tab in the box,
                       a link right after the box, an indented task
    tracks             custom schemas: a nested glob, a todo.md with no tasks.md, no apply block, tracks naming no
                       artifact, a glob matching nothing, and a tracked file made unreadable while the CLI runs

Paths are sanitized to /fixture/demo-project and /fixture/home. Packages come from the shared scratch cache, never npx.

Usage: scripts/capture-task-progress.py 1.3.0 1.5.0 1.6.0 1.7.0 1.8.0 1.13.0 1.13.1 1.13.2 1.14.0 2.3.0 2.4.0 2.4.1
"""
import re
import shutil
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "scripts" / "lib"))
from openspec_capture import cli, run, sanitize, write_fixture  # noqa: E402

FIXTURES = REPO / "src/test/resources/fixtures/cli"
SOURCE = FIXTURES / "1.13.2"

SPEC = """# demo Specification

## Purpose
Demo capability used to capture how each release counts a change's tasks.

## Requirements

### Requirement: Works
The system SHALL work.

#### Scenario: It works
- **WHEN** used
- **THEN** it works
"""
PROPOSAL = "## Why\n\nA capture of how the release counts tasks.\n\n## What Changes\n\n- Add a requirement.\n"
DELTA = ("## ADDED Requirements\n\n### Requirement: More\nThe system SHALL do more.\n\n"
         "#### Scenario: More\n- **WHEN** used\n- **THEN** it does more\n")
META = "schema: spec-driven\ncreated: 2026-12-10\n"

# change -> tasks.md: each holds one edge line between two plain tasks, so a release that drops it counts 2.
EDGES = {
    "e-upper-x": "- [ ] a\n- [X] edge\n- [x] b\n",
    "e-no-space-after-bullet": "- [ ] a\n-[ ] edge\n- [x] b\n",
    "e-no-space-after-box": "- [ ] a\n- [ ]edge\n- [x] b\n",
    "e-no-text": "- [ ] a\n- [x]\n- [x] b\n",
    "e-tab-in-box": "- [ ] a\n- [\t] edge\n- [x] b\n",
    "e-link-after-box": "- [ ] a\n- [x](https://example.com) edge\n- [x] b\n",
    "e-indented": "- [ ] a\n  - [ ] edge\n- [x] b\n",
    "e-star-bullet": "- [ ] a\n* [x] edge\n- [x] b\n",
    "e-plus-bullet": "- [ ] a\n+ [x] edge\n- [x] b\n",
    "e-ordered": "- [ ] a\n1. [x] edge\n- [x] b\n",
    "e-tilde": "- [ ] a\n- [~] edge\n- [x] b\n",
}


def schema(name, artifact_id, generates):
    return (f"name: {name}\nversion: 1\ndescription: Task progress capture\nartifacts:\n"
            "  - id: proposal\n    generates: proposal.md\n    description: The proposal\n"
            "    template: proposal.md\n    instruction: Write the proposal.\n"
            f"  - id: {artifact_id}\n    generates: \"{generates}\"\n    description: The tasks\n"
            f"    template: tasks.md\n    instruction: Write the tasks.\n    requires: [proposal]\n"
            f"apply:\n  requires: [{artifact_id}]\n  tracks: \"{generates}\"\n  instruction: Work through the tasks.\n")


def schema_without_apply(name):
    return (f"name: {name}\nversion: 1\ndescription: Task progress capture\nartifacts:\n"
            "  - id: proposal\n    generates: proposal.md\n    description: The proposal\n"
            "    template: proposal.md\n    instruction: Write the proposal.\n"
            "  - id: tasks\n    generates: work.md\n    description: The tasks\n"
            "    template: tasks.md\n    instruction: Write the tasks.\n    requires: [proposal]\n")


def schema_tracks_unmatched(name):
    # apply.tracks names a file no artifact generates.
    return (f"name: {name}\nversion: 1\ndescription: Task progress capture\nartifacts:\n"
            "  - id: proposal\n    generates: proposal.md\n    description: The proposal\n"
            "    template: proposal.md\n    instruction: Write the proposal.\n"
            "apply:\n  requires: [proposal]\n  tracks: todo.md\n  instruction: Work through todo.md.\n")


# change -> (schema name, schema text, files)
TRACKS = {
    # No apply block: the artifact with id `tasks` is tracked.
    "t-no-apply-block": ("no-apply", schema_without_apply("no-apply"),
                         {"work.md": "- [x] a\n- [ ] b\n", "tasks.md": "- [ ] ignored\n"}),
    # apply.tracks names no artifact's generates: list falls back to tasks.md, apply reads the path.
    "t-tracks-unmatched": ("tracks-unmatched", schema_tracks_unmatched("tracks-unmatched"),
                           {"todo.md": "- [x] a\n- [ ] b\n- [ ] c\n", "tasks.md": "- [x] t\n"}),
    # The tracked file can't be read (made unreadable while the CLI runs; see UNREADABLE): apply reports it in
    # unavailableTrackingFiles from 1.13.2, and list counts it as nothing.
    "t-unreadable": ("unreadable", schema("unreadable", "todo", "todo.md"),
                     {"todo.md": "- [x] a\n- [ ] b\n", "tasks.md": "- [x] t\n"}),
    # The tracked glob matches nothing while tasks.md exists.
    "t-glob-matches-nothing": ("glob-empty", schema("glob-empty", "tasks", "work/*.md"),
                               {"tasks.md": "- [x] t\n- [ ] u\n"}),
    "t-nested-glob": ("nested-glob", schema("nested-glob", "tasks", "**/tasks.md"),
                      {"tasks.md": "- [x] top\n- [ ] top two\n", "part/tasks.md": "- [x] nested\n- [ ] nested two\n"}),
    "t-todo-file": ("todo-file", schema("todo-file", "todo", "todo.md"),
                    {"todo.md": "- [x] a\n- [ ] b\n- [ ] c\n"}),
}


# Made unreadable (chmod 000) only while the CLI runs; the fixture keeps its readable bytes.
UNREADABLE = "openspec/changes/t-unreadable/todo.md"


def write(root, rel, text):
    p = root / rel
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_bytes(text.encode() if isinstance(text, str) else text)


def build(name, project):
    os_dir = project / "openspec"
    if name in ("grammar", "markers"):
        shutil.copytree(SOURCE / f"task-{name}" / "openspec", os_dir)
        return sorted(p.name for p in (os_dir / "changes").iterdir() if p.is_dir() and p.name != "archive")
    write(project, "openspec/config.yaml", "schema: spec-driven\n")
    write(project, "openspec/specs/demo/spec.md", SPEC)
    if name == "edges":
        for change, tasks in EDGES.items():
            for rel, text in ((".openspec.yaml", META), ("proposal.md", PROPOSAL), ("specs/demo/spec.md", DELTA),
                              ("tasks.md", tasks)):
                write(project, f"openspec/changes/{change}/{rel}", text)
        return sorted(EDGES)
    for change, (schema_name, schema_text, files) in TRACKS.items():
        write(project, f"openspec/schemas/{schema_name}/schema.yaml", schema_text)
        write(project, f"openspec/schemas/{schema_name}/templates/proposal.md", "## Why\n")
        write(project, f"openspec/schemas/{schema_name}/templates/tasks.md", "- [ ] item\n")
        write(project, f"openspec/changes/{change}/.openspec.yaml", f"schema: {schema_name}\ncreated: 2026-12-10\n")
        write(project, f"openspec/changes/{change}/proposal.md", PROPOSAL)
        for rel, text in files.items():
            write(project, f"openspec/changes/{change}/{rel}", text)
    return sorted(TRACKS)


def clean(text, project, home):
    text = sanitize(text, project, home)
    return re.sub(r"(/private)?/var/folders/[^\s:()'\"]*?/osp-capture-pkgs", "/fixture/pkgs", text)


def save(out, stem, result, project, home):
    write_fixture(out / f"{stem}.json", clean(result.stdout, project, home))
    write_fixture(out / f"{stem}.exit", f"{result.returncode}\n")
    if result.stderr.strip():
        write_fixture(out / f"{stem}.stderr", clean(result.stderr, project, home))


def capture(version, name, tmp):
    project, home = tmp / f"{version}-{name}" / "demo-project", tmp / f"{version}-{name}" / "home"
    project.mkdir(parents=True)
    home.mkdir()
    changes = build(name, project)
    out = FIXTURES / version / "task-progress" / name
    if out.exists():
        shutil.rmtree(out)
    # The input tree, byte for byte, beside what the release made of it.
    shutil.copytree(project / "openspec", out / "openspec")
    locked = project / UNREADABLE
    if locked.exists():
        locked.chmod(0)
    try:
        save(out, "list", run(cli(version) + ["list", "--json"], project, home, check=False), project, home)
        for change in changes:
            save(out / "apply", change, run(cli(version) + ["instructions", "apply", "--change", change, "--json"],
                                             project, home, check=False), project, home)
    finally:
        if locked.exists():
            locked.chmod(0o644)
    print(f"{version} {name}")


def main(versions):
    with tempfile.TemporaryDirectory() as tmp:
        for v in versions:
            for name in ("grammar", "markers", "edges", "tracks"):
                capture(v, name, Path(tmp))
            write_fixture(FIXTURES / v / "task-progress" / "version.txt", v + "\n")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    main(sys.argv[1:])
