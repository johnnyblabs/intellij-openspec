#!/usr/bin/env python3
"""Run mutation checks for a change in a temporary worktree, so the main tree is never touched.

A mutation breaks production code the way a test exists to catch; the test must then fail. Editing files in the main
tree to do that collides with anything else working there (a build, a reviewer reading the code), so this harness:

1. makes a temporary git worktree at HEAD, applies the uncommitted change (`git diff HEAD --binary`) and copies the
   untracked files (`git ls-files --others --exclude-standard`) into it — gitignored files are not copied;
2. runs the Gradle tasks with the test filters once unmutated (the baseline): it must pass, or nothing is judged;
3. for each mutation, replaces `old` (which must occur exactly once, compared as bytes) with `new`, runs the same
   Gradle command, restores the file, and reports:
   - killed:   tests failed (named);
   - survived: the build passed;
   - unproven: `old` not found exactly once, a compile error, no tests ran, or the build failed some other way;
4. removes the worktree, also on an error or Ctrl-C.

Gradle runs with its arguments as a list (no shell, so test filters are never globbed). Each task gets its own filters:
Gradle applies `--tests` to the task named just before it, so `test cliFixtureTest --tests X` would run all of `test`.
A filter must match a test in its task (Gradle fails a filtered task that runs nothing).

Usage:
    scripts/mutation-check.py mutations.json --run 'test=*Foo*,*Bar*' [--run 'cliFixtureTest=*Baz*']

mutations.json: [{"label": "...", "file": "src/main/java/...", "old": "...", "new": "..."}, ...]
Exit status: 0 when every mutation is killed, 1 when one survived or is unproven, 2 on a usage error, a baseline that
isn't green, or nothing judged; 130 after an interrupt. `file` must be a relative path inside the repository.
"""
import argparse
import json
import os
import re
import shutil
import signal
import subprocess
import sys
import tempfile
import time
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
# "Class > method FAILED", or a class that failed as a whole ("Class FAILED"); never Gradle's "> Task :x FAILED".
FAILED_TEST = re.compile(r"^(?!> )(\S[^\r\n]*?) FAILED\r?$", re.M)
COMPILE_ERROR = re.compile(r"^(?:\S+\.(?:java|kt):\d+: error:|e: |> Task :\S*compile\S* FAILED)", re.M)
NO_TESTS = re.compile(r"No tests found for given includes")
SUCCESS = re.compile(r"^BUILD SUCCESSFUL", re.M)


def classify(output, returncode):
    """The verdict for one Gradle run's output: (verdict, detail)."""
    if COMPILE_ERROR.search(output):
        return "unproven", "did not compile"
    if NO_TESTS.search(output):
        return "unproven", "no tests ran"
    failed = sorted(set(m.group(1) for m in FAILED_TEST.finditer(output)))
    if failed:
        return "killed", failed
    if returncode == 0 and SUCCESS.search(output):
        return "survived", None
    return "unproven", "the build failed without a failing test"


def git(*args, cwd=REPO, check=True, binary=False):
    result = subprocess.run(["git", *args], cwd=cwd, capture_output=True, check=False)
    if check and result.returncode != 0:
        raise SystemExit(f"git {' '.join(args)} failed: {result.stderr.decode(errors='replace')}")
    return result.stdout if binary else result.stdout.decode()


def make_worktree(tmp):
    """The worktree under {@code tmp}: HEAD, the uncommitted change applied, the untracked files copied in."""
    tree = tmp / "tree"
    git("worktree", "add", "--detach", str(tree), "HEAD")
    diff = git("diff", "HEAD", "--binary", binary=True)
    if diff:
        apply = subprocess.run(["git", "apply", "--whitespace=nowarn", "-"], cwd=tree, input=diff, capture_output=True)
        if apply.returncode != 0:
            raise SystemExit("could not apply the uncommitted change: " + apply.stderr.decode(errors="replace"))
    for rel in git("ls-files", "--others", "--exclude-standard", "-z").split("\0"):
        if not rel:
            continue
        dest = tree / rel
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(REPO / rel, dest, follow_symlinks=False)
    return tree


def remove_worktree(tmp, tree):
    git("worktree", "remove", "--force", str(tree), check=False)
    for _ in range(3):  # a process that was still exiting can recreate a folder once
        shutil.rmtree(tmp, ignore_errors=True)
        if not tmp.exists():
            break
        time.sleep(1)
    git("worktree", "prune", check=False)


CURRENT = {"proc": None}


def gradle_args(runs):
    """[(task, [filters])] as Gradle arguments: each task followed by its own --tests options."""
    argv = []
    for task, filters in runs:
        argv.append(task)
        for f in filters:
            argv += ["--tests", f]
    return argv


