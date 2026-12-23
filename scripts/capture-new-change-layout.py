#!/usr/bin/env python3
"""Capture how `openspec new change` completes an incomplete project, per release.

From 1.5.0 `createChange` (dist/utils/change-utils.js) creates `openspec/specs/` and `openspec/changes/archive/`, and
writes `openspec/config.yaml` as `schema: <the root's default schema>` when neither `config.yaml` nor `config.yml`
exists, never the `--schema` given for the change. Earlier releases create only the change folder.

Each case's project is built in a fresh isolated HOME (scripts/lib/openspec_capture.py), `new change demo` runs in it,
and the tree before and after is recorded in src/test/resources/fixtures/cli/<v>/new-change-layout/cases.json:

    {cliVersion, cases: {<case>: {files: {path: text}, folders: [path], argv: [...], run: {exit, stdout, stderr},
                                  after: {files: {path: text}, folders: [path]}}}}

`created:` in `.openspec.yaml` is a date, so `after` keeps that file's keys, not its text.

Cases:
    no-config         openspec/changes/ only: no config, no specs/, no changes/archive/
    no-config-schema  the same plus a project schema `alt` (a copy of spec-driven), and `--schema alt`
    config-yml        openspec/config.yml (`schema: spec-driven`) and openspec/changes/ only
    config-only       openspec/config.yaml (`schema: spec-driven`) only: no changes/, specs/ or changes/archive/
    exists            openspec/changes/demo/ already there, and nothing else: `new change demo` refuses
    refused-name      openspec/changes/ only, and `new change Bad_Name`, which every release refuses
    store             (1.5.0+) the project's openspec/ holds only `config.yaml` with `store: demo`, a store the CLI
                      registers (`store setup`), from which specs/, changes/archive/ and its config are then removed;
                      `after` holds the project's tree and, under `store/`, the store's
    store-config      the same, the store keeping its config (`schema: spec-driven`): only specs/ and changes/archive/
                      are missing

Paths are sanitized to /fixture/demo-project and /fixture/home. Packages come from the shared scratch cache, never npx.

Usage: scripts/capture-new-change-layout.py 1.3.0 1.4.1 1.5.0 1.6.0 2.0.0 2.4.1
"""
import json
import shutil
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "scripts" / "lib"))
from openspec_capture import cli, package, run, sanitize, write_fixture  # noqa: E402

FIXTURES = REPO / "src/test/resources/fixtures/cli"

CASES = {
    "no-config": {"files": {}, "folders": ["openspec/changes"], "argv": ["new", "change", "demo"]},
    "no-config-schema": {"files": {}, "folders": ["openspec/changes"], "schema": "alt",
                         "argv": ["new", "change", "demo", "--schema", "alt"]},
    "config-yml": {"files": {"openspec/config.yml": "schema: spec-driven\n"}, "folders": ["openspec/changes"],
                   "argv": ["new", "change", "demo"]},
    "config-only": {"files": {"openspec/config.yaml": "schema: spec-driven\n"}, "folders": [],
                    "argv": ["new", "change", "demo"]},
    "exists": {"files": {"openspec/changes/demo/proposal.md": "## Why\n\nAlready here.\n"}, "folders": [],
               "argv": ["new", "change", "demo"]},
    "refused-name": {"files": {}, "folders": ["openspec/changes"], "argv": ["new", "change", "Bad_Name"]},
    "store": {"files": {"openspec/config.yaml": "store: demo\n"}, "folders": [], "argv": ["new", "change", "demo"],
              "since": "1.5.0"},
    "store-config": {"files": {"openspec/config.yaml": "store: demo\n"}, "folders": [],
                     "argv": ["new", "change", "demo"], "since": "1.5.0", "storeConfig": "schema: spec-driven\n"},
}


def at_least(version, since):
    return tuple(map(int, version.split("."))) >= tuple(map(int, since.split(".")))


def tree(project, prefix=""):
    """Every file (with its text) and folder under openspec/, but not a copied schema's own files."""
    files, folders = {}, []
    for p in sorted((project / "openspec").rglob("*")):
        rel = prefix + p.relative_to(project).as_posix()
        if rel.startswith("openspec/schemas/"):
            continue
        if rel.startswith(prefix + "openspec/schemas/"):
            continue
        if p.is_dir():
            folders.append(rel)
        elif p.name == ".openspec.yaml":
            files[rel] = "".join(sorted(line.split(":")[0] + ":\n" for line in p.read_text().splitlines() if line))
        else:
            files[rel] = p.read_text()
    return {"files": files, "folders": folders}


def capture(version, tmp):
    cases = {}
    for name, case in CASES.items():
        if case.get("since") and not at_least(version, case["since"]):
            continue
        project, home = tmp / version / name / "demo-project", tmp / version / name / "home"
        home.mkdir(parents=True)
        store = None
        if name.startswith("store"):
            store = tmp / version / name / "stores" / "demo"
            r = run(cli(version) + ["store", "setup", "demo", "--path", str(store), "--no-init-git", "--json"],
                    tmp / version / name, home, check=False)
            if r.returncode != 0:
                sys.exit(f"{version}: store setup failed\n{r.stdout}\n{r.stderr}")
            for gone in ("openspec/specs", "openspec/changes/archive"):
                shutil.rmtree(store / gone, ignore_errors=True)
            for gone in ("openspec/config.yaml", "openspec/config.yml"):
                (store / gone).unlink(missing_ok=True)
            (store / "openspec/changes").mkdir(parents=True, exist_ok=True)
            if case.get("storeConfig"):
                (store / "openspec/config.yaml").write_text(case["storeConfig"])
        for folder in case["folders"]:
            (project / folder).mkdir(parents=True, exist_ok=True)
        for rel, text in case["files"].items():
            (project / rel).parent.mkdir(parents=True, exist_ok=True)
            (project / rel).write_text(text)
        if case.get("schema"):
            shutil.copytree(Path(package(version)) / "schemas" / "spec-driven",
                            project / "openspec" / "schemas" / case["schema"])
            (project / "openspec/schemas" / case["schema"] / "schema.yaml").write_text(
                (project / "openspec/schemas" / case["schema"] / "schema.yaml").read_text()
                .replace("name: spec-driven", "name: " + case["schema"], 1))
        before_store = tree(store, "store/") if store else None
        result = run(cli(version) + case["argv"], project, home, check=False)
        after = tree(project)
        if store:
            st = tree(store, "store/")
            after = {"files": {**after["files"], **st["files"]}, "folders": after["folders"] + st["folders"]}
        out = {"files": case["files"], "folders": case["folders"], "argv": case["argv"],
               "run": {"exit": result.returncode, "stdout": result.stdout, "stderr": result.stderr}, "after": after}
        if before_store:
            out["storeBefore"] = before_store
        text = json.dumps(out)
        if store:
            text = text.replace(str(store.resolve()), "/fixture/store").replace(str(store), "/fixture/store")
        cases[name] = json.loads(sanitize(text, project, home))
        if case.get("schema"):
            cases[name]["projectSchema"] = case["schema"]
    write_fixture(FIXTURES / version / "new-change-layout" / "cases.json",
                  json.dumps({"cliVersion": version, "cases": cases}, indent=1, ensure_ascii=False) + "\n")
    print(version)


def main(versions):
    with tempfile.TemporaryDirectory() as tmp:
        for v in versions:
            capture(v, Path(tmp))


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    main(sys.argv[1:])
