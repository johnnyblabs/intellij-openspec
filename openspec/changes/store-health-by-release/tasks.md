## 1. Capture

- [x] 1.1 Add the store health layouts to `scripts/capture-store-root.py`, add 1.6.0 to its releases, and capture

## 2. Port

- [x] 2.1 `RootResolver.healthProblem` follows the followed release, checks `changes/archive`, and reports every reason in upstream's order and words
- [x] 2.2 Tests: the captured layouts replay through the resolver on every captured release
- [x] 2.3 Update `docs/cli-parity.md` and the CHANGELOG

## Notes

- 1.5.0 looks at `changes/archive` even when `changes` is a file, and that fails the run with ENOTDIR (`context_failed`, no origin prefix). The port gives the same problem (`RootResolver.healthFailure`), as it already does for a store root that is a file.
- A release the plugin can't read gets the 1.6.0 rule, so it is never stricter than the CLI. A dedicated checkout exists only from 2.4.0, so it always gets that rule.
- No symbolic-link layout is captured. Upstream's `pathKind` uses `stat`, which follows links, as Java's `Files.isDirectory` and `Files.exists` do. A broken link reads as missing on both sides.
- The CLI's other `stat` errors (EACCES, ELOOP) also fail its run, where the port reads a missing folder. Not captured; recorded under Known gaps in `docs/cli-parity.md` and tracked separately.
- The problem's fix stays the CLI's ("Run openspec store doctor <id> to inspect it"). On 1.5.0, doctor reports the problem but doesn't repair it.
- An equivalent mutation: checking the archive whatever `changes/` is changes nothing, since a path through a file doesn't exist.
- A store the resolver refuses isn't watched, so a store fixed in place keeps its problem until something else re-resolves. Older than this change; tracked separately.
