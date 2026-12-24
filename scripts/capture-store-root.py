#!/usr/bin/env python3
"""Capture how the real OpenSpec CLI resolves the OpenSpec root, as contract fixtures for the plugin's resolver.

One scratch "world" holds every layout: a registered store, a project that points at it, a local planning tree that
ignores a pointer, a root in a parent directory, a bare `openspec/`, an unknown and a malformed pointer, a store
whose identity doesn't match its registry entry, an unhealthy store, and stores whose openspec/ lacks or misshapes
specs/, changes/ or changes/archive/ (the health rule changes at 1.6.0). For each scenario this runs
`openspec context --json` from the scenario's directory and records stdout, stderr and the exit code.

Output, under src/test/resources/fixtures/cli/<version>/store-root/:

    world.json       every directory and file of the world (relative to <W>), the XDG directories the CLI used,
                     and the store registry and global config exactly as the CLI wrote them; from 2.4.0 `links`,
                     each directory link (relative to <W>) and its relative target
    scenarios.json   [{name, cwd, phase, default_store, store_flag, context, stderr, exit}]; `phase` names the
                     registry and global config in force for the run (world.json carries one copy of each);
                     `store_flag` is the `--store <id>` the run passed, or null
    bind.json        2.4.0 and later: [{name, cwd, phase, args, result, stderr, exit, binding_before, binding_after}],
                     each `openspec store bind|unbind --json` run and the project's binding file around it
    local-state.json [{name, cwd, args, result, stderr, exit}], `list` and `validate --all` in a planning root
                     holding a checkout in openspec/.local/ (every release), and from 2.4.0 in a project bound to
                     such a checkout: what the CLI counts as the project's specs and changes

From 2.4.0 a `store:` key may be a map, `{id, checkout: shared|dedicated}`, and a dedicated project resolves through
its `openspec/.local/store-checkout.yaml` binding. The map layouts run on every release (older ones refuse the map);
the binding layouts, `store bind`/`unbind` and `--store` runs only on 2.4.0 and later. Each project's binding is
written once and left alone afterwards, so world.json's final tree is the state every context run saw.

Machine paths are replaced with <W>. The world is built in a fresh temp directory under an isolated HOME and XDG
directories, so the real global OpenSpec state is untouched.

Usage: CAPTURE_VERSION=2.1.1 scripts/capture-store-root.py   (a release installed into scratch, never npx)
       CAPTURE_VERSIONS=1.5.0,1.6.0,1.7.0,1.13.0,1.13.1,1.15.0,2.0.0,2.1.0,2.1.1,2.2.0,2.3.0,2.4.0,2.4.1 scripts/capture-store-root.py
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

DEFAULT_VERSIONS = "1.5.0,1.6.0,1.7.0,1.13.0,1.13.1,1.15.0,2.0.0,2.1.0,2.1.1,2.2.0,2.3.0,2.4.0,2.4.1"

SPEC = """# cap-a Specification

## Purpose
Demo capability held in a store.

## Requirements
### Requirement: Demo behaviour
The system SHALL do the demo thing.

