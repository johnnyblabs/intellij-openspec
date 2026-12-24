#!/usr/bin/env python3
"""Capture Node's `path.posix.normalize` for the paths SchemaSpecsArtifactTest checks the plugin's port against.

OpenSpec's `isSpecsArtifactPath` (dist/core/artifact-graph/outputs.js) normalizes an artifact's `generates` with
`path.posix.normalize`, after turning `\\` into `/` (`FileSystemUtils.toPosixPath`), and asks whether the result starts
with `specs/`. `SchemaSpecsArtifact.posixNormalize` re-implements the normalize; this records the real answers in
src/test/resources/fixtures/node/posix-normalize.json:

    {node: <version>, cases: [{input, normalized, specs}]}

`specs` is `normalized.startsWith('specs/')`, with the backslash conversion applied first, as OpenSpec does.

Usage: scripts/capture-posix-normalize.py
"""
import json
import subprocess
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
OUT = REPO / "src/test/resources/fixtures/node/posix-normalize.json"

INPUTS = ["specs/**/*.md", "./specs/**/*.md", "specs", "./specs", "specs/", "specs/.", "specs/./", "x/../specs/a",
          "../specs/a", "a/../../specs/x", "/specs/a", "//specs/a", "specs//a", "", "./", "..", "../..", "/..", "/",
          "notes/specs/a", "SPECS/a", ".specs/a", "specs.md", "specs\\**\\*.md", ".\\specs\\x.md",
          "notes\\specs\\x.md", "a/./b/../../specs/c/", "specs/../specs/a"]

SCRIPT = """
const p = require('path');
const inputs = JSON.parse(process.argv[1]);
const cases = inputs.map(input => {
  const normalized = p.posix.normalize(input);
  const specs = p.posix.normalize(input.replace(/\\\\/g, '/')).startsWith('specs/');
  return {input, normalized, specs};
});
console.log(JSON.stringify({node: process.versions.node, cases}, null, 1));
"""


def main():
    out = subprocess.run(["node", "-e", SCRIPT, json.dumps(INPUTS)], capture_output=True, text=True, check=True).stdout
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(out)
    print(OUT.relative_to(REPO))


if __name__ == "__main__":
    main()
