#!/usr/bin/env python3
"""Capture what the real runs do to the machine's skills, each beside the plan its dry run gave (the global-skill guard).

`update --dry-run --json` (2.4.1) plans the machine-wide skills under `globalSkills`: `write: definite` (the update
writes them), `possible` (only a terminal user's approval would), and an `edit` state per file. This script records, for
each case, that plan and then what the real command, run non-interactively in the same project and HOME, did:

    <case>.plan.json    the dry run's stdout (`update --dry-run [--force] --json`)
    <case>.stdout       the real run's stdout, and <case>.stderr when non-empty
    <case>.exit         its exit code
    <case>.global       `changed` or `unchanged`: whether the machine's skill folders differ after the real run
    <case>.args         the real run's arguments, one per line
    <case>.tty          for the init-terminal-* cases: the same command again in a fresh setup, under a pseudo-terminal
                        as a user's terminal runs it, up to its first question (ANSI codes stripped); nothing is answered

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
    init-machine-eve  the edited skill and a detected tool with no machine-wide skills (Eve, `agent/skills/`), then the
                      plugin's machine-scope `init --tools claude`
    init-terminal-eve         the same, then a bare `init`: the terminal's run, with no tools named, so the detected
                              tools choose the scope
    init-terminal-global      the edited skill, then `init --scope global` (the plugin's terminal hand-off)
    init-terminal-global-eve  the same with Eve detected

Output goes to src/test/resources/fixtures/cli/<version>/update-guard/. Machine paths become /fixture/demo-project and
/fixture/home.

Usage: scripts/capture-update-guard.py 2.4.0 2.4.1    (each release's cached package: no npx, no global CLI)
       scripts/capture-update-guard.py --only init-terminal-eve,init-terminal-global 2.4.1    (only those cases)
"""
import hashlib
import os
import re
import select
import time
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

    def edited_eve(project, home):
        edited(project, home)
        (project / "agent" / "skills").mkdir(parents=True)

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
        "init-machine-eve": (edited_eve, PLAN, ["init", "--tools", "claude", "."]),
        "init-terminal-eve": (edited_eve, PLAN, ["init", "."]),
        "init-terminal-global": (edited, PLAN, ["init", "--scope", "global", "."]),
        "init-terminal-global-eve": (edited_eve, PLAN, ["init", "--scope", "global", "."]),
    }


def first_question(argv, project, home, limit=40):
    """The command's output under a pseudo-terminal, up to its first `?` question line; the process is then killed."""
    import pty
    env = osc.isolated_env(home)
    for var in ("CI", "OPEN_SPEC_INTERACTIVE", "NO_COLOR", "FORCE_COLOR"):
        env.pop(var, None)
    pid, fd = pty.fork()
    if pid == 0:
        os.chdir(project)
        os.execvpe(argv[0], argv, env)
    out, end = b"", time.time() + limit
    try:
        while time.time() < end:
            ready, _, _ = select.select([fd], [], [], 1)
            if not ready:
                continue
            try:
                chunk = os.read(fd, 4096)
            except OSError:
                break
            if not chunk:
                break
            out += chunk
            if re.search(rb"\n\?[^\n]*\S", out.replace(b"\x1b", b"")) or b"? " in out:
                time.sleep(1.5)  # let the question's screen finish drawing
                ready, _, _ = select.select([fd], [], [], 0.5)
                if ready:
                    try:
                        out += os.read(fd, 65536)
                    except OSError:
                        pass
                break
    finally:
        try:
            os.kill(pid, 9)
            os.waitpid(pid, 0)
        except OSError:
            pass
    text = re.sub(r"\x1b\[[0-9;?]*[A-Za-z]|\x1b[78]|\r", "", out.decode("utf-8", "replace"))
    lines = [ln.rstrip() for ln in text.split("\n")]
    first = next((i for i, ln in enumerate(lines) if ln.startswith("? ")), len(lines) - 1)
    return "\n".join(ln for ln in lines[:first + 1] if ln.strip()) + "\n"


def capture(version, only=None):
    cli = osc.cli(version)
    out = REPO / "src/test/resources/fixtures/cli" / version / "update-guard"
    for name, (setup, plan_args, real_args) in setups(cli).items():
        if only and name not in only:
            continue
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
            osc.write_fixture(out / f"{name}.args", "".join(a + "\n" for a in real_args))
            print(f"{version} {name}: plan exit {plan.returncode}, run exit {result.returncode}, "
                  f"global {'changed' if changed else 'unchanged'}")
        finally:
            shutil.rmtree(scratch, ignore_errors=True)
        if name.startswith("init-terminal-"):
            scratch = Path(tempfile.mkdtemp(prefix="osp-guard-tty-"))
            project, home = scratch / "demo-project", scratch / "home"
            project.mkdir()
            home.mkdir()
            try:
                setup(project, home)
                screen = first_question(cli + real_args, project, home)
                osc.write_fixture(out / f"{name}.tty", osc.sanitize(screen, project, home))
            finally:
                shutil.rmtree(scratch, ignore_errors=True)


def main():
    args = sys.argv[1:]
    only = None
    if args[:1] == ["--only"] and len(args) > 1:
        only, args = set(args[1].split(",")), args[2:]
    if not args:
        sys.exit(__doc__)
    for v in args:
        osc.require_runtime(v)
        capture(v, only)


if __name__ == "__main__":
    main()
