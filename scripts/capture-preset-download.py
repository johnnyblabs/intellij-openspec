#!/usr/bin/env python3
"""Capture where the real OpenSpec CLI downloads a linked git preset, and what it prints before it does, as contract
fixtures for the plugin's wait on preset downloads.

From 2.4.0 every command that resolves a root first downloads each git commit its config links under `presets` that
isn't on the machine yet (`dist/core/presets/project.js` `prepareLinkedPresets`). The commit lands in
`<data>/presets/<name>-<hash>/<sha>`, and the CLI creates the `<name>-<hash>` folder before it starts Git. Each
scenario here links repos at local addresses that refuse connections, so the capture never goes online: the
download fails at once, and the folder the CLI created names where the commit would have gone.

For each scenario, `openspec --version`, then `openspec list --json` and `openspec list`, run in a fresh project and a
fresh data folder. Each single-link scenario has a `-preplaced` twin whose commit folder, holding a valid preset, is
placed before the runs at the path the CLI chose for it (found by a probe run in a scratch home). Two scenarios put
the links in a registered store's config and run from a project pointing at it with `store: demo`; in the second the
pointing project's config links them too.

Output, under src/test/resources/fixtures/cli/<version>/preset-download/:

    scenarios.json  {version, cli_version, integrity, scenarios: [{name, where, config, links, preplaced, runs: [{args,
                    exit, stdout, stderr}], created_by_version, created}]}: `where` is `project`, `store` or
                    `pointer-too`, `config` the text of the config holding the links (the store's for a store
                    root), `links` the presets list as written, `created_by_version` the folders under
                    presets/ after `--version` (a command that resolves no root), `preplaced` the
                    commit folders (relative to the data folder) that held a preset before the runs, `created` every
                    folder under the data folder's presets/ after the runs (relative to the data folder)

Machine paths are replaced with <W>. Every run uses an isolated HOME and XDG directories.

Usage: CAPTURE_VERSION=2.4.1 scripts/capture-preset-download.py   (a release installed into scratch, never npx)
       CAPTURE_VERSIONS=2.3.0,2.4.0,2.4.1 scripts/capture-preset-download.py
"""
import json
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent / "lib"))
from openspec_capture import cli, integrity, isolated_env, assert_sanitized  # noqa: E402

DEFAULT_VERSIONS = "2.3.0,2.4.0,2.4.1"
SHA = "0123456789abcdef0123456789abcdef01234567"
SHA_UPPER = "89ABCDEF0123456789ABCDEF0123456789ABCDEF"
SHA256 = "0123456789abcdef" * 4
# Port 9 (discard) is closed on a development machine, so each fetch is refused at once.
HTTPS = "https://127.0.0.1:9/acme/team-presets.git"

# (name, links, preplaced): each link is {repo, sha, use}; `preplaced` lists the indexes of the links whose commit
# folder is created, with a valid preset in it, before the runs.
SCENARIOS = [
    ("https", [{"repo": HTTPS, "sha": SHA, "use": ["team"]}], []),
    ("https-no-suffix", [{"repo": "https://127.0.0.1:9/acme/team-presets", "sha": SHA, "use": ["team"]}], []),
    ("https-trailing-slash-git", [{"repo": "https://127.0.0.1:9/acme/Team.Presets.git/", "sha": SHA, "use": ["team"]}], []),
    ("https-no-path", [{"repo": "https://127.0.0.1:9", "sha": SHA, "use": ["team"]}], []),
    ("https-odd-chars", [{"repo": "https://127.0.0.1:9/acme/p%40ck+set~v2", "sha": SHA, "use": ["team"]}], []),
    ("https-long-name", [{"repo": "https://127.0.0.1:9/acme/" + "a-very-long-preset-collection-name-that-goes-on", "sha": SHA,
                          "use": ["team"]}], []),
    ("https-padded", [{"repo": "  " + HTTPS + "  ", "sha": SHA, "use": ["team"]}], []),
    # repoNameFromGitUrl gives no name for a last segment of "." or "..", or a path of slashes only: "presets".
    ("https-dot-segment", [{"repo": "https://127.0.0.1:9/acme/..", "sha": SHA, "use": ["team"]}], []),
    ("https-slash-only", [{"repo": "https://127.0.0.1:9//", "sha": SHA, "use": ["team"]}], []),
    ("ssh-scheme", [{"repo": "ssh://git@127.0.0.1:9/acme/team_presets.v2.git", "sha": SHA, "use": ["team"]}], []),
    ("ssh-short", [{"repo": "git@127.0.0.1:acme/short-presets.git", "sha": SHA, "use": ["team"]}], []),
    ("sha-uppercase", [{"repo": HTTPS, "sha": SHA_UPPER, "use": ["team"]}], []),
    ("sha256", [{"repo": HTTPS, "sha": SHA256, "use": ["team"]}], []),
    ("short-sha-refused", [{"repo": HTTPS, "sha": "0123456", "use": ["team"]}], []),
    # JavaScript's /[^\w.-]/g, without the u flag, replaces each UTF-16 unit: the emoji becomes two dashes.
    ("https-non-ascii", [{"repo": "https://127.0.0.1:9/acme/pr\u00e9s\u00e9ts-\U0001F600", "sha": SHA, "use": ["team"]}], []),
    ("uppercase-scheme-refused", [{"repo": "HTTPS://127.0.0.1:9/acme/team-presets.git", "sha": SHA, "use": ["team"]}], []),
    # Links download in order, and the first failure stops the run: only the first link's folder is made.
    ("two-pending", [{"repo": HTTPS, "sha": SHA, "use": ["team"]},
                     {"repo": "https://127.0.0.1:9/acme/other-presets.git", "sha": SHA, "use": ["other"]}], []),
    ("preplaced", [{"repo": HTTPS, "sha": SHA, "use": ["team"]}], [0]),
    # Placed at the lowercased sha: the run finds it, so the CLI lowercases the sha it links.
    ("preplaced-uppercase-sha", [{"repo": HTTPS, "sha": SHA_UPPER, "use": ["team"]}], [0]),
    ("preplaced-and-pending", [{"repo": HTTPS, "sha": SHA, "use": ["team"]},
                               {"repo": "https://127.0.0.1:9/acme/other-presets.git", "sha": SHA, "use": ["other"]}], [0]),
]

