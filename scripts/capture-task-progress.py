#!/usr/bin/env python3
"""Capture how each OpenSpec release counts a change's tasks, and which files it counts.

Upstream counts task lines in `dist/utils/task-progress.js` (`list`, `view`, archive) and, before 1.8.0, with a parser
of its own in `instructions apply`. The rules change at 1.6.0 (the schema's `apply.tracks` files, not only
`tasks.md`), 1.8.0 (indented lines, no space after the bullet), 1.13.1 (`+` and ordered markers, any single-character
mark, a link guard) and 1.13.2 (apply reads every file `apply.tracks` matches, and reports `taskTrackingConfigured` and
`unavailableTrackingFiles`).

Each project is copied into a fresh isolated HOME (scripts/lib/openspec_capture.py) and its outputs are written under
src/test/resources/fixtures/cli/<v>/task-progress/<project>/:

    openspec/...                          the input tree, byte for byte (CRLF, BOM and lone-CR lines are the input)
    list.json|.stderr|.exit               `openspec list --json`: each change's completedTasks/totalTasks
    apply/<change>.json|.stderr|.exit     `openspec instructions apply --change <change> --json`: its progress

Projects:
    grammar, markers   the 1.13.2 task-grammar and task-markers trees, replayed on every release
    edges              one change per edge line: [X], no space after the bullet or the box, no text, a tab in the box,
                       a link right after the box, an indented task
    presets            (2.3.0, 2.4.0, 2.4.1) changes with a preset whose schema is only in its collection, built in, or
                       redefined by its collection, and a plain change
    no-schema          change files with no schema: and with schema: "", beside a plain change (config: todo-local)
    preset-repo        (same releases) the presets project's team and plain through a repo: link whose commit is placed
                       where the CLI downloads it; preset-repo-missing has the same link and nothing placed
    preset-*           (same releases) one case each, beside a plain change: a preset no link uses or that can't be
                       read, a schema only the project has, no preset file, a missing folder, a schema folder with no
                       schema.yaml or no templates, a schema in another case or named as a path, a bad repo link, bad
                       settings, an invalid schema, and a config that doesn't parse, with and without presets
    tracks             custom schemas: a nested glob, a todo.md with no tasks.md, no apply block, tracks naming no
                       artifact, a glob matching nothing, a glob tracks naming no artifact, and a tracked file made
                       unreadable while the CLI runs
    tracks-paths       path fields: apply.tracks absolute, outside the change (a file, none, a folder), with a ..
                       segment inside it, a NUL, empty, ".", a leading backslash, a folder at the tracked path, and
                       another artifact's generates or the tracked one's template outside its folder

Paths are sanitized to /fixture/demo-project and /fixture/home. Packages come from the shared scratch cache, never npx.

Usage: scripts/capture-task-progress.py 1.3.0 1.4.0 1.5.0 1.6.0 1.7.0 1.8.0 1.13.0 1.13.1 1.13.2 1.14.0 2.3.0 2.4.0 2.4.1
"""
import re
import shutil
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "scripts" / "lib"))
from openspec_capture import cli, run, sanitize, write_fixture  # noqa: E402

FIXTURES = REPO / "src/test/resources/fixtures/cli"
SOURCE = FIXTURES / "1.13.2"

SPEC = """# demo Specification

## Purpose
Demo capability used to capture how each release counts a change's tasks.

## Requirements

### Requirement: Works
The system SHALL work.

#### Scenario: It works
- **WHEN** used
- **THEN** it works
"""
PROPOSAL = "## Why\n\nA capture of how the release counts tasks.\n\n## What Changes\n\n- Add a requirement.\n"
DELTA = ("## ADDED Requirements\n\n### Requirement: More\nThe system SHALL do more.\n\n"
         "#### Scenario: More\n- **WHEN** used\n- **THEN** it does more\n")
META = "schema: spec-driven\ncreated: 2026-12-10\n"

# change -> tasks.md: each holds one edge line between two plain tasks, so a release that drops it counts 2.
EDGES = {
    "e-upper-x": "- [ ] a\n- [X] edge\n- [x] b\n",
    "e-no-space-after-bullet": "- [ ] a\n-[ ] edge\n- [x] b\n",
    "e-no-space-after-box": "- [ ] a\n- [ ]edge\n- [x] b\n",
    "e-no-text": "- [ ] a\n- [x]\n- [x] b\n",
    "e-tab-in-box": "- [ ] a\n- [\t] edge\n- [x] b\n",
    "e-link-after-box": "- [ ] a\n- [x](https://example.com) edge\n- [x] b\n",
    "e-indented": "- [ ] a\n  - [ ] edge\n- [x] b\n",
    "e-star-bullet": "- [ ] a\n* [x] edge\n- [x] b\n",
    "e-plus-bullet": "- [ ] a\n+ [x] edge\n- [x] b\n",
    "e-ordered": "- [ ] a\n1. [x] edge\n- [x] b\n",
    "e-tilde": "- [ ] a\n- [~] edge\n- [x] b\n",
}


