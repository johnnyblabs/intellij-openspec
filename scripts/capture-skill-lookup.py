#!/usr/bin/env python3
"""Capture which folders each CLI release counts for a tool's OpenSpec skill, and which copy it reads.

Upstream answers both in `dist/core/shared/tool-detection.js`: `getToolSkillStatus` counts a skill found in any of the
tool's folders (`skillDirsForTool` on 2.x; the tool's own and legacy folders, behind the shared-root owner rule, on
1.x), and `getToolVersionStatus` reads the first one (it reports no path, so each copy carries its own `generatedBy`
stamp, and the stamp it returns names the copy). `getConfiguredTools` adds the 2.1+ alias rule.

Each release runs in one node process of its own modules, in a scratch folder with HOME and USERPROFILE isolated:

  1. candidates: every folder any captured release could count for a tool, from that release's own `AI_TOOLS` and
     `skill-paths.js` (`resolveToolSkillsDir`, `legacySkillsDirs`, and on 2.x `resolveSkillLinkDir`,
     `resolveFormerOwnSkillsDir`, `resolveSharedSkillsDir`). The union over the releases is what every release is
     asked about, so a folder one release counts is tested on the others too.
  2. cases, per tool: the skill (`openspec-explore`) in one candidate folder alone; in a link folder also as a link,
     a broken link and link text (the shared copy then present); the shared folder's tool list absent, naming the tool,
     naming it `own-files`, or naming another tool (on 1.8-1.17 the owner marker: absent, the tool, another tool);
     and every pair of candidate folders, each copy stamped, the tool listed. On 2.x also the skill in the shared
     folder with the tool listed `own-files` and the 2.2 router (`openspec`) alone in one of its project folders, which
     makes the shared folder the tool's only from a release that knows the router's name.
  3a. For those cases also `explore`: whether `openspec-explore` itself is counted, measured as a drop in
     getToolSkillStatus' skillCount when its copies are removed (the router alone decides which folders count).
  3. verdicts, per case: `configured` (getToolSkillStatus), `read` (the stamp getToolVersionStatus returns, or null)
     and `listed` (whether getConfiguredTools names the tool).

Writes src/test/resources/fixtures/cli/<version>/skill-lookup/cases.json: {cliVersion, sha256, candidates, cases}.
Folders are written as `p:<path in the project>` or `h:<path in HOME>`.

Usage: scripts/capture-skill-lookup.py              (every release below; CAPTURE_VERSIONS=2.2.0 for some)
"""
import hashlib
import json
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "scripts" / "lib"))
from openspec_capture import isolated_env, key, leaks, package, write_fixture  # noqa: E402

FIXTURES = REPO / "src/test/resources/fixtures/cli"
RELEASES = ["1.6.0", "1.7.0", "1.8.0", "1.10.0", "1.11.0", "1.14.0", "1.17.0", "2.0.0", "2.1.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1"]
SKILL = "openspec-explore"

