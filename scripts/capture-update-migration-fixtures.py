#!/usr/bin/env python3
"""Capture what a real 2.x `openspec update` does to a project an earlier release set up: the 1.x -> 2.x migration.

For every case and every release under test this records, under
src/test/resources/fixtures/cli/<version>/update-migration/<case>/:

    plan.json, plan.exit          `update --dry-run --json`          (the preview's plan)
    plan-force.json               `update --dry-run --force --json`  (what the legacy cleanup flow reads)
    applied.txt, applied.exit     `update`                           (stdout, exit code)
    applied.stderr                its stderr, when non-empty
    before.json, after.json       the project and HOME before the dry runs and after the applied run

The layouts use the detect format (`{"project": {...}, "home": {...}, "links": {...}}`, links as data). File contents
are stored once per release in <version>/update-migration/texts.json, keyed by the first 16 hex digits of their
sha256; a layout value "@<key>" names one (FixtureLayout resolves it). The openspec/ tree is left out: no case changes it.

Each case gets a fresh project and HOME (XDG_* under that HOME, CI=1, OPEN_SPEC_INTERACTIVE=0, stdin closed), is set up
by the seeding releases, and the two dry runs must change nothing (the trees are hashed before and after).
Machine paths become /fixture/demo-project and /fixture/home, and a file still holding a scratch path is refused.

Usage: CAPTURE_VERSIONS=2.0.0,2.1.0,2.1.1 [CAPTURE_CASES=case,...] scripts/capture-update-migration-fixtures.py
       (CAPTURE_CASES re-captures only those cases; the release's other cases and their texts stay as they are)
       (installs every release it needs into the shared scratch prefix: never npx, never the global CLI)

Release 2.1.0 installs skills with Git over the network, so its cases need both; its `no-git` case then runs the
applied update with a PATH holding only node.
"""
import hashlib
import json
import os
import re
import shutil
import stat
import subprocess
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "scripts" / "lib"))
from openspec_capture import (cli, key, require_git_and_network, require_runtime, run, sanitize,  # noqa: E402
                              snapshot, write_fixture)

SEED = "1.17.0"
OUT = REPO / "src/test/resources/fixtures/cli"
HOME_SKIP = (".config", ".local", ".cache", ".npm")
EDIT = "\nA line the user added.\n"


class Skip(Exception):
    """This case doesn't apply to the release under test."""


def seed_init(project, home, tools, version=SEED):
    run(cli(version) + ["init", "--tools", ",".join(tools), "."], project, home)


def append(project, rel, text=EDIT):
    path = project / rel
    with path.open("a") as f:
        f.write(text)


# --- Case setups: (project, home, version under test) -> None ---

def unedited(project, home, v):
    seed_init(project, home, ["claude", "cursor"])


def edited(project, home, v):
    unedited(project, home, v)
    for rel in (".claude/commands/opsx/explore.md", ".claude/skills/openspec-explore/SKILL.md",
                ".cursor/skills/openspec-explore/SKILL.md"):
        append(project, rel)


def notes_beside_skill(project, home, v):
    unedited(project, home, v)
    for tool in (".claude", ".cursor"):
        folder = project / tool / "skills" / "openspec-explore"
        (folder / "notes.md").write_text("# My notes\n\nKept beside the skill.\n")
        (folder / ".DS_Store").write_bytes(b"")


def shared_folder(project, home, v):
    """Codex is rooted at .agents in 1.x, so 1.17 already writes the shared folder and its marker."""
    seed_init(project, home, ["claude", "codex"])
    append(project, ".agents/skills/openspec-explore/SKILL.md")


def nested_commands(project, home, v):
    seed_init(project, home, ["gemini", "claude"])


def narrow_profile(project, home, v):
    """A custom profile with two workflows: 1.17 writes texts the released-file set doesn't hold."""
    run(cli(SEED) + ["config", "set", "profile", "custom"], project, home)
    run(cli(SEED) + ["config", "set", "workflows", '["explore","apply"]'], project, home)
    seed_init(project, home, ["claude"])


def after_200_kept(project, home, v):
    """2.0.0 migrated the edited project and kept the edited copies; the release under test updates it again."""
    if key(v) < key("2.1.0"):
        raise Skip("the case is a later release updating 2.0.0's result")
    edited(project, home, v)
    run(cli("2.0.0") + ["update"], project, home)