def schema(name, artifact_id, generates):
    return (f"name: {name}\nversion: 1\ndescription: Task progress capture\nartifacts:\n"
            "  - id: proposal\n    generates: proposal.md\n    description: The proposal\n"
            "    template: proposal.md\n    instruction: Write the proposal.\n"
            f"  - id: {artifact_id}\n    generates: \"{generates}\"\n    description: The tasks\n"
            f"    template: tasks.md\n    instruction: Write the tasks.\n    requires: [proposal]\n"
            f"apply:\n  requires: [{artifact_id}]\n  tracks: \"{generates}\"\n  instruction: Work through the tasks.\n")


def schema_without_apply(name):
    return (f"name: {name}\nversion: 1\ndescription: Task progress capture\nartifacts:\n"
            "  - id: proposal\n    generates: proposal.md\n    description: The proposal\n"
            "    template: proposal.md\n    instruction: Write the proposal.\n"
            "  - id: tasks\n    generates: work.md\n    description: The tasks\n"
            "    template: tasks.md\n    instruction: Write the tasks.\n    requires: [proposal]\n")


def schema_tracks_unmatched(name):
    # apply.tracks names a file no artifact generates.
    return (f"name: {name}\nversion: 1\ndescription: Task progress capture\nartifacts:\n"
            "  - id: proposal\n    generates: proposal.md\n    description: The proposal\n"
            "    template: proposal.md\n    instruction: Write the proposal.\n"
            "apply:\n  requires: [proposal]\n  tracks: todo.md\n  instruction: Work through todo.md.\n")


def schema_glob_tracks_unmatched(name):
    # apply.tracks is a glob no artifact generates: list falls back to tasks.md; apply reads it as one literal path
    # before 1.13.2 (blocked, the file is missing) and as a glob from 1.13.2.
    return (f"name: {name}\nversion: 1\ndescription: Task progress capture\nartifacts:\n"
            "  - id: proposal\n    generates: proposal.md\n    description: The proposal\n"
            "    template: proposal.md\n    instruction: Write the proposal.\n"
            "  - id: tasks\n    generates: tasks.md\n    description: The tasks\n"
            "    template: tasks.md\n    instruction: Write the tasks.\n    requires: [proposal]\n"
            "apply:\n  requires: [tasks]\n  tracks: \"work/*.md\"\n  instruction: Work through the tasks.\n")


# change -> (schema name, schema text, files)
TRACKS = {
    # No apply block: the artifact with id `tasks` is tracked.
    "t-no-apply-block": ("no-apply", schema_without_apply("no-apply"),
                         {"work.md": "- [x] a\n- [ ] b\n", "tasks.md": "- [ ] ignored\n"}),
    # apply.tracks names no artifact's generates: list falls back to tasks.md, apply reads the path.
    "t-tracks-unmatched": ("tracks-unmatched", schema_tracks_unmatched("tracks-unmatched"),
                           {"todo.md": "- [x] a\n- [ ] b\n- [ ] c\n", "tasks.md": "- [x] t\n"}),
    # The tracked file can't be read (made unreadable while the CLI runs; see UNREADABLE): apply reports it in
    # unavailableTrackingFiles from 1.13.2, and list counts it as nothing.
    "t-unreadable": ("unreadable", schema("unreadable", "todo", "todo.md"),
                     {"todo.md": "- [x] a\n- [ ] b\n", "tasks.md": "- [x] t\n"}),
    # The tracked glob matches nothing while tasks.md exists.
    "t-glob-matches-nothing": ("glob-empty", schema("glob-empty", "tasks", "work/*.md"),
                               {"tasks.md": "- [x] t\n- [ ] u\n"}),
    "t-nested-glob": ("nested-glob", schema("nested-glob", "tasks", "**/tasks.md"),
                      {"tasks.md": "- [x] top\n- [ ] top two\n", "part/tasks.md": "- [x] nested\n- [ ] nested two\n"}),
    # Each file has its own counts, so a literal reading (0/0), the glob (1/3), tasks.md (1/1) and only the first
    # file (1/2) all differ.
    "t-glob-tracks-unmatched": ("glob-tracks-unmatched", schema_glob_tracks_unmatched("glob-tracks-unmatched"),
                                {"work/a.md": "- [x] wa1\n- [ ] wa2\n", "work/b.md": "- [ ] wb1\n",
                                 "tasks.md": "- [x] t1\n"}),
    "t-todo-file": ("todo-file", schema("todo-file", "todo", "todo.md"),
                    {"todo.md": "- [x] a\n- [ ] b\n- [ ] c\n"}),
}



def schema_paths(name, tracks, generates=None, other=None, template="tasks.md"):
    """apply.tracks (written into the YAML as given, inside double quotes) and the tasks artifact's generates, which
    equals it unless named; `other` adds a third artifact with that generates, outside apply.requires."""
    generates = tracks if generates is None else generates
    extra = (f"  - id: notes\n    generates: \"{other}\"\n    description: Notes\n"
             "    template: proposal.md\n    instruction: Write notes.\n") if other else ""
    return (f"name: {name}\nversion: 1\ndescription: Task progress capture\nartifacts:\n"
            "  - id: proposal\n    generates: proposal.md\n    description: The proposal\n"
            "    template: proposal.md\n    instruction: Write the proposal.\n"
            f"  - id: tasks\n    generates: \"{generates}\"\n    description: The tasks\n"
            f"    template: \"{template}\"\n    instruction: Write the tasks.\n    requires: [proposal]\n"
            + extra +
            f"apply:\n  requires: [tasks]\n  tracks: \"{tracks}\"\n  instruction: Work through the tasks.\n")


