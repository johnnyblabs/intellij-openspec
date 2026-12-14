#!/usr/bin/env python3
"""Capture the archive-target lines of OpenSpec's bulk-archive workflow template, per release, as contract fixtures.

Bulk archive is an agent workflow, so the CLI can't be run to capture what it does with an existing archive folder or
two changes that resolve to the same one. The template's own text is the evidence. CI has no package cache, so the lines
are committed under src/test/resources/fixtures/cli/bulk-archive-template/<version>/:

    collision.txt   every line of the skill template that names the archive target: its name rule, the existence
                    checks, and the wording ("Archive directory already exists"), with template escapes removed
    order.txt       every line that sets how many changes may be selected and the order conflicting changes are applied
                    in: "1+ works", "chronological order (older first, newer overwrites)", the "(created ...)" dates of
                    its example, and the "Will apply" resolutions
    selection.txt   every line that sets the selection and the question before archiving: "Do NOT auto-select", the
                    "All changes" option, the incomplete-change warning ("1 incomplete artifact, 3 incomplete tasks")
                    and the "Archive all N changes" / "ready changes (skip incomplete)" / "Cancel" choices, their
                    routing (1.7.0+), the task status shown in the selection (1.13.2+), and Blocked staying Failed
    version.txt     the release

Releases: 1.3.0, the first with the workflow; each side of every boundary the plugin follows (1.7.0 keeps dated names;
1.13.1 adds the early block for an existing or shared target; 1.13.2 shows task status in the selection); 2.2.0; and 2.3.0, whose template gains lifecycle checkpoints.

Usage: scripts/capture-bulk-archive-template.py   (packages come from the shared scratch cache, never npx)
"""
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent / "lib"))
from openspec_capture import package  # noqa: E402

REPO = Path(__file__).resolve().parent.parent
OUT = REPO / "src/test/resources/fixtures/cli/bulk-archive-template"
RELEASES = ["1.3.0", "1.7.0", "1.8.0", "1.13.0", "1.13.1", "1.13.2", "2.2.0", "2.3.0", "2.4.0", "2.4.1"]
TEMPLATE = "dist/core/templates/workflows/bulk-archive-change.js"
TARGET_LINE = re.compile(r"already exists|target name|target-name>|Archive target|archive target|YYYY-MM-DD-", re.I)
ORDER_LINE = re.compile(r"1\+ works|chronological order|\(created |Will apply")
SELECTION_LINE = re.compile(r"Do NOT auto-select|\"All changes\"|Archive all N changes|ready changes \(skip incomplete\)"
                            r"|incomplete artifact|archived with warnings|No tasks|\"Cancel\"|ready-only option"
                            r"|task status from the list|stay Failed")


def skill_template(text):
    """The skill template's instructions: from its function to the next exported function."""
    start = text.index("export function getBulkArchiveChangeSkillTemplate")
    end = text.find("export function", start + 1)
    return text[start:end if end != -1 else len(text)]


def main():
    for version in RELEASES:
        source = (package(version) / TEMPLATE).read_text(encoding="utf-8")
        template = skill_template(source).splitlines()
        lines = [line.replace("\\`", "`").strip() for line in template if TARGET_LINE.search(line)]
        order = [line.replace("\\`", "`").strip() for line in template if ORDER_LINE.search(line)]
        selection = [line.replace("\\`", "`").strip() for line in template if SELECTION_LINE.search(line)]
        if not lines or not order or not selection:
            sys.exit(f"{version}: no archive-target, order or selection lines found; the template's layout changed")
        out = OUT / version
        out.mkdir(parents=True, exist_ok=True)
        (out / "collision.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")
        (out / "order.txt").write_text("\n".join(order) + "\n", encoding="utf-8")
        (out / "selection.txt").write_text("\n".join(selection) + "\n", encoding="utf-8")
        (out / "version.txt").write_text(version + "\n")
        print(f"{version}: {len(lines)} target lines, {len(order)} order lines, {len(selection)} selection lines")


if __name__ == "__main__":
    main()
