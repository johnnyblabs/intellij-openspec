#!/usr/bin/env python3
"""Capture when `openspec new change` writes `skip_specs: true` into the change's `.openspec.yaml`, per release.

From 1.10.0 `createChange` (dist/utils/change-utils.js) resolves the change's schema (the project's schemas, then the
user's, then the built-in ones) and writes `skip_specs: true` after `created:` when no artifact's `generates`, made a
POSIX path and normalized (`isSpecsArtifactPath`, dist/core/artifact-graph/outputs.js), starts with `specs/`. Earlier
releases write only `schema:` and `created:`.

Each case's project is built in a fresh isolated HOME (scripts/lib/openspec_capture.py), `new change demo` runs in it,
and the result is recorded in src/test/resources/fixtures/cli/<v>/new-change-skip-specs/cases.json:

    {cliVersion, cases: {<case>: {schemas: {<name>: <specs artifact's generates>}, userSchemas: {...},
                                  schemaTexts: {"project/<name>" | "user/<name>": schema.yaml text},
                                  config: text, argv: [...], run: {exit, stdout, stderr}, metadata: text | null}}}

Every schema is the release's spec-driven schema renamed, with its `specs` artifact's `generates` replaced, or, for
`<broken>`, YAML that doesn't parse; `schemaTexts` holds each written file, so a replay writes the same bytes. A case
with `link` makes the project schema's `schema.yaml` a relative symbolic link: `out` to `openspec/linked-<name>.yaml`,
`in` to `real.yaml` beside it, holding the text `schemaTexts` records.
`metadata` is the written `.openspec.yaml` with the `created:` date replaced by `<date>`.

Cases:
    no-specs      a project schema whose specs artifact generates `deltas/**/*.md`, and `--schema nospecs`
    dot-specs     `./specs/**/*.md`, which normalizes to specs/
    backslash     `specs\\**\\*.md`, which becomes specs/ as a POSIX path
    up-dir        `x/../specs/**/*.md`, which normalizes to specs/; from 1.10.0 the CLI refuses it as an invalid schema
    bare-specs    `specs`, which normalizes to `specs`, not under specs/
    absolute      `/abs/x.md`; from 1.10.0 the CLI refuses it as an invalid schema
    nested        `notes/specs/**/*.md`, which doesn't start with specs/
    config        no `--schema`: the config names the schema with no specs artifact
    config-yaml-suffix  no `--schema`: the config names it as `nospecs.yaml`
    yaml-suffix   `--schema nospecs.yaml`
    user          the schema with no specs artifact is the user's, not the project's
    shadowed      the project's `nospecs` has specs, the user's `nospecs` doesn't: the project's wins
    broken-shadow the project's `nospecs` doesn't parse, the user's `nospecs` has no specs artifact
    linked-out    the project's `nospecs/schema.yaml` is a symbolic link to `openspec/linked-nospecs.yaml`, outside its
                  folder, with no specs artifact; the user's `nospecs` has specs (`getSchemaCandidateDir` passes over a
                  schema.yaml that resolves outside its folder)
    linked-in     the project's `nospecs/schema.yaml` links to `real.yaml` in the same folder, with no specs artifact
    built-in      `--schema spec-driven`
    unknown       `--schema missing`, which no release has

Paths are sanitized to /fixture/demo-project and /fixture/home. Packages come from the shared scratch cache, never npx.

Usage: scripts/capture-new-change-skip-specs.py 1.3.0 1.9.0 1.10.0 2.0.0 2.4.1 (1.9.0 is the last release before 1.10.0)
"""
import json
import re
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "scripts" / "lib"))
from openspec_capture import cli, package, run, sanitize, write_fixture  # noqa: E402

FIXTURES = REPO / "src/test/resources/fixtures/cli"
NO_SPECS = "deltas/**/*.md"