# The tracked file and tasks.md count differently, so counting one can't look like counting the other.
TRACKED, PLAIN = "- [x] a\n- [ ] b\n- [ ] c\n", "- [x] t\n"
# change -> (schema text, files under the change). Path fields the CLI refuses from 1.8.0 (relativePathSchema), the
# path.join reading before it, and a folder at the tracked path (EISDIR before 1.13.2). Their own project: a release
# that stops `list` on one of them can't spoil the tracks captures. Files outside the change are in PATHS_BESIDE.
PATHS = {
    "p-tracks-abs": (schema_paths("p-tracks-abs", "/todo.md"), {"todo.md": TRACKED, "tasks.md": PLAIN}),
    "p-tracks-outside": (schema_paths("p-tracks-outside", "../outside.md"), {"tasks.md": PLAIN}),
    "p-tracks-outside-absent": (schema_paths("p-tracks-outside-absent", "../absent.md"), {"tasks.md": PLAIN}),
    # .. naming a folder: another change's.
    "p-tracks-outside-folder": (schema_paths("p-tracks-outside-folder", "../p-tracks-abs"), {"tasks.md": PLAIN}),
    "p-tracks-dotdot-inside": (schema_paths("p-tracks-dotdot-inside", "sub/../todo.md"),
                               {"todo.md": TRACKED, "tasks.md": PLAIN}),
    # The YAML escape \0, so the file holds no NUL byte and still parses.
    "p-tracks-nul": (schema_paths("p-tracks-nul", "todo\\0.md"), {"todo.md": TRACKED, "tasks.md": PLAIN}),
    "p-tracks-empty": (schema_paths("p-tracks-empty", "", generates="tasks.md"), {"tasks.md": PLAIN}),
    "p-tracks-dot": (schema_paths("p-tracks-dot", "."), {"tasks.md": PLAIN}),
    # \todo.md: a name of its own on POSIX, todo.md in the change on Windows; no file has the literal name.
    "p-tracks-backslash": (schema_paths("p-tracks-backslash", "\\\\todo.md"), {"todo.md": TRACKED, "tasks.md": PLAIN}),
    "p-tracks-folder": (schema_paths("p-tracks-folder", "todo.md"), {"todo.md/inner.md": TRACKED, "tasks.md": PLAIN}),
    "p-generates-abs": (schema_paths("p-generates-abs", "todo.md", other="/notes.md"),
                        {"todo.md": TRACKED, "tasks.md": PLAIN}),
    "p-template-outside": (schema_paths("p-template-outside", "todo.md", template="../outside.md"),
                           {"todo.md": TRACKED, "tasks.md": PLAIN}),
}
# Beside the change folders, under openspec/changes/.
PATHS_BESIDE = {"outside.md": TRACKED}


# Preset changes (CLI 2.4.0+): a change's schema comes from its preset first. Each collection sits in the project and
# is linked by a path relative to config.yaml's folder, so the stored tree replays as captured. One linked preset that
# doesn't load stops every command in the project, so each broken case is a project of its own.
TODO = {"todo.md": "- [x] a\n- [ ] b\n- [ ] c\n", "tasks.md": "- [x] t\n"}
TODO_AND_TASKS = {"todo.md": "- [x] a\n- [ ] b\n- [ ] c\n", "tasks.md": "- [x] t\n- [ ] u\n"}
TEMPLATES = {"templates/proposal.md": "## Why\n", "templates/tasks.md": "- [ ] item\n"}


def collection_schema(name, artifact_id, generates):
    files = {f"schemas/{name}/schema.yaml": schema(name, artifact_id, generates)}
    files.update({f"schemas/{name}/{rel}": text for rel, text in TEMPLATES.items()})
    return files


def meta(schema_name, preset=None):
    return f"schema: {schema_name}\n" + (f"preset: {preset}\n" if preset else "") + "created: 2026-12-18\n"


def link(folder, *names):
    return f"  - path: {folder}\n    use: [{', '.join(names)}]\n"


REPO, SHA = "https://127.0.0.1:9/acme/team-presets.git", "0123456789abcdef0123456789abcdef01234567"
REPO_LINK = f"  - repo: {REPO}\n    sha: \"{SHA}\"\n    use: [team, plain]\n"


def plugin_dir(repo, sha):
    """Where the plugin looks for a repo link's commit (PresetDownloads.collectionDir): a decoy for a link the CLI
    refuses, so a port that accepted it would find a collection and count, where the CLI stops."""
    import hashlib
    path = repo.split("://", 1)[1].split("/", 1)[1] if "://" in repo else repo.split(":", 1)[1]
    name = re.sub(r"\.git$", "", path.rstrip("/").split("/")[-1])
    safe = re.sub(r"[^A-Za-z0-9_.-]", "-", name)[:40]
    return f"presets/{safe}-{hashlib.sha256(repo.encode()).hexdigest()[:12]}/{sha.lower()}"