def eve_edited(project, home, v):
    """Eve gets a copy, not a link, from 2.1; an edited copy is overwritten in place."""
    if key(v) < key("2.1.1"):
        raise Skip("captured on 2.1.1, which installs offline")
    run(cli(v) + ["init", "--tools", "eve", "--scope", "project", "."], project, home)
    append(project, "agent/skills/openspec-explore/SKILL.md")


def eve_from_210(project, home, v):
    """Eve copies 2.1.0 wrote, refreshed by 2.1.1: unedited copies planned as updates (the allowed-tools negative)."""
    if v != "2.1.1":
        raise Skip("2.1.1 refreshing 2.1.0's copies")
    run(cli("2.1.0") + ["init", "--tools", "eve", "--scope", "project", "."], project, home)


def _init_2x(project, home, seed, workflows=None):
    """A project set up by the 2.x release `seed` for Claude, under a custom profile when `workflows` is given."""
    if seed == "2.1.0":
        require_git_and_network()
    if workflows is not None:
        run(cli(seed) + ["config", "set", "profile", "custom"], project, home)
        run(cli(seed) + ["config", "set", "workflows", json.dumps(workflows)], project, home)
    scope = ["--scope", "project"] if key(seed) >= key("2.1.0") else []
    run(cli(seed) + ["init", "--tools", "claude", *scope, "."], project, home)


def shared_2x_edited(project, home, v):
    """A shared skill the release itself wrote, then edited: 2.1+ plans it only because of the edit."""
    _init_2x(project, home, v)
    append(project, ".agents/skills/openspec-explore/SKILL.md")


def shared_2x_edited_from_200(project, home, v):
    """A shared skill 2.0.0 wrote, then edited, updated by a later release."""
    if key(v) < key("2.1.0"):
        raise Skip("a later release updating 2.0.0's edited copy")
    _init_2x(project, home, "2.0.0")
    append(project, ".agents/skills/openspec-explore/SKILL.md")


def shared_2x_edited_from_211(project, home, v):
    """A shared skill 2.1.1 wrote, then edited: 2.2.0 writes the same text, so only the edit is planned."""
    if v != "2.2.0":
        raise Skip("2.2.0 updating 2.1.1's edited copy")
    _init_2x(project, home, "2.1.1")
    append(project, ".agents/skills/openspec-explore/SKILL.md")


def shared_2x_edited_from_220(project, home, v):
    """A shared skill 2.2.0 wrote, then edited: 2.3.0 writes new text, so the edited copy is overwritten."""
    if v != "2.3.0":
        raise Skip("2.3.0 updating 2.2.0's edited copy")
    _init_2x(project, home, "2.2.0")
    append(project, ".agents/skills/openspec-explore/SKILL.md")


def shared_2x_unedited_from_200_custom(project, home, v):
    """2.0.0's texts for a profile without apply, unedited: a later release plans them (the 2.0.0 renderings negative)."""
    if key(v) < key("2.1.0"):
        raise Skip("a later release updating 2.0.0's custom-profile texts")
    _init_2x(project, home, "2.0.0", ["propose", "explore"])


def shared_2x_unedited_from_210(project, home, v):
    """2.1.0's core texts, unedited: its archive-change differs from 2.1.1's, so a later release plans it."""
    if v not in ("2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1"):
        raise Skip("a later release updating 2.1.0's texts")
    _init_2x(project, home, "2.1.0")


def router_skill_edited(project, home, v):
    """The router's own SKILL.md edited: the update repairs (overwrites) it."""
    _router_release(v)
    _init_2x(project, home, v)
    append(project, ".agents/skills/openspec/SKILL.md")


def _router_release(v):
    if key(v) < key("2.2.0"):
        raise Skip("the router skill arrived in 2.2.0")


def router_from_211(project, home, v):
    """A 2.1.1 project updated by a release with the router: the router and its tool-folder link are added."""
    _router_release(v)
    run(cli("2.1.1") + ["init", "--tools", "claude", "--scope", "project", "."], project, home)


def _from_220(v):
    if key(v) < key("2.3.0"):
        raise Skip("2.3.0 is the first release after 2.2.0's router")


def router_from_220(project, home, v):
    """A 2.2.0 project updated by a later release: 2.3.0 deletes the router's references/without-skills.md."""
    _from_220(v)
    run(cli("2.2.0") + ["init", "--tools", "claude", "--scope", "project", "."], project, home)


