#!/usr/bin/env python3
"""Capture where each OpenSpec release puts its global data directory, under each environment that moves it.

Upstream's `getGlobalDataDir` (`dist/core/global-config.js`) picks `$XDG_DATA_HOME/openspec`, else on Windows
`%LOCALAPPDATA%/openspec` or `<home>/AppData/Local/openspec`, else `<home>/.local/share/openspec`. The plugin ports that
rule (`CliMachineEnvironment.globalDataDir`); this records the release's own answer for each case, so the port is
compared with it rather than with a reading of the source.

Each case (30 of them) is one node run of the release's `dist/core/global-config.js`, with synthetic inputs (no machine path):
    options    from 1.4.0, `getGlobalDataDir({env, platform, homedir})`: the rule on that platform, with its own joins
               (`path.win32` on win32 gives real Windows strings on any host). 1.3.0 takes no options: null.
    defaults   `getGlobalDataDir()` with process.env set to the case's variables plus HOME, and process.platform set
               to the case's platform before the module loads, as a real run calls it. On 1.3.0 `path.join` stays the
               host's (POSIX), so its win32 answer shows which branch was taken, not Windows separators.
Results are strings as upstream returns them: a relative one stays relative.
Once per release it also writes the sha256 of the function's source, so a release that changes it is seen.

Writes fixtures/cli/<version>/global-data-dir/cases.json. Packages come from the shared scratch cache, never npx.
Usage: scripts/capture-global-data-dir.py 1.3.0 1.4.0 ... 2.4.1
"""
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "scripts" / "lib"))
from openspec_capture import package, write_fixture  # noqa: E402

FIXTURES = REPO / "src/test/resources/fixtures/cli"
POSIX_HOME = "/home/me"
WIN_HOME = "C:\\Users\\Me"

# name -> (platform, env, home)
CASES = {
    "posix-default": ("linux", {}, POSIX_HOME),
    "posix-xdg-set": ("linux", {"XDG_DATA_HOME": "/data/xdg"}, POSIX_HOME),
    "posix-xdg-empty": ("linux", {"XDG_DATA_HOME": ""}, POSIX_HOME),
    "posix-xdg-spaces": ("linux", {"XDG_DATA_HOME": "  "}, POSIX_HOME),
    "posix-xdg-trailing-slash": ("linux", {"XDG_DATA_HOME": "/data/xdg/"}, POSIX_HOME),
    "posix-xdg-dotdot": ("linux", {"XDG_DATA_HOME": "/data/a/../xdg//b"}, POSIX_HOME),
    "posix-xdg-relative": ("linux", {"XDG_DATA_HOME": "rel/data"}, POSIX_HOME),
    "posix-xdg-leading-dotdot": ("linux", {"XDG_DATA_HOME": "../data"}, POSIX_HOME),
    "posix-xdg-double-slash": ("linux", {"XDG_DATA_HOME": "//data"}, POSIX_HOME),
    "posix-home-empty": ("linux", {}, ""),
    "posix-localappdata-ignored": ("linux", {"LOCALAPPDATA": "/lad"}, POSIX_HOME),
    "darwin-default": ("darwin", {}, "/Users/me"),
    "win-lad-set": ("win32", {"LOCALAPPDATA": "C:\\Users\\Me\\AppData\\Local"}, WIN_HOME),
    "win-lad-empty": ("win32", {"LOCALAPPDATA": ""}, WIN_HOME),
    "win-lad-unset": ("win32", {}, WIN_HOME),
    "win-lad-spaces": ("win32", {"LOCALAPPDATA": " "}, WIN_HOME),
    "win-lad-forward-slashes": ("win32", {"LOCALAPPDATA": "C:/Users/Me/AppData/Local"}, WIN_HOME),
    "win-lad-trailing-separator": ("win32", {"LOCALAPPDATA": "D:\\Local\\"}, WIN_HOME),
    "win-lad-dotdot": ("win32", {"LOCALAPPDATA": "D:\\a\\..\\Local"}, WIN_HOME),
    "win-lad-unc": ("win32", {"LOCALAPPDATA": "\\\\server\\share\\Local"}, WIN_HOME),
    "win-lad-three-backslashes": ("win32", {"LOCALAPPDATA": "\\\\\\server\\share\\Local"}, WIN_HOME),
    "win-lad-unc-no-share": ("win32", {"LOCALAPPDATA": "\\\\server"}, WIN_HOME),
    "win-lad-drive-relative": ("win32", {"LOCALAPPDATA": "C:Local"}, WIN_HOME),
    "win-lad-relative-dotdot": ("win32", {"LOCALAPPDATA": "..\\Local"}, WIN_HOME),
    "win-xdg-over-lad": ("win32", {"XDG_DATA_HOME": "D:\\xdg", "LOCALAPPDATA": "C:\\lad"}, WIN_HOME),
    "win-xdg-posix-path": ("win32", {"XDG_DATA_HOME": "/data/xdg"}, WIN_HOME),
    "win-xdg-empty": ("win32", {"XDG_DATA_HOME": "", "LOCALAPPDATA": "C:\\lad"}, WIN_HOME),
    "win-home-empty": ("win32", {}, ""),
    "win-home-forward-slashes": ("win32", {}, "C:/Users/Me"),
    "win-home-backslash": ("win32", {}, "\\"),
    "win-home-forward-slash": ("win32", {}, "/"),
    "win-lad-double-slash-only": ("win32", {"LOCALAPPDATA": "//"}, WIN_HOME),
}

PROBE = r"""
const [url, platform, envJson, home] = process.argv.slice(1);
const env = JSON.parse(envJson);
const mode = process.env.PROBE_MODE;
if (mode === 'defaults') {
  for (const k of Object.keys(process.env)) delete process.env[k];
  Object.assign(process.env, env, { HOME: home });
  Object.defineProperty(process, 'platform', { value: platform });
}
const c = await import(url);
let out = null;
if (mode === 'defaults') out = c.getGlobalDataDir();
else if (c.getGlobalDataDir.length > 0 || /options/.test(String(c.getGlobalDataDir)))
  out = c.getGlobalDataDir({ env, platform, homedir: home });
process.stdout.write(JSON.stringify(out));
"""


def probe(config_js, platform, env, home, mode):
    result = subprocess.run([shutil.which("node") or "node", "--input-type=module", "-e", PROBE, "--", config_js.as_uri(), platform,
                             json.dumps(env), home],
                            capture_output=True, text=True, env={"PROBE_MODE": mode, "PATH": os.environ.get("PATH", "")},
                            check=False)
    if result.returncode != 0:
        sys.exit(f"probe failed ({config_js}, {mode}): {result.stderr}")
    return json.loads(result.stdout)


def function_source(config_js):
    text = config_js.read_text()
    match = re.search(r"export function getGlobalDataDir\(.*?\n}\n", text, re.S)
    if not match:
        sys.exit(f"no getGlobalDataDir in {config_js}")
    return match.group(0)


def capture(version):
    config_js = Path(package(version)) / "dist" / "core" / "global-config.js"
    cases = {}
    for name, (platform, env, home) in CASES.items():
        cases[name] = {
            "platform": platform, "env": env, "home": home,
            "options": probe(config_js, platform, env, home, "options"),
            "defaults": probe(config_js, platform, env, home, "defaults"),
        }
    doc = {"version": version,
           "functionSha256": hashlib.sha256(function_source(config_js).encode()).hexdigest(),
           "cases": cases}
    write_fixture(FIXTURES / version / "global-data-dir" / "cases.json", json.dumps(doc, indent=2) + "\n")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    for v in sys.argv[1:]:
        capture(v)
