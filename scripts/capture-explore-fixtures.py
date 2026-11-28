#!/usr/bin/env python3
"""Capture what `openspec init --tools <id>` writes for the explore workflow, as contract fixtures for Explore.

For every tool in fixtures/cli/<version>/ai-tools.json and each delivery mode (both, skills, commands), this runs
`openspec init --tools <id>` in a fresh project with a fresh isolated HOME and XDG_* dirs (telemetry off, CI=1), and
records every file whose path mentions "explore", under src/test/resources/fixtures/cli/<version>/explore/:

    listing-<delivery>.txt   one line per file: "<tool id> P <path>" in the project, "<tool id> H <path>" in HOME

It also keeps a few real generated files, with machine paths replaced by /fixture/home:

    claude-skill-both.md, claude-skill-skills.md   .claude/skills/openspec-explore/SKILL.md under each delivery
    claude-skill-explore-only.md                   the same skill for a custom profile with only the explore workflow
    claude-command.md                              .claude/commands/opsx/explore.md
    cursor-command.md                              .cursor/commands/opsx-explore.md
    gemini-command.toml                            .gemini/commands/opsx/explore.toml
    agents-skill.md, agents-openspec-target.txt    the shared .agents skill (codex) and its owner marker

From CLI 2.0 `delivery` no longer changes anything (2.0 installs skills only), so only `listing-skills.txt` is
written, and on 2.1+ init runs with `--scope project` (a plain `init --tools` installs machine-wide). A path reached
through a link is listed where the link sits, followed by ` -> <target>`, and the walk never descends into it, so a
2.x tool folder that links into `.agents/skills/` shows as a link rather than as a copy of the shared files.

The real global OpenSpec state is never touched.

Usage: scripts/capture-explore-fixtures.py        (uses the `openspec` on PATH, or $OPENSPEC_BIN)
       OPENSPEC_BIN="node <package>/bin/openspec.js" scripts/capture-explore-fixtures.py   (an older release, from the
       scripts/lib package cache; never a pinned npx)
"""
import json
import re
import os
import shlex
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
DELIVERIES = ("both", "skills", "commands")
VERSION = None  # set in main(): the CLI under test
INIT_FLAGS = []  # set in main(): the quiet-init flags this release's `init --help` lists


def at_least(version: str) -> bool:
    return tuple(map(int, VERSION.split("."))) >= tuple(map(int, version.split(".")))


def cli() -> list:
    return shlex.split(os.environ.get("OPENSPEC_BIN", "openspec"))


def run(args, cwd, env):
    return subprocess.run(cli() + args, cwd=cwd, env=env, capture_output=True, text=True)


def isolated_env(home: Path) -> dict:
    env = {k: v for k, v in os.environ.items() if not k.startswith("XDG_")}
    env.update(HOME=str(home), XDG_CONFIG_HOME=str(home / ".config"), XDG_DATA_HOME=str(home / ".local/share"),
               XDG_STATE_HOME=str(home / ".local/state"), XDG_CACHE_HOME=str(home / ".cache"),
               OPENSPEC_TELEMETRY="0", DO_NOT_TRACK="1", CI="1", OPEN_SPEC_INTERACTIVE="0")
    home.mkdir(parents=True, exist_ok=True)
    return env


def init_project(tmp: Path, tool: str, delivery: str, workflows=None) -> tuple:
    project, home = tmp / f"{delivery}-{tool}" / "project", tmp / f"{delivery}-{tool}" / "home"
    project.mkdir(parents=True)
    env = isolated_env(home)
    if not at_least("2.0.0"):
        run(["config", "set", "delivery", delivery], project, env)
    if workflows is not None:
        run(["config", "set", "profile", "custom"], project, env)
        run(["config", "set", "workflows", json.dumps(workflows)], project, env)
    scope = ["--scope", "project"] if at_least("2.1.0") else []
    result = run(["init", "--tools", tool, *INIT_FLAGS, *scope, "."], project, env)
    if result.returncode != 0:
        sys.exit(f"init --tools {tool} ({delivery}) failed:\n{result.stdout}\n{result.stderr}")
    return project, home


def workflow_files(root: Path, skip_openspec: bool, marker: str) -> list:
    found = []
    for dirpath, dirnames, filenames in os.walk(root, followlinks=False):
        here = Path(dirpath)
        for name in dirnames + filenames:
            path = here / name
            rel = path.relative_to(root)
            if skip_openspec and rel.parts and rel.parts[0] == "openspec":
                continue
            if marker not in str(rel).lower():
                continue
            if os.path.islink(path):
                found.append(f"{rel.as_posix()} -> {os.readlink(path)}")
            elif path.is_file():
                found.append(rel.as_posix())
    return sorted(found)


def explore_files(root: Path, skip_openspec: bool) -> list:
    return workflow_files(root, skip_openspec, "explore")


# The update workflow's files: its command (opsx/update.*, opsx-update.*) and its skill (openspec-update-change).
def update_files(root: Path, skip_openspec: bool) -> list:
    return [p for p in workflow_files(root, skip_openspec, "update")
            if "openspec-update-change" in p or re.search(r"opsx[/-]update\.", p)]


