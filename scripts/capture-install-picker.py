#!/usr/bin/env python3
"""Capture what `openspec init`'s interactive tool picker pre-selects, and in what order it lists the tools.

The plugin's "Install into this project" opens a tool list in place of this picker and then runs
`init --tools <ids> --scope project`, so the list's ticks and order follow the picker's
(`dist/core/init.js` `getSelectedTools`; the picker is `dist/prompts/searchable-multi-select.js`).

Each case builds a project and an isolated HOME, then runs `openspec init --scope project` with no `--tools` in a
pseudo-terminal, without `CI` or `OPEN_SPEC_INTERACTIVE=0` (either one turns the picker off). It reads the picker's
first screen (after pressing Enter on the welcome screen), then cancels with Ctrl-C, so nothing is installed by the probed run. From the screen it records:

    src/test/resources/fixtures/cli/<version>/install-picker/<case>/layout.json   the project and HOME before the run
      ({"project": {path: content}, "home": {...}, "links"?}; the openspec/ tree is left out, see openspecDir)
    src/test/resources/fixtures/cli/<version>/install-picker/<case>/picker.json
      {"cliVersion", "openspecDir": whether openspec/ was a folder, "available": the header's tool count,
       "selected": [names on the picker's "Selected:" line, in its order],
       "rows": [{"name", "ticked", "label"} for the first page, in the picker's order],
       "configuredLine": the "OpenSpec configured: ..." line or null,
       "detectedLine": the "Detected tool directories: ..." line or null}

The cases are in CASES below. Every one also has a `.cursor` folder in the project and Codex installed on the machine.

Usage: scripts/capture-install-picker.py   (CAPTURE_VERSIONS=2.3.0 for one release; default 2.1.0, 2.1.1, 2.2.0, 2.3.0, 2.4.0, 2.4.1)
"""
import json
import os
import re
import select
import shutil
import signal
import subprocess
import sys
import tempfile
import time
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "scripts" / "lib"))
from openspec_capture import cli, isolated_env, leaks, sanitize, snapshot, write_fixture  # noqa: E402

FIXTURES = REPO / "src/test/resources/fixtures/cli"
RELEASES = ["2.1.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1"]
ANSI = re.compile(r"\x1b\[[0-9;?]*[ -/]*[@-~]|\x1b[()][A-Za-z0-9]|\x1b[=>]")
ROW = re.compile(r"^\s*[›\s]\s*\[(x| )\]\s+(.+?)(?:\s+\((selected|refresh|configured|detected)\))?\s*$")


def env(home):
    e = isolated_env(home)
    for k in ("CI", "OPEN_SPEC_INTERACTIVE"):
        e.pop(k, None)
    e.update(TERM="xterm-256color", COLUMNS="160", LINES="60")
    return e


def init(version, project, home, *args):
    subprocess.run(cli(version) + ["init", *args], cwd=project, env=isolated_env(home), check=True,
                   capture_output=True, text=True, stdin=subprocess.DEVNULL)


def picker_screen(version, project, home):
    """The text the picker shows first, read through a pseudo-terminal; the run is cancelled before it installs."""
    import pty
    pid, fd = pty.fork()
    if pid == 0:
        os.chdir(project)
        argv = cli(version) + ["init", "--scope", "project"]
        os.execvpe(argv[0], argv, env(home))
    out = b""
    deadline = time.time() + 60
    quiet_since = None
    entered = False
    try:
        while time.time() < deadline:
            # The welcome screen waits for Enter before the picker opens.
            if not entered and b"Press Enter to select tools" in out:
                os.write(fd, b"\r")
                entered = True
            r, _, _ = select.select([fd], [], [], 0.25)
            if r:
                try:
                    chunk = os.read(fd, 65536)
                except OSError:
                    break
                if not chunk:
                    break
                out += chunk
                quiet_since = None
            elif b"Select tools" in out:
                quiet_since = quiet_since or time.time()
                if time.time() - quiet_since > 1.5:
                    break
        if b"Select tools" not in out:
            sys.exit(f"{version}: the picker never showed:\n{ANSI.sub('', out.decode(errors='replace'))}")
        os.write(fd, b"\x03")
        time.sleep(0.5)
    finally:
        try:
            os.kill(pid, signal.SIGKILL)
        except ProcessLookupError:
            pass
        os.waitpid(pid, 0)
        os.close(fd)
    text = ANSI.sub("", out.decode(errors="replace")).replace("\r", "")
    # The prompt redraws; the first full frame is from the last "Select tools" header that precedes the rows.
    return text


def parse(text):
    lines = text.split("\n")
    start = max(i for i, l in enumerate(lines) if "Select tools" in l)
    first = [i for i, l in enumerate(lines) if "Select tools" in l][0]
    frame = lines[first:]
    selected_line = next(l for l in frame if l.strip().startswith("Selected:"))
    chips = selected_line.split("Selected:", 1)[1].strip()
    rows = []
    for l in frame[1:]:
        if "Select tools" in l:
            break
        m = ROW.match(l)
        if m:
            rows.append({"name": m.group(2).strip(), "ticked": m.group(1) == "x", "label": m.group(3)})
    names = [r["name"] for r in rows]
    selected = [] if chips == "(none selected)" else [n for n in sorted(names, key=len, reverse=True)]
    # Chips are " Name " runs; resolve them against the row names, longest first, in the order they appear.
    found = []
    rest = chips
    while rest.strip() and chips != "(none selected)":
        rest = rest.lstrip()
        match = next((n for n in sorted(names, key=len, reverse=True) if rest.startswith(n)), None)
        if match is None:
            sys.exit(f"a selected chip isn't on the first page: {rest!r}")
        found.append(match)
        rest = rest[len(match):]
    del start, selected
    pick = lambda prefix: next((l.strip() for l in lines[:first] if l.strip().startswith(prefix)), None)
    available = re.search(r"Select tools to set up \((\d+) available\)", lines[first])
    return {"available": int(available.group(1)) if available else None, "selected": found, "rows": rows,
            "configuredLine": pick("OpenSpec configured:"), "detectedLine": pick("Detected tool directories:")}


