#!/usr/bin/env python3
"""Capture which config sets a run's schema when a project's openspec/config.yaml has no `schema:` and does have a
`store:` key, as contract fixtures for the config inspection's missing-schema advisory.

The CLI follows `store:` only from an openspec/ folder with no planning shape (no specs/ or changes/:
`root-selection.js` `classifyOpenSpecDir`); there the store's own config sets the schema, and a pointer it can't read
stops the run (`invalid_store_pointer`). Beside a planning shape the pointer is ignored, and the local config's missing
schema defaults to spec-driven. Separately, `readProjectConfig` drops a `store:` it can't use with a warning (a
non-string before 2.4.0; from 2.4.0 anything `parseStoreDeclaration` refuses).

Each layout is one project whose config holds no usable schema (six hold a `schema:` key: three the CLI can't use,
which it warns about and defaults, one naming the store's schema, which no project-local schema backs, and three with
an empty schema beside a pointer). In it, `openspec new change <name>`, then
`openspec status --change <name> --json`, then `openspec doctor` (from 1.5.0) and `openspec update`, which read the
project's own config even where the root is a store; afterwards, whether the change folder is the project's own or the
store's.
The store `demo` is set up by the CLI itself; its config names its own schema `store-flow`
(spec-driven copied under that name into the store's `openspec/schemas/`), so `status` says `store-flow` for a run the
store governs and `spec-driven` for one that defaulted. Releases before 1.5.0 have no
stores: `store:` there is an unknown key.

Output, under src/test/resources/fixtures/cli/<version>/config-schema-default/:

    scenarios.json  {version, integrity, layouts: [{name, config, planning, runs: [{args, exit, stdout, stderr}],
                    change_in}]}: `config` the project's config text, `planning` the folder made beside it (`changes`,
                    `specs`, either with `+metadata` when it holds `.openspec-store/store.yaml`, or null), `change_in` where the new change landed (`project`, `store` or null)

Machine paths are replaced with <W> (the scratch world), <T> (its parent, home included), <PKG> (the CLI's package) and <INSTALL>
(the install around it). Every run uses an isolated HOME and XDG directories.

Usage: CAPTURE_VERSIONS=1.3.0,1.5.0,1.13.0,1.13.1,2.2.0,2.3.0,2.4.0,2.4.1 scripts/capture-config-schema-default.py
       (releases installed into scratch, never npx)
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
from openspec_capture import cli, integrity, isolated_env, assert_sanitized, key, package  # noqa: E402

DEFAULT_VERSIONS = "1.3.0,1.5.0,1.13.0,1.13.1,2.2.0,2.3.0,2.4.0,2.4.1"

# (name, config text, planning folder or None). No config here has a schema.
POINTERS = [
    ("string", "store: demo\n"),
    ("string-unregistered", "store: ghost\n"),
    ("map", "store:\n  id: demo\n"),
    ("map-dedicated", "store:\n  id: demo\n  checkout: dedicated\n"),
    ("map-unknown-key", "store:\n  id: demo\n  extra: 1\n"),
    ("number", "store: 42\n"),
    ("list", "store: [a, b]\n"),
    ("null", "store:\n"),
    ("empty-string", "store: \"\"\n"),
    # The 2.4.0 map form's other edges (project-config.js parseStoreDeclaration): a shared checkout is accepted;
    # another checkout, an empty one, a non-string id and a missing id are refused.
    ("map-shared", "store:\n  id: demo\n  checkout: shared\n"),
    ("map-checkout-other", "store:\n  id: demo\n  checkout: other\n"),
    ("map-checkout-empty", "store:\n  id: demo\n  checkout:\n"),
    ("map-id-number", "store:\n  id: 42\n"),
    ("map-no-id", "store:\n  checkout: shared\n"),
    # From 2.3.0 the pointer is read without the lifecycle: block; before, the alias makes the config unreadable.
    ("beside-lifecycle", "store: demo\nlifecycle:\n  actions: *nope\n"),
]
LAYOUTS = [("no-store-changes", "context: A demo project\n", "changes"),
           ("no-store-config-only", "context: A demo project\n", None)]
for name, text in POINTERS:
    LAYOUTS += [(f"{name}-changes", text, "changes"), (f"{name}-specs", text, "specs"), (f"{name}-config-only", text, None)]
# A specs/ or changes/ folder holding store metadata: planning before 1.13.1, a store kept at that path from it.
LAYOUTS += [("string-specs-store-metadata", "store: demo\n", "specs+metadata"),
            ("string-changes-store-metadata", "store: demo\n", "changes+metadata"),
            # A refused value there: a store from 1.13.1, so the run stops on it as in a config-only folder.
            ("number-specs-store-metadata", "store: 42\n", "specs+metadata"),
            # A config the CLI can't parse, with no store: key: doctor still reports an unusable pointer.
            ("unparseable-no-store-changes", "context: a\ncontext: b\n", "changes")]
# A schema: key the CLI can't use (it warns and defaults), with no store:.
LAYOUTS += [("schema-null-changes", "schema:\n", "changes"),
            ("schema-empty-changes", "schema: \"\"\n", "changes"),
            ("schema-number-changes", "schema: 3\n", "changes"),
            ("schema-store-flow-changes", "schema: store-flow\n", "changes"),
            # Beside a pointer the CLI follows: is the local config still read, and its schema warned about?
            ("schema-empty-pointer-config-only", "schema: \"\"\nstore: demo\n", None),
            ("schema-empty-pointer-changes", "schema: \"\"\nstore: demo\n", "changes"),
            ("schema-empty-bad-pointer-config-only", "schema: \"\"\nstore: 42\n", None)]


class Capture:
    def __init__(self, version):
        self.version = version
        self.argv = cli(version)
        self.tmp = Path(tempfile.mkdtemp(prefix="osp-schema-default-"))
        self.w = self.tmp / "w"
        self.home = self.tmp / "home"
        self.w.mkdir()
        self.home.mkdir()
        self.env = isolated_env(self.home)

    def close(self):
        shutil.rmtree(self.tmp, ignore_errors=True)

    def san(self, text):
        # The package, then the install around it (a Node stack trace names its other modules).
        pkg = package(self.version)
        install = pkg.parent.parent.parent
        for real, fake in ((pkg, "<PKG>"), (install, "<INSTALL>")):
            for form in sorted({str(real), str(real.resolve())}, key=len, reverse=True):
                text = text.replace(form, fake)
        for form in sorted({str(self.tmp), str(self.tmp.resolve())}, key=len, reverse=True):
            text = text.replace(form + "/w", "<W>").replace(form, "<T>")
        return text

    def run(self, cwd, *args):
        return subprocess.run(self.argv + list(args), cwd=cwd, env=self.env, capture_output=True, text=True,
                              stdin=subprocess.DEVNULL)

    def has_stores(self):
        return key(self.version) >= key("1.5.0")

    def setup_store(self):
        if not self.has_stores():
            return
        store = self.w / "stores" / "demo"
        r = self.run(self.w, "store", "setup", "demo", "--path", str(store), "--no-init-git", "--json")
        if r.returncode != 0:
            sys.exit(f"{self.version}: store setup failed\n{r.stdout}\n{r.stderr}")
        # The store's own schema, a copy of spec-driven under another name, so a run the store governs says so.
        flow = store / "openspec" / "schemas" / "store-flow"
        shutil.copytree(package(self.version) / "schemas" / "spec-driven", flow)
        schema = flow / "schema.yaml"
        schema.write_text(schema.read_text().replace("name: spec-driven", "name: store-flow", 1))
        (store / "openspec" / "config.yaml").write_text("schema: store-flow\n")
        (store / "openspec" / "specs").mkdir(parents=True, exist_ok=True)

    def layout(self, name, text, planning):
        project = self.w / name
        (project / "openspec").mkdir(parents=True)
        (project / "openspec" / "config.yaml").write_text(text)
        if planning:
            folder, _, metadata = planning.partition("+")
            (project / "openspec" / folder).mkdir()
            if metadata:
                marker = project / "openspec" / folder / ".openspec-store"
                marker.mkdir()
                (marker / "store.yaml").write_text("version: 1\nid: demo\n")
        change = "add-" + name
        runs = []
        # doctor (from 1.5.0) and update read the project's own config even where the root is a store.
        extra = ([["doctor"]] if self.has_stores() else []) + [["update"]]
        for args in [["new", "change", change], ["status", "--change", change, "--json"]] + extra:
            r = self.run(project, *args)
            runs.append({"args": args, "exit": r.returncode, "stdout": self.san(r.stdout).strip(),
                         "stderr": self.san(r.stderr).strip()})
        if (project / "openspec" / "changes" / change).is_dir():
            landed = "project"
        elif (self.w / "stores" / "demo" / "openspec" / "changes" / change).is_dir():
            landed = "store"
        else:
            landed = None
        return {"name": name, "config": text, "planning": planning, "runs": runs, "change_in": landed}

    def build(self):
        self.setup_store()
        return {"version": self.version, "integrity": integrity(self.version),
                "layouts": [self.layout(*layout) for layout in LAYOUTS]}

    def write(self, data):
        out = REPO / "src/test/resources/fixtures/cli" / self.version / "config-schema-default" / "scenarios.json"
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
            print(f"{c.version}: {len(LAYOUTS)} layouts -> {out.relative_to(REPO)}")
        finally:
            c.close()


if __name__ == "__main__":
    main()
