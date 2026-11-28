# Gradle output for the mutation harness's tests

Captured by `scripts/mutation-check.py --save-output` on 2026-11-28 (Gradle without the daemon, `cliFixtureTest`
filtered to `*SkillToolListRelease*`), with the worktree path replaced by `/fixture/tree`:

| File | Run |
|---|---|
| `green.txt` | the unmutated baseline |
| `killed.txt` | `SkillToolList.jsTrim` returning `s.strip()`: one contract test fails |
| `survived.txt` | the below-1.8 guard moved to 1.7.0, a recorded equivalent: passes |
| `does-not-compile.txt` | `return List.of(;`: the compile step fails |
| `no-tests.txt` | a filter (`*NoSuchTestAnywhere*`) that matches no test |

Re-capture with the same harness rather than editing a file.