def keep(folder):
    """A folder with a file in it: layouts record files, and the CLI only checks the folder exists."""
    folder.mkdir(parents=True, exist_ok=True)
    (folder / ".keep").write_text("")


def write(path, text):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text)


# name -> builder(version, project, home). Every case also has a `.cursor` folder in the project and Codex installed on
# the machine (`~/.codex`), so it shows the picker's detected tools.
CASES = {
    # openspec/ exists and the skills are installed for the machine: a plain 2.1+ init.
    "extend-machine-wide": lambda v, p, h: init(v, p, h, "--tools", "claude"),
    # The same, with Claude set up in the project.
    "extend-configured": lambda v, p, h: init(v, p, h, "--tools", "claude", "--scope", "project"),
    # No openspec/ and nothing set up: the only case where detected tools are ticked.
    "first-time": lambda v, p, h: None,
    # No openspec/ and nothing set up, with the installer's project checks: they are ticked like the others.
    "first-time-project-markers": lambda v, p, h: (
        keep(p / ".jazz"), keep(p / "agent"), write(p / "package.json", '{"devDependencies": {"eve": "1.0.0"}}\n')),
    # No openspec/, but Claude has a skill of its own: set up, so detected tools stay unticked.
    "first-time-configured": lambda v, p, h: write(p / ".claude/skills/openspec-explore/SKILL.md",
                                                   "Run /openspec-explore.\n"),
    # The router alone in .agents/skills with a skills-lock.json naming only it: `agents` is detected from 2.2.0.
    "extend-router-lock": lambda v, p, h: (
        init(v, p, h, "--tools", "claude"),
        write(p / "skills-lock.json", '{"version": 1, "skills": {"openspec": {"source": "Fission-AI/OpenSpec"}}}\n'),
        write(p / ".agents/skills/openspec/SKILL.md", "---\nname: openspec\n---\nRun /openspec.\n")),
    # The installer's project-folder checks: .jazz, .replit, and agent/ with an eve dependency.
    "extend-project-markers": lambda v, p, h: (
        init(v, p, h, "--tools", "claude"), keep(p / ".jazz"), keep(p / ".replit"), keep(p / "agent"),
        write(p / "package.json", '{"dependencies": {"eve": "^1.0.0"}}\n')),
    # Two tools sharing one project folder, both set up.
    "extend-alias-pair": lambda v, p, h: init(v, p, h, "--tools", "qoder,qoder-cn", "--scope", "project"),
    # A tool the list names, with no skill anywhere: listed and present, so set up for the picker.
    "extend-listed-only": lambda v, p, h: (
        init(v, p, h, "--tools", "claude"), write(p / ".agents/skills/.openspec-target", "cursor\n")),
    # A tool with a command file and no skill: set up for Manage AI Tools, not for the picker.
    "extend-commands-only": lambda v, p, h: (
        init(v, p, h, "--tools", "claude"), write(p / ".claude/commands/opsx/propose.md", "Propose.\n")),
}


def case(version, name, scratch):
    project, home = scratch / name / "project", scratch / name / "home"
    project.mkdir(parents=True)
    home.mkdir(parents=True)
    CASES[name](version, project, home)
    keep(project / ".cursor")
    keep(home / ".codex")
    # The layout the picker ran on, before it runs: the openspec/ tree is only recorded as present or not.
    content = lambda f: f.read_text() if f.name in (".openspec-target", "skills-lock.json", "package.json") else ""
    project_files, project_links = snapshot(project, skip=("openspec",), content=content)
    home_files, home_links = snapshot(home, skip=(".config", ".local", ".cache", ".npm"), content=content)
    layout = {"project": project_files, "home": home_files}
    links = {side: l for side, l in (("project", project_links), ("home", home_links)) if l}
    if links:
        layout["links"] = links
    openspec_dir = (project / "openspec").is_dir()
    screen = picker_screen(version, project, home)
    result = {"cliVersion": version, "openspecDir": openspec_dir, **parse(screen)}
    out = FIXTURES / version / "install-picker" / name
    for file, text in (("layout.json", sanitize(json.dumps(layout, indent=2) + "\n", project, home)),
                       ("picker.json", json.dumps(result, indent=2) + "\n")):
        if leaks(text):
            sys.exit(f"{version} {name}: machine paths left in {file}: {leaks(text)}")
        write_fixture(out / file, text)
    print(f"  {version} {name}: selected {result['selected']}; first rows "
          f"{[(r['name'], r['ticked'], r['label']) for r in result['rows'][:5]]}")


ABSOLUTE_MARKERS = ["/etc/codex", "/Applications/ZCode.app", "/Applications/MiniMax Code.app"]


def main():
    # The installer also checks absolute paths, which no isolated HOME hides: one here would show in every case.
    here = [m for m in ABSOLUTE_MARKERS if os.path.exists(m)]
    if here:
        sys.exit(f"capture on a machine without {here}: the picker would detect them in every case")
    wanted = os.environ.get("CAPTURE_VERSIONS")
    versions = [v for v in RELEASES if not wanted or v in wanted.split(",")]
    scratch = Path(tempfile.mkdtemp(prefix="osp-picker-")).resolve()
    try:
        for v in versions:
            for name in CASES:
                case(v, name, scratch / v)
    finally:
        shutil.rmtree(scratch, ignore_errors=True)


if __name__ == "__main__":
    main()
