#!/usr/bin/env python3
"""Capture which schema `openspec new change <name>` gives a change when no --schema is passed, in a project with
several schemas, as contract fixtures for the schema selector's default.

Upstream resolves the schema as --schema, then the project config's `schema:`, then the root default (spec-driven):
in `createChange` (`utils/change-utils.js`) before 2.0.0, in `new-change.js` itself from 2.0.0. `readProjectConfig`
keeps `schema:` only when it's a non-empty string, and warns about any other value.

Each layout is one project with a `changes/` folder and three project-local schemas, `alpha-flow`, `beta-flow` and
`zeta-flow` (spec-driven copied under those names into `openspec/schemas/`), so the CLI lists four schemas and the
config can name one that isn't listed first. In it, `openspec schemas --json` (the list the plugin's selector shows),
then `openspec new change <name>` with no flag, then the `.openspec.yaml` it wrote.

Two more layouts add a fourth project schema, `Gamma-flow`, whose capital sorts differently in the CLI's two lists:
the config names an unknown schema (so `new change` prints its `Available:` list) or `Gamma-flow` itself. A third adds
`broken-flow`, whose `schema.yaml` isn't YAML, and names it.

From 1.5.0 two more layouts point to a store `demo` the CLI sets up, whose config names its own schema `store-flow`:
the project's openspec/ holds only a config (so the pointer is followed), naming `beta-flow` beside `store:`, and the
same beside a `changes/` folder (so the pointer is ignored). The change lands in the store, or in the project.

Output, under src/test/resources/fixtures/cli/<version>/new-change-schema/:

    scenarios.json  {version, integrity, layouts: [{name, config, schemas: {exit, stdout}, run: {exit, stdout,
                    stderr}, change_schema, change_yaml, change_in}]}: `config` the config text, a map of file
                    name to text when it isn't one config.yaml, or null when the project has none;
                    `change_schema` the schema the change records, or null when no change was made; `change_yaml`
                    the .openspec.yaml as written, its created date replaced with <DATE>; `change_in` `project`,
                    `store` or null

Machine paths are replaced with <W> (the scratch world), <T> (its parent, home included), <PKG> (the CLI's package) and
<INSTALL> (the install around it). Every run uses an isolated HOME and XDG directories.

Usage: CAPTURE_VERSIONS=1.3.0,1.4.1,1.5.0,1.8.0,1.9.0,1.13.0,2.0.0,2.2.0,2.3.0,2.4.0,2.4.1 scripts/capture-new-change-schema.py
       (releases installed into scratch, never npx)
"""
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent / "lib"))
from openspec_capture import cli, integrity, isolated_env, assert_sanitized, key, package  # noqa: E402

DEFAULT_VERSIONS = "1.3.0,1.4.1,1.5.0,1.8.0,1.9.0,1.13.0,2.0.0,2.2.0,2.3.0,2.4.0,2.4.1"
# zeta-flow sorts after spec-driven, so the list shows whether project schemas come first or all are sorted.
PROJECT_SCHEMAS = ["alpha-flow", "beta-flow", "zeta-flow"]

# (name, config text or None for no config file).
LAYOUTS = [
    ("schema-second", "schema: beta-flow\n"),
    ("schema-last", "schema: zeta-flow\n"),
    ("schema-first", "schema: alpha-flow\n"),
    ("schema-builtin", "schema: spec-driven\n"),
    ("quoted", "schema: \"beta-flow\"\n"),
    ("no-schema-key", "context: A demo project\n"),
    ("no-config", None),
    ("empty-config", ""),
    ("schema-null", "schema:\n"),
    ("schema-empty", "schema: \"\"\n"),
    ("schema-blank", "schema: \" \"\n"),
    ("schema-number", "schema: 3\n"),
    ("schema-list", "schema: [beta-flow]\n"),
    ("schema-unknown", "schema: missing-flow\n"),
    ("schema-trailing-space", "schema: \"beta-flow \"\n"),
    # YAML 1.1 reads these as a boolean, a null or a number; YAML 1.2 (the CLI's parser) as strings or numbers.
    ("schema-yes", "schema: yes\n"),
    ("schema-on", "schema: on\n"),
    ("schema-tilde", "schema: ~\n"),
    ("schema-hex", "schema: 0x10\n"),
    ("schema-map", "schema:\n  name: beta-flow\n"),
    # A root that isn't a mapping.
    ("root-list", "- schema\n- beta-flow\n"),
    ("root-scalar", "beta-flow\n"),
    # config.yml instead of config.yaml, and an unreadable config.yaml beside a good config.yml.
    ("yml-only", {"config.yml": "schema: beta-flow\n"}),
    ("yaml-unparseable-beside-yml", {"config.yaml": "schema: a\nschema: b\n", "config.yml": "schema: beta-flow\n"}),
    ("yaml-and-yml", {"config.yaml": "schema: alpha-flow\n", "config.yml": "schema: beta-flow\n"}),
    # A YAML error: no config is read at all.
    ("unparseable", "schema: beta-flow\nschema: alpha-flow\n"),
    # From 2.3.0 the lifecycle: block is read apart; before, its alias makes the whole config unreadable.
    ("beside-lifecycle", "schema: beta-flow\nlifecycle:\n  actions: *nope\n"),
]
# Layouts with one more project schema, for the order of the CLI's "Available:" list (listSchemas sorts by code unit,
# `schemas --json` by localeCompare): an upper-case name sorts first in one and among the others in the other.
EXTRA_SCHEMA_LAYOUTS = [("mixed-case-unknown", "schema: missing-flow\n", "Gamma-flow"),
                        ("mixed-case-listed", "schema: Gamma-flow\n", "Gamma-flow"),
                        # A project schema whose schema.yaml doesn't parse: `schemas --json` skips it; does new change?
                        ("broken-schema", "schema: broken-flow\n", "broken-flow!")]