# A twin of each single-link download scenario with its commit folder placed in advance: a refused download pins only
# the `<name>-<hash>` folder, a placed commit that the run uses pins the whole path, sha included.
SCENARIOS += [(f"{name}-preplaced", links, [0]) for name, links, placed in list(SCENARIOS)
              if len(links) == 1 and not placed and not name.endswith("-refused") and len(links[0]["sha"]) == 40]

# (name, where): the links go in the store's config, a project pointing at it with `store: demo` runs the commands.
# "store" is the CLI reading the store's own presets; "pointer-too" also links them in the pointing project's config.
STORE_SCENARIOS = [("store-root", "store"), ("store-root-pointer-too", "pointer-too")]

CONFIG = "schema: spec-driven\n"

# Every command the plugin's catalog (util/CliFlags) runs, with arguments that let it reach its root, each in a fresh
# project with one pending link: the `presets/` folder appearing means the command downloads linked presets first.
COMMANDS = [
    ["list", "--json"], ["list", "--specs", "--json"], ["list"],
    ["validate", "--all", "--json"], ["validate", "demo", "--json"], ["validate", "demo", "--type", "change"],
    ["show", "demo", "--json"], ["show", "demo"],
    ["status", "--change", "demo", "--json"],
    ["instructions", "proposal", "--change", "demo", "--json"], ["instructions", "apply", "--change", "demo", "--json"],
    ["instructions", "archive", "--change", "demo", "--json"],
    ["new", "change", "fresh"],
    ["archive", "demo", "--yes"],
    ["schemas", "--json"], ["templates", "--json"],
    ["schema", "which", "spec-driven", "--json"], ["schema", "validate", "spec-driven", "--json"],
    ["schema", "fork", "spec-driven", "mine"],
    ["config", "list", "--json"],
    ["doctor", "--json"], ["lifecycle", "actions", "--json"],
    ["store", "list", "--json"], ["store", "doctor", "--json"], ["workset", "list", "--json"],
    ["update"], ["init", "--tools", "none"],
    ["schema", "init", "mine2", "--json", "--no-default", "--description", "Mine", "--artifacts", "proposal"],
    ["config", "profile", "core"],
    ["store", "setup", "s2", "--path", "{base}/s2", "--json"], ["store", "register", "{base}/s2", "--yes", "--json"],
    ["store", "unregister", "s2", "--json"], ["store", "remove", "s2", "--yes", "--json"],
    ["workset", "create", "w", "--member", "s2", "--json"], ["workset", "remove", "w", "--yes", "--json"],
]

DEMO_PROPOSAL = "## Why\nA demo change for the capture.\n\n## What Changes\n- Nothing.\n"
DEMO_TASKS = "## 1. Demo\n\n- [ ] 1.1 Nothing\n"


def env_for(home):
    """The capture environment. `GIT_SSH_COMMAND=false` fails every SSH fetch offline and at once: the short SSH form
    can't name a port, so without it a fetch would reach whatever listens on port 22."""
    return isolated_env(home, GIT_SSH_COMMAND="false")