def router_dropped_reference_edited_from_220(project, home, v):
    """The reference 2.3.0 drops, edited first: the update deletes the user's edit (the at-risk case)."""
    router_from_220(project, home, v)
    append(project, ".agents/skills/openspec/references/without-skills.md")


def _from_230(v):
    if key(v) < key("2.4.0"):
        raise Skip("2.4.0 is the first release after 2.3.0")


def router_from_230(project, home, v):
    """A 2.3.0 project updated by a 2.4 release, unedited: 2.4 rewrites the router's texts, and nothing is at risk."""
    _from_230(v)
    run(cli("2.3.0") + ["init", "--tools", "claude", "--scope", "project", "."], project, home)


def router_from_230_scope_recorded(project, home, v):
    """A 2.3.0 project whose interactive update saved the team's choice: 2.4 keeps its skills in the project, unasked."""
    router_from_230(project, home, v)
    config = project / "openspec" / "config.yaml"
    config.write_text(config.read_text() + "skillsScope: project\n")


def router_reference_edited_from_230(project, home, v):
    """2.3.0's answers.md edited, then a 2.4 update rewrites it: the edit is overwritten (at risk, an update)."""
    router_from_230(project, home, v)
    append(project, ".agents/skills/openspec/references/answers.md")


def shared_2x_edited_from_230(project, home, v):
    """A shared skill 2.3.0 wrote, then edited: a 2.4 release writes new text, so the edited copy is overwritten."""
    router_from_230(project, home, v)
    append(project, ".agents/skills/openspec-explore/SKILL.md")


def router_skill_edited_from_230(project, home, v):
    """The router's SKILL.md 2.3.0 wrote, then edited: a 2.4 update rewrites it (at risk, an update)."""
    router_from_230(project, home, v)
    append(project, ".agents/skills/openspec/SKILL.md")


def _from_240(v):
    if key(v) < key("2.4.1"):
        raise Skip("2.4.1 is the first release after 2.4.0")


def router_from_240(project, home, v):
    """A 2.4.0 project updated by a later release, unedited: nothing is at risk."""
    _from_240(v)
    run(cli("2.4.0") + ["init", "--tools", "claude", "--scope", "project", "."], project, home)


def shared_2x_edited_from_240(project, home, v):
    """A shared skill 2.4.0 wrote, then edited: a later release rewrites it (at risk, an update)."""
    router_from_240(project, home, v)
    append(project, ".agents/skills/openspec-explore/SKILL.md")


def router_unedited(project, home, v):
    """The router as the release wrote it: nothing of it is planned (the at-risk negative)."""
    _router_release(v)
    run(cli(v) + ["init", "--tools", "claude", "--scope", "project", "."], project, home)


def router_reference_edited(project, home, v):
    """An edited router reference in the shared folder: the update repairs (overwrites) it."""
    router_unedited(project, home, v)
    append(project, ".agents/skills/openspec/references/answers.md")


def router_copy_edited(project, home, v):
    """Eve gets copies, not links: an edited router reference in its own folder is overwritten in place."""
    _router_release(v)
    run(cli(v) + ["init", "--tools", "eve", "--scope", "project", "."], project, home)
    append(project, "agent/skills/openspec/references/answers.md")


def profile_shrink(project, home, v):
    """A 2.x project whose profile drops workflows: shared skills are deleted, tagged openspec."""
    scope = ["--scope", "project"] if key(v) >= key("2.1.0") else []
    run(cli(v) + ["init", "--tools", "claude,cursor", *scope, "."], project, home)
    run(cli(v) + ["config", "set", "profile", "custom"], project, home)
    run(cli(v) + ["config", "set", "workflows", '["propose","explore"]'], project, home)


def profile_empty(project, home, v):
    """The same with no workflows at all: 2.x also removes the shared-skills marker."""
    scope = ["--scope", "project"] if key(v) >= key("2.1.0") else []
    run(cli(v) + ["init", "--tools", "claude,cursor", *scope, "."], project, home)
    run(cli(v) + ["config", "set", "profile", "custom"], project, home)
    run(cli(v) + ["config", "set", "workflows", "[]"], project, home)


def command_left_in_place(project, home, v):
    """The command folder made read-only: the files can't be removed and are reported as left in place."""
    unedited(project, home, v)
    (project / ".claude" / "commands" / "opsx").chmod(stat.S_IRUSR | stat.S_IXUSR)


