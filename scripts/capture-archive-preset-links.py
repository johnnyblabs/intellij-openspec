#!/usr/bin/env python3
"""Capture `openspec archive` on a project that links presets by folder, in place and on a temporary copy.

The plugin computes a merge by running the CLI's own archive on a copy of the root in the system temp folder
(CliArchiveMerge). From 2.4.0 the CLI loads every preset link first, and resolves a relative `path:` link from the
folder that holds config.yaml. Each case records:

  config.yaml, change.txt, change-meta.yaml   the project's config and change, as written
  demo/main-before.md, demo/delta.md          the capability before, and the change's delta
  collections/<name>/...                      the linked collections, beside the project
  via-link.txt                                present when the project is reached through a symbolic link
  in-place/                                   archive run in the project: archive.json, exit.txt, main-after.md
  on-copy-verbatim/                           the same run on a copy holding config.yaml as written
  on-copy-absolute/                           the same run on a copy whose relative links are absolute folders,
                                              double-quoted, as the plugin writes them (only when that differs)

Layout of each run: <work>/root/project/openspec/, collections at <work>/root/<name>/, config links
`../../<name>`. Paths are sanitized: the project to /fixture/demo-project, a copy to /fixture/copy, the copy's parent to
/fixture/tmp, the work root to /fixture/root. Packages come from the shared scratch cache, never npx.

Usage: scripts/capture-archive-preset-links.py [version ...]   (default 2.3.0 2.4.0 2.4.1)
"""

import json
import os
import shutil
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "scripts" / "lib"))
from openspec_capture import cli, leaks, require_runtime, run, write_fixture  # noqa: E402

OUT = REPO / "src" / "test" / "resources" / "fixtures" / "cli"
CHANGE = "add-two"
MAIN = """# demo Specification

## Purpose
A capability the preset-link archive captures merge into.

## Requirements
### Requirement: One
The system SHALL do one thing.

#### Scenario: One
- **WHEN** a user asks
- **THEN** it does one thing
"""
DELTA = """## ADDED Requirements

### Requirement: Two
The system SHALL do a second thing.

#### Scenario: Two
- **WHEN** a user asks again
- **THEN** it does a second thing
"""
PRESET = "schema: spec-driven\n"
SCHEMA_ONLY = "schema: spec-driven\ncreated: 2026-12-20\n"
WITH_PRESET = "schema: spec-driven\npreset: team\ncreated: 2026-12-20\n"

CASES = {
    # A relative link to a collection that exists; the change uses its preset.
    "relative-link": dict(config="schema: spec-driven\npresets:\n  - path: ../../team-presets\n    use: [team]\n",
                          meta=WITH_PRESET, collections={"team-presets": ["team"]}),
    # The same link; the change names only a schema. The CLI loads every link before any change.
    "relative-link-no-preset": dict(config="schema: spec-driven\npresets:\n  - path: ../../team-presets\n    use: [team]\n",
                                    meta=SCHEMA_ONLY, collections={"team-presets": ["team"]}),
    # The project opened through a symbolic link at another depth: the CLI resolves from the real root.
    "relative-link-via-symlink": dict(config="schema: spec-driven\npresets:\n  - path: ../../team-presets\n    use: [team]\n",
                                      meta=WITH_PRESET, collections={"team-presets": ["team"]}, via_link=True),
    # An absolute link to a folder that isn't there: refused in place and on the copy alike.
    "absolute-missing": dict(config="schema: spec-driven\npresets:\n  - path: /osp-missing-presets\n    use: [team]\n",
                             meta=SCHEMA_ONLY, collections={}),
    # Two links naming one preset: refused before any folder is resolved, with the paths as written.
    "name-conflict": dict(config="schema: spec-driven\npresets:\n  - path: ../../team-presets\n    use: [team]\n"
                                 "  - path: ../../other-presets\n    use: [team]\n",
                          meta=SCHEMA_ONLY, collections={"team-presets": ["team"], "other-presets": ["team"]}),
}


def absolute(config, root):
    """The config with each `../../<name>` link as the absolute folder, double-quoted, as the plugin writes it."""
    out = config
    for line in config.splitlines():
        stripped = line.strip()
        if stripped.startswith("- path: ../../"):
            name = stripped[len("- path: ../../"):]
            folder = str(Path(os.path.realpath(root)) / name)
            out = out.replace(f"path: ../../{name}\n", "path: " + json.dumps(folder) + "\n")
    return out