def parse_run(value):
    task, _, filters = value.partition("=")
    parsed = [f for f in filters.split(",") if f]
    if not task or not parsed:
        raise argparse.ArgumentTypeError(f"--run takes TASK=FILTER[,FILTER...], got {value!r}")
    return task, parsed


def gradle(tree, runs):
    # --no-daemon: the build runs in this run's process group, so an interrupt stops it entirely; a shared daemon would
    # outlive it and keep writing into the worktree after it is removed.
    argv = [str(tree / "gradlew"), *gradle_args(runs), "--no-daemon", "--console=plain", "-x", "jacocoTestReport",
            "--continue"]
    proc = subprocess.Popen(argv, cwd=tree, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, start_new_session=True)
    CURRENT["proc"] = proc
    out, _ = proc.communicate()
    CURRENT["proc"] = None
    return proc.returncode, out.decode(errors="replace")


def inside(tree, rel):
    """{@code rel} as a file in the worktree, or {@code None} when it is absolute or escapes it."""
    if Path(rel).is_absolute():
        return None
    path = (tree / rel).resolve()
    return path if path.is_relative_to(tree.resolve()) else None


def exit_code(results):
    """0 when every mutation was judged and killed; 1 when one survived or is unproven; 2 when none was judged."""
    if not results:
        return 2
    return 0 if all(v == "killed" for _, v, _ in results) else 1


def stop_gradle(*_):
    proc = CURRENT["proc"]
    if proc is not None and proc.poll() is None:
        try:
            os.killpg(proc.pid, signal.SIGTERM)
            proc.wait(timeout=20)
        except (ProcessLookupError, subprocess.TimeoutExpired):
            try:
                os.killpg(proc.pid, signal.SIGKILL)
            except ProcessLookupError:
                pass
    raise KeyboardInterrupt


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("mutations", help="JSON file: a list of {label, file, old, new}")
    parser.add_argument("--run", action="append", required=True, type=parse_run,
                        help="TASK=FILTER[,FILTER...] (repeatable), e.g. 'test=*DirectApiServiceTest*'")
    parser.add_argument("--save-output", metavar="DIR", help="keep each Gradle run's output there (baseline.txt, <label>.txt)")
    args = parser.parse_args(argv)
    mutations = json.loads(Path(args.mutations).read_text(encoding="utf-8"))
    if not isinstance(mutations, list) or not mutations \
            or not all(isinstance(m, dict) and {"label", "file", "old", "new"} <= set(m) for m in mutations):
        print("mutations must be a non-empty list of {label, file, old, new}", file=sys.stderr)
        return 2
    bad = [m["file"] for m in mutations if Path(m["file"]).is_absolute() or ".." in Path(m["file"]).parts]
    if bad:
        print(f"mutation files must be relative paths inside the repository: {bad}", file=sys.stderr)
        return 2

    signal.signal(signal.SIGINT, stop_gradle)
    signal.signal(signal.SIGTERM, stop_gradle)
    tmp = Path(tempfile.mkdtemp(prefix="mutation-check-"))
    tree = tmp / "tree"
    results = []
    try:
        make_worktree(tmp)
        print(f"worktree: {tree}")
        save = Path(args.save_output) if args.save_output else None
        if save:
            save.mkdir(parents=True, exist_ok=True)
        code, out = gradle(tree, args.run)
        if save:
            (save / "baseline.txt").write_text(out, encoding="utf-8")
        verdict, detail = classify(out, code)
        if verdict != "survived":
            print(f"baseline is not green ({verdict}: {detail}); no mutation judged", file=sys.stderr)
            print(out[-3000:], file=sys.stderr)
            return 2
        print("baseline: green")
        for m in mutations:
            path = inside(tree, m["file"])
            original = path.read_bytes() if path is not None and path.is_file() else None
            old, new = m["old"].encode(), m["new"].encode()
            if original is None or original.count(old) != 1:
                found = 0 if original is None else original.count(old)
                results.append((m["label"], "unproven", f"old text found {found} times, not once"))
            else:
                path.write_bytes(original.replace(old, new, 1))
                try:
                    code, out = gradle(tree, args.run)
                finally:
                    path.write_bytes(original)
                if save:
                    (save / (re.sub(r"[^A-Za-z0-9._-]+", "-", m["label"]) + ".txt")).write_text(out, encoding="utf-8")
                results.append((m["label"], *classify(out, code)))
            label, verdict, detail = results[-1]
            shown = ", ".join(detail) if isinstance(detail, list) else (detail or "")
            print(f"[{verdict}] {label}{': ' + shown if shown else ''}", flush=True)
    except KeyboardInterrupt:
        print("interrupted; removing the worktree", file=sys.stderr)
        return 130
    finally:
        remove_worktree(tmp, tree)
    return exit_code(results)


if __name__ == "__main__":
    sys.exit(main())