def retired_tool_edited(project, home, v):
    """Amazon Q, retired in 2.0: its edited files are kept and reported."""
    seed_init(project, home, ["amazon-q"])
    files = sorted((project / ".amazonq").rglob("*.md"))
    if not files:
        raise Skip("1.17.0 wrote no Amazon Q files")
    append(project, files[0].relative_to(project).as_posix())


def shared_own_skill(project, home, v):
    """A skill of the user's own at an OpenSpec name in .agents/skills: 2.0.0 keeps it as the user's; 2.1 drops that."""
    if v not in ("2.0.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1"):
        raise Skip("captured on 2.0.0, and on 2.1.1 through 2.4.1 after the report went")
    seed_init(project, home, ["claude"])
    own = project / ".agents" / "skills" / "openspec-explore" / "SKILL.md"
    own.parent.mkdir(parents=True)
    own.write_text("---\nname: openspec-explore\ndescription: My own explore skill\n---\n\nMine.\n")


OLDER_RELEASES = ("2.0.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1")  # offline releases; 2.1.1 has 2.1.0's rules and needs no network


def _older_command_project(project, home, v, tool, seed, edited):
    """A project last set up by an older 1.x release, whose command files only 1.x legacy cleanup removes."""
    if v not in OLDER_RELEASES:
        raise Skip("captured on 2.0.0 and 2.1.1 through 2.4.1")
    seed_init(project, home, [tool], seed)
    if edited:
        append(project, edited)


def kilocode_1131(project, home, v):
    """Kilo Code set up by 1.13.1, the last release that wrote .kilocode/workflows/."""
    _older_command_project(project, home, v, "kilocode", "1.13.1", None)


def kilocode_1131_edited(project, home, v):
    """The same with one workflow file edited: the plain plan holds the whole cleanup back."""
    _older_command_project(project, home, v, "kilocode", "1.13.1", ".kilocode/workflows/opsx-explore.md")


def qwen_160(project, home, v):
    """Qwen set up by 1.6.0, the last release that wrote .qwen/commands/opsx-*.toml."""
    _older_command_project(project, home, v, "qwen", "1.6.0", None)


def qwen_160_edited(project, home, v):
    """The same with one command file edited."""
    _older_command_project(project, home, v, "qwen", "1.6.0", ".qwen/commands/opsx-explore.toml")


def _former_root_links(project, home, v, edited):
    if v not in OLDER_RELEASES:
        raise Skip("captured on 2.0.0 and 2.1.1 through 2.4.1")
    seed_init(project, home, ["codex", "kimi"])
    skills = project / ".kimi" / "skills"
    skills.mkdir(parents=True)
    for d in sorted((project / ".agents" / "skills").glob("openspec-*")):
        (skills / d.name).symlink_to(Path("../../.agents/skills") / d.name)
    if edited:
        append(project, ".agents/skills/openspec-explore/SKILL.md")


def former_root_link(project, home, v):
    """Kimi's former root .kimi holding per-skill links into .agents/skills, as a checkout migrated elsewhere has.

    2.1.0 skips a linked source (migration.js); 2.0.0 moves through it."""
    _former_root_links(project, home, v, False)


def former_root_link_edited(project, home, v):
    """The same with the shared explore skill edited, to show what the user keeps."""
    _former_root_links(project, home, v, True)


def read_only_applied(project, home, v):
    """A skill copy made read-only: the applied update fails for a reason other than Git."""
    if v != "2.1.0":
        raise Skip("the negative control for 2.1.0's Git hint")
    unedited(project, home, v)
    (project / ".claude" / "skills" / "openspec-propose").chmod(stat.S_IRUSR | stat.S_IXUSR)


def no_network(project, home, v):
    """2.1.0 with Git but no network (every proxy pointed at a closed port): the clone fails."""
    if v != "2.1.0":
        raise Skip("only 2.1.0 installs from the network")
    unedited(project, home, v)


def no_git(project, home, v):
    if v != "2.1.0":
        raise Skip("only 2.1.0 needs Git")
    unedited(project, home, v)


