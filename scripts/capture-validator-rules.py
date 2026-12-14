#!/usr/bin/env python3
"""Capture what each CLI release's `validate` reports for the rules that changed by release.

The rules, and the release each arrived in (from the CLI's own `dist/core/validation/validator.js`,
`constants.js`, `purpose-placeholder.js` and `parsers/requirement-blocks.js`):

  - a `### Requirement:` outside every delta section: reported from 1.13.1 (WARNING); from 1.16.1 an ERROR under an
    unrecognized `## ... Requirement(s)` header;
  - `*` and `+` bullets on RENAMED `FROM:`/`TO:` lines and REMOVED entries: read from 1.13.0;
  - `skip_specs: true` suppressing the no-deltas error: from 1.7.0;
  - a main spec's Purpose: too brief on every release; a placeholder from 1.11.0 (detection refined at 1.13.2 and
    1.16.1); the metadata schema gains `retire_capabilities` at 1.8.0, which a `skip_specs` marker then depends on.

Each case is one small project, run as `openspec validate --all --json`, and again with `--strict`, in isolated HOME/XDG
directories. The placeholder detection changed at 1.11.0, 1.13.2 (lowercase markers) and 1.16.1 (a closing `#`
sequence on the Purpose heading); cases on each side of each.

Writes src/test/resources/fixtures/cli/<version>/validator-rules/cases.json:
    {cliVersion, cases: {<name>: {files: {<path>: <text>}, exit, result, exitStrict, resultStrict}}}
`files` is the project as written (paths relative to it); `result` is the parsed JSON, with the project path
replaced by /fixture/demo-project.

Usage: scripts/capture-validator-rules.py            (every release below; CAPTURE_VERSIONS=2.2.0,... for some)
"""
import json
import os
import shutil
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "scripts" / "lib"))
from openspec_capture import cli, leaks, run, sanitize, write_fixture  # noqa: E402