def sanitize(text: str, home: Path) -> str:
    return text.replace(str(home), "/fixture/home")


def main() -> None:
    global VERSION
    version = VERSION = run(["--version"], REPO, os.environ.copy()).stdout.strip()
    # Older releases lack some quiet flags (1.7.0 has no --no-copilot-cloud): pass only the ones init lists.
    init_help = run(["init", "--help"], REPO, os.environ.copy()).stdout
    INIT_FLAGS[:] = [f for f in ("--no-copilot-cloud", "--no-animation") if f in init_help]
    dump = REPO / f"src/test/resources/fixtures/cli/{version}/ai-tools.json"
    tools = [t["value"] for t in json.loads(dump.read_text())["tools"]] if dump.is_file() else None
    # Before 2.1 init takes only its own tool list, which it prints when refusing an unknown one ("Available values:
    # ..."). The registry dump can hold a tool that release's init doesn't take yet (1.6/1.7 list `agents`, added to
    # init in 1.8), and a release with no dump (1.13.2) takes its whole list from there. From 2.1 the dump is used as is.
    if not at_least("2.1.0"):
        with tempfile.TemporaryDirectory() as probe:
            refused = run(["init", "--tools", "no-such-tool", *INIT_FLAGS, "."], Path(probe), isolated_env(Path(probe) / "home"))
        listed = re.search(r"Available values:\s*([^\n]*)", refused.stdout + refused.stderr)
        offered = [x.strip() for x in listed.group(1).split(",") if x.strip() not in ("all", "none")] if listed else []
        tools = [x for x in (tools if tools is not None else offered) if x in offered]
    if not tools:
        sys.exit(f"no tools to capture for {version}: no ai-tools.json, and init's refusal lists none")
    out = REPO / f"src/test/resources/fixtures/cli/{version}/explore"
    out.mkdir(parents=True, exist_ok=True)
    update_out = REPO / f"src/test/resources/fixtures/cli/{version}/update"
    update_out.mkdir(parents=True, exist_ok=True)

    with tempfile.TemporaryDirectory(prefix="openspec-explore-") as tmp_name:
        tmp = Path(tmp_name)
        for delivery in (("skills",) if at_least("2.0.0") else DELIVERIES):
            lines, update_lines = [], []
            for tool in tools:
                project, home = init_project(tmp, tool, delivery)
                lines += [f"{tool} P {p}" for p in explore_files(project, skip_openspec=True)]
                lines += [f"{tool} H {p}" for p in explore_files(home, skip_openspec=False)
                          if not p.startswith((".config/", ".local/", ".cache/"))]
                update_lines += [f"{tool} P {p}" for p in update_files(project, skip_openspec=True)]
            (out / f"listing-{delivery}.txt").write_text("\n".join(lines) + "\n")
            (update_out / f"listing-{delivery}.txt").write_text("\n".join(update_lines) + "\n")

        def keep(delivery, tool, rel, name, home_based=False):
            project, home = tmp / f"{delivery}-{tool}" / "project", tmp / f"{delivery}-{tool}" / "home"
            source = (home if home_based else project) / rel
            if not source.exists() and not at_least("1.8.0") and rel.startswith(".agents/"):
                return  # before 1.8 there is no shared .agents folder: nothing to keep
            (out / name).write_text(sanitize(source.read_text(), home))

        if at_least("2.0.0"):
            # 2.x: one shared skill, reached from .claude through a link; no command files exist.
            keep("skills", "codex", ".agents/skills/openspec-explore/SKILL.md", "agents-skill.md")
            keep("skills", "claude", ".agents/skills/.openspec-target", "agents-openspec-target-claude.txt")
            keep("skills", "codex", ".agents/skills/.openspec-target", "agents-openspec-target.txt")
        else:
            keep("both", "claude", ".claude/skills/openspec-explore/SKILL.md", "claude-skill-both.md")
            keep("skills", "claude", ".claude/skills/openspec-explore/SKILL.md", "claude-skill-skills.md")
            keep("both", "claude", ".claude/commands/opsx/explore.md", "claude-command.md")
            keep("both", "cursor", ".cursor/commands/opsx-explore.md", "cursor-command.md")
            keep("both", "gemini", ".gemini/commands/opsx/explore.toml", "gemini-command.toml")
            keep("both", "codex", ".agents/skills/openspec-explore/SKILL.md", "agents-skill.md")
            keep("both", "codex", ".agents/skills/.openspec-target", "agents-openspec-target.txt")

        delivery = "skills" if at_least("2.0.0") else "both"
        project, home = init_project(tmp / "explore-only", "claude", delivery, workflows=["explore"])
        explore_only = project / ".claude/skills/openspec-explore/SKILL.md"  # via the link on 2.x
        if explore_only.exists():  # releases before custom profiles (1.3, 1.4) install their full set instead
            (out / "claude-skill-explore-only.md").write_text(sanitize(explore_only.read_text(), home))

    print(f"Wrote explore fixtures for {len(tools)} tools to {out.relative_to(REPO)}")


if __name__ == "__main__":
    main()
