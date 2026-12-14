#!/usr/bin/env python3
"""Capture where the OpenSpec CLI looks on this machine, under each environment that moves it.

From 2.1, the CLI reads machine-wide skills from the folders of the bundled `skills` package (`globalDirectories()` in
`dist/core/global-skills.js`), calls a tool installed on the machine by that package's `detectAgents`, tells the home
folder from a project with `isHomeFolder`, and keeps its config in `getGlobalConfigDir()`. Some of those move with the
environment (CLAUDE_CONFIG_DIR, XDG_CONFIG_HOME, HOME, ...), with the platform, or with which folders exist.

Each case is one node run of the release's own modules, in a fresh scratch folder, with HOME, the XDG folders and every
variable below set only as the case says (CI=1, telemetry off). The node process runs in the project folder, as the CLI
does when the plugin starts it. For each case this records, under fixtures/cli/<version>/machine-homes/<case>.json:

    homedir        os.homedir()
    configDir      getGlobalConfigDir()
    folders        globalDirectories(): agent -> folder
    globalSkills   readGlobalSkills(): the agents and skill names it finds (after the case's files are written)
    detected       detectAgents({cwd: project}): the agents it calls installed
    isHomeFolder   isHomeFolder(project)

Paths are written with placeholders: <scratch> for the case's scratch folder, <account-home> for this account's real
home folder (only a case with HOME unset reaches it, and that case reads nothing there). A relative path stays relative.

`platform` cases set process.platform before the modules load (os.platform() follows; path stays POSIX, and
os.homedir() stays this machine's), so the Windows branches run, with POSIX paths. `pretend` paths are reported as
existing to detectAgents alone, for absolute markers a capture can't create (/etc/codex).

Once per release it also writes machine-homes/package.json: the bundled skills version, the sha256 of the files the
rules live in, and the bundled agent table, so a release that changes them is seen:

    agentTable        getSupportedAgents() as {id, projectSkillsDir, globalSkillsDir, universal}, sorted by id, with the
                      home folder as "~", every variable above unset, an empty home (so a folder chosen by which
                      folders exist, like openclaw's, reads as its default) and this platform (capture on POSIX:
                      reasonix's folder differs on Windows); display names are left out, so a rename is harmless
    agentCount        how many agents the table holds
    agentRulesSha256  the sha256 of the source that decides the folders and the installed check, which no JSON shows:
                      remove.mjs from `const home = homedir();` through the `agents` literal, then the functions
                      detectInstalledAgents, getUniversalAgents and isUniversalAgent

From the newest release it then writes the plugin's two lists, the only writer of both:

    src/main/resources/openspec/machine-skills-folders.txt   globalDirectories(), each folder with what moves it
    src/main/resources/openspec/machine-tool-markers.txt     the tickable markers (skills-scope/machine-markers.json, by
                                                             scripts/capture-skills-scope.py), each with what moves it

Each entry's first column says where it starts, worked out from the cases above, never typed in:

    home                         the home folder (os.homedir())
    configHome                   $XDG_CONFIG_HOME as given when not empty, else <home>/.config
    env:VAR=<default>            $VAR trimmed when not empty, else <home>/<default>
    reasonixHome                 $REASONIX_HOME trimmed when not empty; else on Windows ${APPDATA trimmed, else
                                 <home>/AppData/Roaming}/reasonix; else <home>/.reasonix
    firstExisting:a|b|c          the first of <home>/a, <home>/b, <home>/c that exists, else <home>/a
    envOnly:VAR                  $VAR trimmed, only when not empty (no default)
    absolute                     the path as written

A relative result resolves against the project, the CLI's working directory.

Usage: scripts/capture-machine-homes.py              (2.1.0, 2.1.1, 2.2.0, 2.3.0, 2.4.0 and 2.4.1; CAPTURE_VERSIONS=2.3.0 for one)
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
from openspec_capture import isolated_env, leaks, package, write_fixture  # noqa: E402

FIXTURES = REPO / "src/test/resources/fixtures/cli"
RELEASES = ["2.1.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1"]

# Every variable the rules read, besides HOME and the XDG folders: unset unless a case sets it.
MOVERS = ("CLAUDE_CONFIG_DIR", "AUTOHAND_HOME", "GROK_HOME", "HERMES_HOME", "VIBE_HOME", "REASONIX_HOME", "CODEX_HOME",
          "SARVAM_HOME", "APPDATA", "FLATPAK_XDG_CONFIG_HOME", "USERPROFILE", "XDG_CONFIG_HOME")

SKILL = "openspec-explore/SKILL.md"

# A tool variable and the folder it moves: (variable, skills folder below it or None, the default under home).
TOOL_HOMES = [("CLAUDE_CONFIG_DIR", "skills", ".claude"), ("AUTOHAND_HOME", "skills", ".autohand"),
              ("GROK_HOME", "skills", ".grok"), ("HERMES_HOME", "skills", ".hermes"), ("VIBE_HOME", "skills", ".vibe"),
              ("REASONIX_HOME", "skills", ".reasonix"), ("CODEX_HOME", None, ".codex"), ("SARVAM_HOME", None, ".sarvam")]


def cases():
    """name -> {env, platform, home ('scratch' | 'empty' | 'unset' | 'project'), files, dirs, pretend}."""
    out = {"default": {"files": [f"<home>/.claude/skills/{SKILL}"], "dirs": ["<home>/.claude"]}}
    for var, skills, default in TOOL_HOMES:
        moved = f"<scratch>/moved-{var.lower()}"
        name = var.lower().replace("_", "-")
        out[f"{name}-moved"] = {"env": {var: moved}, "dirs": [moved],
                                "files": [f"{moved}/{skills}/{SKILL}"] if skills else []}
        # The variable set, everything left at the default spot: upstream no longer looks there.
        out[f"{name}-default-only"] = {"env": {var: moved}, "dirs": [f"<home>/{default}"],
                                       "files": [f"<home>/{default}/{skills}/{SKILL}"] if skills else []}
    claude = "<scratch>/moved-claude"
    out["claude-config-dir-padded"] = {"env": {"CLAUDE_CONFIG_DIR": f"  {claude} "}, "dirs": [claude],
                                       "files": [f"{claude}/skills/{SKILL}"]}
    out["claude-config-dir-blank"] = {"env": {"CLAUDE_CONFIG_DIR": "   "}, "dirs": ["<home>/.claude"],
                                      "files": [f"<home>/.claude/skills/{SKILL}"]}
    out["claude-config-dir-empty"] = {"env": {"CLAUDE_CONFIG_DIR": ""}, "dirs": ["<home>/.claude"],
                                      "files": [f"<home>/.claude/skills/{SKILL}"]}
    out["claude-config-dir-relative"] = {"env": {"CLAUDE_CONFIG_DIR": " rel/claude "}, "dirs": ["<project>/rel/claude"],
                                         "files": [f"<project>/rel/claude/skills/{SKILL}"]}
    xdg = "<scratch>/xdg-moved"
    out["xdg-config-home-moved"] = {"env": {"XDG_CONFIG_HOME": xdg}, "dirs": [f"{xdg}/zed"],
                                    "files": [f"{xdg}/goose/skills/{SKILL}"]}
    out["xdg-config-home-spaces"] = {"env": {"XDG_CONFIG_HOME": "  "}, "dirs": ["<project>/  /zed"],
                                     "files": [f"<project>/  /goose/skills/{SKILL}"]}
    out["xdg-config-home-empty"] = {"env": {"XDG_CONFIG_HOME": ""}, "dirs": ["<home>/.config/zed"],
                                    "files": [f"<home>/.config/goose/skills/{SKILL}"]}
    appdata = "<scratch>/appdata"
    out["appdata-zed"] = {"env": {"APPDATA": appdata}, "dirs": [f"{appdata}/Zed"]}
    out["flatpak-zed"] = {"env": {"FLATPAK_XDG_CONFIG_HOME": "<scratch>/flatpak"}, "dirs": ["<scratch>/flatpak/zed"]}
    out["windows-appdata"] = {"platform": "win32", "env": {"APPDATA": appdata},
                              "dirs": [f"{appdata}/reasonix"], "files": [f"{appdata}/reasonix/skills/{SKILL}"]}
    out["windows-no-appdata"] = {"platform": "win32", "dirs": ["<home>/AppData/Roaming/reasonix"],
                                 "files": [f"<home>/AppData/Roaming/reasonix/skills/{SKILL}"]}
    out["windows-reasonix-home"] = {"platform": "win32", "env": {"APPDATA": appdata,
                                                                 "REASONIX_HOME": "<scratch>/moved-reasonix"},
                                    "dirs": ["<scratch>/moved-reasonix"],
                                    "files": [f"<scratch>/moved-reasonix/skills/{SKILL}"]}
    out["openclaw-clawdbot"] = {"dirs": ["<home>/.clawdbot"], "files": [f"<home>/.clawdbot/skills/{SKILL}"]}
    out["openclaw-moltbot"] = {"dirs": ["<home>/.moltbot"], "files": [f"<home>/.moltbot/skills/{SKILL}"]}
    out["openclaw-both"] = {"dirs": ["<home>/.openclaw", "<home>/.clawdbot"],
                            "files": [f"<home>/.clawdbot/skills/{SKILL}"]}
    out["home-and-userprofile-apart"] = {"env": {"USERPROFILE": "<scratch>/profile"},
                                         "files": [f"<scratch>/profile/.agents/skills/{SKILL}",
                                                   f"<home>/.agents/skills/{SKILL}"]}
    out["home-empty"] = {"home": "empty", "files": [f"<project>/.agents/skills/{SKILL}"]}
    out["home-unset"] = {"home": "unset", "read": False}
    out["project-is-home"] = {"home": "project"}
    out["home-is-link-to-project"] = {"home": "link"}
    for path, name in (("/etc/codex", "etc-codex"), ("/Applications/ZCode.app", "zcode-app"),
                       ("/Applications/MiniMax Code.app", "minimax-app")):
        out[f"absolute-{name}"] = {"pretend": [path]}
    return out


PROBE = r"""
import fs from 'node:fs';
import { syncBuiltinESMExports } from 'node:module';
const [skillsUrl, globalSkillsUrl, globalConfigUrl, project, platform, pretendJson, read, configUrl] = process.argv.slice(1);
if (platform) Object.defineProperty(process, 'platform', { value: platform });
const pretend = new Set(JSON.parse(pretendJson));
let pretending = false;
const original = fs.existsSync;
fs.existsSync = (p) => (pretending && pretend.has(String(p))) || original(p);
syncBuiltinESMExports();
const os = (await import('node:os')).default;
const path = (await import('node:path')).default;
const skills = await import(skillsUrl);
const g = await import(globalSkillsUrl);
const c = await import(globalConfigUrl);
// Upstream's globalDirectories() (not exported): the shared folder, then each agent that reads its own at global scope.
const folders = { universal: path.join(os.homedir(), '.agents', 'skills') };
for (const a of skills.getSupportedAgents()) {
  if ((!a.universal || a.id === 'antigravity' || a.id === 'antigravity-cli') && a.globalSkillsDir) folders[a.id] = a.globalSkillsDir;
}
const out = { homedir: os.homedir(), configDir: c.getGlobalConfigDir(), folders, isHomeFolder: g.isHomeFolder(project) };
// installGlobalSkills writes a tool's machine skills to dirs.get(installerAgent(tool).id) ?? dirs.get('universal').
const cfg = await import(configUrl);
out.installer = Object.fromEntries(cfg.AI_TOOLS.filter(t => t.skillsDir || t.globalSkillsDir)
  .map(t => [t.value, cfg.installerAgent(t.value).id]));
