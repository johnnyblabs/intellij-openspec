#!/usr/bin/env python3
"""Record upstream's own skills-scope verdicts for each captured layout, as the oracle for the plugin's scope line.

From 2.1.0 OpenSpec decides where a project's skills are with two functions of `dist/core/global-skills.js`:
`projectHasOwnSkills(project)` (never the home folder; otherwise any tool `getConfiguredTools` counts) and
`readGlobalSkills()` (OpenSpec skills in the shared `~/.agents/skills` or any agent's own machine folder). For each
captured layout (`layout.json` of the skills-scope, detect and machine-wide cases), this recreates the project and its
home folder on disk, calls those functions from the same release's package, and writes next to the layout

    scope-verdict.json   {"own": bool, "globalSkills": [...], "configured": [...]}

2.0.0 has no global-skills module and no machine scope, so it has no such verdict: the script records
`getConfiguredTools` alone (`own` = any tool, `globalSkills` = []), an assumption of this script, not upstream output. Once per release it also writes `machine-wide/global-directories.json`: upstream's
`globalDirectories()`, each folder as `<base>\\t<path>`, base `home` or `configHome` ($XDG_CONFIG_HOME, else
~/.config). Tool variables that move a folder (CLAUDE_CONFIG_DIR, CODEX_HOME, ...) are unset: the defaults are recorded.

The package comes from the shared scratch cache (scripts/lib), never `npx`; HOME and XDG are isolated per case.

Usage: scripts/capture-scope-verdicts.py            (every release that has the layouts)
"""
import json
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "scripts" / "lib"))
from openspec_capture import isolated_env, package, write_fixture  # noqa: E402

FIXTURES = REPO / "src/test/resources/fixtures/cli"
RELEASES = ["2.0.0", "2.1.0", "2.1.1", "2.2.0"]
# The layout's project is the home folder itself.
RESOURCE = REPO / "src/main/resources/openspec/machine-skills-folders.txt"
AT_HOME = {"skills-scope/home-project", "machine-wide/project-is-home", "machine-wide/project-is-home-scoped"}

PROBE = """
const [t, g] = [await import(process.argv[1]), process.argv[2] ? await import(process.argv[2]) : null];
const project = process.argv[3];
const configured = t.getConfiguredTools(project).map(x => typeof x === 'string' ? x : x.value).sort();
const out = g ? {own: g.projectHasOwnSkills(project), globalSkills: (await g.readGlobalSkills()).skills.sort(), configured}
              : {own: configured.length > 0, globalSkills: [], configured};
process.stdout.write(JSON.stringify(out));
"""
DIRECTORIES = """
import os from 'node:os';
import path from 'node:path';
import { getSupportedAgents } from 'skills';
// Upstream's globalDirectories() (not exported): the shared folder, then each agent that reads its own at global scope.
const dirs = [path.join(os.homedir(), '.agents', 'skills')];
for (const a of getSupportedAgents()) {
  if ((!a.universal || a.id === 'antigravity' || a.id === 'antigravity-cli') && a.globalSkillsDir) dirs.push(a.globalSkillsDir);
}
// The config home is moved out of HOME for this run, so a folder under it is told apart from one under HOME.
const cfg = process.env.XDG_CONFIG_HOME;
const where = d => d.startsWith(cfg + path.sep) ? 'configHome\t' + path.relative(cfg, d).split(path.sep).join('/')
                                                : 'home\t' + path.relative(os.homedir(), d).split(path.sep).join('/');
process.stdout.write(JSON.stringify([...new Set(dirs.map(where))].sort()));
"""


# Variables that move an agent's machine folder (the `skills` package's agent list): unset, so the defaults are read.
TOOL_HOMES = ("CODEX_HOME", "CLAUDE_CONFIG_DIR", "VIBE_HOME", "HERMES_HOME", "AUTOHAND_HOME", "GROK_HOME", "SARVAM_HOME",
              "REASONIX_HOME", "FLATPAK_XDG_CONFIG_HOME")


def env_for(home, **extra):
    env = isolated_env(home, **extra)
    for var in TOOL_HOMES:
        env.pop(var, None)
    return env


def layouts(version):
    root = FIXTURES / version
    for group in ("skills-scope", "detect", "machine-wide"):
        for case in sorted((root / group).glob("*/layout.json")) if (root / group).is_dir() else []:
            if group == "detect" and not case.parent.name.startswith("scope-"):
                continue
            yield case.parent


def materialize(layout, project, home):
    for side, root in (("project", project), ("home", home)):
        for rel, text in layout.get(side, {}).items():
            f = root / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(text)
    for side, links in layout.get("links", {}).items():
        root = project if side == "project" else home
        for rel, target in links.items():
            f = root / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            os.symlink(target, f)


def capture(version):
    pkg = package(version)
    core = pkg / "dist/core"
    global_skills = core / "global-skills.js"
    if global_skills.is_file():
        scratch = Path(tempfile.mkdtemp(prefix="osp-dirs-home-"))
        dirs = subprocess.run(["node", "--input-type=module", "-e", DIRECTORIES], cwd=pkg,
                              env=env_for(scratch / "home", XDG_CONFIG_HOME=str(scratch / "xdg-config")),
                              check=True, capture_output=True, text=True).stdout
        shutil.rmtree(scratch, ignore_errors=True)
        write_fixture(FIXTURES / version / "machine-wide/global-directories.json",
                      json.dumps({"version": version, "folders": json.loads(dirs)}, indent=2) + "\n")
        if version == RELEASES[-1]:
            write_fixture(RESOURCE, "# The folders the OpenSpec CLI reads machine-wide OpenSpec skills from (2.1+ global-skills.js "
                          "globalDirectories()).\n# Written by scripts/capture-scope-verdicts.py from CLI " + version
                          + "; do not edit.\n# base<TAB>path. base is home, or configHome ($XDG_CONFIG_HOME, else ~/.config).\n"
                          + "\n".join(json.loads(dirs)) + "\n")
    for case in layouts(version):
        rel = case.relative_to(FIXTURES / version).as_posix()
        scratch = Path(tempfile.mkdtemp(prefix="osp-scope-"))
        try:
            home = scratch / "home"
            project = home if rel in AT_HOME else scratch / "project"
            home.mkdir(parents=True)
            project.mkdir(parents=True, exist_ok=True)
            materialize(json.loads((case / "layout.json").read_text()), project, home)
            out = subprocess.run(["node", "--input-type=module", "-e", PROBE, "--", (core / "shared/tool-detection.js").as_uri(),
                                  global_skills.as_uri() if global_skills.is_file() else "", str(project)],
                                 env=env_for(home), check=True, capture_output=True, text=True).stdout
            verdict = json.loads(out)
            write_fixture(case / "scope-verdict.json", json.dumps(verdict, indent=2) + "\n")
            print(f"  {version} {rel}: own={verdict['own']} global={len(verdict['globalSkills'])}")
        finally:
            shutil.rmtree(scratch, ignore_errors=True)


def main():
    wanted = os.environ.get("CAPTURE_VERSIONS")
    for v in [r for r in RELEASES if not wanted or r in wanted.split(",")]:
        print(v)
        capture(v)


if __name__ == "__main__":
    main()