PROBE = r"""
import fs from 'node:fs';
import path from 'node:path';
const [mode, root, home, inputPath] = process.argv.slice(1);
const core = process.env.OSP_CORE;
const td = await import(core + '/shared/tool-detection.js');
const cfg = await import(core + '/config.js');
let sp = null;
try { sp = await import(core + '/shared/skill-paths.js'); } catch { /* before 1.8 */ }
const tools = cfg.AI_TOOLS.filter(t => (td.getToolsWithSkillsDir ? td.getToolsWithSkillsDir() : []).includes(t.value)
  || t.skillsDir || t.globalSkillsDir);
const where = (dir) => {
  const d = path.resolve(dir);
  if (d === root || d.startsWith(root + path.sep)) return 'p:' + path.relative(root, d).split(path.sep).join('/');
  if (d === home || d.startsWith(home + path.sep)) return 'h:' + path.relative(home, d).split(path.sep).join('/');
  return 'x:' + d;
};
if (mode === 'candidates') {
  const out = {};
  for (const t of tools) {
    const c = new Set();
    const own = sp ? sp.resolveToolSkillsDir(root, t) : (t.skillsDir ? path.join(root, t.skillsDir, 'skills') : null);
    if (own) c.add(where(own));
    for (const l of (t.legacySkillsDirs ?? [])) c.add(where(path.join(root, l, 'skills')));
    if (sp && sp.resolveSkillLinkDir) {
      const link = sp.resolveSkillLinkDir(root, t); if (link) c.add(where(link));
      const former = sp.resolveFormerOwnSkillsDir(root, t); if (former) c.add(where(former));
      c.add(where(sp.resolveSharedSkillsDir(root)));
    }
    out[t.value] = [...c].sort();
  }
  process.stdout.write(JSON.stringify(out));
} else {
  const cases = JSON.parse(fs.readFileSync(inputPath, 'utf8'));
  const toolIds = new Set(tools.map(t => t.value));
  const results = [];
  const abs = (w) => w.startsWith('p:') ? path.join(root, w.slice(2)) : path.join(home, w.slice(2));
  for (const c of cases) {
    if (!toolIds.has(c.tool)) { results.push(null); continue; }
    for (const d of [root, home]) { fs.rmSync(d, { recursive: true, force: true }); fs.mkdirSync(d, { recursive: true }); }
    for (const f of c.files) {
      const skill = f.skill ?? c.skill;
      const spot = path.join(abs(f.dir), skill);
      fs.mkdirSync(path.dirname(spot), { recursive: true });
      if (f.shape === 'copy') {
        fs.mkdirSync(spot, { recursive: true });
        fs.writeFileSync(path.join(spot, 'SKILL.md'),
          `---\nname: ${skill}\ndescription: case\nmetadata:\n  author: openspec\n  generatedBy: "${f.stamp}"\n---\n\nCase.\n`);
      } else {
        const shared = path.join(root, '.agents', 'skills', c.skill);
        fs.mkdirSync(shared, { recursive: true });
        fs.writeFileSync(path.join(shared, 'SKILL.md'),
          `---\nname: ${c.skill}\ndescription: case\nmetadata:\n  author: openspec\n  generatedBy: "shared-${f.stamp}"\n---\n\nCase.\n`);
        const rel = path.relative(path.dirname(spot), shared);
        if (f.shape === 'link') fs.symlinkSync(rel, spot);
        else if (f.shape === 'broken') { fs.symlinkSync(rel + '-missing', spot); }
        else if (f.shape === 'text') fs.writeFileSync(spot, rel);
      }
    }
    if (c.marker !== null) {
      fs.mkdirSync(path.join(root, '.agents', 'skills'), { recursive: true });
      fs.writeFileSync(path.join(root, '.agents', 'skills', '.openspec-target'), c.marker);
    }
    let configured = null, read = null, listed = null, error = null;
    try {
      configured = td.getToolSkillStatus(root, c.tool).configured;
      const v = td.getToolVersionStatus(root, c.tool, '0.0.0-probe');
      read = v && v.configured ? (v.generatedByVersion ?? null) : null;
      listed = td.getConfiguredTools(root).includes(c.tool);
    } catch (e) { error = String(e && e.message || e); }
    const result = { configured, read, listed, error };
    // A case that also holds another skill (the router): whether the looked-up skill itself is counted. Its copies are
    // only in .agents/skills, which isListedToolPresent never reads (the link folder, the former own folder, commands
    // and links: 2.2.0 tool-detection.js:55-62), so removing them changes no folder the tool reads, and it counts
    // exactly when getToolSkillStatus' count drops.
    if (!error && c.files.some(f => f.skill)) {
      const before = td.getToolSkillStatus(root, c.tool).skillCount;
      for (const f of c.files) if (!f.skill) fs.rmSync(path.join(abs(f.dir), c.skill), { recursive: true, force: true });
      result.explore = td.getToolSkillStatus(root, c.tool).skillCount < before;
    }
    results.push(result);
  }
  process.stdout.write(JSON.stringify(results));
}
"""


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest() if path.is_file() else None


def run(version, mode, scratch, cases=None):
    pkg = package(version)
    root, home = scratch / "project", scratch / "home"
    for d in (root, home):
        d.mkdir(parents=True, exist_ok=True)
    env = isolated_env(home)
    env["USERPROFILE"] = str(home)
    env["OSP_CORE"] = (pkg / "dist/core").as_uri()
    inp = scratch / "cases.json"
    if cases is not None:
        inp.write_text(json.dumps(cases))
    out = subprocess.run(["node", "--input-type=module", "-e", PROBE, "--", mode, str(root.resolve()),
                          str(home.resolve()), str(inp)], cwd=root, env=env, check=True, capture_output=True,
                         text=True).stdout
    return json.loads(out)