OTHER_COLLECTION = {"presets/other.yaml": "schema: spec-driven\n"}


def decoy(repo, sha):
    return {f"DECOY/{plugin_dir(repo, sha)}/{rel}": text for rel, text in OTHER_COLLECTION.items()}


def repo_link(repo, sha=None):
    return f"  - repo: {repo}\n    sha: \"{sha or SHA}\"\n    use: [other]\n"


def url_project(repo, sha=None):
    """A working path link, and a repo link (a decoy at the plugin's folder) that the CLI accepts or refuses."""
    return ("schema: spec-driven\npresets:\n" + link("../collection", "team") + repo_link(repo, sha),
            {**TEAM_COLLECTION, **decoy(repo, sha or SHA)},
            {"p-collection-schema": (meta("spec-driven", "team"), TODO), "p-other": (meta("todo-local", "other"), TODO),
             "p-plain-schema": (meta("todo-local"), TODO)})


def plain_and(preset_change_meta):
    return {"p-collection-schema": (preset_change_meta, TODO), "p-plain-schema": (meta("todo-local"), TODO)}


TEAM_COLLECTION = {"collection/presets/team.yaml": "schema: team-flow\n",
                   **{f"collection/{k}": v for k, v in collection_schema("team-flow", "todo", "todo.md").items()}}


# The project run through a symbolic link at another depth: its link `../../team-presets` names the collection beside
# the real project (BESIDE/) when resolved from the root's real path, as the CLI does, and a decoy beside the link
# (VIA/), whose preset names a built-in schema, when resolved from the path as opened.
SYMLINKED = "preset-symlinked-project"