def build(work, case):
    root = work / "root"
    project = root / "project"
    os_dir = project / "openspec"
    (os_dir / "specs" / "demo").mkdir(parents=True)
    (os_dir / "specs" / "demo" / "spec.md").write_text(MAIN)
    change = os_dir / "changes" / CHANGE
    (change / "specs" / "demo").mkdir(parents=True)
    (change / ".openspec.yaml").write_text(case["meta"])
    (change / "proposal.md").write_text("## Why\n\nA preset-link archive capture.\n")
    (change / "tasks.md").write_text("## 1. Work\n\n- [x] 1.1 Done\n")
    (change / "specs" / "demo" / "spec.md").write_text(DELTA)
    (os_dir / "config.yaml").write_text(case["config"])
    for name, presets in case["collections"].items():
        (root / name / "presets").mkdir(parents=True)
        for p in presets:
            (root / name / "presets" / f"{p}.yaml").write_text(PRESET)
    cwd = project
    if case.get("via_link"):
        deeper = root / "alias" / "deeper"
        deeper.mkdir(parents=True)
        (deeper / "project-link").symlink_to(project, target_is_directory=True)
        cwd = deeper / "project-link"
    return root, project, cwd


def sanitize(text, pairs):
    forms = []
    for real, fake in pairs:
        forms += [(f, fake) for f in {str(real), os.path.realpath(real)}]
        if str(real).startswith("/var/"):
            forms.append(("/private" + str(real), fake))
    for form, fake in sorted(forms, key=lambda p: len(p[0]), reverse=True):
        text = text.replace(form, fake)
    return text


def archive(version, cwd, home, pairs, out, spec):
    result = run(cli(version) + ["archive", CHANGE, "--yes", "--json"], cwd, home, check=False)
    write_fixture(out / "archive.json", sanitize(result.stdout, pairs))
    write_fixture(out / "exit.txt", f"{result.returncode}\n")
    if spec.is_file():
        write_fixture(out / "main-after.md", spec.read_text())


def copy_run(version, project, root, home, config, out):
    tmp = Path(tempfile.mkdtemp(prefix="openspec-merge-"))
    try:
        os_copy = tmp / "openspec"
        (os_copy / "changes").mkdir(parents=True)
        (os_copy / "config.yaml").write_text(config)
        shutil.copytree(project / "openspec" / "specs", os_copy / "specs")
        shutil.copytree(project / "openspec" / "changes" / CHANGE, os_copy / "changes" / CHANGE)
        pairs = [(tmp, "/fixture/copy"), (tmp.parent, "/fixture/tmp"), (root, "/fixture/root")]
        archive(version, tmp, home, pairs, out, os_copy / "specs" / "demo" / "spec.md")
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def capture(version, name, case, work):
    root, project, cwd = build(work, case)
    home = work / "home"
    home.mkdir()
    out = OUT / version / "archive-presets" / name
    if out.exists():
        shutil.rmtree(out)
    write_fixture(out / "config.yaml", case["config"])
    write_fixture(out / "change.txt", CHANGE + "\n")
    write_fixture(out / "change-meta.yaml", case["meta"])
    write_fixture(out / "demo" / "main-before.md", MAIN)
    write_fixture(out / "demo" / "delta.md", DELTA)
    for coll, presets in case["collections"].items():
        for p in presets:
            write_fixture(out / "collections" / coll / "presets" / f"{p}.yaml", PRESET)
    if case.get("via_link"):
        write_fixture(out / "via-link.txt", "alias/deeper/project-link\n")
    # The copies first: the in-place run archives the change.
    copy_run(version, project, root, home, case["config"], out / "on-copy-verbatim")
    rewritten = absolute(case["config"], root)
    if rewritten != case["config"] and name != "name-conflict":
        copy_run(version, project, root, home, rewritten, out / "on-copy-absolute")
    pairs = [(project, "/fixture/demo-project"), (cwd, "/fixture/demo-project"), (root, "/fixture/root"),
             (home, "/fixture/home")]
    archive(version, cwd, home, pairs, out / "in-place", project / "openspec" / "specs" / "demo" / "spec.md")
    for f in out.rglob("*"):
        if f.is_file() and leaks(f.read_text()):
            sys.exit(f"{f}: a machine path survived sanitizing")


def main():
    versions = sys.argv[1:] or ["2.3.0", "2.4.0", "2.4.1"]
    for version in versions:
        require_runtime(version)
        for name, case in CASES.items():
            work = Path(tempfile.mkdtemp(prefix="osp-archive-presets-"))
            try:
                capture(version, name, case, work)
            finally:
                shutil.rmtree(work, ignore_errors=True)
            print(f"{version} {name}")


if __name__ == "__main__":
    main()
