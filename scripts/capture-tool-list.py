#!/usr/bin/env python3
"""Record how each OpenSpec release reads the project's tool list, as the oracle for the plugin's SkillToolList.

`.agents/skills/.openspec-target` changed meaning twice (`dist/core/shared-skill-target.js`):

    1.8.0-1.17.x  the shared `.agents` folder's ownership marker: `readSharedSkillTarget(project, '.agents')` is the
                  whole file, trimmed, as one id (or undefined)
    2.0.0         the tool list: one id per line, its first token, kept when `AI_TOOLS` has it; `own-files` after it
    2.1.0+        the same, each id through `resolveToolIdAlias` first

For each release named and each case, this writes the list and the case's other files (`files`: a skill in either
invocation style, a skill the release's own `init` generated, or a `skills-lock.json`) into a scratch project, and
calls the release's own exported readers:

    src/test/resources/fixtures/cli/<version>/tool-list.json
        1.x: {"version", "cases": [{"content", "files"?, "target", "group", "active"}]}: the marker, the release's tools
             whose skills folder is `.agents`, and those `isSharedSkillTargetActive` accepts
        2.x: {"version", "cases": [{"content", "files"?, "listed", "ownFiles"}]}   (readSkillToolList, readListedToolsWithOwnFiles)

The package comes from the shared scratch cache (scripts/lib), never `npx`; HOME and XDG are isolated.

Below 1.8 there is no `shared-skill-target.js`: the file means nothing, and nothing is captured.

Usage: scripts/capture-tool-list.py 1.8.0 1.17.0 2.0.0 2.1.0 2.1.1 2.2.0
"""
import json
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "scripts" / "lib"))
from openspec_capture import cli, isolated_env, key, package, run, write_fixture  # noqa: E402

FIXTURES = REPO / "src/test/resources/fixtures/cli"
CONTENTS = [
    "claude\n",
    "windsurf\n",
    "windsurf own-files\n",
    "devin\n",
    "claude\ncursor\n",
    "claude own-files\ncursor\n",
    "  codex  \n",
    "claude\r\ncursor\r\n",
    "keep openspec-explore\nclaude\n",
    "not-a-tool\nclaude\n",
    "amazon-q\n",
    "claude extra words\n",
    "",
    "\n\n",
    "claude\nclaude own-files\n",
    "\ufeffclaude\n",
    "claude\u00a0\n",
    "claude\tcursor\n",
    "codex\n",
    "agents\n",
    "\ufeffcodex\n",
    "claude   own-files\n",
]
# Skill files beside the list, for the owner inference: a generated skill's wording names its tool ($openspec- for
# Codex, /openspec- for the rest). The text is the plugin's guess at a generated skill, not a release's output, so
# a release that checks for released content reads it as a user's skill: the capture records which.
SKILLS = {
    None: None,
    "codex-syntax": "---\nname: openspec-explore\n---\nRun $openspec-explore to explore.\n",
    "generic-syntax": "---\nname: openspec-explore\n---\nRun /openspec-explore to explore.\n",
}
SKILL_CONTENTS = ["", "codex\n", "claude\n"]
LOCK = '{"version": 1, "skills": {"openspec-explore": {"source": "Fission-AI/OpenSpec"}}}\n'
KEPT_SKILL = ".agents/skills/openspec-explore/SKILL.md"
PROBE_1X = """
const [m, c] = [await import(process.argv[1]), await import(process.argv[3])];
const project = process.argv[2];
const target = m.readSharedSkillTarget(project, '.agents') ?? null;
const group = c.AI_TOOLS.filter(t => t.skillsDir === '.agents').map(t => t.value).sort();
// The owner rule 1.x skill lookup uses: isSharedSkillTargetActive, reconciled over the whole group, with inference.
const active = group.filter(id => m.isSharedSkillTargetActive(project, id));
const out = {target, group, active};
process.stdout.write(JSON.stringify(out));
"""
PROBE_2X = """
const m = await import(process.argv[1]);
const project = process.argv[2];
process.stdout.write(JSON.stringify({listed: m.readSkillToolList(project),
  ownFiles: [...m.readListedToolsWithOwnFiles(project)].sort()}));
"""


def generated_skill(version, tool):
    """The released explore skill `init --tools <tool>` writes into `.agents/skills` on `version`, as text."""
    scratch = Path(tempfile.mkdtemp(prefix="osp-list-init-"))
    try:
        project, home = scratch / "project", scratch / "home"
        project.mkdir()
        home.mkdir()
        args = ["init", "--tools", tool] + (["--scope", "project"] if key(version) >= key("2.1.0") else [])
        run(cli(version) + args, project, home)
        return (project / KEPT_SKILL).read_text(encoding="utf-8")
    finally:
        shutil.rmtree(scratch, ignore_errors=True)


def runs(version):
    """(content, files) for each case: the list's content, and the other files written beside it."""
    out = [(c, {}) for c in CONTENTS]
    for name in ("codex-syntax", "generic-syntax"):
        out += [(c, {KEPT_SKILL: SKILLS[name]}) for c in SKILL_CONTENTS]
    # A skill a release generated (released wording, so 2.x's inference reads it), with an empty list or marker.
    for tool in ("codex", "agents"):
        out.append(("", {KEPT_SKILL: generated_skill(version, tool)}))
        if key(version) >= key("2.0.0"):
            # 2.x infers only from a tree written before any list existed: a skill 1.17.0 generated.
            out.append(("", {KEPT_SKILL: generated_skill("1.17.0", tool)}))
    if key(version) >= key("2.0.0"):
        # What `npx skills add Fission-AI/OpenSpec` leaves: a lock naming OpenSpec's skill, no list (2.1.1 reads it).
        out.append(("", {"skills-lock.json": LOCK, KEPT_SKILL: SKILLS["generic-syntax"]}))
    return out


def capture(version):
    pkg = package(version)
    js = (pkg / "dist/core/shared-skill-target.js").as_uri()
    probe = PROBE_2X if key(version) >= key("2.0.0") else PROBE_1X
    cases = []
    for content, files in runs(version):
        scratch = Path(tempfile.mkdtemp(prefix="osp-list-"))
        try:
            project, home = scratch / "project", scratch / "home"
            (project / ".agents/skills").mkdir(parents=True)
            home.mkdir()
            (project / ".agents/skills/.openspec-target").write_bytes(content.encode("utf-8"))
            for rel, text in files.items():
                (project / rel).parent.mkdir(parents=True, exist_ok=True)
                (project / rel).write_text(text, encoding="utf-8")
            out = subprocess.run(["node", "--input-type=module", "-e", probe, "--", js, str(project),
                                  (pkg / "dist/core/config.js").as_uri()],
                                 env=isolated_env(home), check=True, capture_output=True, text=True).stdout
            cases.append({"content": content, **({"files": files} if files else {}), **json.loads(out)})
        finally:
            shutil.rmtree(scratch, ignore_errors=True)
    write_fixture(FIXTURES / version / "tool-list.json",
                  json.dumps({"version": version, "cases": cases}, indent=2) + "\n")
    print(f"  {version}: {len(cases)} cases")


def main():
    if len(sys.argv) < 2:
        sys.exit("name the releases, e.g. 1.8.0 1.17.0 2.0.0 2.1.0 2.1.1 2.2.0")
    for v in sys.argv[1:]:
        capture(v)


if __name__ == "__main__":
    main()