def markers(version, tool):
    """The tool-list variants for a tool on `version`: (label, file text or None)."""
    other = "cursor" if tool != "cursor" else "claude"
    if key(version) < key("1.8.0"):
        return [("none", None)]
    if key(version) < key("2.0.0"):
        return [("none", None), ("owner", tool), ("other-owner", "agents" if tool != "agents" else other)]
    return [("none", None), ("listed", f"{tool}\n"), ("own-files", f"{tool} own-files\n"), ("other", f"{other}\n")]


def aliases(candidates, tool):
    """The other tools sharing a project folder with `tool` (outside .agents): 2.1's aliases, such as qoder-cn."""
    own = {d for d in candidates[tool] if d.startswith("p:") and not d.startswith("p:.agents/")}
    return sorted(t for t, dirs in candidates.items() if t != tool and own & set(dirs))


def cases_for(version, candidates):
    out = []
    for tool, dirs in sorted(candidates.items()):
        variants = list(markers(version, tool))
        if key(version) >= key("2.0.0"):
            # An alias of the same folder listed instead of this tool (getConfiguredTools drops the unlisted one).
            variants += [("alias-listed", f"{a}\n") for a in aliases(candidates, tool)[:1]]
        for label, marker in variants:
            for d in dirs:
                shapes = ["copy"]
                if key(version) >= key("2.0.0") and d.startswith("p:") and not d.startswith("p:.agents/skills"):
                    shapes += ["link", "broken", "text"]
                for shape in shapes:
                    out.append({"tool": tool, "skill": SKILL, "marker": marker, "list": label,
                                "files": [{"dir": d, "shape": shape, "stamp": "case-" + d}]})
        listed = [m for m in markers(version, tool) if m[0] in ("listed", "owner")] or [("none", None)]
        for label, marker in listed:
            for i, a in enumerate(dirs):
                for b in dirs[i + 1:]:
                    out.append({"tool": tool, "skill": SKILL, "marker": marker, "list": label,
                                "files": [{"dir": a, "shape": "copy", "stamp": "case-" + a},
                                          {"dir": b, "shape": "copy", "stamp": "case-" + b}]})
        if key(version) >= key("2.0.0"):
            for d in dirs:
                if not d.startswith("p:") or d.startswith("p:.agents/skills"):
                    continue
                out.append({"tool": tool, "skill": SKILL, "marker": f"{tool} own-files\n", "list": "own-files-router",
                            "files": [{"dir": "p:.agents/skills", "shape": "copy", "stamp": "case-p:.agents/skills"},
                                      {"dir": d, "shape": "copy", "stamp": "router-" + d, "skill": "openspec"}]})
    return out


def main():
    wanted = os.environ.get("CAPTURE_VERSIONS")
    versions = [r for r in RELEASES if not wanted or r in wanted.split(",")]
    scratch = Path(tempfile.mkdtemp(prefix="osp-lookup-")).resolve()
    try:
        # The candidates come from every release, so each is asked about the others' folders too.
        union = {}
        for v in RELEASES:
            for tool, dirs in run(v, "candidates", scratch / ("c-" + v)).items():
                union.setdefault(tool, set()).update(dirs)
        candidates = {t: sorted(d) for t, d in union.items()}
        for v in versions:
            cases = cases_for(v, candidates)
            results = run(v, "verdicts", scratch / ("v-" + v), cases)
            recorded = []
            for c, r in zip(cases, results):
                if r is None:
                    continue  # not a tool of this release
                if r["error"]:
                    sys.exit(f"{v} {c['tool']} {c['files']}: {r['error']}")
                c = dict(c)
                c.pop("skill")
                verdicts = {k: r[k] for k in ("configured", "read", "listed", "explore") if k in r}
                recorded.append({**c, **verdicts})
            pkg = package(v)
            doc = {"cliVersion": v, "skill": SKILL,
                   "sha256": {f: sha(pkg / "dist/core" / f) for f in
                              ("shared/tool-detection.js", "shared/skill-paths.js", "shared-skill-target.js",
                               "config.js")},
                   "candidates": candidates, "cases": recorded}
            text = json.dumps(doc, indent=1, sort_keys=True) + "\n"
            if leaks(text):
                sys.exit(f"{v}: machine paths left: {leaks(text)}")
            write_fixture(FIXTURES / v / "skill-lookup/cases.json", text)
            counted = sum(1 for c in recorded if c["configured"])
            print(f"  {v}: {len(recorded)} cases, {counted} counted")
    finally:
        shutil.rmtree(scratch, ignore_errors=True)


if __name__ == "__main__":
    main()
