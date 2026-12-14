#!/usr/bin/env python3
"""Capture what `openspec update` does when a workflow's skill is missing, with and without a saved profile.

The plugin's missing-workflow notice names the remedy for the cause. When the global config has no `profile`, 2.x
`update` doesn't restore a deleted workflow: its one-time migration (`computeProfileMigration`,
`dist/core/migration.js`) saves a profile of the workflows already installed and removes the rest. With a profile
saved, `update` regenerates it. This script records both, per release:

    fixtures/cli/<v>/profile-migration/<case>/config-before.json   the raw global config.json before update ("absent")
    fixtures/cli/<v>/profile-migration/<case>/update.stdout        `openspec update` output
    fixtures/cli/<v>/profile-migration/<case>/config-after.json    the raw global config.json after update ("absent")
    fixtures/cli/<v>/profile-migration/<case>/skills-after.txt     the OpenSpec skill folders left, one per line

Cases, each a fresh `init --tools claude .` (`--scope project` from 2.1) with no global config, then the apply skill deleted:

    unsaved           no profile saved: update migrates
    saved-core        `openspec config profile core` saved first: update regenerates apply
    machine-unsaved   (2.1+) `init --scope global`, no profile saved, apply deleted from the machine's skills: the
                      migration scans only the project's tools, so update regenerates apply

Every run uses a throwaway HOME (scripts/lib/openspec_capture.py).

    python3 scripts/capture-profile-migration.py            # all releases
    CAPTURE_VERSIONS=2.3.0 python3 scripts/capture-profile-migration.py
"""
import os
import shutil
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent / "lib"))
from openspec_capture import cli, run, sanitize, write_fixture  # noqa: E402

FIXTURES = Path(__file__).resolve().parent.parent / "src/test/resources/fixtures/cli"
RELEASES = ["1.17.0", "2.0.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1"]
SCOPE_FROM = (2, 1)  # init takes --scope from 2.1.0
CASES = {"unsaved": False, "saved-core": True}
MACHINE_CASE = "machine-unsaved"


def config_text(home):
    path = Path(home) / ".config/openspec/config.json"
    return path.read_text() if path.is_file() else "absent\n"


def capture_machine(version):
    with tempfile.TemporaryDirectory() as tmp:
        home, project = Path(tmp) / "home", Path(tmp) / "demo-project"
        home.mkdir()
        project.mkdir()
        argv = cli(version)
        run(argv + ["init", "--tools", "claude", "--scope", "global", "."], project, home)
        skills_dir = home / ".agents/skills"
        if not (skills_dir / "openspec-apply-change" / "SKILL.md").is_file():
            sys.exit(f"{version} {MACHINE_CASE}: init installed no machine apply skill")
        shutil.rmtree(skills_dir / "openspec-apply-change")
        before = config_text(home)
        out = run(argv + ["update", "."], project, home)
        after = config_text(home)
        skills = sorted(p.name for p in skills_dir.iterdir() if p.name.startswith("openspec"))
        target = FIXTURES / version / "profile-migration" / MACHINE_CASE
        write_fixture(target / "config-before.json", before)
        write_fixture(target / "update.stdout", sanitize(out.stdout, project, home))
        write_fixture(target / "config-after.json", after)
        write_fixture(target / "skills-after.txt", "\n".join(skills) + "\n")
        print(f"{version} {MACHINE_CASE}: apply {'restored' if 'openspec-apply-change' in skills else 'not restored'}")


def capture(version, case, save_profile):
    with tempfile.TemporaryDirectory() as tmp:
        home, project = Path(tmp) / "home", Path(tmp) / "demo-project"
        home.mkdir()
        project.mkdir()
        argv = cli(version)
        scope = ["--scope", "project"] if tuple(map(int, version.split(".")[:2])) >= SCOPE_FROM else []
        run(argv + ["init", "--tools", "claude", *scope, "."], project, home)
        if save_profile:
            run(argv + ["config", "profile", "core"], project, home)
        # 2.x keeps the skills once in .agents/skills (linked from .claude/skills); 1.x in .claude/skills.
        skills_dir = next((project / d for d in (".agents/skills", ".claude/skills")
                           if (project / d / "openspec-apply-change" / "SKILL.md").is_file()), None)
        if skills_dir is None:
            sys.exit(f"{version} {case}: init installed no apply skill")
        shutil.rmtree(skills_dir / "openspec-apply-change")
        before = config_text(home)
        out = run(argv + ["update", "."], project, home)
        after = config_text(home)
        skills = sorted(p.name for p in skills_dir.iterdir() if p.name.startswith("openspec"))
        target = FIXTURES / version / "profile-migration" / case
        write_fixture(target / "config-before.json", before)
        write_fixture(target / "update.stdout", sanitize(out.stdout, project, home))
        write_fixture(target / "config-after.json", after)
        write_fixture(target / "skills-after.txt", "\n".join(skills) + "\n")
        restored = "openspec-apply-change" in skills
        print(f"{version} {case}: apply {'restored' if restored else 'not restored'}")


def main():
    versions = os.environ.get("CAPTURE_VERSIONS", "").split(",") if os.environ.get("CAPTURE_VERSIONS") else RELEASES
    for v in versions:
        for case, save in CASES.items():
            capture(v, case, save)
        if tuple(map(int, v.split(".")[:2])) >= SCOPE_FROM:
            capture_machine(v)


if __name__ == "__main__":
    main()