CASES = {
    "no-specs": {"schemas": {"nospecs": NO_SPECS}, "argv": ["--schema", "nospecs"]},
    "dot-specs": {"schemas": {"dotspecs": "./specs/**/*.md"}, "argv": ["--schema", "dotspecs"]},
    "backslash": {"schemas": {"backslash": "specs\\**\\*.md"}, "argv": ["--schema", "backslash"]},
    "up-dir": {"schemas": {"updir": "x/../specs/**/*.md"}, "argv": ["--schema", "updir"]},
    "absolute": {"schemas": {"absolute": "/abs/x.md"}, "argv": ["--schema", "absolute"]},
    "bare-specs": {"schemas": {"barespecs": "specs"}, "argv": ["--schema", "barespecs"]},
    "nested": {"schemas": {"nested": "notes/specs/**/*.md"}, "argv": ["--schema", "nested"]},
    "config": {"schemas": {"nospecs": NO_SPECS}, "config": "schema: nospecs\n", "argv": []},
    "config-yaml-suffix": {"schemas": {"nospecs": NO_SPECS}, "config": "schema: nospecs.yaml\n", "argv": []},
    "yaml-suffix": {"schemas": {"nospecs": NO_SPECS}, "argv": ["--schema", "nospecs.yaml"]},
    "user": {"userSchemas": {"nospecs": NO_SPECS}, "argv": ["--schema", "nospecs"]},
    "shadowed": {"schemas": {"nospecs": "specs/**/*.md"}, "userSchemas": {"nospecs": NO_SPECS},
                 "argv": ["--schema", "nospecs"]},
    "broken-shadow": {"schemas": {"nospecs": "<broken>"}, "userSchemas": {"nospecs": NO_SPECS},
                      "argv": ["--schema", "nospecs"]},
    "linked-out": {"schemas": {"nospecs": NO_SPECS}, "userSchemas": {"nospecs": "specs/**/*.md"}, "link": "out",
                   "argv": ["--schema", "nospecs"]},
    "linked-in": {"schemas": {"nospecs": NO_SPECS}, "link": "in", "argv": ["--schema", "nospecs"]},
    "built-in": {"argv": ["--schema", "spec-driven"]},
    "unknown": {"argv": ["--schema", "missing"]},
}


def write_schema(version, folder, name, generates):
    if generates == "<broken>":
        (folder / name).mkdir(parents=True)
        (folder / name / "schema.yaml").write_text("name: " + name + "\nartifacts: [\n")
        return (folder / name / "schema.yaml").read_text()
    source = (Path(package(version)) / "schemas" / "spec-driven" / "schema.yaml").read_text()
    text = source.replace("name: spec-driven", "name: " + name, 1)
    # Single-quoted, so a backslash is the character itself; a function replacement, so re leaves it alone.
    text, n = re.subn(r'generates: "specs/\*\*/\*\.md"', lambda m: "generates: '" + generates + "'", text)
    if n != 1:
        sys.exit(f"{version}: the spec-driven schema's specs artifact wasn't found")
    (folder / name).mkdir(parents=True)
    (folder / name / "schema.yaml").write_text(text)
    return text


def capture(version, tmp):
    cases = {}
    for name, case in CASES.items():
        project, home = tmp / version / name / "demo-project", tmp / version / name / "home"
        home.mkdir(parents=True)
        (project / "openspec/changes").mkdir(parents=True)
        (project / "openspec/specs").mkdir()
        (project / "openspec/changes/archive").mkdir()
        config = case.get("config", "schema: spec-driven\n")
        (project / "openspec/config.yaml").write_text(config)
        texts = {}
        for schema, generates in case.get("schemas", {}).items():
            texts["project/" + schema] = write_schema(version, project / "openspec/schemas", schema, generates)
        if case.get("link"):
            for schema in case["schemas"]:
                folder = project / "openspec/schemas" / schema
                if case["link"] == "out":
                    target, link = project / "openspec" / f"linked-{schema}.yaml", f"../../linked-{schema}.yaml"
                else:
                    target, link = folder / "real.yaml", "real.yaml"
                (folder / "schema.yaml").rename(target)
                (folder / "schema.yaml").symlink_to(link)
        for schema, generates in case.get("userSchemas", {}).items():
            texts["user/" + schema] = write_schema(version, home / ".local/share/openspec/schemas", schema, generates)
        argv = ["new", "change", "demo"] + case["argv"]
        result = run(cli(version) + argv, project, home, check=False)
        meta = project / "openspec/changes/demo/.openspec.yaml"
        metadata = re.sub(r"(?m)^created: .*$", "created: <date>", meta.read_text()) if meta.is_file() else None
        out = {"link": case.get("link"), "schemas": case.get("schemas", {}), "userSchemas": case.get("userSchemas", {}),
               "schemaTexts": texts, "config": config,
               "argv": argv, "run": {"exit": result.returncode, "stdout": result.stdout, "stderr": result.stderr},
               "metadata": metadata}
        cases[name] = json.loads(sanitize(json.dumps(out), project, home))
    write_fixture(FIXTURES / version / "new-change-skip-specs" / "cases.json",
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