if (read === '1') {
  out.globalSkills = await g.readGlobalSkills();
  out.globalSkills.agents.sort(); out.globalSkills.skills.sort();
  pretending = true;
  out.detected = (await skills.detectAgents({ cwd: project })).agents.map(a => a.id).sort();
}
process.stdout.write(JSON.stringify(out));
"""


AGENT_TABLE_PROBE = r"""
const skills = await import(process.argv[1]);
const raw = skills.getSupportedAgents();
for (const a of raw) for (const k of ['id', 'projectSkillsDir', 'globalSkillsDir', 'universal'])
  if (!(k in a)) throw new Error(`agent ${a.id} has no ${k}: the table's shape changed`);
const table = raw.map(a => ({ id: a.id, projectSkillsDir: a.projectSkillsDir,
  globalSkillsDir: a.globalSkillsDir ?? null, universal: a.universal === true }));
table.sort((a, b) => a.id.localeCompare(b.id));
process.stdout.write(JSON.stringify(table));
"""


def agent_table(skills_dir):
    """The bundled agent table, under a scratch home with no variable that moves a folder (see AGENT_TABLE_PROBE)."""
    scratch = Path(tempfile.mkdtemp(prefix="osp-agents-")).resolve()
    try:
        env = isolated_env(scratch)
        for var in MOVERS:
            env.pop(var, None)
        result = subprocess.run(["node", "--input-type=module", "-e", AGENT_TABLE_PROBE, "--",
                                 (skills_dir / "dist/index.mjs").as_uri()],
                                cwd=scratch, env=env, check=True, capture_output=True, text=True)
        table = json.loads(result.stdout.replace(str(scratch), "~"))
    finally:
        shutil.rmtree(scratch, ignore_errors=True)
    for agent in table:
        # A misspelled field would hash a stable column of nulls: refuse a table that lost what it is for.
        if not agent.get("id") or not agent.get("projectSkillsDir"):
            sys.exit(f"agent table entry without id or projectSkillsDir: {agent}")
    return table


def agent_rules_source(remove_mjs):
    """The source that decides the agents' folders and the installed check (see the module docstring)."""
    lines = remove_mjs.read_text(encoding="utf-8").splitlines()

    def block(start_marker, end_line):
        start = next(i for i, l in enumerate(lines) if l.startswith(start_marker))
        if lines[start].rstrip().endswith(end_line):
            sys.exit(f"{remove_mjs}: {start_marker!r} is one line; the span finder expects a block")
        end = next(i for i in range(start + 1, len(lines)) if lines[i] == end_line)
        return start, end

    home = next(i for i, l in enumerate(lines) if l.startswith("const home = homedir();"))
    _, agents_end = block("const agents = {", "};")
    parts = ["\n".join(lines[home:agents_end + 1])]
    for fn in ("async function detectInstalledAgents(", "function getUniversalAgents(", "function isUniversalAgent("):
        start, end = block(fn, "}")
        parts.append("\n".join(lines[start:end + 1]))
    return "\n\n".join(parts) + "\n"


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def run_case(pkg, name, case):
    scratch = Path(tempfile.mkdtemp(prefix="osp-homes-")).resolve()
    try:
        home, project = scratch / "home", scratch / "project"
        home.mkdir()
        project.mkdir()
        mode = case.get("home", "scratch")
        if mode == "project":
            home = project
        elif mode == "link":
            shutil.rmtree(home)
            home.symlink_to(project)
        sub = lambda s: (s.replace("<scratch>", str(scratch)).replace("<home>", str(home))  # noqa: E731
                         .replace("<project>", str(project)))
        for d in case.get("dirs", []):
            Path(sub(d)).mkdir(parents=True, exist_ok=True)
        for f in case.get("files", []):
            p = Path(sub(f))
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text("---\nname: openspec-explore\ndescription: x\n---\n")
        env = isolated_env(home)
        for var in MOVERS:
            env.pop(var, None)
        env["XDG_CONFIG_HOME"] = ""  # set below, or dropped: the default unless a case says otherwise
        env.pop("XDG_CONFIG_HOME")
        for var, value in case.get("env", {}).items():
            env[var] = sub(value)
        if mode == "empty":
            env["HOME"] = ""
        elif mode == "unset":
            env.pop("HOME", None)
        skills = pkg.parent.parent / "skills/dist/index.mjs"
        core = pkg / "dist/core"
        result = subprocess.run(["node", "--input-type=module", "-e", PROBE, "--", skills.as_uri(),
                                 (core / "global-skills.js").as_uri(), (core / "global-config.js").as_uri(),
                                 str(project), case.get("platform", ""), json.dumps(case.get("pretend", [])),
                                 "0" if case.get("read") is False else "1", (core / "config.js").as_uri()],
                                cwd=project, env=env, check=True, capture_output=True, text=True)
        text = json.dumps(json.loads(result.stdout), indent=2, sort_keys=True)
        text = text.replace(str(scratch), "<scratch>")
        account = str(Path.home())
        text = text.replace(account, "<account-home>")
        record = {"case": {k: v for k, v in case.items()}, "result": json.loads(text)}
        return record
    finally:
        shutil.rmtree(scratch, ignore_errors=True)


