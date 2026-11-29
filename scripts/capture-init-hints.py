#!/usr/bin/env python3
"""Capture what a real `openspec init` tells the user to type, and what a 2.x CLI does with leftover 1.x commands.

Two kinds of case, each a real CLI run in a fresh isolated HOME and XDG directories (CI=1, stdin closed, telemetry off),
into an empty project folder, through scripts/lib/openspec_capture.py (CAPTURE_VERSION), never npx:

  hints     `init --tools <tool> .` under each delivery (both, skills, commands; one run on 2.x, which installs skills
            only), recording to src/test/resources/fixtures/cli/<version>/init-hints/<tool>-<delivery>.txt:
                hint: <every "Start your first change" line init printed>
                files: <the files init wrote under the tool's folders, sorted>
            1.3-1.6 print one fixed line for every tool; from 1.7 the line is the tool's own invocation.

  leftover  a project set up by 1.17.0 (`init --tools claude,cursor,amazon-q .`, delivery both), with one generated
            command edited, then the 2.x release's `init --tools claude,cursor .` and `update`. Recorded to
            <version>/leftover-commands/: init.txt and update.txt (stdout), files.txt (every file after each step),
            references.txt (each regenerated SKILL.md's /opsx and /openspec- references), and openspec-target.txt (the shared
            folder's tool list after the update).

Usage: scripts/capture-init-hints.py hints VERSION TOOL[,TOOL...]
       scripts/capture-init-hints.py leftover VERSION        (VERSION 2.x; the setup always uses 1.17.0)
"""
import json
import re
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent / "lib"))
from openspec_capture import cli, key, leaks, run, sanitize  # noqa: E402

REPO = Path(__file__).resolve().parent.parent
FIX = REPO / "src/test/resources/fixtures/cli"
HINT = re.compile(r"^.*Start your first change.*$", re.M)
TOOL_DIRS = (".claude", ".cursor", ".opencode", ".amazonq", ".windsurf", ".devin", ".codex", ".kimi", ".rovodev",
             ".codeassistant", ".gsd", ".agents")


def two_x(version):
    return int(version.split(".")[0]) >= 2


def listing(project):
    files = []
    for d in TOOL_DIRS:
        root = project / d
        if root.exists():
            files += [str(p.relative_to(project)) for p in root.rglob("*") if p.is_file() or p.is_symlink()]
    return sorted(files)


def with_config(home, config):
    cfg = home / ".config" / "openspec"
    cfg.mkdir(parents=True, exist_ok=True)
    (cfg / "config.json").write_text(json.dumps(config) + "\n")


def init(version, project, home, tools):
    argv = [*cli(version), "init", "--tools", tools, "."]
    if key(version) >= key("2.1.0"):
        argv.insert(-1, "--scope")
        argv.insert(-1, "project")
    return run(argv, project, home)


def hints(version, tools):
    out = FIX / version / "init-hints"
    out.mkdir(parents=True, exist_ok=True)
    deliveries = ["skills"] if two_x(version) else ["both", "skills", "commands"]
    for tool in tools:
        for delivery in deliveries:
            with tempfile.TemporaryDirectory() as tmp:
                home, project = Path(tmp) / "home", Path(tmp) / "project"
                home.mkdir()
                project.mkdir()
                with_config(home, {"delivery": delivery})
                result = init(version, project, home, tool)
                lines = HINT.findall(result.stdout)
                if not lines:
                    # Nothing installed (a skills-only tool under delivery commands): upstream says why, no hint.
                    reason = re.search(r"^No skills or commands were generated.*$", result.stdout, re.M)
                    if not reason:
                        sys.exit(f"{version} {tool}/{delivery}: no start hint and no reason:\n{result.stdout}")
                    lines = ["(none) " + reason.group(0)]
                files = listing(project)
                text = "hint: " + "\n      ".join(l.strip() for l in lines) + "\nfiles:\n" + "".join(f"  {f}\n" for f in files)
                (out / f"{tool}-{delivery}.txt").write_text(sanitize(text, project, home))
                print(f"{version} {tool}/{delivery}: {lines[0].strip()}")


def references(project):
    refs = []
    for skill in sorted(project.rglob("SKILL.md")):
        found = sorted(set(re.findall(r"(?:/opsx[:-][a-z-]+|/openspec-[a-z-]+|\$openspec-[a-z-]+)", skill.read_text())))
        refs.append(f"{skill.relative_to(project)}: {', '.join(found) if found else '(none)'}")
    return "\n".join(refs) + "\n"


def leftover(version):
    if not two_x(version):
        sys.exit("the leftover case runs a 2.x release over a 1.17.0 project")
    out = FIX / version / "leftover-commands"
    out.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        home, project = Path(tmp) / "home", Path(tmp) / "project"
        home.mkdir()
        project.mkdir()
        with_config(home, {"delivery": "both"})
        init("1.17.0", project, home, "claude,cursor,amazon-q")
        edited = project / ".claude" / "commands" / "opsx" / "explore.md"
        if not edited.is_file():
            sys.exit("1.17.0 wrote no .claude/commands/opsx/explore.md")
        edited.write_text(edited.read_text() + "\nA line the user added.\n")
        before = listing(project)
        step_init = init(version, project, home, "claude,cursor")
        after_init = listing(project)
        step_update = run([*cli(version), "update"], project, home)
        after_update = listing(project)
        (out / "init.txt").write_text(sanitize(step_init.stdout + step_init.stderr, project, home))
        (out / "update.txt").write_text(sanitize(step_update.stdout + step_update.stderr, project, home))
        (out / "files.txt").write_text(
            "after the 1.17.0 setup:\n" + "".join(f"  {f}\n" for f in before)
            + f"after {version} init:\n" + "".join(f"  {f}\n" for f in after_init)
            + f"after {version} update:\n" + "".join(f"  {f}\n" for f in after_update))
        (out / "references.txt").write_text(references(project))
        target = project / ".agents" / "skills" / ".openspec-target"
        (out / "openspec-target.txt").write_text(target.read_text() if target.is_file() else "(absent)\n")
        (out / "version.txt").write_text(version + "\n")
        print(f"{version} leftover: kept {[f for f in after_update if '/commands/' in f or '/prompts/' in f]}")


def main():
    if len(sys.argv) < 3:
        sys.exit(__doc__)
    kind, version = sys.argv[1], sys.argv[2]
    if kind == "hints" and len(sys.argv) == 4:
        hints(version, sys.argv[3].split(","))
    elif kind == "leftover":
        leftover(version)
    else:
        sys.exit(__doc__)
    leaked = [p for d in ("init-hints", "leftover-commands") for p in (FIX / version / d).rglob("*.txt")
              if leaks(p.read_text())]
    if leaked:
        sys.exit(f"machine paths left in {leaked}")


if __name__ == "__main__":
    main()