CASES = {
    "unedited": unedited,
    "edited": edited,
    "notes-beside-skill": notes_beside_skill,
    "shared-folder": shared_folder,
    "nested-commands": nested_commands,
    "narrow-profile": narrow_profile,
    "after-2.0.0-kept": after_200_kept,
    "eve-edited": eve_edited,
    "eve-from-2.1.0": eve_from_210,
    "router-from-2.1.1": router_from_211,
    "router-unedited": router_unedited,
    "router-reference-edited": router_reference_edited,
    "router-copy-edited": router_copy_edited,
    "router-from-2.2.0": router_from_220,
    "router-from-2.3.0": router_from_230,
    "router-from-2.3.0-scope-recorded": router_from_230_scope_recorded,
    "router-reference-edited-from-2.3.0": router_reference_edited_from_230,
    "shared-2x-edited-from-2.3.0": shared_2x_edited_from_230,
    "router-skill-edited-from-2.3.0": router_skill_edited_from_230,
    "router-from-2.4.0": router_from_240,
    "shared-2x-edited-from-2.4.0": shared_2x_edited_from_240,
    "router-dropped-reference-edited-from-2.2.0": router_dropped_reference_edited_from_220,
    "router-skill-edited": router_skill_edited,
    "shared-2x-edited": shared_2x_edited,
    "shared-2x-edited-from-2.0.0": shared_2x_edited_from_200,
    "shared-2x-edited-from-2.1.1": shared_2x_edited_from_211,
    "shared-2x-edited-from-2.2.0": shared_2x_edited_from_220,
    "shared-2x-unedited-from-2.0.0-custom": shared_2x_unedited_from_200_custom,
    "shared-2x-unedited-from-2.1.0": shared_2x_unedited_from_210,
    "profile-shrink": profile_shrink,
    "profile-empty": profile_empty,
    "command-left-in-place": command_left_in_place,
    "retired-tool-edited": retired_tool_edited,
    "shared-own-skill": shared_own_skill,
    "kilocode-1131": kilocode_1131,
    "kilocode-1131-edited": kilocode_1131_edited,
    "qwen-160": qwen_160,
    "qwen-160-edited": qwen_160_edited,
    "former-root-link": former_root_link,
    "former-root-link-edited": former_root_link_edited,
    "read-only-applied": read_only_applied,
    "no-git": no_git,
    "no-network": no_network,
}

# A closed local port for every proxy variable git and node read: the clone fails at once, nothing leaves the machine.
NO_NETWORK = {k: "http://127.0.0.1:9" for k in ("https_proxy", "HTTPS_PROXY", "http_proxy", "HTTP_PROXY", "ALL_PROXY")}
NO_NETWORK["GIT_TERMINAL_PROMPT"] = "0"
# The temporary folder 2.1.0 clones into, named in its failure message.
CLONE_DIR = re.compile(r"(?:/private)?/var/folders/[^ '\n]+?/T/skills-[A-Za-z0-9]+|/tmp/skills-[A-Za-z0-9]+")


def tree_hash(*roots):
    h = hashlib.sha256()
    for root in roots:
        for p in sorted(Path(root).rglob("*")):
            if p.is_symlink():
                h.update(f"L {p} -> {os.readlink(p)}\n".encode())
            elif p.is_file():
                h.update(f"F {p}\n".encode())
                h.update(p.read_bytes())
    return h.hexdigest()


def node_only_path(scratch):
    """A PATH directory holding only node, so `git` can't be found."""
    bin_dir = scratch / "node-only-bin"
    bin_dir.mkdir()
    (bin_dir / "node").symlink_to(shutil.which("node"))
    return str(bin_dir)


class Texts:
    """File contents stored once, keyed by the first 16 hex digits of their sha256."""

    def __init__(self):
        self.by_key = {}

    def ref(self, path, project, home):
        raw = path.read_bytes()
        try:
            text = raw.decode("utf-8")
        except UnicodeDecodeError:
            text = ""  # OS junk such as .DS_Store: its presence matters, not its bytes
        text = sanitize(text, project, home)
        k = hashlib.sha256(text.encode()).hexdigest()[:16]
        self.by_key[k] = text
        return "@" + k


def layout(project, home, texts):
    content = lambda p: texts.ref(p, project, home)  # noqa: E731
    project_files, project_links = snapshot(project, skip=("openspec", ".git"), content=content)
    home_files, home_links = snapshot(home, skip=HOME_SKIP, content=content)
    result = {"project": project_files, "home": home_files}
    links = {side: l for side, l in (("project", project_links), ("home", home_links)) if l}
    if links:
        result["links"] = links
    return sanitize(json.dumps(result, indent=2, sort_keys=True) + "\n", project, home)


