#!/usr/bin/env python3
"""Capture the fingerprints of every shared skill text each 2.x OpenSpec release can write.

`openspec update` from 2.1 overwrites an edited shared skill in `.agents/skills/` without naming it in its plan, and
upstream's RELEASED_GENERATED_FINGERPRINTS set stops at 1.16.1, so neither the CLI nor the plugin could tell an
unedited 2.x copy from an edited one. This script asks each release's own renderer for its shared SKILL.md texts and
fingerprints each with that release's `fingerprintGeneratedContent` (`dist/core/shared/generated-fingerprint.js`),
which `ReleasedSkillFingerprints.fingerprint` ports:

    2.0.0          `everySkillRendering(dirName, '2.0.0', transformToSharedSkillReferences)` for every skill: its
                   templates hold optional-workflow conditionals, so a skill has one text per set of installed
                   workflows, and this is every one of them
    2.1.0, 2.1.1   `expectedSkillContents(version, workflows)`
    2.2.0+         `expectedSkillFiles(version, workflows)`, the router included (workflow id `router`)

From 2.1 a skill must have one text across workflow sets (all, core, each workflow alone, all but one); a second text
fails the capture. Each release also runs a real `init --tools claude` (with `--scope project` from 2.1.0) in a
scratch project and HOME under the core profile and one with every workflow, and 2.0.0 also under a custom one, and
every shared SKILL.md it
writes must be in the set. It writes:

    src/main/resources/openspec/released-2x-skill-fingerprints.txt
        a header naming the releases, then one 16-hex fingerprint per line, sorted and unique
    src/test/resources/fixtures/cli/<version>/skill-2x/init-texts.json
        {"version", "cases": {"<profile>": {"<skill>": {"text", "fingerprint"}}}}: the real init's texts, so a Java
        test can recompute their fingerprints with the plugin's own normalization

Packages are installed into the shared scratch cache (scripts/lib/openspec_capture.py), never run through `npx`.
2.1.0 installs skills with Git over the network, so it needs both.

Usage: scripts/capture-2x-skill-fingerprints.py 2.0.0 2.1.0 2.1.1 2.2.0
"""
import json
import subprocess
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "scripts" / "lib"))
from openspec_capture import cli, key, package, require_git_and_network, require_runtime, run, write_fixture  # noqa: E402

RESOURCE = REPO / "src/main/resources/openspec/released-2x-skill-fingerprints.txt"
FIXTURES = REPO / "src/test/resources/fixtures/cli"
CUSTOM_200 = ["propose", "explore"]
# Every workflow, as a custom profile: 2.1.0 downloads its skills from the repository at its tag, so its non-core texts
# are checked against the renderer only by a real init of them.
ALL_WORKFLOWS = ["propose", "explore", "new", "continue", "apply", "ff", "sync", "archive", "bulk-archive", "verify",
                 "onboard", "update"]  # a 2.0.0 profile without apply: its explore and propose texts differ from core's

RENDER = r"""
const {pathToFileURL} = await import('node:url');
const [dist, version] = [process.argv[2], process.argv[3]];
const load = (p) => import(pathToFileURL(dist + p).href);
const fp = await load('/core/shared/generated-fingerprint.js');
const prof = await load('/core/profiles.js');
const all = [...prof.ALL_WORKFLOWS];
const out = {};
const add = (skill, text) => (out[skill] ??= new Set()).add(fp.fingerprintGeneratedContent(text));
let mode;
try {
  const gen = await load('/core/shared/skill-generation.js');
  if (typeof gen.everySkillRendering !== 'function') throw new Error('no everySkillRendering');
  const refs = await load('/utils/command-references.js');
  mode = 'every-rendering';
  for (const {dirName} of gen.getSkillTemplates(all))
    for (const text of gen.everySkillRendering(dirName, version, refs.transformToSharedSkillReferences)) add(dirName, text);
} catch (e) {
  if (!String(e.message).includes('everySkillRendering')) throw e;
  const inst = await load('/core/skill-installer.js');
  const sets = [all, [...prof.CORE_WORKFLOWS], ...all.map((w) => [w]), ...all.map((w) => all.filter((x) => x !== w))];
  if (typeof inst.expectedSkillFiles === 'function') {
    mode = 'expected-files';
    for (const ids of sets) for (const [skill, files] of inst.expectedSkillFiles(version, [...ids, 'router']))
      add(skill, files.get('SKILL.md'));
  } else {
    mode = 'expected-contents';
    for (const ids of sets) for (const [skill, text] of inst.expectedSkillContents(version, ids)) add(skill, text);
  }
}
const skills = Object.fromEntries(Object.entries(out).map(([s, v]) => [s, [...v].sort()]));
process.stdout.write(JSON.stringify({mode, skills}));
"""


