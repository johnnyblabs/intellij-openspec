#!/usr/bin/env python3
"""Capture the archive-target lines of OpenSpec's bulk-archive workflow template, per release, as contract fixtures.

Bulk archive is an agent workflow, so the CLI can't be run to capture what it does with an existing archive folder or
two changes that resolve to the same one. The template's own text is the evidence. CI has no package cache, so the lines
are committed under src/test/resources/fixtures/cli/bulk-archive-template/<version>/:

    collision.txt   every line of the skill template that names the archive target: its name rule, the existence
                    checks, and the wording ("Archive directory already exists"), with template escapes removed
    version.txt     the release

Releases: each side of every boundary the plugin follows (1.7.0 keeps dated names; 1.13.1 adds the early block for an
existing or shared target), plus 2.2.0.

Usage: scripts/capture-bulk-archive-template.py   (packages come from the shared scratch cache, never npx)
"""
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent / "lib"))
from openspec_capture import package  # noqa: E402

REPO = Path(__file__).resolve().parent.parent
OUT = REPO / "src/test/resources/fixtures/cli/bulk-archive-template"
RELEASES = ["1.7.0", "1.8.0", "1.13.0", "1.13.1", "2.2.0"]
TEMPLATE = "dist/core/templates/workflows/bulk-archive-change.js"
TARGET_LINE = re.compile(r"already exists|target name|target-name>|Archive target|archive target|YYYY-MM-DD-", re.I)


def skill_template(text):
    """The skill template's instructions: from its function to the next exported function."""
    start = text.index("export function getBulkArchiveChangeSkillTemplate")
    end = text.find("export function", start + 1)
    return text[start:end if end != -1 else len(text)]


def main():
    for version in RELEASES:
        source = (package(version) / TEMPLATE).read_text(encoding="utf-8")
        lines = [line.replace("\\`", "`").strip() for line in skill_template(source).splitlines()
                 if TARGET_LINE.search(line)]
        if not lines:
            sys.exit(f"{version}: no archive-target lines found; the template's layout changed")
        out = OUT / version
        out.mkdir(parents=True, exist_ok=True)
        (out / "collision.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")
        (out / "version.txt").write_text(version + "\n")
        print(f"{version}: {len(lines)} lines")


if __name__ == "__main__":
    main()
