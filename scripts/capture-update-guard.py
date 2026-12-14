#!/usr/bin/env python3
"""Capture what the real runs do to the machine's skills, each beside the plan its dry run gave (the global-skill guard).

`update --dry-run --json` (2.4.1) plans the machine-wide skills under `globalSkills`: `write: definite` (the update
writes them), `possible` (only a terminal user's approval would), and an `edit` state per file. This script records, for
each case, that plan and then what the real command, run non-interactively in the same project and HOME, did:

    <case>.plan.json    the dry run's stdout (`update --dry-run [--force] --json`)
    <case>.stdout       the real run's stdout, and <case>.stderr when non-empty
    <case>.exit         its exit code
    <case>.global       `changed` or `unchanged`: whether the machine's skill folders differ after the real run

Cases (each in a fresh project and isolated HOME, since the real runs write):

    definite-clean    global skills an earlier release installed, untouched: the update refreshes them
    possible-clean    a project that keeps its own skills, set up by 1.14.3: the plan lists global skills as possible
    edited            a global skill this release installed, then edited: the plugin's Apply
    unverified        a global skill an earlier release installed, then edited (`edit: unknown`)
    edited-force      the edited skill with `update --force`: the plugin's Discard Edits
    added-file        a file the user added to a skill folder an earlier release installed (`delete`, `edited`)
    switch-edited     the edited skill, and a project that keeps its own skills (set up by 2.0.0): the plan lists the
                      machine-wide skills only as what switching to them would change, so the real update succeeds
    init-machine      the edited skill, then a machine-scope `init --tools claude` (Manage AI Tools)
    init-project      the edited skill, then `init --tools claude --scope project`

Output goes to src/test/resources/fixtures/cli/<version>/update-guard/. Machine paths become /fixture/demo-project and
/fixture/home.

Usage: scripts/capture-update-guard.py 2.4.0 2.4.1    (each release's cached package: no npx, no global CLI)
"""
import hashlib
import os
import shutil
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "scripts" / "lib"))
import openspec_capture as osc  # noqa: E402

EDITED = Path(".agents") / "skills" / "openspec-propose" / "SKILL.md"
GLOBAL_DIRS = [Path(".agents") / "skills", Path(".claude") / "skills"]
EARLIER = "2.3.0"   # installs the global skills of the definite-clean and unverified cases
OWN_SKILLS = "1.14.3"  # sets up the project that keeps its own skills
SWITCH_PROJECT = "2.0.0"  # sets up a project with its own skills beside a machine-wide install
PLAN = ["update", "--dry-run", "--json"]


def global_hash(home: Path) -> str:
    h = hashlib.sha256()
    for d in GLOBAL_DIRS:
        root = home / d
        if not root.exists():
            continue
        for p in sorted(root.rglob("*")):
            if p.is_symlink():
                h.update(f"L {p.relative_to(home)} -> {os.readlink(p)}\n".encode())
            elif p.is_file():
                h.update(f"F {p.relative_to(home)}\n".encode())
                h.update(p.read_bytes())
    return h.hexdigest()


def edit(home):
    skill = home / EDITED
    if not skill.is_file():
        sys.exit(f"the machine-wide install left no {EDITED}")
    with skill.open("a") as f:
        f.write("\nA line the user added.\n")


def setups(cli):
    def machine(project, home):
        osc.run(cli + ["init", "--tools", "claude", "."], project, home)

    def earlier(project, home):
        osc.run(osc.cli(EARLIER) + ["init", "--tools", "claude", "."], project, home)

    def own_skills(project, home):
        osc.run(osc.cli(OWN_SKILLS) + ["init", "--tools", "claude", "."], project, home)

    def edited(project, home):
        machine(project, home)
        edit(home)

    def unverified(project, home):
        earlier(project, home)
        edit(home)

    def added_file(project, home):
        earlier(project, home)  # an older install, so the update replaces the folder the file sits in
        (home / EDITED).parent.joinpath("notes.md").write_text("Notes the user keeps beside the skill.\n")

    def switch_edited(project, home):
        other = project.parent / "machine-install"
        other.mkdir()
        osc.run(cli + ["init", "--tools", "claude", "."], other, home)
        edit(home)
        osc.run(osc.cli(SWITCH_PROJECT) + ["init", "--tools", "claude", "."], project, home)

    return {
        "definite-clean": (earlier, PLAN, ["update"]),
        "possible-clean": (own_skills, PLAN, ["update"]),
        "edited": (edited, PLAN, ["update"]),
        "unverified": (unverified, PLAN, ["update"]),
        "edited-force": (edited, ["update", "--dry-run", "--force", "--json"], ["update", "--force"]),
        "added-file": (added_file, PLAN, ["update"]),
        "switch-edited": (switch_edited, PLAN, ["update"]),
        "init-machine": (edited, PLAN, ["init", "--tools", "claude", "."]),
        "init-project": (edited, PLAN, ["init", "--tools", "claude", "--scope", "project", "."]),
    }


def capture(version):
    cli = osc.cli(version)
    out = REPO / "src/test/resources/fixtures/cli" / version / "update-guard"
    for name, (setup, plan_args, real_args) in setups(cli).items():
        scratch = Path(tempfile.mkdtemp(prefix="osp-guard-"))
        project, home = scratch / "demo-project", scratch / "home"
        project.mkdir()
        home.mkdir()
        try:
            setup(project, home)
            plan = osc.run(cli + plan_args, project, home, check=False)
            before = global_hash(home)
            result = osc.run(cli + real_args, project, home, check=False)
            changed = global_hash(home) != before
            osc.write_fixture(out / f"{name}.plan.json", osc.sanitize(plan.stdout, project, home))
            osc.write_fixture(out / f"{name}.stdout", osc.sanitize(result.stdout, project, home))
            stderr = osc.sanitize(result.stderr, project, home).strip()
            if stderr:
                osc.write_fixture(out / f"{name}.stderr", stderr + "\n")
            osc.write_fixture(out / f"{name}.exit", f"{result.returncode}\n")
            osc.write_fixture(out / f"{name}.global", ("changed" if changed else "unchanged") + "\n")
            print(f"{version} {name}: plan exit {plan.returncode}, run exit {result.returncode}, "
                  f"global {'changed' if changed else 'unchanged'}")
        finally:
            shutil.rmtree(scratch, ignore_errors=True)


def main():
    versions = sys.argv[1:]
    if not versions:
        sys.exit(__doc__)
    for v in versions:
        osc.require_runtime(v)
        capture(v)


if __name__ == "__main__":
    main()