def render(v, tmp):
    script = Path(tmp) / "render.mjs"
    script.write_text(RENDER)
    out = subprocess.run(["node", str(script), str(Path(package(v)) / "dist"), v],
                         capture_output=True, text=True, check=True)
    return json.loads(out.stdout)


def fingerprints(v, texts, tmp):
    """Each text's fingerprint, by the release's own function."""
    script = Path(tmp) / "fp.mjs"
    script.write_text(
        "const {pathToFileURL} = await import('node:url');\n"
        "const fs = await import('node:fs');\n"
        "const fp = await import(pathToFileURL(process.argv[2] + '/core/shared/generated-fingerprint.js').href);\n"
        "const texts = JSON.parse(fs.readFileSync(0, 'utf8'));\n"
        "process.stdout.write(JSON.stringify(texts.map((t) => fp.fingerprintGeneratedContent(t))));\n")
    out = subprocess.run(["node", str(script), str(Path(package(v)) / "dist")], input=json.dumps(texts),
                         capture_output=True, text=True, check=True)
    return json.loads(out.stdout)


def init_texts(v, profile, tmp):
    """The shared SKILL.md texts a real `init --tools claude` of `v` writes under `profile` (None = core)."""
    root = Path(tempfile.mkdtemp(dir=tmp))
    project, home = root / "project", root / "home"
    project.mkdir()
    home.mkdir()
    if profile is not None:
        run(cli(v) + ["config", "set", "profile", "custom"], project, home)
        run(cli(v) + ["config", "set", "workflows", json.dumps(profile)], project, home)
    scope = ["--scope", "project"] if key(v) >= key("2.1.0") else []
    run(cli(v) + ["init", "--tools", "claude", *scope, "."], project, home)
    shared = project / ".agents" / "skills"
    texts = {d.name: (d / "SKILL.md").read_text() for d in sorted(shared.iterdir())
             if d.is_dir() and d.name.startswith("openspec") and (d / "SKILL.md").is_file()}
    if not texts:
        sys.exit(f"{v}: init wrote no shared skills")
    return texts


def main():
    versions = sys.argv[1:]
    if not versions:
        sys.exit("name the releases, e.g. 2.0.0 2.1.0 2.1.1 2.2.0")
    prints = set()
    for v in versions:
        require_runtime(v)
        if v == "2.1.0":
            require_git_and_network()
        with tempfile.TemporaryDirectory() as tmp:
            rendered = render(v, tmp)
            skills = rendered["skills"]
            if rendered["mode"] != "every-rendering":
                several = {s: f for s, f in skills.items() if len(f) > 1}
                if several:
                    sys.exit(f"{v}: a skill has more than one text across workflow sets: {sorted(several)}")
            known = {f for fs in skills.values() for f in fs}
            cases = {"core": init_texts(v, None, tmp), "all": init_texts(v, ALL_WORKFLOWS, tmp)}
            if rendered["mode"] == "every-rendering":
                cases["custom-" + "-".join(CUSTOM_200)] = init_texts(v, CUSTOM_200, tmp)
            recorded = {}
            for name, texts in cases.items():
                prints_on_disk = fingerprints(v, list(texts.values()), tmp)
                missing = [s for s, f in zip(texts, prints_on_disk) if f not in known]
                if missing:
                    sys.exit(f"{v} {name}: init wrote shared skills the renderer doesn't produce: {missing}")
                recorded[name] = {s: {"text": t, "fingerprint": f}
                                  for (s, t), f in zip(texts.items(), prints_on_disk)}
            write_fixture(FIXTURES / v / "skill-2x" / "init-texts.json",
                          json.dumps({"version": v, "cases": recorded}, indent=2, sort_keys=True) + "\n")
        print(f"{v}: {rendered['mode']}, {len(skills)} skills, {len(known)} texts, init cases {', '.join(cases)}")
        prints |= known
    header = ("# Fingerprints of every shared skill text (.agents/skills/openspec*/SKILL.md) CLI "
              + ", ".join(versions) + " can write,\n"
              "# from each release's own renderer. Upstream's released set stops at 1.16.1.\n"
              "# Generated by scripts/capture-2x-skill-fingerprints.py. Do not edit.\n")
    RESOURCE.write_text(header + "\n".join(sorted(prints)) + "\n")
    print(f"{len(prints)} fingerprints -> {RESOURCE.relative_to(REPO)}")


if __name__ == "__main__":
    main()