FIXTURES = REPO / "src/test/resources/fixtures/cli"
RELEASES = ["1.6.0", "1.7.0", "1.8.0", "1.10.0", "1.11.0", "1.12.0", "1.13.0", "1.13.1", "1.13.2", "1.14.0", "1.16.0",
            "1.16.1", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1"]

REQ = "### Requirement: {name}\nThe system SHALL do {name}.\n\n#### Scenario: Works\n- **WHEN** it runs\n- **THEN** it works\n"
PURPOSE_OK = "Demo capability that the validator rules are captured against, long enough to pass."


def main_spec(purpose=PURPOSE_OK, names=("Old",)):
    reqs = "\n".join(REQ.format(name=n) for n in names)
    return f"# demo Specification\n\n## Purpose\n{purpose}\n\n## Requirements\n\n{reqs}"


def added(name="New"):
    return "## ADDED Requirements\n\n" + REQ.format(name=name)


def change(delta=None, yaml="schema: spec-driven\ncreated: 2026-10-17\n"):
    files = {"openspec/changes/c1/.openspec.yaml": yaml,
             "openspec/changes/c1/proposal.md": "## Why\n\nA capture case for the validator rules by release.\n\n"
                                                "## What Changes\n\n- A case.\n",
             "openspec/changes/c1/tasks.md": "## 1. Work\n\n- [x] 1.1 Done\n"}
    if delta is not None:
        files["openspec/changes/c1/specs/demo/spec.md"] = delta
    return files


def case(delta=None, main=None, yaml=None):
    files = {"openspec/config.yaml": "schema: spec-driven\n",
             "openspec/specs/demo/spec.md": main if main is not None else main_spec()}
    files.update(change(delta, yaml) if yaml else change(delta))
    return files


def orphan(section):
    return added() + f"\n## {section}\n\n" + REQ.format(name="Stray")


CASES = {
    # A requirement outside every delta section.
    "orphan-deprecated-requirements": case(orphan("Deprecated Requirements")),
    "orphan-deprecated-requirement": case(orphan("Deprecated Requirement")),
    "orphan-nonrequirements": case(orphan("Nonrequirements")),
    "orphan-notes": case(orphan("Notes")),
    "orphan-above-first-section": case(REQ.format(name="Stray") + "\n" + added()),
    "orphan-in-a-fence": case(added() + "\n## Notes\n\n```\n" + REQ.format(name="Stray") + "```\n"),
    # Rename and removal bullets.
    "rename-dash": case("## RENAMED Requirements\n\n- FROM: `### Requirement: Old`\n- TO: `### Requirement: Renamed`\n"),
    "rename-star": case("## RENAMED Requirements\n\n* FROM: `### Requirement: Old`\n* TO: `### Requirement: Renamed`\n"),
    "rename-plus": case("## RENAMED Requirements\n\n+ FROM: `### Requirement: Old`\n+ TO: `### Requirement: Renamed`\n"),
    "rename-star-beside-added": case(added() + "\n## RENAMED Requirements\n\n* FROM: `### Requirement: Old`\n"
                                               "* TO: `### Requirement: Renamed`\n"),
    "removed-dash": case("## REMOVED Requirements\n\n- `### Requirement: Old`\n"),
    "removed-star": case("## REMOVED Requirements\n\n* `### Requirement: Old`\n"),
    # skip_specs with no delta, and the control without it.
    "skip-specs-no-delta": case(None, yaml="schema: spec-driven\ncreated: 2026-10-17\nskip_specs: true\n"),
    "no-delta": case(None),
    "skip-specs-empty-dirs": {**case(None, yaml="schema: spec-driven\ncreated: 2026-10-17\nskip_specs: true\n"),
                              "openspec/changes/c1/specs/demo/": ""},
    # A main spec's Purpose.
    "purpose-archive-sentence": case(added(), main_spec(
        "TBD - created by archiving change add-demo. Update Purpose after archive.")),
    "purpose-tbd": case(added(), main_spec("TBD")),
    "purpose-tbd-dash-long": case(added(), main_spec("TBD - write the purpose of this capability once it is settled.")),
    "purpose-todo-colon": case(added(), main_spec("TODO: describe this capability properly before the release.")),
    "purpose-todo-caps-words": case(added(), main_spec("TODO write this purpose later on, once we know more.")),
    "purpose-todo-lower-dash": case(added(), main_spec("todo - write this later, it is not done yet but will be.")),
    "purpose-todo-lower-word": case(added(), main_spec("todo el sistema de pagos se describe aqui con detalle.")),
    "purpose-spanish-todo": case(added(), main_spec("Todo el sistema de pagos se describe aqui con detalle suficiente.")),
    "purpose-tbds-word": case(added(), main_spec("TBDs are tracked elsewhere; this capability covers payments.")),
    "purpose-short": case(added(), main_spec("Short.")),
    # No-break spaces: JavaScript's trim() removes them, so this is "Short." to OpenSpec, too brief.
    "purpose-nbsp-padded": case(added(), main_spec("\u00a0" * 60 + "Short.")),
    "purpose-ok": case(added()),
    "purpose-tbd-dot": case(added(), main_spec("TBD.")),
    "purpose-tbd-colon-long": case(added(), main_spec("TBD: the payment flow is described here once it settles.")),
    "purpose-tbdx-word": case(added(), main_spec("TBDX is the codename of the payment capability described here.")),
    "purpose-todo-accent-word": case(added(), main_spec("TODO\u00e9 is a made-up word opening this long enough Purpose.")),
    "purpose-todo-caps-spanish": case(added(), main_spec("TODO el sistema de pagos se describe aqui con detalle.")),
    "purpose-todo-mixed-colon": case(added(), main_spec("Todo: describe the payment capability before the release.")),
    "purpose-placeholder-short": case(added(), main_spec("TBD - later")),
    "purpose-49-chars": case(added(), main_spec("x" * 49)),
    "purpose-50-chars": case(added(), main_spec("x" * 50)),
    # An unpaired rename, reported from 1.13.1.
    "rename-lone-from-dash-beside-added": case(added() + "\n## RENAMED Requirements\n\n- FROM: `### Requirement: Old`\n"),
    "rename-lone-from-star-beside-added": case(added() + "\n## RENAMED Requirements\n\n* FROM: `### Requirement: Old`\n"),
    # skip_specs's errors from 1.7.0: a file under specs/ anyway, and invalid metadata.
    "skip-specs-with-a-delta": case(added(), yaml="schema: spec-driven\ncreated: 2026-10-17\nskip_specs: true\n"),
    "skip-specs-unknown-schema": case(None, yaml="schema: no-such-schema\ncreated: 2026-10-17\nskip_specs: true\n"),
    "skip-specs-string": case(None, yaml="schema: spec-driven\ncreated: 2026-10-17\nskip_specs: \"yes\"\n"),
    "skip-specs-empty-schema": case(None, yaml="schema: \"\"\ncreated: 2026-10-17\nskip_specs: true\n"),
    "skip-specs-retire-not-boolean": case(None, yaml="schema: spec-driven\ncreated: 2026-10-17\nskip_specs: true\n"
                                                     "retire_capabilities: \"maybe\"\n"),
    "skip-specs-bad-yaml": case(None, yaml="schema: spec-driven\nskip_specs: true\n  bad: [indent\n"),
    "skip-specs-false-bad-schema": case(None, yaml="schema: no-such-schema\ncreated: 2026-10-17\nskip_specs: false\n"),
    "skip-specs-bad-date": case(None, yaml="schema: spec-driven\ncreated: yesterday\nskip_specs: true\n"),
    # The Purpose section itself.
    "purpose-missing": case(added(), main_spec().replace("## Purpose\n" + PURPOSE_OK + "\n\n", "")),
    "purpose-empty": case(added(), main_spec("")),
    # No Purpose, no title, no SHALL: the missing Purpose is still the only issue, since the parse stops there.
    "purpose-missing-untitled-no-keyword": case(added(), "## Requirements\n\n### Requirement: Old\nThe system does Old.\n\n"
                                                         "#### Scenario: Works\n- **WHEN** it runs\n- **THEN** it works\n"),
    "purpose-level-3": case(added(), main_spec("TBD").replace("## Purpose\n", "### Purpose\n")),
    "purpose-prose-then-archive-sentence": case(added(), main_spec(
        "Payments are described here. TBD - created by archiving change add-demo. Update Purpose after archive.")),
    "purpose-fenced-short": case(added(), main_spec("Short.\n\n```\nfenced lines that are long enough to count\n```")),
    "delta-purpose-tbd": case("## Purpose\nTBD\n\n" + added()),
    "purpose-closing-hashes": case(added(), main_spec("TBD - created by archiving change add-demo. Update Purpose after "
                                                      "archive.").replace("## Purpose\n", "## Purpose ##\n")),
}


def capture(version, scratch):
    argv = cli(version)
    out = {}
    for name, files in CASES.items():
        project = scratch / name / "demo-project"
        home = scratch / name / "home"
        shutil.rmtree(scratch / name, ignore_errors=True)
        home.mkdir(parents=True)
        for rel, text in files.items():
            p = project / rel
            if rel.endswith("/"):  # an empty directory
                p.mkdir(parents=True, exist_ok=True)
                continue
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text)
        entry = {"files": files}
        for key, extra in (("", []), ("strict", ["--strict"])):
            r = run(argv + ["validate", "--all", "--json"] + extra, project, home, check=False)
            text = sanitize(r.stdout, project=project, home=home)
            try:
                result = json.loads(text[text.index("{"):]) if "{" in text else {"unparsed": text}
            except ValueError:
                result = {"unparsed": text}
            entry["exit" + ("Strict" if key else "")] = r.returncode
            entry["result" + ("Strict" if key else "")] = result
        out[name] = entry
    return out


def main():
    wanted = os.environ.get("CAPTURE_VERSIONS")
    versions = [v for v in RELEASES if not wanted or v in wanted.split(",")]
    scratch = Path(tempfile.mkdtemp(prefix="osp-validator-rules-")).resolve()
    try:
        for v in versions:
            cases = capture(v, scratch / v)
            doc = {"cliVersion": v, "cases": cases}
            text = json.dumps(doc, indent=1, sort_keys=True) + "\n"
            if leaks(text):
                sys.exit(f"{v}: machine paths left: {leaks(text)}")
            write_fixture(FIXTURES / v / "validator-rules/cases.json", text)
            print(f"  {v}: {len(cases)} cases")
    finally:
        shutil.rmtree(scratch, ignore_errors=True)


if __name__ == "__main__":
    main()