def capture(version):
    pkg = package(version)
    skills_dir = pkg.parent.parent / "skills"
    out = FIXTURES / version / "machine-homes"
    files = {"skills/dist/_chunks/remove.mjs": skills_dir / "dist/_chunks/remove.mjs",
             "skills/dist/_chunks/libs/xdg-basedir.mjs": skills_dir / "dist/_chunks/libs/xdg-basedir.mjs",
             "dist/core/global-skills.js": pkg / "dist/core/global-skills.js",
             "dist/core/global-config.js": pkg / "dist/core/global-config.js"}
    meta = {"cliVersion": version,
            "skillsPackage": json.loads((skills_dir / "package.json").read_text())["version"],
            "sha256": {k: sha(p) for k, p in files.items()}}
    table = agent_table(skills_dir)
    meta["agentCount"] = len(table)
    meta["agentRulesSha256"] = hashlib.sha256(
        agent_rules_source(files["skills/dist/_chunks/remove.mjs"]).encode()).hexdigest()
    meta["agentTable"] = table
    write_fixture(out / "package.json", json.dumps(meta, indent=2) + "\n")
    for name, case in cases().items():
        record = run_case(pkg, name, case)
        text = json.dumps(record, indent=2, sort_keys=True) + "\n"
        found = leaks(text)
        if found:
            sys.exit(f"{version} {name}: machine paths left: {found}")
        write_fixture(out / f"{name}.json", text)
        r = record["result"]
        print(f"  {version} {name}: home={r['homedir']!r} skills={r.get('globalSkills', {}).get('agents')} "
              f"detected={len(r.get('detected', []))}")