# project -> (config.yaml, {path under the project: text} for the collections, {change: (.openspec.yaml, files)})
PRESET_PROJECTS = {
    SYMLINKED: (
        "schema: spec-driven\npresets:\n" + link("../../team-presets", "team"),
        {"BESIDE/presets/team.yaml": "schema: team-flow\n",
         **{f"BESIDE/{k}": v for k, v in collection_schema("team-flow", "todo", "todo.md").items()},
         "VIA/presets/team.yaml": "schema: spec-driven\n"},
        {"p-collection-schema": (meta("spec-driven", "team"), TODO_AND_TASKS), "p-plain-schema": (meta("todo-local"), TODO)}),
    "presets": (
        "schema: spec-driven\npresets:\n" + link("../collection", "team", "plain") + link("../collection-own", "own-builtin"),
        {"collection/presets/team.yaml": "schema: team-flow\n",        # a schema only the collection has
         "collection/presets/plain.yaml": "schema: spec-driven\n",     # built in; the collection doesn't redefine it
         **{f"collection/{k}": v for k, v in collection_schema("team-flow", "todo", "todo.md").items()},
         # a second collection whose own spec-driven tracks todo.md: it wins over the built-in one
         "collection-own/presets/own-builtin.yaml": "schema: spec-driven\n",
         **{f"collection-own/{k}": v for k, v in collection_schema("spec-driven", "todo", "todo.md").items()}},
        {"p-collection-schema": (meta("spec-driven", "team"), TODO),
         "p-builtin-schema": (meta("todo-local", "plain"), TODO_AND_TASKS),
         "p-collection-builtin-name": (meta("todo-local", "own-builtin"), TODO_AND_TASKS),
         "p-plain-schema": (meta("todo-local"), TODO)}),
    "preset-not-linked": (
        "schema: spec-driven\npresets:\n" + link("../collection", "team"),
        {"collection/presets/team.yaml": "schema: team-flow\n",
         **{f"collection/{k}": v for k, v in collection_schema("team-flow", "todo", "todo.md").items()}},
        {"p-not-linked": (meta("todo-local", "ghost"), TODO), "p-plain-schema": (meta("todo-local"), TODO)}),
    "preset-project-only-schema": (
        "schema: spec-driven\npresets:\n" + link("../collection", "shadow"),
        {"collection/presets/shadow.yaml": "schema: todo-local\n"},   # a schema only the project has
        {"p-project-only-schema": (meta("spec-driven", "shadow"), TODO), "p-plain-schema": (meta("todo-local"), TODO)}),
    "preset-no-file": (
        "schema: spec-driven\npresets:\n" + link("../collection", "no-file"),
        {"collection/presets/.keep": ""},
        {"p-no-file": (meta("todo-local", "no-file"), TODO), "p-plain-schema": (meta("todo-local"), TODO)}),
    # A repo: link. In preset-repo the commit is placed, before the runs, where the CLI downloads it (found by a probe);
    # in preset-repo-missing it isn't, so the CLI tries to download it and the fetch is refused (port 9 is closed).
    "preset-repo": (
        "schema: spec-driven\npresets:\n" + REPO_LINK,
        {"DATA/presets/team.yaml": "schema: team-flow\n", "DATA/presets/plain.yaml": "schema: spec-driven\n",
         **{f"DATA/{k}": v for k, v in collection_schema("team-flow", "todo", "todo.md").items()}},
        {"p-collection-schema": (meta("spec-driven", "team"), TODO),
         "p-builtin-schema": (meta("todo-local", "plain"), TODO_AND_TASKS),
         "p-plain-schema": (meta("todo-local"), TODO)}),
    "preset-repo-missing": (
        "schema: spec-driven\npresets:\n" + REPO_LINK,
        {},
        {"p-collection-schema": (meta("spec-driven", "team"), TODO), "p-plain-schema": (meta("todo-local"), TODO)}),
    # A change whose preset: can't be read: empty, or not a string. A plain change beside them.
    "preset-unreadable": (
        "schema: spec-driven\npresets:\n" + link("../collection", "team"),
        TEAM_COLLECTION,
        {"p-empty-preset": ('schema: todo-local\npreset: ""\ncreated: 2026-12-18\n', TODO),
         "p-number-preset": ("schema: todo-local\npreset: 3\ncreated: 2026-12-18\n", TODO),
         "p-preset-only": ("preset: team\ncreated: 2026-12-18\n", TODO),   # no schema: (required before 2.4)
         "p-broken-meta": ("schema: todo-local\npreset: [team\n", TODO),   # .openspec.yaml isn't YAML
         "p-plain-schema": (meta("todo-local"), TODO)}),
    # The collection's schema folder has no schema.yaml: the built-in of that name is used.
    "preset-schema-folder-only": (
        "schema: spec-driven\npresets:\n" + link("../collection", "plain"),
        {"collection/presets/plain.yaml": "schema: spec-driven\n",
         "collection/schemas/spec-driven/templates/tasks.md": "- [ ] item\n"},
        {"p-builtin-schema": (meta("todo-local", "plain"), TODO_AND_TASKS), "p-plain-schema": (meta("todo-local"), TODO)}),
    # A collection schema with no templates/ folder.
    "preset-no-templates": (
        "schema: spec-driven\npresets:\n" + link("../collection", "bare"),
        {"collection/presets/bare.yaml": "schema: bare-flow\n",
         "collection/schemas/bare-flow/schema.yaml": schema("bare-flow", "todo", "todo.md")},
        {"p-collection-schema": (meta("spec-driven", "bare"), TODO), "p-plain-schema": (meta("todo-local"), TODO)}),
    # The preset names its schema in another case than its folder.
    "preset-schema-case": (
        "schema: spec-driven\npresets:\n" + link("../collection", "team"),
        {"collection/presets/team.yaml": "schema: Team-Flow\n",
         **{f"collection/{k}": v for k, v in collection_schema("team-flow", "todo", "todo.md").items()}},
        {"p-collection-schema": (meta("spec-driven", "team"), TODO), "p-plain-schema": (meta("todo-local"), TODO)}),
    # The preset names its schema as a path.
    "preset-schema-path": (
        "schema: spec-driven\npresets:\n" + link("../collection", "team"),
        {"collection/presets/team.yaml": "schema: schemas/team-flow\n",
         **{f"collection/{k}": v for k, v in collection_schema("team-flow", "todo", "todo.md").items()}},
        {"p-collection-schema": (meta("spec-driven", "team"), TODO), "p-plain-schema": (meta("todo-local"), TODO)}),
    # A working path link beside a repo link whose sha is too short.
    "preset-bad-repo-link": url_project("https://127.0.0.1:9/acme/other.git", "0123456"),
    # Settings a preset can't have (context must be text).
    "preset-bad-settings": (
        "schema: spec-driven\npresets:\n" + link("../collection", "team"),
        {**TEAM_COLLECTION, "collection/presets/team.yaml": "schema: team-flow\ncontext: 1\n"},
        {"p-collection-schema": (meta("spec-driven", "team"), TODO), "p-plain-schema": (meta("todo-local"), TODO)}),
    # The collection's schema.yaml isn't a valid schema (no artifacts).
    "preset-bad-schema": (
        "schema: spec-driven\npresets:\n" + link("../collection", "team"),
        {"collection/presets/team.yaml": "schema: team-flow\n",
         "collection/schemas/team-flow/schema.yaml": "name: team-flow\nversion: 1\n",
         **{f"collection/schemas/team-flow/{k}": v for k, v in TEMPLATES.items()}},
        {"p-collection-schema": (meta("spec-driven", "team"), TODO), "p-plain-schema": (meta("todo-local"), TODO)}),
    # A config that doesn't parse (an unclosed list), with and without a presets key.
    "preset-config-unparseable": (
        "schema: spec-driven\npresets: [\n" + link("../collection", "team"),
        TEAM_COLLECTION,
        {"p-collection-schema": (meta("spec-driven", "team"), TODO), "p-plain-schema": (meta("todo-local"), TODO)}),
    "preset-config-unparseable-no-key": (
        "schema: [spec-driven\n",
        TEAM_COLLECTION,
        {"p-collection-schema": (meta("spec-driven", "team"), TODO), "p-plain-schema": (meta("todo-local"), TODO)}),
    "preset-bad-repo-url": url_project("http://127.0.0.1:9/acme/other.git"),
    "preset-bad-preset-yaml": (
        "schema: spec-driven\npresets:\n" + link("../collection", "team"),
        {**TEAM_COLLECTION, "collection/presets/team.yaml": "schema: [team-flow\n"},
        {"p-collection-schema": (meta("spec-driven", "team"), TODO), "p-plain-schema": (meta("todo-local"), TODO)}),
    "preset-presets-not-list": (
        "schema: spec-driven\npresets: team\n",
        TEAM_COLLECTION,
        {"p-collection-schema": (meta("spec-driven", "team"), TODO), "p-plain-schema": (meta("todo-local"), TODO)}),
    "preset-path-with-sha": (
        "schema: spec-driven\npresets:\n  - path: ../collection\n    sha: \"" + SHA + "\"\n    use: [team]\n",
        TEAM_COLLECTION,
        {"p-collection-schema": (meta("spec-driven", "team"), TODO), "p-plain-schema": (meta("todo-local"), TODO)}),
    # ~ isn't expanded; the folder it would name relative to openspec/ exists, so only the refusal stops it.
    "preset-tilde-path": (
        "schema: spec-driven\npresets:\n" + link("~/collection", "team"),
        {"openspec/~/" + k: v for k, v in TEAM_COLLECTION.items()},
        plain_and(meta("spec-driven", "team"))),
    # The rules a link, its names and a preset file must meet, each alone.
    "preset-config-yml": ("schema: spec-driven\npresets:\n" + link("../collection", "team"), TEAM_COLLECTION,
                          plain_and(meta("spec-driven", "team"))),
    "preset-name-conflict": (
        "schema: spec-driven\npresets:\n" + link("../collection", "team") + link("../collection-own", "team"),
        {**TEAM_COLLECTION, **{"collection-own/" + k[len("collection/"):]: v for k, v in TEAM_COLLECTION.items()}},
        plain_and(meta("spec-driven", "team"))),
    "preset-empty-list": ("schema: spec-driven\npresets: []\n", TEAM_COLLECTION, plain_and(meta("spec-driven", "team"))),
    "preset-repo-and-path": (
        f"schema: spec-driven\npresets:\n  - repo: {REPO}\n    path: ../collection\n    sha: \"{SHA}\"\n    use: [team]\n",
        # a decoy where the plugin would look for the repo, so only the both-keys rule stops it
        {**TEAM_COLLECTION, **{f"DECOY/{plugin_dir(REPO, SHA)}/{k[len('collection/'):]}": v
                               for k, v in TEAM_COLLECTION.items()}},
        plain_and(meta("spec-driven", "team"))),
    "preset-unknown-link-key": ("schema: spec-driven\npresets:\n" + link("../collection", "team") + "    extra: 1\n",
                                TEAM_COLLECTION, plain_and(meta("spec-driven", "team"))),
    "preset-empty-use": ("schema: spec-driven\npresets:\n  - path: ../collection\n    use: []\n", TEAM_COLLECTION,
                         plain_and(meta("spec-driven", "team"))),
    "preset-non-kebab-use": ("schema: spec-driven\npresets:\n" + link("../collection", "Team"),
                             # only Team.yaml: beside team.yaml a case-insensitive file system keeps one file
                             {**{k: v for k, v in TEAM_COLLECTION.items() if not k.endswith("team.yaml")},
                              "collection/presets/Team.yaml": "schema: team-flow\n"},
                             plain_and(meta("spec-driven", "Team"))),
    "preset-duplicate-use": ("schema: spec-driven\npresets:\n" + link("../collection", "team", "team"), TEAM_COLLECTION,
                             plain_and(meta("spec-driven", "team"))),
    "preset-unknown-field": ("schema: spec-driven\npresets:\n" + link("../collection", "team"),
                             {**TEAM_COLLECTION, "collection/presets/team.yaml": "schema: team-flow\nextra: 1\n"},
                             plain_and(meta("spec-driven", "team"))),
    # Windows path forms on this OS: a backslash-separated relative path, and a root-relative one.
    "preset-backslash-path": ("schema: spec-driven\npresets:\n" + link("..\\collection", "team"), TEAM_COLLECTION,
                              plain_and(meta("spec-driven", "team"))),
    "preset-root-backslash-path": ("schema: spec-driven\npresets:\n" + link("\\collection", "team"), TEAM_COLLECTION,
                                   plain_and(meta("spec-driven", "team"))),
    # Repo addresses, each beside a decoy commit where the plugin would look.
    "preset-url-credentials": url_project("https://user@127.0.0.1:9/acme/other.git"),
    "preset-url-upper-scheme": url_project("HTTPS://127.0.0.1:9/acme/other.git"),
    "preset-url-space": url_project("https://127.0.0.1:9/acme/ot her.git"),
    "preset-url-ssh-password": url_project("ssh://git:pw@127.0.0.1:9/acme/other.git"),
    "preset-url-file": url_project("file:///nowhere/acme/other.git"),
    "preset-url-ssh": url_project("ssh://git@127.0.0.1:9/acme/other.git"),
    "preset-url-short-ssh": url_project("git@127.0.0.1:acme/other.git"),
    "preset-url-no-suffix": url_project("https://127.0.0.1:9/acme/other"),
    "preset-missing-collection": (
        "schema: spec-driven\npresets:\n" + link("../nowhere", "team"),
        {},
        {"p-missing-collection": (meta("todo-local", "team"), TODO), "p-plain-schema": (meta("todo-local"), TODO)}),
}