def yaml_links(links):
    out = ["presets:"]
    for link in links:
        out.append(f"  - repo: {json.dumps(link['repo'], ensure_ascii=False)}")
        out.append(f"    sha: {json.dumps(link['sha'])}")
        out.append(f"    use: [{', '.join(link['use'])}]")
    return "\n".join(out) + "\n"


class Capture:
    def __init__(self, version):
        self.version = version
        self.argv = cli(version)
        self.tmp = Path(tempfile.mkdtemp(prefix="osp-preset-download-"))
        self.w = Path(os.path.realpath(self.tmp))

    def san(self, text):
        for form in sorted({str(self.tmp), str(self.w)}, key=len, reverse=True):
            text = text.replace(form, "<W>")
        return text

    def scenario(self, name, links, preplaced, where="project"):
        base = self.w / name
        home = base / "home"
        project = base / "project"
        home.mkdir(parents=True)
        env = env_for(home)
        data = Path(env["XDG_DATA_HOME"]) / "openspec"
        if where == "project":
            (project / "openspec" / "specs").mkdir(parents=True)
            (project / "openspec" / "changes").mkdir(parents=True)
            (project / "openspec" / "config.yaml").write_text(CONFIG + yaml_links(links))
        else:
            store = base / "stores" / "demo"
            r = subprocess.run(self.argv + ["store", "setup", "demo", "--path", str(store), "--no-init-git", "--json"],
                               cwd=base, env=env, capture_output=True, text=True, stdin=subprocess.DEVNULL, timeout=120)
            if r.returncode != 0:
                sys.exit(f"{self.version}: store setup failed\n{r.stdout}\n{r.stderr}")
            config = store / "openspec" / "config.yaml"
            config.write_text(config.read_text().rstrip("\n") + "\n" + yaml_links(links))
            (project / "openspec").mkdir(parents=True)
            (project / "openspec" / "config.yaml").write_text(
                "store: demo\n" + (yaml_links(links) if where == "pointer-too" else ""))
        version_run = subprocess.run(self.argv + ["--version"], cwd=project, env=env, capture_output=True, text=True,
                                     stdin=subprocess.DEVNULL, timeout=120)
        after_version = sorted(p.name for p in (data / "presets").iterdir()) if (data / "presets").is_dir() else []
        if version_run.returncode != 0:
            sys.exit(f"{self.version}: --version failed in {name}")
        placed = []
        for i in preplaced:
            dir = self.collection_dir(links[i], data)
            if dir is None:
                continue
            (dir / "presets").mkdir(parents=True)
            for use in links[i]["use"]:
                (dir / "presets" / f"{use}.yaml").write_text("schema: spec-driven\n")
            placed.append(dir.relative_to(data).as_posix())
        runs = []
        for args in (["list", "--json"], ["list"]):
            r = subprocess.run(self.argv + args, cwd=project, env=env, capture_output=True, text=True,
                               stdin=subprocess.DEVNULL, timeout=120)
            runs.append({"args": args, "exit": r.returncode, "stdout": self.san(r.stdout), "stderr": self.san(r.stderr)})
        created = []
        presets = data / "presets"
        if presets.is_dir():
            for here, dirnames, _ in os.walk(presets):
                dirnames.sort()
                for d in dirnames:
                    created.append((Path(here) / d).relative_to(data).as_posix())
        config_file = (base / "stores" / "demo" if where != "project" else project) / "openspec" / "config.yaml"
        return {"name": name, "where": where, "config": config_file.read_text(), "links": links, "preplaced": placed,
                "runs": runs,
                "created_by_version": after_version, "created": created}

    def collection_dir(self, link, data):
        """Where the CLI puts `link`'s commit under `data`, found by asking it: a probe in its own scratch home and
        project, with only this link pending, makes the CLI create the commit's parent folder. None when the release
        downloads nothing (before 2.4.0)."""
        probe = Path(tempfile.mkdtemp(prefix="probe-", dir=self.w))
        try:
            (probe / "home").mkdir()
            (probe / "project" / "openspec").mkdir(parents=True)
            (probe / "project" / "openspec" / "config.yaml").write_text(CONFIG + yaml_links([link]))
            env = env_for(probe / "home")
            subprocess.run(self.argv + ["list", "--json"], cwd=probe / "project", env=env, capture_output=True,
                           text=True, stdin=subprocess.DEVNULL, timeout=120)
            presets = Path(env["XDG_DATA_HOME"]) / "openspec" / "presets"
            parents = [p.name for p in presets.iterdir() if p.is_dir()] if presets.is_dir() else []
            if len(parents) > 1:
                sys.exit(f"{self.version}: several presets folders for {link['repo']}: {parents}")
            return data / "presets" / parents[0] / link["sha"].lower() if parents else None
        finally:
            shutil.rmtree(probe, ignore_errors=True)

    def commands(self):
        """Which catalog commands download linked presets before their own work."""
        out = []
        link = [{"repo": HTTPS, "sha": SHA, "use": ["team"]}]
        for i, args in enumerate(COMMANDS):
            base = self.w / f"cmd-{i}"
            home = base / "home"
            project = base / "project"
            home.mkdir(parents=True)
            (project / "openspec" / "specs").mkdir(parents=True)
            change = project / "openspec" / "changes" / "demo"
            change.mkdir(parents=True)
            (change / "proposal.md").write_text(DEMO_PROPOSAL)
            (change / "tasks.md").write_text(DEMO_TASKS)
            (project / "openspec" / "config.yaml").write_text(CONFIG + yaml_links(link))
            env = env_for(home)
            r = subprocess.run(self.argv + [a.replace("{base}", str(base)) for a in args], cwd=project, env=env, capture_output=True, text=True,
                               stdin=subprocess.DEVNULL, timeout=120)
            presets = Path(env["XDG_DATA_HOME"]) / "openspec" / "presets"
            out.append({"args": args, "exit": r.returncode,
                        "downloads": presets.is_dir() and any(presets.iterdir()),
                        "line": "Downloading the preset collection" in r.stderr})
        return out

    def stopped(self):
        """A run stopped part way through a download, as the plugin stops one (the whole process tree, forcibly): a
        server that accepts and never answers holds the fetch open. Records what is left in the collection folder."""
        import signal
        import socket
        import threading
        import time
        server = socket.socket()
        server.bind(("127.0.0.1", 0))
        server.listen()
        held = []
        def hold():
            try:
                while True:
                    held.append(server.accept())
            except OSError:
                pass  # the server closed once the run was stopped

        threading.Thread(target=hold, daemon=True).start()
        base = self.w / "stopped"
        home = base / "home"
        project = base / "project"
        home.mkdir(parents=True)
        (project / "openspec").mkdir(parents=True)
        repo = f"https://127.0.0.1:{server.getsockname()[1]}/acme/slow-presets.git"
        (project / "openspec" / "config.yaml").write_text(CONFIG + yaml_links([{"repo": repo, "sha": SHA, "use": ["team"]}]))
        env = env_for(home)
        presets = Path(env["XDG_DATA_HOME"]) / "openspec" / "presets"
        proc = subprocess.Popen(self.argv + ["list", "--json"], cwd=project, env=env, stdout=subprocess.DEVNULL,
                                stderr=subprocess.DEVNULL, stdin=subprocess.DEVNULL, start_new_session=True)
        deadline = time.time() + 30
        while time.time() < deadline and not held and proc.poll() is None:
            time.sleep(0.1)
        time.sleep(1)
        if proc.poll() is None:  # a release that downloads nothing has already finished
            os.killpg(proc.pid, signal.SIGKILL)
        proc.wait()
        server.close()
        left = []
        if presets.is_dir():
            for collection in sorted(presets.iterdir()):
                for entry in sorted(collection.iterdir()):
                    left.append({"name": ".tmp-<random>" if entry.name.startswith(".tmp-") else entry.name,
                                 "is_dir": entry.is_dir()})
        return {"connected": bool(held), "left": left}

    def build(self):
        out = []
        for name, links, preplaced in SCENARIOS:
            out.append(self.scenario(name, links, preplaced))
        for name, where in STORE_SCENARIOS:
            out.append(self.scenario(name, [{"repo": HTTPS, "sha": SHA, "use": ["team"]}], [], where))
        cli_version = subprocess.run(self.argv + ["--version"], capture_output=True, text=True,
                                     env=env_for(self.w)).stdout.strip()
        return {"version": self.version, "cli_version": cli_version, "integrity": integrity(self.version),
                "scenarios": out, "commands": self.commands(), "stopped": self.stopped()}

    def write(self, data):
        out = REPO / "src/test/resources/fixtures/cli" / self.version / "preset-download" / "scenarios.json"
        text = json.dumps(data, indent=2) + "\n"
        assert_sanitized(out, text)
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(text)
        return out

    def close(self):
        shutil.rmtree(self.tmp, ignore_errors=True)


def main():
    versions = os.environ.get("CAPTURE_VERSION") or os.environ.get("CAPTURE_VERSIONS") or DEFAULT_VERSIONS
    for version in versions.split(","):
        c = Capture(version.strip())
        try:
            out = c.write(c.build())
            print(f"{c.version}: {len(SCENARIOS) + len(STORE_SCENARIOS)} scenarios -> {out.relative_to(REPO)}")
        finally:
            c.close()


if __name__ == "__main__":
    main()