class Capture:
    def __init__(self, version):
        self.version = version
        self.argv = cli(version)
        self.tmp = Path(tempfile.mkdtemp(prefix="osp-new-change-schema-"))
        self.w = self.tmp / "w"
        self.home = self.tmp / "home"
        self.w.mkdir()
        self.home.mkdir()
        self.env = isolated_env(self.home)

    def close(self):
        shutil.rmtree(self.tmp, ignore_errors=True)

    def san(self, text):
        pkg = package(self.version)
        install = pkg.parent.parent.parent
        for real, fake in ((pkg, "<PKG>"), (install, "<INSTALL>")):
            for form in sorted({str(real), str(real.resolve())}, key=len, reverse=True):
                text = text.replace(form, fake)
        for form in sorted({str(self.tmp), str(self.tmp.resolve())}, key=len, reverse=True):
            text = text.replace(form + "/w", "<W>").replace(form, "<T>")
        return text

    def run(self, cwd, *args):
        r = subprocess.run(self.argv + list(args), cwd=cwd, env=self.env, capture_output=True, text=True,
                           stdin=subprocess.DEVNULL)
        return {"exit": r.returncode, "stdout": self.san(r.stdout).strip(), "stderr": self.san(r.stderr).strip()}

    def copy_schema(self, openspec, schema):
        target = openspec / "schemas" / schema
        shutil.copytree(package(self.version) / "schemas" / "spec-driven", target)
        yaml = target / "schema.yaml"
        yaml.write_text(yaml.read_text().replace("name: spec-driven", f"name: {schema}", 1))

    def setup_store(self):
        store = self.w / "stores" / "demo"
        r = self.run(self.w, "store", "setup", "demo", "--path", str(store), "--no-init-git", "--json")
        if r["exit"] != 0:
            sys.exit(f"{self.version}: store setup failed\n{r['stdout']}\n{r['stderr']}")
        self.copy_schema(store / "openspec", "store-flow")
        (store / "openspec" / "config.yaml").write_text("schema: store-flow\n")
        (store / "openspec" / "specs").mkdir(parents=True, exist_ok=True)

    def layout(self, name, text, planning=True, extra=None):
        project = self.w / name
        openspec = project / "openspec"
        openspec.mkdir(parents=True)
        if planning:
            (openspec / "changes").mkdir()
        for schema in PROJECT_SCHEMAS + ([extra.rstrip("!")] if extra else []):
            self.copy_schema(openspec, schema)
        if extra and extra.endswith("!"):   # broken: its schema.yaml isn't YAML
            (openspec / "schemas" / extra.rstrip("!") / "schema.yaml").write_text("name: [unclosed\n")
        files = text if isinstance(text, dict) else ({} if text is None else {"config.yaml": text})
        for file, content in files.items():
            (openspec / file).write_text(content)
        schemas = self.run(project, "schemas", "--json")
        change = "add-" + name
        run = self.run(project, "new", "change", change)
        landed, meta = None, None
        for where, folder in (("project", openspec), ("store", self.w / "stores" / "demo" / "openspec")):
            candidate = folder / "changes" / change / ".openspec.yaml"
            if candidate.is_file():
                landed, meta = where, candidate
        change_schema, change_yaml = None, None
        if meta is not None:
            change_yaml = re.sub(r"^created:.*$", "created: <DATE>", meta.read_text(), flags=re.MULTILINE)
            found = re.search(r"^schema:\s*(.+?)\s*$", change_yaml, re.MULTILINE)
            change_schema = found.group(1) if found else None
        return {"name": name, "config": text, "schemas": {"exit": schemas["exit"], "stdout": schemas["stdout"]},
                "run": run, "change_schema": change_schema, "change_yaml": change_yaml, "change_in": landed}

    def build(self):
        layouts = [self.layout(*layout) for layout in LAYOUTS]
        layouts += [self.layout(name, text, extra=extra) for name, text, extra in EXTRA_SCHEMA_LAYOUTS]
        if key(self.version) >= key("1.5.0"):
            self.setup_store()
            layouts.append(self.layout("store-followed", "store: demo\nschema: beta-flow\n", planning=False))
            layouts.append(self.layout("store-ignored", "store: demo\nschema: beta-flow\n"))
        return {"version": self.version, "integrity": integrity(self.version), "layouts": layouts}

    def write(self, data):
        out = REPO / "src/test/resources/fixtures/cli" / self.version / "new-change-schema" / "scenarios.json"
        text = json.dumps(data, indent=2, ensure_ascii=False) + "\n"
        assert_sanitized(out, text)
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(text)
        return out


def main():
    versions = os.environ.get("CAPTURE_VERSION") or os.environ.get("CAPTURE_VERSIONS") or DEFAULT_VERSIONS
    for version in versions.split(","):
        c = Capture(version.strip())
        try:
            out = c.write(c.build())
            print(f"{c.version}: layouts -> {out.relative_to(REPO)}")
        finally:
            c.close()


if __name__ == "__main__":
    main()