# Made unreadable (chmod 000) only while the CLI runs; the fixture keeps its readable bytes.
UNREADABLE = "openspec/changes/t-unreadable/todo.md"


def write(root, rel, text):
    p = root / rel
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_bytes(text.encode() if isinstance(text, str) else text)


def build(name, project):
    os_dir = project / "openspec"
    if name in ("grammar", "markers"):
        shutil.copytree(SOURCE / f"task-{name}" / "openspec", os_dir)
        return sorted(p.name for p in (os_dir / "changes").iterdir() if p.is_dir() and p.name != "archive")
    write(project, "openspec/config.yaml", "schema: spec-driven\n")
    write(project, "openspec/specs/demo/spec.md", SPEC)
    if name in PRESET_PROJECTS or name == "no-schema":
        config, collections, changes = PRESET_PROJECTS[name] if name in PRESET_PROJECTS else (
            "schema: todo-local\n", {}, NO_SCHEMA)
        write(project, "openspec/config.yaml", config)
        if name == "preset-config-yml":      # the CLI reads config.yml when there's no config.yaml
            (project / "openspec/config.yaml").rename(project / "openspec/config.yml")
        for rel, text in {**{f"schema.yaml": schema("todo-local", "todo", "todo.md")}, **TEMPLATES}.items():
            write(project, f"openspec/schemas/todo-local/{rel}", text)
        for rel, text in collections.items():
            if not rel.startswith(("DATA/", "DECOY/", "BESIDE/", "VIA/")):  # placed by capture()
                write(project, rel, text)
        for change, (meta_text, files) in changes.items():
            write(project, f"openspec/changes/{change}/.openspec.yaml", meta_text)
            write(project, f"openspec/changes/{change}/proposal.md", PROPOSAL)
            for rel, text in files.items():
                write(project, f"openspec/changes/{change}/{rel}", text)
        return sorted(changes)
    if name == "edges":
        for change, tasks in EDGES.items():
            for rel, text in ((".openspec.yaml", META), ("proposal.md", PROPOSAL), ("specs/demo/spec.md", DELTA),
                              ("tasks.md", tasks)):
                write(project, f"openspec/changes/{change}/{rel}", text)
        return sorted(EDGES)
    if name == "tracks-paths":
        for change, (schema_text, files) in PATHS.items():
            write(project, f"openspec/schemas/{change}/schema.yaml", schema_text)
            write(project, f"openspec/schemas/{change}/templates/proposal.md", "## Why\n")
            write(project, f"openspec/schemas/{change}/templates/tasks.md", "- [ ] item\n")
            write(project, f"openspec/changes/{change}/.openspec.yaml", f"schema: {change}\ncreated: 2026-12-25\n")
            write(project, f"openspec/changes/{change}/proposal.md", PROPOSAL)
            for rel, text in files.items():
                write(project, f"openspec/changes/{change}/{rel}", text)
        for rel, text in PATHS_BESIDE.items():
            write(project, f"openspec/changes/{rel}", text)
        return sorted(PATHS)
    for change, (schema_name, schema_text, files) in TRACKS.items():
        write(project, f"openspec/schemas/{schema_name}/schema.yaml", schema_text)
        write(project, f"openspec/schemas/{schema_name}/templates/proposal.md", "## Why\n")
        write(project, f"openspec/schemas/{schema_name}/templates/tasks.md", "- [ ] item\n")
        write(project, f"openspec/changes/{change}/.openspec.yaml", f"schema: {schema_name}\ncreated: 2026-12-10\n")
        write(project, f"openspec/changes/{change}/proposal.md", PROPOSAL)
        for rel, text in files.items():
            write(project, f"openspec/changes/{change}/{rel}", text)
    return sorted(TRACKS)