def unlock(root):
    for p in [root, *root.rglob("*")]:
        if not p.is_symlink():
            p.chmod(stat.S_IRWXU if p.is_dir() else stat.S_IRUSR | stat.S_IWUSR)


def capture(v):
    require_runtime(v)
    if v == "2.1.0":
        require_git_and_network()
    out = OUT / v / "update-migration"
    texts = Texts()
    only = [c.strip() for c in os.environ.get("CAPTURE_CASES", "").split(",") if c.strip()]
    unknown = [c for c in only if c not in CASES]
    if unknown:
        sys.exit(f"unknown cases {unknown}")
    if only and (out / "texts.json").exists():
        texts.by_key = json.loads((out / "texts.json").read_text())  # the other cases' texts stay
    for name, setup in CASES.items():
        if only and name not in only:
            continue
        scratch = Path(tempfile.mkdtemp(prefix="osp-migration-"))
        project, home = scratch / "demo-project", scratch / "home"
        project.mkdir()
        home.mkdir()
        try:
            try:
                setup(project, home, v)
            except Skip as e:
                print(f"  {v} {name}: skipped ({e})")
                if (out / name).exists():
                    print(f"  WARNING {v} {name}: an earlier capture is still in {out / name}; remove it by hand")
                continue
            target = out / name
            shutil.rmtree(target, ignore_errors=True)  # no file of an earlier capture survives (applied.stderr)
            before_layout = layout(project, home, texts)
            if name == "after-2.0.0-kept":
                committed = OUT / "2.0.0" / "update-migration" / "edited" / "after.json"
                if committed.exists() and committed.read_text() != before_layout:
                    sys.exit(f"{v} {name}: the seed differs from the committed 2.0.0 edited/after.json")
            write_fixture(target / "before.json", before_layout)
            before = tree_hash(project, home)
            plan = run(cli(v) + ["update", "--dry-run", "--json"], project, home, check=False)
            forced = run(cli(v) + ["update", "--dry-run", "--force", "--json"], project, home, check=False)
            if tree_hash(project, home) != before:
                sys.exit(f"{v} {name}: a dry run changed the project or HOME")
            extra = dict(NO_NETWORK) if name == "no-network" else {}
            if name == "no-git":
                extra = {"PATH": node_only_path(scratch)}
                if shutil.which("git", path=extra["PATH"]):
                    sys.exit("no-git: git is still reachable")
            applied = run(cli(v) + ["update"], project, home, check=False, **extra)
            write_fixture(target / "plan.json", sanitize(plan.stdout, project, home))
            write_fixture(target / "plan.exit", f"{plan.returncode}\n")
            write_fixture(target / "plan-force.json", sanitize(forced.stdout, project, home))
            write_fixture(target / "applied.txt", CLONE_DIR.sub("/tmp/skills-clone", sanitize(applied.stdout, project, home)))
            write_fixture(target / "applied.exit", f"{applied.returncode}\n")
            stderr = CLONE_DIR.sub("/tmp/skills-clone", sanitize(applied.stderr, project, home)).strip()
            if stderr:
                write_fixture(target / "applied.stderr", stderr + "\n")
            write_fixture(target / "after.json", layout(project, home, texts))
            print(f"  {v} {name}: plan exit {plan.returncode}, applied exit {applied.returncode}")
        finally:
            unlock(scratch)
            shutil.rmtree(scratch, ignore_errors=True)
    # Keep only the texts some layout names, so a re-capture leaves no stale entries.
    used = set()
    for f in out.glob("*/*.json"):
        if f.name in ("before.json", "after.json"):
            used |= set(re.findall(r'"@([0-9a-f]{16})"', f.read_text()))
    dangling = used - texts.by_key.keys()
    if dangling:
        sys.exit(f"{v}: layouts name texts texts.json doesn't hold: {sorted(dangling)[:5]}")
    write_fixture(out / "texts.json", json.dumps({k: v for k, v in texts.by_key.items() if k in used},
                                                 indent=2, sort_keys=True) + "\n")


def main():
    wanted = os.environ.get("CAPTURE_VERSIONS")
    if not wanted:
        sys.exit("set CAPTURE_VERSIONS, e.g. 2.0.0,2.1.0,2.1.1")
    for v in wanted.split(","):
        capture(v.strip())


if __name__ == "__main__":
    main()
