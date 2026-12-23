## 1. Evidence

- [x] 1.1 Add to the `symlinked-change` capture: `validate linked` with and without `--type change`, `show linked` with and without `--type change`, `validate --changes`, and last `archive linked --yes`, recording the main spec and the archived entry after it
- [x] 1.2 Add the `archived-link` case (a link under `changes/archive/`) and the `target-link-live` and `target-link-broken` cases (a link at the change's archive target, then `archive add-visible --yes`)
- [x] 1.3 Capture on 1.3.0, 1.5.0, 1.6.0, 1.7.0, 1.8.0, 1.13.2, 1.14.0, 2.3.0, 2.4.0 and 2.4.1, and check the existing cases are unchanged

## 2. Discovery

- [x] 2.1 `ChangeService.isChangeDir` skips a symbolic link, active and archived
- [x] 2.2 Replay the link cases through the plugin on a real filesystem: tree, List, built-in validator, Getting Started, the choosers

## 3. Archive target

- [x] 3.1 `existingArchiveTarget` counts any link at the target, on disk and in the VFS
- [x] 3.2 Replay the target-link captures through the plugin's archive and Bulk Archive's early check

## 4. Docs

- [x] 4.1 `docs/cli-parity.md` change discovery row, the fixtures README, CHANGELOG