# Change files without a usable schema: (required before 2.4.0, optional from it), on every release.
NO_SCHEMA = {"n-no-schema": ("created: 2026-12-18\n", TODO),
             "n-empty-schema": ('schema: ""\ncreated: 2026-12-18\n', TODO),
             "n-plain-schema": (meta("todo-local"), TODO),
             "n-bad-created": ("schema: todo-local\ncreated: 2026-12\n", TODO),        # not YYYY-MM-DD
             "n-other-schema": (meta("spec-driven"), TODO_AND_TASKS),                 # not the config's schema
             "n-yaml-suffix": (meta("todo-local.yaml"), TODO),                        # a schema named with .yaml
             "n-unknown-schema": (meta("no-such-schema"), TODO_AND_TASKS)}


def place_download(name, home, probe, version):
    """Places a repo-link project's DATA/ files where the CLI downloads its commit, found by a probe: a scratch home
    and project with the same link, whose list run makes the CLI create the commit's parent folder. None when the
    project places nothing, or the release downloads nothing."""
    files = {rel[5:]: text for rel, text in PRESET_PROJECTS.get(name, ("", {}, {}))[1].items() if rel.startswith("DATA/")}
    if not files:
        return None
    (probe / "home").mkdir(parents=True)
    write(probe / "project", "openspec/config.yaml", "schema: spec-driven\npresets:\n" + REPO_LINK)
    run(cli(version) + ["list", "--json"], probe / "project", probe / "home", check=False)
    presets = probe / "home" / ".local" / "share" / "openspec" / "presets"
    parents = [p.name for p in presets.iterdir() if p.is_dir()] if presets.is_dir() else []
    if not parents:
        return None
    if len(parents) > 1:
        sys.exit(f"{version}: several download folders for {REPO}: {parents}")
    dir = home / ".local" / "share" / "openspec" / "presets" / parents[0] / SHA
    for rel, text in files.items():
        write(dir, rel, text)
    return dir