FOLDERS = REPO / "src/main/resources/openspec/machine-skills-folders.txt"
MARKERS = REPO / "src/main/resources/openspec/machine-tool-markers.txt"
HEADER = ("# Each line's first column says where it starts (scripts/capture-machine-homes.py explains each form):\n"
          "# home, configHome, env:VAR=<default>, reasonixHome, firstExisting:a|b|c, envOnly:VAR, absolute,\n"
          "# and for the markers only project (the CLI's working directory) and projectDependency:<name> (the project,\n"
          "# whose package.json must also list <name> in dependencies or devDependencies).\n")


def result(version, name):
    return json.loads((FIXTURES / version / "machine-homes" / f"{name}.json").read_text())["result"]


def roots(version):
    """Each agent's folder root as the cases move it: agent -> the root form, worked out from the captures."""
    home, cfg = "<scratch>/home", "<scratch>/home/.config"
    default = result(version, "default")["folders"]
    forms = {}
    for agent, folder in default.items():
        if folder.startswith(cfg + "/") and \
                result(version, "xdg-config-home-moved")["folders"][agent].startswith("<scratch>/xdg-moved/"):
            forms[agent] = ("configHome", folder[len(cfg) + 1:])
            continue  # a folder under ~/.config that XDG_CONFIG_HOME doesn't move (Crush, Kimchi) is a home path
        if not folder.startswith(home + "/"):
            sys.exit(f"{agent}: {folder} is under neither home nor the config home")
        rel = folder[len(home) + 1:]
        form = None
        for var, _, root in TOOL_HOMES:
            moved = result(version, var.lower().replace("_", "-") + "-moved")["folders"][agent]
            target = f"<scratch>/moved-{var.lower()}"
            if moved.startswith(target + "/"):
                if form or not rel.startswith(root + "/"):
                    sys.exit(f"{agent}: {var} moves it, but {rel} isn't under {root}")
                form = ("reasonixHome" if var == "REASONIX_HOME" else f"env:{var}={root}", moved[len(target) + 1:])
        if agent == "reasonix":
            win = result(version, "windows-appdata")["folders"][agent]
            if form != ("reasonixHome", "skills") or win != "<scratch>/appdata/reasonix/skills":
                sys.exit(f"reasonix: the Windows folder is {win}, form {form}")
        alt = result(version, "openclaw-clawdbot")["folders"][agent]
        if alt != folder:
            if alt != "<scratch>/home/.clawdbot/skills" or \
                    result(version, "openclaw-moltbot")["folders"][agent] != "<scratch>/home/.moltbot/skills":
                sys.exit(f"{agent}: moves with an existing folder other than OpenClaw's")
            form = ("firstExisting:.openclaw|.clawdbot|.moltbot", "skills")
        forms[agent] = form or ("home", rel)
    return forms