#### Scenario: Demo works
- **WHEN** the demo runs
- **THEN** it succeeds
"""


class World:
    def __init__(self, version):
        self.version = version
        self.argv = cli(version)
        self.tmp = Path(tempfile.mkdtemp(prefix="osp-store-root-"))
        self.w = Path(os.path.realpath(self.tmp))
        self.home = self.w / "home"
        self.home.mkdir()
        env = isolated_env(self.home)
        self.config_dir = Path(env["XDG_CONFIG_HOME"])
        self.data_dir = Path(env["XDG_DATA_HOME"])
        self.scenarios = []
        self.binds = []
        self.listings = []
        self.phases = {}

    def rel(self, p):
        return Path(p).relative_to(self.w).as_posix()

    def san(self, text):
        for form in sorted({str(self.tmp), str(self.w)}, key=len, reverse=True):
            text = text.replace(form, "<W>")
        return text

    def run(self, cwd, *args, check=False):
        r = subprocess.run(self.argv + list(args), cwd=cwd, env=isolated_env(self.home), capture_output=True,
                           text=True, stdin=subprocess.DEVNULL)
        if check and r.returncode != 0:
            sys.exit(f"{self.version}: failed: openspec {' '.join(args)}\n{r.stdout}\n{r.stderr}")
        return r

    def write(self, rel, text):
        p = self.w / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text)

    def mkdir(self, rel):
        (self.w / rel).mkdir(parents=True, exist_ok=True)

    @property
    def registry(self):
        return self.data_dir / "openspec" / "stores" / "registry.yaml"

    @property
    def global_config(self):
        return self.config_dir / "openspec" / "config.json"

    def snapshot_phase(self, phase):
        """Record the registry and global config in force for the scenarios of `phase`."""
        read = lambda p: self.san(p.read_text()) if p.is_file() else None  # noqa: E731
        self.phases[phase] = {"registry": read(self.registry), "global_config": read(self.global_config)}

    def parsed(self, stdout):
        out = self.san(stdout)
        try:
            return json.loads(out)
        except ValueError:
            return {"unparsed": out}

    def context(self, name, cwd, phase, default_store=False, store=None):
        args = ["context", "--json"] + (["--store", store] if store else [])
        r = self.run(self.w / cwd, *args)
        self.scenarios.append({"name": name, "cwd": cwd, "phase": phase, "default_store": default_store,
                               "store_flag": store, "context": self.parsed(r.stdout),
                               "stderr": self.san(r.stderr).strip(), "exit": r.returncode})

    def binding_text(self, project):
        f = self.w / project / "openspec" / ".local" / "store-checkout.yaml"
        return self.san(f.read_text()) if f.is_file() else None

    def store_cmd(self, name, cwd, project, phase, *args):
        """`openspec store <args> --json` from `cwd`, with `project`'s binding file before and after."""
        before = self.binding_text(project)
        r = self.run(self.w / cwd, "store", *args, "--json")
        self.binds.append({"name": name, "cwd": cwd, "phase": phase,
                           "args": [self.san(a) for a in args], "result": self.parsed(r.stdout),
                           "stderr": self.san(r.stderr).strip(), "exit": r.returncode,
                           "binding_before": before, "binding_after": self.binding_text(project)})
        return r

    def local_listings(self, cwd):
        self.listing(f"{cwd}-list-specs", cwd, "list", "--specs", "--json")
        self.listing(f"{cwd}-list-changes", cwd, "list", "--json")
        self.listing(f"{cwd}-validate-all", cwd, "validate", "--all", "--json")

    def build_local_state(self):
        """openspec/.local/ is the CLI's own state: a planning root holding a checkout there (with a broken spec and a
        change) still counts only its own specs and changes, on every release."""
        self.write("plocal/openspec/config.yaml", "schema: spec-driven\n")
        self.write("plocal/openspec/specs/own/spec.md", SPEC.replace("cap-a", "own"))
        self.mkdir("plocal/openspec/changes")
        self.copy_store("stores/demo", "plocal/openspec/.local/demo")
        self.write("plocal/openspec/.local/demo/openspec/specs/broken/spec.md", "# broken\n")
        self.write("plocal/openspec/.local/demo/openspec/changes/stray/proposal.md", "# Stray\n")
        self.write("plocal/openspec/.local/.gitignore", "*\n")
        self.local_listings("plocal")

    def listing(self, name, cwd, *args):
        r = self.run(self.w / cwd, *args)
        self.listings.append({"name": name, "cwd": cwd, "args": list(args), "result": self.parsed(r.stdout),
                              "stderr": self.san(r.stderr).strip(), "exit": r.returncode})

    def copy_store(self, src, dst, store_id=None):
        shutil.copytree(self.w / src, self.w / dst)
        if store_id:
            self.write(f"{dst}/.openspec-store/store.yaml", f"version: 1\nid: {store_id}\n")

    def write_binding(self, project, store, path, bound_project=None):
        """A binding written by hand, as a stale, copied or edited one is left on disk."""
        self.write(f"{project}/openspec/.local/.gitignore", "*\n")
        self.write(f"{project}/openspec/.local/store-checkout.yaml",
                   f"version: 1\nstore: {store}\npath: {self.w / path}\nproject: {self.w / (bound_project or project)}\n")

    def write_global_config(self, text):
        self.global_config.parent.mkdir(parents=True, exist_ok=True)
        self.global_config.write_text(text)

    def append_registry(self, entries):
        """Hand-written entries the CLI won't register itself: (id, path)."""
        self.registry.write_text(self.registry.read_text().rstrip("\n") + "\n" + "".join(
            f"  {sid}:\n    backend:\n      type: git\n      local_path: {path}\n" for sid, path in entries))

    def build(self):
        # Phase "empty": a pointer with no store registered at all.
        self.write("lonely/openspec/config.yaml", "store: demo\n")
        phase = "empty"
        self.snapshot_phase(phase)
        self.context("pointer-no-stores-registered", "lonely", phase)

        # Phase "stores": one healthy registered store, written by the CLI itself.
        self.run(self.w, "store", "setup", "demo", "--path", str(self.w / "stores" / "demo"), "--no-init-git",
                 "--json", check=True)
        self.write("stores/demo/openspec/specs/cap-a/spec.md", SPEC)

        self.write("app/openspec/config.yaml", "schema: spec-driven\nstore: demo\n")
        self.mkdir("app/src/deep")
        self.write("realapp/openspec/config.yaml", "schema: spec-driven\nstore: demo\n")
        self.mkdir("realapp/openspec/specs")
        self.write("plain/openspec/config.yaml", "schema: spec-driven\n")
        self.mkdir("plain/openspec/changes")
        self.mkdir("plain/sub/deep")
        self.write("ghost/openspec/config.yaml", "store: ghost\n")
        self.write("bad/openspec/config.yaml", "store: [a, b]\n")
        self.mkdir("bare")
        self.mkdir("emptyspec/openspec")
        self.mkdir("noroot")
        self.write("ymlapp/openspec/config.yml", "store: demo\n")
        self.write("emptykey/openspec/config.yaml", "store:\n")
        self.write("badyaml/openspec/config.yaml", "store: [demo\n")
        self.write("badid/openspec/config.yaml", "store: Demo_X\n")
        # From 2.3.0 the config is parsed without its top-level `lifecycle:` block (project-config.js parseConfigYaml): a
        # YAML problem only the block holds no longer makes the pointer unreadable; a syntax error anywhere still does.
        self.write("lifealias/openspec/config.yaml", "store: demo\nlifecycle:\n  actions: *nope\n")
        self.write("lifesyntax/openspec/config.yaml", "store: demo\nlifecycle:\n  actions: [unclosed\n")

        # The store map form (2.4.0). Every release reads these: before 2.4.0 a map is a malformed pointer.
        dedicated = "store:\n  id: demo\n  checkout: dedicated\n"
        self.write("mapid/openspec/config.yaml", "schema: spec-driven\nstore:\n  id: demo\n")
        self.mkdir("mapid/src/deep")
        self.write("mapshared/openspec/config.yaml", "schema: spec-driven\nstore:\n  id: demo\n  checkout: shared\n")
        self.write("mapded/openspec/config.yaml", "schema: spec-driven\n" + dedicated)
        self.write("mapdedlone/openspec/config.yaml", "store:\n  id: lone\n  checkout: dedicated\n")
        self.write("mapunknownkey/openspec/config.yaml", "store:\n  id: demo\n  colour: blue\n")
        self.write("mapbadcheckout/openspec/config.yaml", "store:\n  id: demo\n  checkout: private\n")
        self.write("mapnullcheckout/openspec/config.yaml", "store:\n  id: demo\n  checkout:\n")
        self.write("mapnoid/openspec/config.yaml", "store:\n  checkout: dedicated\n")
        self.write("mapnumid/openspec/config.yaml", "store:\n  id: 7\n")
        self.write("mapempty/openspec/config.yaml", "store: {}\n")
        self.write("mapbadid/openspec/config.yaml", "store:\n  id: Demo_X\n")
        self.write("mapdedbadid/openspec/config.yaml", "store:\n  id: Demo_X\n  checkout: dedicated\n")
        self.write("mapghost/openspec/config.yaml", "store:\n  id: ghost\n")
        self.write("mapdedplanning/openspec/config.yaml", dedicated)
        self.mkdir("mapdedplanning/openspec/specs")
        self.write("mapdedlocalfile/openspec/config.yaml", dedicated)
        self.write("mapdedlocalfile/openspec/.local", "not a directory\n")

        phase = "stores"
        self.snapshot_phase(phase)
        self.context("map-id-only", "mapid", phase)
        self.context("map-id-only-from-subdir", "mapid/src/deep", phase)
        self.context("map-shared", "mapshared", phase)
        self.context("map-dedicated-unbound", "mapded", phase)
        self.context("map-dedicated-unbound-unregistered-store", "mapdedlone", phase)
        self.context("map-unknown-key", "mapunknownkey", phase)
        self.context("map-unknown-checkout", "mapbadcheckout", phase)
        self.context("map-null-checkout", "mapnullcheckout", phase)
        self.context("map-without-id", "mapnoid", phase)
        self.context("map-numeric-id", "mapnumid", phase)
        self.context("map-empty", "mapempty", phase)
        self.context("map-invalid-store-id", "mapbadid", phase)
        self.context("map-dedicated-invalid-store-id", "mapdedbadid", phase)
        self.context("map-unknown-store", "mapghost", phase)
        self.context("map-dedicated-beside-planning", "mapdedplanning", phase)
        self.context("map-dedicated-local-is-a-file", "mapdedlocalfile", phase)
        self.context("declared", "app", phase)
        self.context("declared-from-subdir", "app/src/deep", phase)
        self.context("nearest", "plain", phase)
        self.context("nearest-ancestor", "plain/sub/deep", phase)
        self.context("nearest-ignores-pointer", "realapp", phase)
        self.context("unknown-store", "ghost", phase)
        self.context("malformed-pointer", "bad", phase)
        self.context("no-root-stores-registered", "noroot", phase)
        self.context("empty-openspec-dir", "emptyspec", phase)
        self.context("pointer-in-config-yml", "ymlapp", phase)
        self.context("empty-store-key", "emptykey", phase)
        self.context("unparseable-config", "badyaml", phase)
        self.context("invalid-store-id", "badid", phase)
        self.context("pointer-beside-lifecycle-alias", "lifealias", phase)
        self.context("pointer-beside-lifecycle-syntax-error", "lifesyntax", phase)

        # Phase "marker": store metadata inside openspec/specs/ or openspec/changes/. From 1.13.1 such a folder is a
        # store kept at that path, not planning (project-config.js isPlanningDirectorySync); before, any folder counts.
        meta = lambda sid: f"version: 1\nid: {sid}\n"  # noqa: E731
        self.write("markchanges/openspec/changes/.openspec-store/store.yaml", meta("changes"))
        self.mkdir("markchanges/sub/deep")
        self.write("markspecs/openspec/specs/.openspec-store/store.yaml", meta("specs"))
        self.write("markptr/openspec/config.yaml", "schema: spec-driven\nstore: demo\n")
        self.write("markptr/openspec/changes/.openspec-store/store.yaml", meta("changes"))
        self.mkdir("outer/openspec/changes")
        self.write("outer/inner/openspec/changes/.openspec-store/store.yaml", meta("changes"))
        self.write("markboth/openspec/changes/.openspec-store/store.yaml", meta("changes"))
        self.write("markcfg/openspec/config.yaml", "schema: spec-driven\n")
        self.write("markcfg/openspec/changes/.openspec-store/store.yaml", meta("changes"))
        self.write("markghost/openspec/config.yaml", "store: ghost\n")
        self.write("markghost/openspec/changes/.openspec-store/store.yaml", meta("changes"))
        self.write("markbad/openspec/config.yaml", "store: [a, b]\n")
        self.write("markbad/openspec/changes/.openspec-store/store.yaml", meta("changes"))
        self.mkdir("markboth/openspec/specs")
        phase = "marker"
        self.snapshot_phase(phase)
        self.context("store-marker-in-changes", "markchanges", phase)
        self.context("store-marker-in-changes-from-subdir", "markchanges/sub/deep", phase)
        self.context("store-marker-in-specs", "markspecs", phase)
        self.context("store-marker-beside-pointer", "markptr", phase)
        self.context("store-marker-below-a-planning-tree", "outer/inner", phase)
        self.context("store-marker-with-plain-specs", "markboth", phase)
        self.context("store-marker-with-config", "markcfg", phase)
        self.context("store-marker-beside-unknown-pointer", "markghost", phase)
        self.context("store-marker-beside-malformed-pointer", "markbad", phase)

        self.build_local_state()
        if self.version_at_least("2.4.0"):
            self.build_dedicated()
        self.build_defaults_and_broken()

    def version_at_least(self, floor):
        return tuple(map(int, self.version.split("."))) >= tuple(map(int, floor.split(".")))

    def build_dedicated(self):
        """2.4.0's dedicated checkouts: `store bind`/`unbind`, each binding state, and `--store` inside a checkout."""
        dedicated = "schema: spec-driven\nstore:\n  id: demo\n  checkout: dedicated\n"
        for name in ("two", "three", "four", "five", "gone"):
            self.copy_store("stores/demo", f"stores/demo-{name}")
        self.mkdir("stores/demo-two/openspec/specs/cap-a/deep")
        self.copy_store("stores/demo", "stores/other", store_id="other")
        self.copy_store("stores/demo", "stores/demo-unhealthy")
        (self.w / "stores/demo-unhealthy/openspec/config.yaml").unlink()
        self.mkdir("notastore/openspec")
        for project in ("dbound", "dlocal", "dreg", "dnest", "dnotcheckout", "dgarbled", "dfields", "dother",
                        "dmoved", "dgone", "dwrongstore", "dunhealthy", "dnotstore", "dbindingdir", "dunbind"):
            self.write(f"{project}/openspec/config.yaml", dedicated)
        self.mkdir("dbound/src/deep")
        self.copy_store("stores/demo", "dlocal/openspec/.local/demo")
        self.write("dnest/sub/.git", "gitdir: ../../elsewhere/.git\n")
        self.mkdir("dnest/sub/deep")

        phase = "dedicated"
        self.snapshot_phase(phase)
        b = self.store_cmd
        b("bind", "dbound", "dbound", phase, "bind", str(self.w / "stores/demo-two"))
        b("bind-again-same-checkout", "dbound", "dbound", phase, "bind", str(self.w / "stores/demo-two"))
        b("bind-already-bound", "dbound", "dbound", phase, "bind", str(self.w / "stores/demo-three"))
        b("bind-from-subdir-relative-path", "dlocal", "dlocal", phase, "bind", "openspec/.local/demo")
        b("bind-registered-checkout", "dreg", "dreg", phase, "bind", str(self.w / "stores/demo"))
        b("bind-nested-git-checkout", "dnest/sub", "dnest", phase, "bind", str(self.w / "stores/demo-three"))
        b("bind-not-a-checkout", "dnotcheckout", "dnotcheckout", phase, "bind", str(self.w / "notastore"))
        b("bind-checkout-of-another-store", "dnotcheckout", "dnotcheckout", phase, "bind", str(self.w / "stores/other"))
        b("bind-string-pointer", "app", "app", phase, "bind", str(self.w / "stores/demo-three"))
        b("bind-map-shared", "mapshared", "mapshared", phase, "bind", str(self.w / "stores/demo-three"))
        b("bind-planning-root", "plain", "plain", phase, "bind", str(self.w / "stores/demo-three"))
        b("bind-no-project", "noroot", "noroot", phase, "bind", str(self.w / "stores/demo-three"))
        b("bind-moved", "dmoved", "dmoved", phase, "bind", str(self.w / "stores/demo-four"))
        shutil.copytree(self.w / "dmoved", self.w / "dmoved-copy")
        b("bind-gone", "dgone", "dgone", phase, "bind", str(self.w / "stores/demo-gone"))
        shutil.rmtree(self.w / "stores/demo-gone")
        b("bind-unbind", "dunbind", "dunbind", phase, "bind", str(self.w / "stores/demo-five"))
        b("unbind", "dunbind", "dunbind", phase, "unbind")
        b("unbind-again", "dunbind", "dunbind", phase, "unbind")
        b("unbind-nested-git-checkout", "dnest/sub", "dnest", phase, "unbind")
        b("unbind-no-project", "noroot", "noroot", phase, "unbind")
        b("unbind-string-pointer", "app", "app", phase, "unbind")

        self.write("dgarbled/openspec/.local/store-checkout.yaml", "store: [unclosed\n")
        self.write("dfields/openspec/.local/store-checkout.yaml", "version: 1\nstore: demo\n")
        self.write_binding("dother", "other", "stores/other")
        self.write_binding("dwrongstore", "demo", "stores/other")
        self.write_binding("dunhealthy", "demo", "stores/demo-unhealthy")
        self.write_binding("dnotstore", "demo", "notastore")
        self.mkdir("dbindingdir/openspec/.local/store-checkout.yaml")

        self.context("dedicated-bound", "dbound", phase)
        self.context("dedicated-bound-from-subdir", "dbound/src/deep", phase)
        self.context("dedicated-bound-inside-project", "dlocal", phase)
        self.context("dedicated-unbound-after-refused-bind", "dreg", phase)
        self.context("dedicated-nested-git-checkout", "dnest/sub", phase)
        self.context("dedicated-nested-git-checkout-from-subdir", "dnest/sub/deep", phase)
        self.context("dedicated-unbound-above-nested-git-checkout", "dnest", phase)
        self.context("binding-unparseable", "dgarbled", phase)
        self.context("binding-missing-fields", "dfields", phase)
        self.context("binding-is-a-directory", "dbindingdir", phase)
        self.context("binding-for-another-store", "dother", phase)
        self.context("binding-project-moved", "dmoved-copy", phase)
        self.context("binding-in-original-project", "dmoved", phase)
        self.context("binding-checkout-missing", "dgone", phase)
        self.context("binding-checkout-of-another-store", "dwrongstore", phase)
        self.context("binding-checkout-unhealthy", "dunhealthy", phase)
        self.context("binding-checkout-not-a-store", "dnotstore", phase)
        self.context("dedicated-unbound-after-unbind", "dunbind", phase)

        self.context("store-flag-inside-a-checkout", "stores/demo-two/openspec/specs/cap-a/deep", phase, store="demo")
        self.context("store-flag-inside-the-registered-checkout", "stores/demo/openspec", phase, store="demo")
        self.context("store-flag-inside-another-stores-checkout", "stores/other/openspec", phase, store="demo")
        self.context("store-flag-in-a-dedicated-project", "dbound/src/deep", phase, store="demo")
        self.context("store-flag-in-an-unbound-dedicated-project", "mapded", phase, store="demo")
        self.context("store-flag-in-a-broken-dedicated-project", "dgarbled", phase, store="demo")
        self.context("store-flag-in-a-string-pointer-project", "app", phase, store="demo")
        self.context("store-flag-in-a-shared-map-project", "mapshared", phase, store="demo")
        self.context("store-flag-past-a-malformed-pointer", "bad", phase, store="demo")
        self.context("store-flag-past-an-invalid-map", "mapunknownkey", phase, store="demo")
        self.context("store-flag-other-store-in-a-dedicated-project", "dbound", phase, store="other")

        for cwd in ("dlocal",):
            self.local_listings(cwd)

        # Unbound, with the registered checkout's remote in the hint: from the registry entry, else its metadata.
        self.copy_store("stores/demo", "stores/withremote", store_id="withremote")
        self.copy_store("stores/demo", "stores/metaremote", store_id="metaremote")
        self.write("stores/metaremote/.openspec-store/store.yaml",
                   "version: 1\nid: metaremote\nremote: https://example.invalid/metaremote.git\n")
        base_registry = self.registry.read_text()
        self.registry.write_text(base_registry.rstrip("\n") + "\n"
            f"  withremote:\n    backend:\n      type: git\n      local_path: {self.w / 'stores/withremote'}\n"
            "      remote: https://example.invalid/withremote.git\n"
            f"  metaremote:\n    backend:\n      type: git\n      local_path: {self.w / 'stores/metaremote'}\n")
        for sid in ("withremote", "metaremote"):
            self.write(f"d{sid}/openspec/config.yaml", f"store:\n  id: {sid}\n  checkout: dedicated\n")
        # Bindings the CLI can read but not use, written by hand.
        self.copy_store("stores/demo", "stores/demo-garbled")
        self.write("stores/demo-garbled/.openspec-store/store.yaml", "id: [unclosed\n")
        self.write("notadir.txt", "a file, not a checkout\n")
        for project in ("dgarbledmeta", "dfilepath", "dempty", "dnumstore", "dlistpath", "demptyproject",
                        "drelative", "dnoaccess"):
            self.write(f"{project}/openspec/config.yaml", dedicated)
        self.write_binding("dgarbledmeta", "demo", "stores/demo-garbled")
        self.write_binding("dfilepath", "demo", "notadir.txt")
        self.write_binding("dnoaccess", "demo", "stores/demo-two")
        self.write("dempty/openspec/.local/store-checkout.yaml", "")
        self.write("dnumstore/openspec/.local/store-checkout.yaml",
                   f"version: 1\nstore: 7\npath: {self.w / 'stores/demo-two'}\nproject: {self.w / 'dnumstore'}\n")
        self.write("dlistpath/openspec/.local/store-checkout.yaml",
                   f"version: 1\nstore: demo\npath: [a]\nproject: {self.w / 'dlistpath'}\n")
        self.write("demptyproject/openspec/.local/store-checkout.yaml",
                   f"version: 1\nstore: demo\npath: {self.w / 'stores/demo-two'}\nproject: ''\n")
        # A relative checkout path, resolved against the directory the command runs in.
        self.write("drelative/openspec/.local/store-checkout.yaml",
                   f"version: 1\nstore: demo\npath: ../stores/demo-two\nproject: {self.w / 'drelative'}\n")
        # A project reached through a directory link: the binding names the canonical project.
        os.symlink("dbound", self.w / "dlink")

        phase = "dedicated-more"
        self.snapshot_phase(phase)
        self.context("unbound-hint-with-registry-remote", "dwithremote", phase)
        self.context("unbound-hint-with-metadata-remote", "dmetaremote", phase)
        self.context("binding-checkout-metadata-unreadable", "dgarbledmeta", phase)
        self.context("binding-checkout-is-a-file", "dfilepath", phase)
        self.context("binding-empty", "dempty", phase)
        self.context("binding-non-string-store", "dnumstore", phase)
        self.context("binding-non-string-path", "dlistpath", phase)
        self.context("binding-empty-project", "demptyproject", phase)
        self.context("binding-relative-path", "drelative", phase)
        self.context("dedicated-bound-through-a-link", "dlink", phase)
        # A .local the user can't read: the binding is unreadable, not missing. Readable again straight after, so the
        # world listing and clean-up see it.
        local = self.w / "dnoaccess/openspec/.local"
        local.chmod(0)
        try:
            self.context("binding-folder-unreadable", "dnoaccess", phase)
        finally:
            local.chmod(0o755)
        self.scenarios[-1]["local_unreadable"] = True

        # An unreadable registry drops the unbound fix's hint.
        self.registry.write_text("stores: [unclosed\n")
        phase = "broken-registry"
        self.snapshot_phase(phase)
        self.context("unbound-hint-with-unreadable-registry", "mapded", phase)
        self.context("bound-with-unreadable-registry", "dbound", phase)
        # The later phases see the registry as the CLI wrote it, without the hand-added remotes.
        self.registry.write_text(base_registry)

    def build_defaults_and_broken(self):
        # Phase "default": the global default store. 1.5.0 rejects the key, so it is written with --allow-unknown
        # there, to record that the release ignores it.
        r = self.run(self.w, "config", "set", "defaultStore", "demo")
        if r.returncode != 0:
            self.run(self.w, "config", "set", "defaultStore", "demo", "--allow-unknown", check=True)
        phase = "default"
        self.snapshot_phase(phase)
        self.context("global-default", "noroot", phase, default_store=True)
        self.context("global-default-empty-openspec-dir", "emptyspec", phase, default_store=True)
        self.context("global-default-loses-to-nearest", "plain", phase, default_store=True)
        self.context("global-default-loses-to-pointer", "app", phase, default_store=True)
        self.context("global-default-beside-store-marker", "markchanges", phase, default_store=True)
        self.run(self.w, "config", "unset", "defaultStore", check=True)

        # Phase "stale-default": a default naming no registered store. Written by hand, as a removed store leaves it.
        self.write_global_config('{"featureFlags": {}, "defaultStore": "ghost"}\n')
        phase = "stale-default"
        self.snapshot_phase(phase)
        self.context("stale-default-store", "noroot", phase, default_store=True)

        # Phase "empty-default": an empty default counts as unset.
        self.write_global_config('{"featureFlags": {}, "defaultStore": ""}\n')
        phase = "empty-default"
        self.snapshot_phase(phase)
        self.context("empty-default-store", "noroot", phase, default_store=True)
        self.global_config.unlink()

        # Phase "broken": registry entries the CLI must refuse. Written by hand (the CLI won't register them).
        self.write("stores/impostor/.openspec-store/store.yaml", "version: 1\nid: demo\n")
        self.write("stores/impostor/openspec/config.yaml", "schema: spec-driven\n")
        self.mkdir("stores/impostor/openspec/specs")
        self.write("stores/sick/.openspec-store/store.yaml", "version: 1\nid: sick\n")
        for name, metadata in (("garbled", "id: [unclosed\n"), ("noversion", "id: noversion\n"),
                               ("extrakey", "version: 1\nid: extrakey\ncolour: blue\n")):
            self.write(f"stores/{name}/.openspec-store/store.yaml", metadata)
            self.write(f"stores/{name}/openspec/config.yaml", "schema: spec-driven\n")
        self.write("stores/plainfile", "not a directory\n")
        self.append_registry([(sid, self.w / "stores" / d) for sid, d in (
            ("impostor", "impostor"), ("sick", "sick"), ("garbled", "garbled"), ("noversion", "noversion"),
            ("extrakey", "extrakey"), ("filestore", "plainfile"))])
        for sid in ("impostor", "sick", "garbled", "noversion", "extrakey", "filestore"):
            self.write(f"{sid}app/openspec/config.yaml", f"store: {sid}\n")
        # Store health (openspec-root.js inspectOpenSpecRoot): before 1.6.0 specs/, changes/ and changes/archive/
        # are required; from 1.6.0 only the config, and each of them is refused only when it isn't a folder.
        health = {
            "hconfigonly": {"openspec/config.yaml": "schema: spec-driven\n"},
            "hnoarchive": {"openspec/config.yaml": "schema: spec-driven\n", "openspec/specs/": None,
                           "openspec/changes/": None},
            "harchivefile": {"openspec/config.yaml": "schema: spec-driven\n", "openspec/specs/": None,
                             "openspec/changes/archive": "not a folder\n"},
            "hnochanges": {"openspec/config.yaml": "schema: spec-driven\n", "openspec/specs/": None},
            "hchangesfile": {"openspec/config.yaml": "schema: spec-driven\n", "openspec/specs/": None,
                             "openspec/changes": "not a folder\n"},
            # Three reasons on every release, in the CLI's order: config, specs, changes.
            "hmany": {"openspec/specs": "not a folder\n", "openspec/changes": "not a folder\n"},
        }
        for sid, layout in health.items():
            self.write(f"stores/{sid}/.openspec-store/store.yaml", f"version: 1\nid: {sid}\n")
            self.mkdir(f"stores/{sid}/openspec")
            for rel, text in layout.items():
                if text is None:
                    self.mkdir(f"stores/{sid}/{rel}")
                else:
                    self.write(f"stores/{sid}/{rel}", text)
            self.write(f"{sid}app/openspec/config.yaml", f"store: {sid}\n")
        self.append_registry([(sid, self.w / "stores" / sid) for sid in health])
        phase = "broken"
        self.snapshot_phase(phase)
        self.context("identity-mismatch", "impostorapp", phase)
        self.context("unhealthy-store", "sickapp", phase)
        self.context("unparseable-store-metadata", "garbledapp", phase)
        self.context("store-metadata-without-version", "noversionapp", phase)
        self.context("store-metadata-with-unknown-key", "extrakeyapp", phase)
        self.context("store-root-is-a-file", "filestoreapp", phase)
        self.context("store-health-config-only", "hconfigonlyapp", phase)
        self.context("store-health-no-archive", "hnoarchiveapp", phase)
        self.context("store-health-archive-is-a-file", "harchivefileapp", phase)
        self.context("store-health-no-changes", "hnochangesapp", phase)
        self.context("store-health-changes-is-a-file", "hchangesfileapp", phase)
        self.context("store-health-three-reasons", "hmanyapp", phase)

    def tree(self):
        """Every directory and file, and each directory link as {link: target relative to the link's folder}."""
        dirs, files, links = [], {}, {}
        for dirpath, dirnames, filenames in os.walk(self.w):
            here = Path(dirpath)
            for d in [d for d in dirnames if (here / d).is_symlink()]:
                links[self.rel(here / d)] = os.readlink(here / d)
            dirnames[:] = sorted(d for d in dirnames
                                 if d != ".git" and here / d != self.home and not (here / d).is_symlink())
            for d in dirnames:
                dirs.append(self.rel(here / d))
            for f in sorted(filenames):
                files[self.rel(here / f)] = self.san((here / f).read_text())
        return sorted(dirs), files, links

    def write_fixtures(self):
        out = REPO / "src/test/resources/fixtures/cli" / self.version / "store-root"
        dirs, files, links = self.tree()
        cli_version = self.run(self.w, "--version", check=True).stdout.strip()
        world = {"version": self.version, "cli_version": cli_version, "integrity": integrity(self.version), "xdg": {"config": self.rel(self.config_dir), "data": self.rel(self.data_dir)},
                 "dirs": dirs, "files": files, "phases": self.phases}
        if links:
            world["links"] = links
        outputs = [("world.json", world), ("scenarios.json", self.scenarios)]
        if self.binds:
            outputs.append(("bind.json", self.binds))
        if self.listings:
            outputs.append(("local-state.json", self.listings))
        for name, data in outputs:
            text = json.dumps(data, indent=2, sort_keys=False) + "\n"
            assert_sanitized(out / name, text)
            out.mkdir(parents=True, exist_ok=True)
            (out / name).write_text(text)
        return out

    def close(self):
        shutil.rmtree(self.tmp, ignore_errors=True)


def main():
    versions = (os.environ.get("CAPTURE_VERSION") or os.environ.get("CAPTURE_VERSIONS") or DEFAULT_VERSIONS)
    for version in versions.split(","):
        world = World(version.strip())
        try:
            world.build()
            out = world.write_fixtures()
            print(f"{world.version}: {len(world.scenarios)} scenarios -> {out.relative_to(REPO)}")
        finally:
            world.close()


if __name__ == "__main__":
    main()