def clean(text, project, home):
    text = sanitize(text, project, home)
    return re.sub(r"(/private)?/var/folders/[^\s:()'\"]*?/osp-capture-pkgs", "/fixture/pkgs", text)


def save(out, stem, result, project, home):
    write_fixture(out / f"{stem}.json", clean(result.stdout, project, home))
    write_fixture(out / f"{stem}.exit", f"{result.returncode}\n")
    if result.stderr.strip():
        write_fixture(out / f"{stem}.stderr", clean(result.stderr, project, home))


def capture(version, name, tmp):
    project, home = tmp / f"{version}-{name}" / "demo-project", tmp / f"{version}-{name}" / "home"
    project.mkdir(parents=True)
    home.mkdir()
    changes = build(name, project)
    placed = place_download(name, home, tmp / f"{version}-{name}" / "probe", version)
    data = home / ".local" / "share" / "openspec"
    decoys = {rel[6:]: text for rel, text in PRESET_PROJECTS.get(name, ("", {}, {}))[1].items() if rel.startswith("DECOY/")}
    for rel, text in decoys.items():
        write(data, rel, text)
    cwd = project
    if name == SYMLINKED:
        files = PRESET_PROJECTS[name][1]
        for rel, text in files.items():
            if rel.startswith("BESIDE/"):
                write(project.parent / "team-presets", rel[7:], text)
        via = project.parent / "via" / "nested"
        via.mkdir(parents=True)
        (via / "demo-project").symlink_to(project, target_is_directory=True)
        for rel, text in files.items():
            if rel.startswith("VIA/"):
                write(via / "team-presets", rel[4:], text)
        cwd = via / "demo-project"
    out = FIXTURES / version / "task-progress" / name
    if out.exists():
        shutil.rmtree(out)
    # The input tree, byte for byte, beside what the release made of it.
    shutil.copytree(project / "openspec", out / "openspec")
    for collection in ("collection", "collection-own"):
        if (project / collection).exists():
            shutil.copytree(project / collection, out / collection)
    if name == SYMLINKED:
        # The collection beside the real project, and the decoy beside the link the CLI ran from (symlink.txt says how).
        shutil.copytree(project.parent / "team-presets", out / "team-presets")
        shutil.copytree(cwd.parent / "team-presets", out / "via-team-presets")
        write_fixture(out / "symlink.txt",
                      "Run from via/nested/demo-project, a symbolic link to the project, which sits beside team-presets/.\n"
                      "The link's own folder has via-team-presets/ as via/nested/team-presets.\n")
    if placed is not None:
        # The commit folder as the CLI found it, under the data folder (`data/`), and its path there.
        shutil.copytree(placed, out / "data" / placed.relative_to(data))
        write_fixture(out / "download.txt", placed.relative_to(data).as_posix() + "\n")
    if decoys:
        # Not the CLI's: where the plugin looks for a link the CLI may refuse (decoy.txt names each file).
        for rel, text in decoys.items():
            write(out / "data", rel, text)
        write_fixture(out / "decoy.txt", "".join(sorted(r + "\n" for r in decoys)))
    locked = project / UNREADABLE
    if locked.exists():
        locked.chmod(0)
    try:
        save(out, "list", run(cli(version) + ["list", "--json"], cwd, home, check=False), project, home)
        for change in changes:
            save(out / "apply", change, run(cli(version) + ["instructions", "apply", "--change", change, "--json"],
                                             cwd, home, check=False), project, home)
    finally:
        if locked.exists():
            locked.chmod(0o644)
    print(f"{version} {name}")


# The releases the preset projects run on: one before presets, and those with them.
PRESET_RELEASES = ("2.3.0", "2.4.0", "2.4.1")


def main(versions):
    with tempfile.TemporaryDirectory() as tmp:
        for v in versions:
            for name in ("grammar", "markers", "edges", "tracks", "tracks-paths", "no-schema") + (tuple(PRESET_PROJECTS) if v in PRESET_RELEASES else ()):
                capture(v, name, Path(tmp))
            write_fixture(FIXTURES / v / "task-progress" / "version.txt", v + "\n")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    main(sys.argv[1:])