def write_lists(version):
    forms = roots(version)
    # Which tools read each folder: installGlobalSkills' dirs.get(installerAgent(tool).id) ?? dirs.get('universal').
    installer = result(version, "default")["installer"]
    readers = {}
    for tool, agent in sorted(installer.items()):
        readers.setdefault(forms[agent] if agent in forms else forms["universal"], []).append(tool)
    folders = sorted("\t".join(form) + "\t" + ",".join(readers.get(form, [])) for form in set(forms.values()))
    write_fixture(FOLDERS, "# The folders the OpenSpec CLI reads machine-wide OpenSpec skills from (2.1+ "
                  "global-skills.js globalDirectories()).\n# Written by scripts/capture-machine-homes.py from CLI "
                  + version + "; do not edit.\n" + HEADER + "# base<TAB>path<TAB>the tools whose machine skills are installed there (empty: none).\n"
                  + "\n".join(folders) + "\n")

    doc = json.loads((FIXTURES / version / "skills-scope/machine-markers.json").read_text())
    tools_of = {}
    for e in doc["entries"]:
        for a in e.get("agents", []):
            tools_of.setdefault(a, set()).update(e.get("tools", []))
    lines = []
    for e in doc["entries"]:
        if not e["tickable"]:
            continue
        base, path = e["base"], e["path"]
        agents = e["agents"]
        if base == "cwd":
            # A project path the installer also checks (the init picker runs it in the project): `project`, or with
            # the package.json dependency its check also needs.
            base = f"projectDependency:{e['requiresDependency']}" if e.get("requiresDependency") else "project"
        for var, _, root in TOOL_HOMES:
            name = var.lower().replace("_", "-")
            if base == "home" and path == root:
                moved, stays = result(version, f"{name}-moved"), result(version, f"{name}-default-only")
                if not set(agents) <= set(moved["detected"]) or set(agents) & set(stays["detected"]):
                    sys.exit(f"{path}: {var} doesn't move the marker of {agents}")
                base, path = ("reasonixHome" if var == "REASONIX_HOME" else f"env:{var}={root}"), "."
        lines.append(f"{base}\t{path}\t{','.join(e['tools'])}")
    for var, folder, case in (("APPDATA", "Zed", "appdata-zed"), ("FLATPAK_XDG_CONFIG_HOME", "zed", "flatpak-zed")):
        detected = result(version, case)["detected"]
        if detected != ["zed"]:
            sys.exit(f"{case}: detected {detected}")
        lines.append(f"envOnly:{var}\t{folder}\t{','.join(sorted(tools_of['zed']))}")
    for path, case in (("/etc/codex", "absolute-etc-codex"), ("/Applications/ZCode.app", "absolute-zcode-app"),
                       ("/Applications/MiniMax Code.app", "absolute-minimax-app")):
        detected = result(version, case)["detected"]
        if len(detected) != 1 or detected[0] not in tools_of:
            sys.exit(f"{case}: detected {detected}")
        lines.append(f"absolute\t{path}\t{','.join(sorted(tools_of[detected[0]]))}")
    write_fixture(MARKERS, "# Paths the OpenSpec CLI's skills installer checks to call a tool installed on this machine.\n"
                  f"# Written by scripts/capture-machine-homes.py from CLI {version} (skills {doc['skillsPackage']}); "
                  "do not edit.\n" + HEADER + "# base<TAB>path<TAB>tool ids. A path of . is the base itself.\n"
                  + "\n".join(lines) + "\n")
    print(f"  {version}: {len(folders)} folders, {len(lines)} markers written")


def main():
    wanted = os.environ.get("CAPTURE_VERSIONS")
    for v in [r for r in RELEASES if not wanted or r in wanted.split(",")]:
        print(v)
        capture(v)
    write_lists(RELEASES[-1])


if __name__ == "__main__":
    main()
