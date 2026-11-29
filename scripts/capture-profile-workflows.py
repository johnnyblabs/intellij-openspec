#!/usr/bin/env python3
"""Capture how OpenSpec 1.x resolves a workflow profile, as contract fixtures for WorkflowProfileService.

Each case is a global config, hand-placed at $XDG_CONFIG_HOME/openspec/config.json (`config profile` is interactive),
then a real `openspec init --tools claude .` in an empty project folder. For every case this writes, under
src/test/resources/fixtures/cli/<version>/config-list/:

    <case>.json            `openspec config list --json`: the STORED profile and workflows (not the effective ones)
    <case>.txt             `openspec config list`; for a core profile its "workflows:" line prints CORE_WORKFLOWS in order
    <case>.version         `openspec --version`
    <case>.installed.txt   the workflow ids init installed, one per line, sorted: the file names under
                           .claude/commands/opsx/. This is the oracle for the plugin's workflow resolution.

Every run uses a fresh isolated HOME and XDG directories, CI=1 and stdin closed, so the real global config is untouched.
The project folder starts empty: one with openspec/ in it makes init migrate the global config. The script fails rather
than writing a fixture when init fails, the commands folder is missing or holds anything else, the skills count differs
from the commands count, or `config list --json` doesn't report the profile and list the case set up.

Only 1.x: from 2.0 the CLI installs skills only, in another layout.

Usage: scripts/capture-profile-workflows.py VERSION CASE [CASE...]   (the release comes from the shared scratch cache,
       scripts/lib, never npx)
"""
import json
import re
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent / "lib"))
from openspec_capture import cli, run, sanitize  # noqa: E402

REPO = Path(__file__).resolve().parent.parent

# case -> the global config it starts from (None: no config file at all)
CASES = {
    "fresh": None,
    "stale-core": {"profile": "core", "workflows": ["propose", "explore", "apply", "archive"]},
    "custom-archive-no-sync": {"profile": "custom", "workflows": ["propose", "apply", "archive"]},
    "custom-bulk-archive-no-sync": {"profile": "custom", "workflows": ["propose", "apply", "bulk-archive"]},
    "custom-update-archive": {"profile": "custom", "workflows": ["propose", "update", "archive"]},
    "custom-misspelled-id": {"profile": "custom", "workflows": ["propose", "porpose", "apply"]},
    "unknown-profile": {"profile": "team"},
}

ID = re.compile(r"^[a-z][a-z-]*\.md$")


def capture(version, name, config, out):
    with tempfile.TemporaryDirectory() as tmp:
        home = Path(tmp) / "home"
        project = Path(tmp) / "project"
        home.mkdir()
        project.mkdir()
        if config is not None:
            cfg = home / ".config" / "openspec"
            cfg.mkdir(parents=True)
            (cfg / "config.json").write_text(json.dumps(config) + "\n")
        argv = cli(version)
        listed_json = run([*argv, "config", "list", "--json"], project, home).stdout
        listed = run([*argv, "config", "list"], project, home).stdout
        reported = run([*argv, "--version"], project, home).stdout.strip()
        if reported != version:
            sys.exit(f"{name}: asked for {version}, the CLI says {reported}")
        stored = json.loads(listed_json)
        expect_profile = (config or {}).get("profile", "core")
        if stored.get("profile") != expect_profile:
            sys.exit(f"{name}: config list reports profile {stored.get('profile')!r}, the case set {expect_profile!r}"
                     " (the config file was not read)")
        if config and "workflows" in config and stored.get("workflows") != config["workflows"]:
            sys.exit(f"{name}: config list reports workflows {stored.get('workflows')}, the case set {config['workflows']}")

        run([*argv, "init", "--tools", "claude", "."], project, home)
        commands = project / ".claude" / "commands" / "opsx"
        if not commands.is_dir():
            sys.exit(f"{name}: init wrote no .claude/commands/opsx/")
        files = sorted(p.name for p in commands.iterdir())
        odd = [f for f in files if not ID.match(f)]
        if odd:
            sys.exit(f"{name}: unexpected files in .claude/commands/opsx/: {odd}")
        skills = [p for p in (project / ".claude" / "skills").glob("openspec-*") if p.is_dir()]
        if len(skills) != len(files):
            sys.exit(f"{name}: {len(files)} commands but {len(skills)} skills; the install is not one per workflow")

        installed = sorted(f[:-3] for f in files)
        (out / f"{name}.json").write_text(sanitize(listed_json, project, home))
        (out / f"{name}.txt").write_text(sanitize(listed, project, home))
        (out / f"{name}.version").write_text(reported + "\n")
        (out / f"{name}.installed.txt").write_text("\n".join(installed) + "\n")
        print(f"{version} {name}: installed {', '.join(installed)}")


def main():
    if len(sys.argv) < 3:
        sys.exit(__doc__)
    version, names = sys.argv[1], sys.argv[2:]
    if not version.startswith("1."):
        sys.exit(f"{version}: only 1.x installs commands under .claude/commands/opsx/")
    unknown = [n for n in names if n not in CASES]
    if unknown:
        sys.exit(f"unknown cases {unknown}; known: {sorted(CASES)}")
    out = REPO / "src/test/resources/fixtures/cli" / version / "config-list"
    out.mkdir(parents=True, exist_ok=True)
    for name in names:
        capture(version, name, CASES[name], out)
    leaks = [p for p in out.iterdir() if re.search(r"/Users/|/private/|/var/folders", p.read_text())]
    if leaks:
        sys.exit(f"machine paths left in {leaks}")


if __name__ == "__main__":
    main()
